"""Read-only inventory of the explicitly selected existing Cloud project.

Credentials and detailed results stay in an owner-restricted directory outside
source. This is a migration inventory, not a financial/development test.
Requires psycopg[binary] and certifi installed outside the source tree.
"""
import argparse
from datetime import datetime, timezone
import json
import re
import subprocess
from pathlib import Path
import sys

PROJECT='wplwkxppjsiddwkjwlot'
HOST='aws-1-ap-southeast-1.pooler.supabase.com'

def main(private, ssh_tunnel_port=None, run_cloud_backup=False):
    sys.path.insert(0,str(private/'python-deps'))
    import psycopg
    from psycopg.conninfo import conninfo_to_dict
    values={}
    for line in (private/'migration-access.env').read_text(encoding='utf-8-sig').splitlines():
        if line.strip() and not line.lstrip().startswith('#') and '=' in line:
            key,value=line.split('=',1)
            values[key.strip()]=value.strip()
    password=values.get('SUPABASE_DB_PASSWORD','')
    if not password: raise RuntimeError('Database password is absent')
    config=conninfo_to_dict(values['SUPABASE_DB_CONNECTION_STRING'])
    if config.get('host')!=HOST or config.get('user')!='postgres.'+PROJECT or config.get('dbname')!='postgres' or config.get('port')!='5432':
        raise RuntimeError('Unexpected Cloud target; stopped')
    # Never permit URI query parameters to weaken TLS or change the endpoint.
    ca=private/'supabase-root-ca.crt'
    if not ca.is_file(): raise RuntimeError('Official Supabase root certificate required')
    config={'host':HOST,'user':'postgres.'+PROJECT,'dbname':'postgres','port':5432,
            'password':password,'sslmode':'verify-full','sslrootcert':str(ca),
            'connect_timeout':20,'application_name':'netplus_migration_readonly_inventory',
            'gssencmode':'disable'}
    if ssh_tunnel_port is not None:
        if ssh_tunnel_port!=55492: raise RuntimeError('Unexpected private tunnel port')
        config.update(hostaddr='127.0.0.1',port=ssh_tunnel_port)
    result={'scope':'existing-cloud-readonly-inventory','project_ref':PROJECT,
            'checked_utc':datetime.now(timezone.utc).isoformat(),'source_modified':False}
    try:
        with psycopg.connect(**config,autocommit=False) as conn:
            conn.read_only=True
            conn.isolation_level=psycopg.IsolationLevel.REPEATABLE_READ
            with conn.cursor() as cur:
                cur.execute('SET LOCAL statement_timeout=30000')
                cur.execute('SET LOCAL lock_timeout=5000')
                cur.execute("SET LOCAL idle_in_transaction_session_timeout='10min'")
                cur.execute("select current_setting('server_version'),current_setting('transaction_read_only'),pg_database_size(current_database())")
                version,readonly,size=cur.fetchone()
                if readonly!='on': raise RuntimeError('Read-only session guard failed')
                result.update(server_version=version,read_only=True,database_bytes=size)
                cur.execute('select ssl,version,cipher from pg_stat_ssl where pid=pg_backend_pid()')
                result['tls']=cur.fetchone()
                cur.execute('select extname,extversion from pg_extension order by extname')
                result['extensions']=cur.fetchall()
                cur.execute("select rolname from pg_roles where rolname !~ '^pg_' order by rolname")
                result['role_names']=[row[0] for row in cur.fetchall()]
                cur.execute("select schemaname,tablename from pg_tables where schemaname in ('public','auth','storage') order by schemaname,tablename")
                tables=cur.fetchall()
                result['tables']=[]
                for schema,table in tables:
                    cur.execute(psycopg.sql.SQL("select count(*),md5(coalesce(string_agg(v,'' order by v COLLATE \"C\"),'')) from (select row_to_json(t)::text v from {}.{} t) x").format(psycopg.sql.Identifier(schema),psycopg.sql.Identifier(table)))
                    count,digest=cur.fetchone()
                    result['tables'].append({'schema':schema,'table':table,'rows':count,'content_md5':digest})
                cur.execute("select count(*) from pg_policies where schemaname='public'")
                result['public_policy_count']=cur.fetchone()[0]
                cur.execute("select count(*) from pg_proc p join pg_namespace n on n.oid=p.pronamespace where n.nspname='public' and p.prokind='f'")
                result['public_function_count']=cur.fetchone()[0]
                if run_cloud_backup:
                    # Hold the exact read-only snapshot while pg_dump imports it.
                    cur.execute('select pg_export_snapshot()')
                    snapshot=cur.fetchone()[0]
                    if not re.fullmatch(r'[0-9A-Fa-f-]+',snapshot): raise RuntimeError('Unexpected snapshot identifier')
                    result['snapshot_consistency']='exported-repeatable-read'
                    subprocess.run(['ssh','-4','-o','BatchMode=yes','-o','StrictHostKeyChecking=yes','-o','IPQoS=none',
                        '-o','ConnectTimeout=20','-i',str(Path.home()/'.ssh/codex_contabo_deploy'),
                        'codexdeploy@157.173.109.255','sudo -n python3 /opt/netplus/tools/backup_cloud.py --snapshot-id '+snapshot],check=True,timeout=650)
        result['connection']='pass'
        (private/'cloud-inventory.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
        print(json.dumps({k:result[k] for k in ['scope','connection','read_only','server_version','database_bytes','public_policy_count','public_function_count']}))
    except Exception as error:
        message=str(error).replace(password,'[REDACTED]')
        lowered=message.lower()
        category=('authentication_rejected' if ('password authentication failed' in lowered or 'authentication failed' in lowered or 'wrong password' in lowered)
                  else 'tls_validation_failed' if ('certificate' in lowered or 'ssl' in lowered)
                  else 'connection_timeout' if ('timeout' in lowered or 'timed out' in lowered)
                  else 'dns_resolution_failed' if ('translate host' in lowered or 'resolve' in lowered)
                  else 'connection_or_inventory_failed')
        (private/'cloud-connection-error.json').write_text(json.dumps({'category':category,'detail':message,'source_modified':False}),encoding='utf-8')
        print(json.dumps({'connection':'failed','category':category,'source_modified':False}))
        raise SystemExit(1)

if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--private-directory',type=Path,required=True)
    parser.add_argument('--ssh-tunnel-port',type=int)
    parser.add_argument('--run-cloud-backup',action='store_true')
    args=parser.parse_args()
    main(args.private_directory.resolve(),args.ssh_tunnel_port,args.run_cloud_backup)
