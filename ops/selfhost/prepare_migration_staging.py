"""Prepare private real-data migration staging from a verified Cloud archive.

Uses pinned Supabase CLI dump templates on a disposable offline restore, then
imports into a fresh six-service API project. Never changes the Cloud source or
customer services. The synthetic staging is stopped to share its existing cap.
"""
import fcntl
import hashlib
import json
import os
from pathlib import Path
import secrets
import shutil
import subprocess
import sys
import time

import yaml

sys.path.insert(0, str(Path(__file__).resolve().parent))
from prepare import build_environment, asymmetric_api_keys, DB_IMAGE

SOURCE = Path('/opt/netplus/cloud-source-private')
ORIGINAL = Path('/opt/netplus/staging')
TARGET = Path('/opt/netplus/migration-staging')
WORK = Path('/opt/netplus/migration-private')
SCRIPTS = Path('/home/codexdeploy/netplus-compact-20261209/cli-reference')
TOOL = '/opt/netplus/tools/docker-compose'
INTERNAL = ['information_schema','pg_*','_analytics','_realtime','_supavisor','auth','etl',
    'extensions','pgbouncer','realtime','storage','supabase_functions','supabase_migrations',
    'cron','dbdev','graphql','graphql_public','net','pgmq','pgsodium','pgsodium_masks','pgtle',
    'repack','tiger','tiger_data','timescaledb_*','_timescaledb_*','topology','vault']
DATA_EXCLUDED = ['information_schema','pg_*','graphql','graphql_public','pgsodium',
    'pgsodium_masks','pgtle','repack','tiger','tiger_data','timescaledb_*','_timescaledb_*',
    'topology','vault','etl','extensions','pgbouncer','realtime','supabase_migrations',
    '_analytics','_realtime','_supavisor']


def compose(root):
    return [TOOL, '--project-directory', str(root), '--env-file', str(root/'.env'),
            '-f', str(root/'docker-compose.yml')]


def sql(cid, statement, log):
    return subprocess.check_output(['docker','exec','-i',cid,'psql','-X','-h','/tmp',
        '-U','postgres','-d','postgres','-At','-v','ON_ERROR_STOP=1'], input=statement,
        text=True, stderr=log).strip()


def main():
    os.umask(0o077)
    if TARGET.exists() or WORK.exists():
        raise RuntimeError('Migration target already exists; inspect instead of replacing it')
    memory=int(next(x.split()[1] for x in Path('/proc/meminfo').read_text().splitlines() if x.startswith('MemAvailable:')))//1024
    if memory < 2304 or shutil.disk_usage('/opt').free < 3*1024**3:
        raise RuntimeError('Insufficient measured compact migration reserve')
    import socket
    with socket.socket() as sock:
        sock.bind(('127.0.0.1',18184))
    expected=json.loads((SOURCE/'expected-inventory.json').read_text())
    backup=json.loads((SOURCE/'backup-evidence.json').read_text())
    if expected.get('project_ref')!='wplwkxppjsiddwkjwlot' or not expected.get('read_only') or backup.get('encrypted_repository_read_check')!='pass':
        raise RuntimeError('Unverified Cloud source')
    matches=[p for p in SOURCE.glob('source-*.dump') if hashlib.file_digest(p.open('rb'),'sha256').hexdigest()==backup['archive_sha256']]
    if len(matches)!=1: raise RuntimeError('No unique verified archive')
    # This application currently has no Storage objects. Nonempty Storage needs
    # a supported object transfer before this procedure may continue.
    if any(t['rows'] for t in expected['tables'] if t['schema']=='storage' and t['table']=='objects'):
        raise RuntimeError('Storage object transfer is required')
    WORK.mkdir(mode=0o700)
    original=compose(ORIGINAL)
    cid=None
    original_stopped=False
    try:
      with (ORIGINAL.parent/'staging-operations/backup.lock').open('a') as lock, (WORK/'migration.log').open('w') as log:
        fcntl.flock(lock,fcntl.LOCK_EX)
        subprocess.run(original+['stop','--timeout','60'],check=True,stdout=log,stderr=log)
        original_stopped=True
        cid=subprocess.check_output(['docker','run','-d','--name','netplus-filtered-export-'+secrets.token_hex(4),
            '--label','netplus.scope=filtered-offline-export','--network','none','--memory','512m',
            '--memory-swap','512m','--cpus','0.5','--cgroup-parent','netplus-staging.slice',
            '--pids-limit','128','--read-only','--no-healthcheck','--tmpfs','/tmp:rw,nosuid,size=256m,mode=1777',
            '--user','postgres','-e','PGDATA=/tmp/pgdata','--entrypoint','bash',DB_IMAGE,'-c',
            'set -e; initdb -D "$PGDATA" --auth-local=trust --auth-host=reject >/tmp/init.log; exec postgres -D "$PGDATA" -c listen_addresses= -c unix_socket_directories=/tmp -c shared_buffers=32MB -c max_connections=10'],text=True,stderr=log).strip()
        for _ in range(90):
            if subprocess.run(['docker','exec',cid,'pg_isready','-h','/tmp','-U','postgres'],stdout=log,stderr=log).returncode==0:break
            time.sleep(1)
        else: raise RuntimeError('Offline export did not become ready')
        for role in expected['role_names']:
            if role!='postgres':sql(cid,'CREATE ROLE "'+role.replace('"','""')+'" NOLOGIN;',log)
        with matches[0].open('rb') as archive:
            subprocess.run(['docker','exec','-i',cid,'pg_restore','-h','/tmp','-U','postgres','-d','postgres',
                '--exit-on-error','--single-transaction','--no-owner'],stdin=archive,check=True,stdout=log,stderr=log,timeout=180)
        # Official pinned CLI filtering, not an unfiltered raw archive restore.
        for kind, exclusions in [('Schema',INTERNAL),('Data',DATA_EXCLUDED)]:
            script=(SCRIPTS/f'dump{kind}Script.sh').read_text().replace('\r\n','\n')
            command=['docker','exec','-i','-e','PGHOST=/tmp','-e','PGPORT=5432','-e','PGUSER=postgres',
                '-e','PGPASSWORD=','-e','PGDATABASE=postgres','-e','EXCLUDED_SCHEMAS='+'|'.join(exclusions),
                '-e','INCLUDED_SCHEMAS=*',cid,'bash','-s']
            with (WORK/(kind.lower()+'.sql')).open('wb') as output:
                subprocess.run(command,input=script.encode(),check=True,stdout=output,stderr=log,timeout=120)
        # CLI internal-schema filtering intentionally excludes custom triggers on
        # Auth and policies on Storage. Preserve these application-owned objects.
        trigger_sql=sql(cid,"SELECT pg_get_triggerdef(t.oid)||';' FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace JOIN pg_proc p ON p.oid=t.tgfoid JOIN pg_namespace f ON f.oid=p.pronamespace WHERE n.nspname='auth' AND NOT t.tgisinternal AND f.nspname IN ('public','arianagame_private') ORDER BY t.tgname;",log)
        policies=sql(cid,"SELECT coalesce(json_agg(p),'[]'::json) FROM pg_policies p WHERE schemaname='storage';",log)
        def q(s):return '"'+s.replace('"','""')+'"'
        supplement=trigger_sql+'\n'
        for p in json.loads(policies):
            supplement+='CREATE POLICY '+q(p['policyname'])+' ON '+q(p['schemaname'])+'.'+q(p['tablename'])+' AS '+p['permissive']+' FOR '+p['cmd']+' TO '+','.join(q(r) for r in p['roles'])
            if p['qual']:supplement+=' USING ('+p['qual']+')'
            if p['with_check']:supplement+=' WITH CHECK ('+p['with_check']+')'
            supplement+=';\n'
        published=json.loads(sql(cid,"SELECT coalesce(json_agg(x),'[]'::json) FROM (SELECT schemaname,tablename FROM pg_publication_tables WHERE pubname='supabase_realtime') x;",log))
        for p in published:supplement+='ALTER PUBLICATION supabase_realtime ADD TABLE '+q(p['schemaname'])+'.'+q(p['tablename'])+';\n'
        (WORK/'supplement.sql').write_text(supplement)
        subprocess.run(['docker','rm','-f',cid],check=True,stdout=log,stderr=log);cid=None
        TARGET.mkdir(mode=0o700)
        for path in (ORIGINAL/'volumes').rglob('*'):
            rel=path.relative_to(ORIGINAL)
            parts=rel.parts
            if not path.is_file() or parts[:3] in [('volumes','db','data'),('volumes','db','config')] or parts[1] in ['storage','deno-cache']:continue
            if path.suffix not in ['.sql','.sh','.ex','.conf','.ts','.json','.yaml','.yml']:continue
            dest=TARGET/rel;dest.parent.mkdir(mode=0o700,parents=True,exist_ok=True);shutil.copy2(path,dest)
        document=yaml.safe_load((ORIGINAL/'docker-compose.yml').read_text())
        if document['name']!='netplus_staging' or len(document['services'])!=6:raise RuntimeError('Unexpected compact source')
        document['name']='netplus_migration'
        document['services']['api-gw']['ports']=['127.0.0.1:18184:8000']
        for s in document['services'].values():
            s['volumes']=[v.replace(str(ORIGINAL),str(TARGET)) for v in s.get('volumes',[])]
        (TARGET/'docker-compose.yml').write_text(yaml.safe_dump(document,sort_keys=False))
        env=build_environment((ORIGINAL/'.env').read_text(),'https://netplus-staging.novatechsoft.com','staging')
        env.update(asymmetric_api_keys(env['JWT_SECRET']))
        env['DISABLE_SIGNUP']='true'
        (TARGET/'.env').write_text(''.join(f'{k}={v}\n' for k,v in env.items()))
        target=compose(TARGET)
        subprocess.run(target+['up','-d','--no-build','--pull','never','--wait','--wait-timeout','240'],check=True,stdout=log,stderr=log,timeout=280)
        db=subprocess.check_output(target+['ps','-q','db'],text=True).strip()
        with (WORK/'import.sql').open('wb') as output:
            for name in ['schema.sql','data.sql','supplement.sql']:output.write((WORK/name).read_bytes()+b'\n')
        with (WORK/'import.sql').open('rb') as data:
            subprocess.run(['docker','exec','-i',db,'psql','-X','-U','postgres','-d','postgres',
                '--single-transaction','-v','ON_ERROR_STOP=1'],stdin=data,check=True,stdout=log,stderr=log,timeout=180)
        differences=[];checked=0
        for table in expected['tables']:
            if table['schema'] not in ['public','auth','storage'] or table['table'] in ['schema_migrations','migrations']:continue
            name=q(table['schema'])+'.'+q(table['table'])
            query="SELECT count(*)||':'||md5(coalesce(string_agg(v,'' ORDER BY v COLLATE \"C\"),'')) FROM (SELECT row_to_json(t)::text v FROM "+name+' t) x;'
            result=subprocess.check_output(['docker','exec',db,'psql','-X','-U','postgres','-d','postgres','-At','-c',query],text=True,stderr=log).strip()
            checked+=1
            if result!=str(table['rows'])+':'+table['content_md5']:differences.append(table['schema']+'.'+table['table'])
        if differences:raise RuntimeError('Imported table fingerprints differ; private diagnostics retained')
        result={'scope':'real-cloud-private-migration-staging','import':'pass','tables_reconciled':checked,
            'cloud_modified':False,'public_backend_exposed':False,'signup_closed':True,
            'source_archive_sha256':backup['archive_sha256'],'google_runtime_verified':False,
            'manager_runtime_mfa_verified':False,'checked_utc':time.strftime('%Y-%m-%dT%H:%M:%SZ',time.gmtime())}
        (WORK/'evidence.json').write_text(json.dumps(result,indent=2));print(json.dumps(result),flush=True)
    except Exception:
        # Preserve a failed new target for diagnosis, but do not keep both stacks
        # consuming the shared budget. Never overwrite either database on retry.
        if (TARGET/'docker-compose.yml').exists():
            subprocess.run(compose(TARGET)+['stop','--timeout','30'],stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
        if original_stopped:subprocess.run(original+['up','-d','--no-build','--pull','never','--wait','--wait-timeout','180'],check=True,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
        raise
    finally:
        if cid:
            labels=json.loads(subprocess.check_output(['docker','inspect','--format','{{json .Config.Labels}}',cid]))
            if labels.get('netplus.scope')=='filtered-offline-export':subprocess.run(['docker','rm','-f',cid],check=True,stdout=subprocess.DEVNULL)


def resume_prepared(config_seed=False):
    """Repair the inspected missing YAML mount; retain first-attempt DB files.

    Only valid before the import was attempted. Uses the already prepared,
    private filtered SQL, so the verified offline archive export is not repeated.
    """
    os.umask(0o077)
    if (WORK/'import.sql').exists() or (WORK/'evidence.json').exists():
        raise RuntimeError('Import was already attempted; inspect instead of replaying')
    if not all((WORK/name).is_file() for name in ['schema.sql','data.sql','supplement.sql']):
        raise RuntimeError('Prepared filtered export is incomplete')
    document=yaml.safe_load((TARGET/'docker-compose.yml').read_text())
    if document.get('name')!='netplus_migration' or document['services']['api-gw']['ports']!=['127.0.0.1:18184:8000']:
        raise RuntimeError('Wrong repair target')
    fresh_names=(['data-owner','config-owner'] if config_seed=='owner' else
                 ['data-validated','config-validated'] if config_seed=='validated' else
                 ['data-seeded','config-seeded'] if config_seed else ['data-fresh','config-fresh'])
    if any((TARGET/'volumes/db'/name).exists() for name in fresh_names):
        raise RuntimeError('Fresh repair directories already exist; do not retry blindly')
    expected=json.loads((SOURCE/'expected-inventory.json').read_text())
    backup=json.loads((SOURCE/'backup-evidence.json').read_text())
    original,target=compose(ORIGINAL),compose(TARGET)
    with (ORIGINAL.parent/'staging-operations/backup.lock').open('a') as lock, (WORK/'migration.log').open('a') as log:
      fcntl.flock(lock,fcntl.LOCK_EX)
      try:
        subprocess.run(original+['stop','--timeout','60'],check=True,stdout=log,stderr=log)
        subprocess.run(target+['stop','--timeout','30'],check=True,stdout=log,stderr=log)
        for path in (ORIGINAL/'volumes').rglob('*'):
            rel=path.relative_to(ORIGINAL);parts=rel.parts
            if not path.is_file() or parts[:3] in [('volumes','db','data'),('volumes','db','config')] or parts[1] in ['storage','deno-cache']:continue
            if path.suffix not in ['.sql','.sh','.ex','.conf','.ts','.json','.yaml','.yml']:continue
            dest=TARGET/rel
            if dest.is_dir():dest.rmdir()  # only Docker's inspected empty file-mount directory
            dest.parent.mkdir(mode=0o700,parents=True,exist_ok=True);shutil.copy2(path,dest)
        if config_seed:
            seed=WORK/'db-config-image'
            if not all((seed/name).is_file() for name in ['wal-g.conf','read-replica.conf','supautils.conf']):
                raise RuntimeError('Pinned image configuration seed missing')
            config_dest=TARGET/'volumes/db'/fresh_names[1]
            shutil.copytree(seed,config_dest,copy_function=shutil.copy2)
            # The parent private directory remains 0700. PostgreSQL's mounted
            # configuration directories must be traversable by its container UID.
            for directory in [config_dest,*[p for p in config_dest.rglob('*') if p.is_dir()]]:
                directory.chmod(0o755)
            if config_seed=='owner':
                # Resolve the UID from the exact pinned image; pgsodium creates
                # its new root key in this directory during first startup.
                identity=subprocess.check_output(['docker','run','--rm','--network','none',
                    '--memory','64m','--memory-swap','64m','--cpus','0.25',
                    '--entrypoint','sh',DB_IMAGE,'-c','id -u postgres; id -g postgres'],text=True)
                uid,gid=map(int,identity.split())
                for path in [config_dest,*config_dest.rglob('*')]:os.chown(path,uid,gid)
            subprocess.run(['docker','run','--rm','--network','none','--memory','128m',
                '--memory-swap','128m','--cpus','0.25','--user','postgres',
                '-v',str(config_dest)+':/etc/postgresql-custom:ro','--entrypoint','postgres',
                DB_IMAGE,'-C','shared_buffers','-c','config_file=/etc/postgresql/postgresql.conf'],
                check=True,stdout=log,stderr=log,timeout=30)
            old_names=(['data-validated','config-validated'] if config_seed=='owner' else
                       ['data-seeded','config-seeded'] if config_seed=='validated' else ['data-fresh','config-fresh'])
            document['services']['db']['volumes']=[v.replace('./volumes/db/'+old_names[0]+':', './volumes/db/'+fresh_names[0]+':').replace('./volumes/db/'+old_names[1]+':', './volumes/db/'+fresh_names[1]+':') for v in document['services']['db']['volumes']]
        else:
            document['services']['db']['volumes']=[v.replace('./volumes/db/data:', './volumes/db/data-fresh:').replace('./volumes/db/config:', './volumes/db/config-fresh:') for v in document['services']['db']['volumes']]
        (TARGET/'docker-compose.yml').write_text(yaml.safe_dump(document,sort_keys=False))
        subprocess.run(target+['up','-d','--force-recreate','--no-build','--pull','never','--wait','--wait-timeout','240'],check=True,stdout=log,stderr=log,timeout=280)
        db=subprocess.check_output(target+['ps','-q','db'],text=True).strip()
        count=subprocess.check_output(['docker','exec',db,'psql','-X','-U','postgres','-d','postgres','-At','-c','SELECT count(*) FROM auth.users;'],text=True,stderr=log).strip()
        if count!='0':raise RuntimeError('Fresh import target contains accounts')
        with (WORK/'import.sql').open('wb') as output:
            for name in ['schema.sql','data.sql','supplement.sql']:output.write((WORK/name).read_bytes()+b'\n')
        with (WORK/'import.sql').open('rb') as data:
            subprocess.run(['docker','exec','-i',db,'psql','-X','-U','postgres','-d','postgres','--single-transaction','-v','ON_ERROR_STOP=1'],stdin=data,check=True,stdout=log,stderr=log,timeout=180)
        checked=0;differences=[]
        for table in expected['tables']:
            if table['schema'] not in ['public','auth','storage'] or table['table'] in ['schema_migrations','migrations']:continue
            name='"'+table['schema'].replace('"','""')+'"."'+table['table'].replace('"','""')+'"'
            query="SELECT count(*)||':'||md5(coalesce(string_agg(v,'' ORDER BY v COLLATE \"C\"),'')) FROM (SELECT row_to_json(t)::text v FROM "+name+' t) x;'
            value=subprocess.check_output(['docker','exec',db,'psql','-X','-U','postgres','-d','postgres','-At','-c',query],text=True,stderr=log).strip();checked+=1
            if value!=str(table['rows'])+':'+table['content_md5']:differences.append(table['schema']+'.'+table['table'])
        if differences:raise RuntimeError('Table fingerprints differ: '+','.join(differences))
        result={'scope':'real-cloud-private-migration-staging','import':'pass','tables_reconciled':checked,
                'cloud_modified':False,'public_backend_exposed':False,'signup_closed':True,
                'source_archive_sha256':backup['archive_sha256'],'google_runtime_verified':False,
                'manager_runtime_mfa_verified':False,'checked_utc':time.strftime('%Y-%m-%dT%H:%M:%SZ',time.gmtime())}
        (WORK/'evidence.json').write_text(json.dumps(result,indent=2));print(json.dumps(result),flush=True)
      except Exception:
        subprocess.run(target+['stop','--timeout','30'],stdout=log,stderr=log)
        subprocess.run(original+['up','-d','--no-build','--pull','never','--wait','--wait-timeout','180'],check=True,stdout=log,stderr=log)
        raise


def resume_import_as_admin():
    """Retry only the rolled-back import using the built-in bootstrap admin.

    No grants or RLS changes are made. The standard postgres role cannot copy
    into newer Storage-owned tables whose permissions are intentionally closed.
    """
    os.umask(0o077)
    if not (WORK/'import.sql').is_file() or (WORK/'evidence.json').exists():
        raise RuntimeError('No uniquely failed import to recover')
    document=yaml.safe_load((TARGET/'docker-compose.yml').read_text())
    if document.get('name')!='netplus_migration' or document['services']['api-gw']['ports']!=['127.0.0.1:18184:8000']:
        raise RuntimeError('Wrong import recovery target')
    original,target=compose(ORIGINAL),compose(TARGET)
    with (ORIGINAL.parent/'staging-operations/backup.lock').open('a') as lock,(WORK/'migration.log').open('a') as log:
      fcntl.flock(lock,fcntl.LOCK_EX)
      try:
        subprocess.run(original+['stop','--timeout','60'],check=True,stdout=log,stderr=log)
        subprocess.run(target+['up','-d','--no-build','--pull','never','--wait','--wait-timeout','240'],check=True,stdout=log,stderr=log,timeout=280)
        db=subprocess.check_output(target+['ps','-q','db'],text=True).strip()
        args=['docker','exec','-i',db,'psql','-X','-U','supabase_admin','-d','postgres','-At','-v','ON_ERROR_STOP=1']
        clean=subprocess.check_output(args+['-c',"SELECT (SELECT count(*) FROM auth.users)=0 AND to_regclass('public.profiles') IS NULL;"],text=True,stderr=log).strip()
        if clean!='t':raise RuntimeError('Failed transaction did not leave an empty import target')
        with (WORK/'import.sql').open('rb') as data:
            subprocess.run(args+['--single-transaction'],stdin=data,check=True,stdout=log,stderr=log,timeout=180)
        expected=json.loads((SOURCE/'expected-inventory.json').read_text())
        checked=0;differences=[]
        for table in expected['tables']:
            if table['schema'] not in ['public','auth','storage'] or table['table'] in ['schema_migrations','migrations']:continue
            name='"'+table['schema'].replace('"','""')+'"."'+table['table'].replace('"','""')+'"'
            query="SELECT count(*)||':'||md5(coalesce(string_agg(v,'' ORDER BY v COLLATE \"C\"),'')) FROM (SELECT row_to_json(t)::text v FROM "+name+' t) x;'
            value=subprocess.check_output(args+['-c',query],text=True,stderr=log).strip();checked+=1
            if value!=str(table['rows'])+':'+table['content_md5']:differences.append(table['schema']+'.'+table['table'])
        if differences:raise RuntimeError('Table fingerprints differ: '+','.join(differences))
        result={'scope':'real-cloud-private-migration-staging','import':'pass','tables_reconciled':checked,
                'cloud_modified':False,'public_backend_exposed':False,'signup_closed':True,
                'source_archive_sha256':json.loads((SOURCE/'backup-evidence.json').read_text())['archive_sha256'],
                'google_runtime_verified':False,'manager_runtime_mfa_verified':False,
                'checked_utc':time.strftime('%Y-%m-%dT%H:%M:%SZ',time.gmtime())}
        (WORK/'evidence.json').write_text(json.dumps(result,indent=2));print(json.dumps(result),flush=True)
      except Exception:
        subprocess.run(target+['stop','--timeout','30'],stdout=log,stderr=log)
        subprocess.run(original+['up','-d','--no-build','--pull','never','--wait','--wait-timeout','180'],check=True,stdout=log,stderr=log)
        raise


if __name__=='__main__':
    if sys.argv[1:]==['--resume-prepared']:resume_prepared()
    elif sys.argv[1:]==['--resume-config-seeded']:resume_prepared(config_seed=True)
    elif sys.argv[1:]==['--resume-validated-config']:resume_prepared(config_seed='validated')
    elif sys.argv[1:]==['--resume-owner-fixed']:resume_prepared(config_seed='owner')
    elif sys.argv[1:]==['--resume-import-as-admin']:resume_import_as_admin()
    elif not sys.argv[1:]:main()
    else:raise SystemExit('Unsupported arguments')
