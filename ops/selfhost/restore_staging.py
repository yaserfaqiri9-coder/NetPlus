"""Full cold restore drill of synthetic staging only, private port 18183.

Original staging is stopped during the drill to respect the shared RAM budget.
Restored data is retained privately; original staging is restarted in finally.
"""
import fcntl
import hashlib
import json
import os
from pathlib import Path
import subprocess
import time

ROOT=Path('/opt/netplus/staging')
OPS=Path('/opt/netplus/staging-operations')
TOOL='/opt/netplus/tools/docker-compose'
def compose(root):
    return [TOOL,'--project-directory',str(root),'--env-file',str(root/'.env'),'-f',str(root/'docker-compose.yml')]
def fingerprint(command):
    cid=subprocess.check_output(command+['ps','-q','db'],text=True).strip()
    # Hash all application/auth/storage records without disclosing any records.
    sql="""select format('select %L || md5(coalesce(string_agg(v, %L order by v),%L)) from (select row_to_json(t)::text v from %I.%I t) x;',
       schemaname||'.'||tablename, '', '', schemaname,tablename)
       from pg_tables where schemaname in ('public','auth','storage') order by schemaname,tablename;"""
    def query(q):
        result=subprocess.run(['docker','exec','-i',cid,'psql','-X','-U','supabase_admin','-d','postgres','-At','-v','ON_ERROR_STOP=1'],input=q,text=True,capture_output=True,check=True)
        return result.stdout
    tables=query(query(sql))
    policies=query("select row_to_json(p)::text from pg_policies p where schemaname='public' order by tablename,policyname;")
    functions=query("select pg_get_functiondef(p.oid) from pg_proc p join pg_namespace n on n.oid=p.pronamespace where n.nspname='public' and p.prokind='f' order by p.oid::regprocedure::text;")
    return hashlib.sha256((tables+policies+functions).encode()).hexdigest()
def files(root):
    result={}
    for folder in ['volumes/storage','volumes/db-config','volumes/functions']:
        for path in sorted((root/folder).rglob('*')):
            if path.is_file():
                result[str(path.relative_to(root))]=hashlib.file_digest(path.open('rb'),'sha256').hexdigest()
    result['.env']=hashlib.sha256((root/'.env').read_bytes()).hexdigest()
    return result
if __name__=='__main__':
    os.umask(0o077)
    with (OPS/'backup.lock').open('a') as lock:
        fcntl.flock(lock,fcntl.LOCK_EX)
        original=compose(ROOT)
        config=json.loads(subprocess.check_output(original+['config','--format','json']))
        if config['name']!='netplus_staging': raise RuntimeError('Wrong source project')
        before=fingerprint(original)
        expected=files(ROOT)
        env=dict(os.environ,RESTIC_REPOSITORY='/opt/netplus/lab-private/full-staging-encrypted',RESTIC_PASSWORD_FILE='/opt/netplus/lab-private/restic-password')
        destination=OPS/('restore-'+time.strftime('%Y%m%dT%H%M%SZ',time.gmtime()))
        destination.mkdir(mode=0o700)
        restored=destination/'opt/netplus/staging'
        command=compose(restored)
        with (OPS/'restore.log').open('w') as log:
            subprocess.run(['restic','restore','latest','--target',str(destination)],env=env,check=True,stdout=log,stderr=log)
            if files(restored)!=expected: raise RuntimeError('File/config recovery differs')
            source=(restored/'docker-compose.yml').read_text()
            source=source.replace('netplus_staging','netplus_restore_drill').replace('18181','18183').replace(str(ROOT),str(restored))
            (restored/'docker-compose.yml').write_text(source)
            recovered=json.loads(subprocess.check_output(command+['config','--format','json']))
            if recovered['name']!='netplus_restore_drill': raise RuntimeError('Wrong restore project')
            for service in recovered['services'].values():
                for mount in service.get('volumes',[]):
                    if mount['type']!='bind' or not Path(mount['source']).resolve().is_relative_to(restored): raise RuntimeError('Restore would reach original data')
                for port in service.get('ports',[]):
                    if port.get('host_ip')!='127.0.0.1' or str(port['published'])!='18183': raise RuntimeError('Restore port not isolated')
            try:
                subprocess.run(original+['stop','--timeout','90'],check=True,stdout=log,stderr=log)
                subprocess.run(command+['up','-d','--wait','--wait-timeout','240'],check=True,stdout=log,stderr=log)
                after=fingerprint(command)
                if before!=after: raise RuntimeError('Recovered database/auth/RLS/functions differ')
                result={'scope':'synthetic-staging','full_cold_restore':'pass','database_auth_rls_rpc_sha256':after,'files_keys_storage':'identical','restore_port':'127.0.0.1:18183'}
                (OPS/'restore-evidence.json').write_text(json.dumps(result,indent=2))
                print(json.dumps(result),flush=True)
            finally:
                subprocess.run(command+['down','--timeout','90'],check=True,stdout=log,stderr=log)
                subprocess.run(original+['up','-d','--wait','--wait-timeout','240'],check=True,stdout=log,stderr=log)
