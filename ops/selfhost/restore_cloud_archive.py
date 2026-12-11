"""Restore the full Cloud archival dump to a disposable, offline SQL lab.

This verifies the logical backup, not self-hosted Auth/OAuth/API compatibility.
Uses tmpfs, no network/ports, a unique labelled container, no customer mounts.
No source records or credentials are displayed. Container removed in finally.
"""
import fcntl
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import time

ROOT=Path('/opt/netplus/cloud-source-private')
IMAGE='supabase/postgres:17.12.0.006@sha256:1fe65f6411963e7aee04b9bbf4dbec784879cf179e447ca54b040454bb01e6a7'
NAME='netplus-cloud-archive-restore-'+time.strftime('%Y%m%d%H%M%S',time.gmtime())
def run(command,**kwargs):
    return subprocess.run(command,check=True,**kwargs)
if __name__=='__main__':
    os.umask(0o077)
    with (ROOT/'backup.lock').open('a') as lock:
        fcntl.flock(lock,fcntl.LOCK_EX)
        manifest=json.loads((ROOT/'backup-evidence.json').read_text())
        candidates=[p for p in ROOT.glob('source-*.dump') if hashlib.file_digest(p.open('rb'),'sha256').hexdigest()==manifest['archive_sha256']]
        if len(candidates)!=1: raise RuntimeError('No unique verified source archive')
        expected=json.loads((ROOT/'expected-inventory.json').read_text())
        if not expected.get('read_only') or expected.get('project_ref')!='wplwkxppjsiddwkjwlot': raise RuntimeError('Wrong expected source')
        available=int(next(line.split()[1] for line in Path('/proc/meminfo').read_text().splitlines() if line.startswith('MemAvailable:')))//1024
        if available < 2500: raise RuntimeError('Insufficient RAM reserve for restore lab')
        cid=None
        with (ROOT/'restore.log').open('w') as log:
            try:
                cid=subprocess.check_output(['docker','run','-d','--name',NAME,'--label','netplus.scope=cloud-restore-drill',
                    '--network','none','--memory','512m','--memory-swap','512m','--cpus','0.5','--pids-limit','128',
                    '--read-only','--no-healthcheck','--tmpfs','/tmp:rw,nosuid,size=256m,mode=1777',
                    '--user','postgres','-e','PGDATA=/tmp/pgdata','--entrypoint','bash',IMAGE,'-c',
                    'set -e; initdb -D "$PGDATA" --auth-local=trust --auth-host=reject >/tmp/init.log; exec postgres -D "$PGDATA" -c listen_addresses= -c unix_socket_directories=/tmp -c shared_buffers=32MB -c max_connections=10'],text=True,stderr=log).strip()
                labels=json.loads(subprocess.check_output(['docker','inspect','--format','{{json .Config.Labels}}',cid]))
                if labels.get('netplus.scope')!='cloud-restore-drill': raise RuntimeError('Wrong lab label')
                for attempt in range(60):
                    if subprocess.run(['docker','exec',cid,'pg_isready','-h','/tmp','-U','postgres'],stdout=log,stderr=log).returncode==0: break
                    time.sleep(1)
                else: raise RuntimeError('Restore SQL lab did not become ready')
                def query(sql):
                    result=run(['docker','exec','-i',cid,'psql','-X','-h','/tmp','-U','postgres','-d','postgres','-At','-v','ON_ERROR_STOP=1'],input=sql,text=True,stdout=subprocess.PIPE,stderr=log)
                    return result.stdout.strip()
                for role in expected['role_names']:
                    if role!='postgres': query('CREATE ROLE "'+role.replace('"','""')+'" NOLOGIN;')
                # pg_dump treats the built-in public schema as pre-existing.
                with candidates[0].open('rb') as archive:
                    run(['docker','exec','-i',cid,'pg_restore','-h','/tmp','-U','postgres','-d','postgres',
                         '--exit-on-error','--single-transaction','--no-owner'],stdin=archive,stdout=log,stderr=log,timeout=300)
                differences=[]
                for table in expected['tables']:
                    name='"'+table['schema'].replace('"','""')+'"."'+table['table'].replace('"','""')+'"'
                    # Hash ordering must not depend on host locale. Integer IDs
                    # inside JSON sort differently under C and linguistic locales.
                    actual=query("select count(*) || ':' || md5(coalesce(string_agg(v,'' order by v COLLATE \"C\"),'')) from (select row_to_json(t)::text v from "+name+' t) x;')
                    if actual!=str(table['rows'])+':'+table['content_md5']: differences.append({'schema':table['schema'],'table':table['table'],'expected_rows':table['rows'],'restored_rows':int(actual.split(':',1)[0])})
                result={'scope':'real-cloud-offline-sql-restore','archive_sha256':manifest['archive_sha256'],
                        'tables_checked':len(expected['tables']),'table_content_differences':differences,
                        'source_modified':False,'public_policy_count':int(query("select count(*) from pg_policies where schemaname='public'")),
                        'public_function_count':int(query("select count(*) from pg_proc p join pg_namespace n on n.oid=p.pronamespace where n.nspname='public' and p.prokind='f'")),
                        'auth_oauth_mfa_runtime_verified':False,'restored_lc_collate':query('SELECT datcollate FROM pg_database WHERE datname=current_database();'),
                        'hash_ordering':'C'}
                if result['public_policy_count']!=expected['public_policy_count'] or result['public_function_count']!=expected['public_function_count']: raise RuntimeError('Policy/function count mismatch')
                result['restore']='pass' if not differences else 'restored-but-live-source-differs'
                (ROOT/'restore-evidence.json').write_text(json.dumps(result,indent=2))
                print(json.dumps(result),flush=True)
                if differences: raise RuntimeError('Archive restored but content reconciliation failed')
            finally:
                if cid:
                    # Delete only this exact newly-created labelled disposable container.
                    labels=json.loads(subprocess.check_output(['docker','inspect','--format','{{json .Config.Labels}}',cid]))
                    if labels.get('netplus.scope')=='cloud-restore-drill':
                        run(['docker','rm','-f',cid],stdout=log,stderr=log)
