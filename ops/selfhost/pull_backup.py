"""Authorized Windows off-server destination for encrypted Net Plus STAGING.

Run with the installed private settings.json next to this file. No credentials
are embedded here. The computer must be on and its Windows user signed in.
"""
from datetime import datetime, timezone
import hashlib
import argparse
import json
import msvcrt
import os
import shutil
from pathlib import Path
import subprocess
import tarfile

HOME=Path(__file__).resolve().parent
def run(command,**kwargs):
    result=subprocess.run(command,capture_output=True,text=True,timeout=600,**kwargs)
    if result.returncode:
        raise RuntimeError('Backup command failed: '+Path(command[0]).name)
    return result.stdout
def main(cloud=False):
    if shutil.disk_usage(HOME).free < 2 * 1024**3:
        raise RuntimeError('Less than 2 GiB free on the authorized backup computer')
    settings=json.loads((HOME/'settings.json').read_text())
    ssh=['ssh','-4','-o','BatchMode=yes','-o','StrictHostKeyChecking=yes','-o','IPQoS=none',
         '-o','ConnectTimeout=20','-i',settings['ssh_key']]
    host='codexdeploy@157.173.109.255'
    export_folder='netplus-cloud-backup-export' if cloud else 'netplus-backup-export'
    repo_name='cloud-source-encrypted' if cloud else 'full-staging-encrypted'
    suffix='-cloud' if cloud else ''
    metadata=json.loads(run(ssh+[host,'sudo -n python3 /opt/netplus/tools/export_backup.py'+(' --cloud' if cloud else '')]))
    if metadata['path']!='/home/codexdeploy/'+export_folder+'/latest.tar':
        raise RuntimeError('Unexpected export path')
    target=HOME/('snapshots'+suffix)/datetime.now(timezone.utc).strftime('%Y%m%dT%H%M%SZ')
    target.mkdir(parents=True)
    archive=target/'encrypted.tar'
    run(['scp','-4','-q','-o','BatchMode=yes','-o','StrictHostKeyChecking=yes','-o','IPQoS=none',
         '-i',settings['ssh_key'],host+':'+metadata['path'],str(archive)])
    digest=hashlib.file_digest(archive.open('rb'),'sha256').hexdigest()
    if digest!=metadata['sha256']: raise RuntimeError('Encrypted archive transport mismatch')
    with tarfile.open(archive) as tar:
        for member in tar.getmembers():
            if member.issym() or member.islnk() or member.name.split('/')[0]!=repo_name:
                raise RuntimeError('Unexpected archive entry')
        tar.extractall(target,filter='data')
    repo=target/repo_name
    common=[str(HOME/'restic.exe'),'--repo',str(repo),'--password-file',str(HOME/'restic-password')]
    run(common+['check','--read-data'])
    snapshots=json.loads(run(common+['snapshots','--json']))
    last=max(snapshots,key=lambda item:item['time'])
    age=(datetime.now(timezone.utc)-datetime.fromisoformat(last['time'].replace('Z','+00:00'))).total_seconds()
    if age > 48*3600:
        raise RuntimeError('Latest server snapshot is older than 48 hours; inspect the server backup timer')
    result={'scope':'real-cloud-source-backup' if cloud else 'synthetic-staging','offsite':True,'computer_copy':'verified',
            'checked_utc':datetime.now(timezone.utc).isoformat(),'latest_snapshot_utc':last['time'],
            'snapshot_id':last['id'],'encrypted_archive_sha256':digest}
    (target/'verified.json').write_text(json.dumps(result,indent=2))
    (HOME/('latest-status'+suffix+'.json')).write_text(json.dumps(result,indent=2))
    print(json.dumps(result))
if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--cloud',action='store_true')
    args=parser.parse_args()
    with (HOME/('pull-cloud.lock' if args.cloud else 'pull.lock')).open('a+b') as lock:
        lock.write(b'0'); lock.flush(); lock.seek(0)
        msvcrt.locking(lock.fileno(),msvcrt.LK_NBLCK,1)
        try:
            main(args.cloud)
        except Exception as error:
            (HOME/('last-error-cloud.json' if args.cloud else 'last-error.json')).write_text(json.dumps({'at':datetime.now(timezone.utc).isoformat(),'error':str(error)}))
            raise
