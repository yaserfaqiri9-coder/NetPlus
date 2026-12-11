"""Upgrade ONLY synthetic Net Plus staging to the reviewed PG17 patch image.

A current successful cold backup is mandatory. Never downgrade an upgraded data
tree; rollback requires restoring the full cold snapshot with its original image.
"""
import fcntl
import json
from pathlib import Path
import subprocess
import time
import yaml
from restore_staging import fingerprint

ROOT=Path('/opt/netplus/staging')
OPS=Path('/opt/netplus/staging-operations')
IMAGE='supabase/postgres:17.12.0.006@sha256:1fe65f6411963e7aee04b9bbf4dbec784879cf179e447ca54b040454bb01e6a7'
CMD=['/opt/netplus/tools/docker-compose','--project-directory',str(ROOT),'--env-file',str(ROOT/'.env'),'-f',str(ROOT/'docker-compose.yml')]
if __name__=='__main__':
    with (OPS/'backup.lock').open('a') as lock:
        fcntl.flock(lock,fcntl.LOCK_EX)
        config=json.loads(subprocess.check_output(CMD+['config','--format','json']))
        if config['name']!='netplus_staging': raise RuntimeError('Wrong project')
        db=subprocess.check_output(CMD+['ps','-q','db'],text=True).strip()
        def sql(query):
            return subprocess.check_output(['docker','exec',db,'psql','-X','-U','supabase_admin','-d','postgres','-At','-c',query],text=True).strip()
        if sql("select count(*)=3 and bool_and(email like 'netplus-%@example.invalid') from auth.users;")!='t':
            raise RuntimeError('This helper is restricted to the three known synthetic fixture accounts')
        backup=json.loads((OPS/'backup-evidence.json').read_text())
        if backup.get('scope')!='synthetic-staging' or backup.get('encrypted_repository_read_check')!='pass': raise RuntimeError('No verified cold snapshot')
        before=fingerprint(CMD)
        previous=(ROOT/'docker-compose.yml').read_bytes()
        saved=OPS/('compose-before-pg1712-'+time.strftime('%Y%m%dT%H%M%SZ',time.gmtime())+'.yml')
        saved.write_bytes(previous); saved.chmod(0o600)
        document=yaml.safe_load(previous)
        document['services']['db']['image']=IMAGE
        with (OPS/'pg-upgrade.log').open('w') as log:
            subprocess.run(CMD+['stop','--timeout','90'],stdout=log,stderr=log,check=True)
            (ROOT/'docker-compose.yml').write_text(yaml.safe_dump(document,sort_keys=False))
            subprocess.run(CMD+['up','-d','--wait','--wait-timeout','240'],stdout=log,stderr=log,check=True)
            db=subprocess.check_output(CMD+['ps','-q','db'],text=True).strip()
            version=sql('SHOW server_version;')
            if not version.startswith('17.12'): raise RuntimeError('Unexpected upgraded server version')
            after=fingerprint(CMD)
            if after!=before: raise RuntimeError('Staging content/RLS/RPC fingerprint changed; inspect private evidence before rollback')
            result={'scope':'synthetic-staging','postgres_version':version,'upgrade':'pass',
                    'database_auth_rls_rpc_sha256':after,'contents_preserved':True,
                    'image':IMAGE,'rollback_cold_snapshot':backup['snapshot_id']}
            (OPS/'pg-upgrade-evidence.json').write_text(json.dumps(result,indent=2))
            print(json.dumps(result),flush=True)
