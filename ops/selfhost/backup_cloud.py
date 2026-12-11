"""Read-only full logical archival backup of the approved Cloud source.

This full archive is NOT a direct self-hosted restore script: Supabase's internal
schemas/roles must be filtered for migration as documented by Supabase.
No customer records or credentials are logged. Uses only an existing PG17 image.
"""
import fcntl
import argparse
import hashlib
import json
import os
import re
from pathlib import Path
import shutil
import subprocess
import time

ROOT=Path('/opt/netplus/cloud-source-private')
ACCESS=ROOT/'access'
REPO=Path('/opt/netplus/lab-private/cloud-source-encrypted')
IMAGE='supabase/postgres:17.12.0.006@sha256:1fe65f6411963e7aee04b9bbf4dbec784879cf179e447ca54b040454bb01e6a7'
NAME='netplus-cloud-readonly-export'
HOST='aws-1-ap-southeast-1.pooler.supabase.com'
USER='postgres.wplwkxppjsiddwkjwlot'

if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--snapshot-id')
    args=parser.parse_args()
    if args.snapshot_id and not re.fullmatch(r'[0-9A-Fa-f-]+',args.snapshot_id): raise RuntimeError('Invalid snapshot identifier')
    os.umask(0o077)
    ROOT.mkdir(mode=0o700,exist_ok=True)
    with (ROOT/'backup.lock').open('a') as lock:
        fcntl.flock(lock,fcntl.LOCK_EX)
        if shutil.disk_usage(ROOT).free < 2*1024**3: raise RuntimeError('Disk reserve too low')
        for name in ['cloud.pgpass','supabase-root-ca.crt']:
            path=ACCESS/name
            if not path.is_file() or path.is_symlink() or path.stat().st_mode & 0o077:
                raise RuntimeError('Private source credentials/certificate missing or unsafe')
        # Refuse concurrent/stale containers; never remove a container by name.
        existing=subprocess.check_output(['docker','ps','-aq','--filter','name=^/'+NAME+'$'],text=True).strip()
        if existing: raise RuntimeError('Existing export container; inspect it first')
        archive=ROOT/('source-'+time.strftime('%Y%m%dT%H%M%SZ',time.gmtime())+'.dump')
        command=['docker','run','--rm','--name',NAME,'--label','netplus.scope=cloud-readonly-backup',
            '--network','host','--memory','128m','--memory-swap','128m','--cpus','0.3',
            '--pids-limit','64','--read-only','--no-healthcheck','--tmpfs','/tmp:rw,noexec,nosuid,size=32m',
            '--user','0:0','--mount','type=bind,source='+str(ACCESS)+',target=/run/access,readonly',
            '-e','PGPASSFILE=/run/access/cloud.pgpass','-e','PGSSLROOTCERT=/run/access/supabase-root-ca.crt',
            '-e','PGSSLMODE=verify-full','-e','PGCONNECT_TIMEOUT=20','--entrypoint','pg_dump',IMAGE,
            '--host',HOST,'--port','5432','--username',USER,'--dbname','postgres',
            '--format','custom','--lock-wait-timeout','5000','--no-password']
        if args.snapshot_id: command.append('--snapshot='+args.snapshot_id)
        env=dict(os.environ,RESTIC_REPOSITORY=str(REPO),RESTIC_PASSWORD_FILE='/opt/netplus/lab-private/restic-password')
        with (ROOT/'backup.log').open('w') as log:
            with archive.open('wb') as output:
                subprocess.run(command,stdout=output,stderr=log,check=True,timeout=600)
            if archive.stat().st_size < 4096: raise RuntimeError('Unexpected empty archive')
            digest=hashlib.file_digest(archive.open('rb'),'sha256').hexdigest()
            # Validate custom archive structure using matching PostgreSQL tools.
            with archive.open('rb') as source, (ROOT/'archive-toc.txt').open('wb') as toc:
                subprocess.run(['docker','run','--rm','-i','--network','none','--memory','128m','--memory-swap','128m',
                    '--read-only','--entrypoint','pg_restore',IMAGE,'--list'],stdin=source,stdout=toc,stderr=log,check=True,timeout=120)
            manifest={'scope':'real-cloud-source-backup','source_modified':False,'archive_sha256':digest,
                      'archive_bytes':archive.stat().st_size,'archive_toc_readable':True,'tls_mode':'verify-full',
                      'snapshot_consistency':'exported-repeatable-read' if args.snapshot_id else 'pg_dump-consistent-transaction'}
            (ROOT/'manifest.json').write_text(json.dumps(manifest,indent=2))
            if not (REPO/'config').exists():
                subprocess.run(['restic','init'],env=env,stdout=log,stderr=log,check=True)
            output=subprocess.check_output(['restic','backup','--json','--tag','netplus-cloud-source',str(archive),str(ROOT/'manifest.json')],env=env,stderr=log,text=True)
            summary=[json.loads(line) for line in output.splitlines() if json.loads(line).get('message_type')=='summary']
            if len(summary)!=1: raise RuntimeError('Unconfirmed snapshot')
            subprocess.run(['restic','check','--read-data'],env=env,stdout=log,stderr=log,check=True)
            manifest.update(snapshot_id=summary[0]['snapshot_id'],encrypted_repository_read_check='pass')
            (ROOT/'backup-evidence.json').write_text(json.dumps(manifest,indent=2))
            print(json.dumps(manifest),flush=True)
