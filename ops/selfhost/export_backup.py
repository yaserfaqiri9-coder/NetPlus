"""Export only encrypted staging repository; never export its password."""
import fcntl
import argparse
import hashlib
import json
import os
from pathlib import Path
import pwd
import subprocess

OPS=Path('/opt/netplus/staging-operations')
REPO=Path('/opt/netplus/lab-private/full-staging-encrypted')
OUT=Path('/home/codexdeploy/netplus-backup-export')
if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--cloud',action='store_true',help='Export the approved read-only Cloud source backup')
    args=parser.parse_args()
    if args.cloud:
        OPS=Path('/opt/netplus/cloud-source-private')
        REPO=Path('/opt/netplus/lab-private/cloud-source-encrypted')
        OUT=Path('/home/codexdeploy/netplus-cloud-backup-export')
    os.umask(0o077)
    with (OPS/'backup.lock').open('a') as lock:
        fcntl.flock(lock,fcntl.LOCK_EX)
        if not (REPO/'config').is_file():
            raise RuntimeError('No verified staging repository')
        OUT.mkdir(mode=0o700,exist_ok=True)
        user=pwd.getpwnam('codexdeploy')
        os.chown(OUT,user.pw_uid,user.pw_gid)
        temporary=OUT/'latest.tar.new'
        subprocess.run(['tar','-C',str(REPO.parent),'--exclude='+REPO.name+'/locks',
                        '-cf',str(temporary),REPO.name],check=True)
        digest=hashlib.file_digest(temporary.open('rb'),'sha256').hexdigest()
        os.chown(temporary,user.pw_uid,user.pw_gid)
        temporary.chmod(0o600)
        temporary.replace(OUT/'latest.tar')
        print(json.dumps({'path':str(OUT/'latest.tar'),'sha256':digest,
                          'bytes':(OUT/'latest.tar').stat().st_size}))
