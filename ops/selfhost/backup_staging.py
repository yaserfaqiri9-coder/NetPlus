"""Consistent encrypted backup of ONLY the private Net Plus staging stack.

Cold snapshot: briefly stops this staging project and always restarts it.
Offsite mode requires a configured remote restic repository. The explicit local
drill mode does not satisfy unattended offsite backup requirements.
Never use this worker to back up/cut over Production.
"""
import argparse
import json
import os
from pathlib import Path
import shutil
import subprocess
import fcntl

ROOT = Path('/opt/netplus/staging')
OPS = Path('/opt/netplus/staging-operations')
COMPOSE = ['/opt/netplus/tools/docker-compose','--project-directory',str(ROOT),
           '--env-file',str(ROOT/'.env'),'-f',str(ROOT/'docker-compose.yml')]


def backup(local_drill=False):
    environment = dict(os.environ)
    if local_drill:
        environment['RESTIC_REPOSITORY'] = '/opt/netplus/lab-private/full-staging-encrypted'
        environment['RESTIC_PASSWORD_FILE'] = '/opt/netplus/lab-private/restic-password'
    else:
        repo = environment.get('RESTIC_REPOSITORY', '')
        if not repo.startswith(('sftp:', 's3:', 'rest:https://', 'rclone:')):
            raise RuntimeError('A remote existing offsite repository is required')
    password_file = Path(environment.get('RESTIC_PASSWORD_FILE','/missing'))
    if not password_file.is_file() or password_file.is_symlink() or password_file.stat().st_mode & 0o077:
        raise RuntimeError('Private external restic password file required')
    if shutil.disk_usage(ROOT).free < 2 * 1024**3:
        raise RuntimeError('Insufficient disk reserve for safe backup')
    config = json.loads(subprocess.check_output(COMPOSE+['config','--format','json']))
    if config['name'] != 'netplus_staging':
        raise RuntimeError('Wrong project')
    # All persistent state, notably pgsodium key/config, must be included.
    for service in config['services'].values():
        for mount in service.get('volumes',[]):
            if mount['type'] != 'bind' or not Path(mount['source']).resolve().is_relative_to(ROOT):
                raise RuntimeError('Persistent mount outside the backup tree')
    OPS.mkdir(mode=0o700,exist_ok=True)
    result = {'scope':'synthetic-staging','offsite':not local_drill}
    with (OPS/'backup.log').open('w') as log:
        (OPS/'backup.log').chmod(0o600)
        if local_drill and not Path(environment['RESTIC_REPOSITORY'],'config').exists():
            subprocess.run(['restic','init'],env=environment,check=True,stdout=log,stderr=log)
        subprocess.run(['restic','snapshots','--json'],env=environment,check=True,stdout=log,stderr=log)
        try:
            subprocess.run(COMPOSE+['stop','--timeout','90'],check=True,stdout=log,stderr=log)
            running = subprocess.check_output(COMPOSE+['ps','--status','running','-q'],text=True).strip()
            if running:
                raise RuntimeError('Staging did not stop completely; snapshot aborted')
            output = subprocess.run(['restic','backup','--json','--tag','netplus-staging-cold',str(ROOT)],
                                    env=environment,check=True,stdout=subprocess.PIPE,stderr=log,text=True).stdout
            summaries = [json.loads(line) for line in output.splitlines() if json.loads(line).get('message_type')=='summary']
            if len(summaries)!=1:
                raise RuntimeError('Backup completion not confirmed')
            result['snapshot_id'] = summaries[0]['snapshot_id']
            subprocess.run(['restic','check','--read-data'],env=environment,check=True,stdout=log,stderr=log)
            result['encrypted_repository_read_check']='pass'
        finally:
            subprocess.run(COMPOSE+['up','-d','--wait','--wait-timeout','240'],check=True,stdout=log,stderr=log)
    (OPS/'backup-evidence.json').write_text(json.dumps(result,indent=2))
    print(json.dumps(result),flush=True)


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--local-drill',action='store_true')
    parser.add_argument('--computer-pull',action='store_true',help='Encrypted server repository, pulled by the authorized Windows computer')
    args=parser.parse_args()
    OPS.mkdir(mode=0o700,exist_ok=True)
    with (OPS/'backup.lock').open('a') as lock:
        fcntl.flock(lock,fcntl.LOCK_EX)
        backup(args.local_drill or args.computer_pull)
