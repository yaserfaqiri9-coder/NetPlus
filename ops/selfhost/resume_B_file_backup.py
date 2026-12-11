"""Resume interrupted B file transfers on private off-server disk, then encrypt/restore.

No server archive, deletion, configuration or service actions. Partial archives are
never marked valid. Each bounded read checks the audited source inode and size.
"""
import argparse
import datetime
import hashlib
import json
from pathlib import Path
import subprocess
import tarfile
import time

E=Path(__file__).resolve().parent/'evidence'
BASE=Path('F:/NetPlusBackups')

def main(group):
    filename='2026-12-09-cleanup-B-'+('duplicate-candidates' if group=='duplicates' else 'candidates')+'.json'
    source=json.loads((E/filename).read_text(encoding='utf-8'))
    items=[x for x in source['items'] if x['type']=='file']
    rows=[x['files'][0] for x in items]
    dest=BASE/f'server-cleanup-B-{group}-20261209'
    common=[str(BASE/'restic.exe'),'--repo',str(dest/'encrypted-repository'),'--password-file',str(BASE/'restic-password')]
    def call(args,timeout=1800):
        p=subprocess.run(args,capture_output=True,text=True,timeout=timeout)
        if p.returncode:raise RuntimeError('Backup operation failed: '+p.stderr[-200:])
        return p.stdout
    partial=dest/'interrupted-snapshot-restore'
    if not partial.exists():call(common+['restore','latest','--target',str(partial),'--verify'])
    recovery=dest/'resumable-transfer';recovery.mkdir(exist_ok=True)
    paths={r['path']:recovery/('file-%03d.bin'%i) for i,r in enumerate(rows)}
    if not (recovery/'salvage-attempted.json').exists():
        try:
            with tarfile.open(partial/'B-files.tar.gz','r|gz') as archive:
                for member in archive:
                    key='/'+member.name
                    if not member.isfile() or key not in paths:raise RuntimeError('Unexpected partial member')
                    with archive.extractfile(member) as f,paths[key].open('xb') as out:
                        while block:=f.read(64*1024):out.write(block)
        except (EOFError,tarfile.ReadError):pass
        (recovery/'salvage-attempted.json').write_text(json.dumps({'partial_sizes':{k:v.stat().st_size for k,v in paths.items() if v.exists()}}))
    ssh=['ssh','-4','-o','BatchMode=yes','-o','StrictHostKeyChecking=yes','-o','IPQoS=none','-o','ConnectTimeout=20',
         '-o','ServerAliveInterval=15','-o','ServerAliveCountMax=3','-i',str(Path.home()/'.ssh/codex_contabo_deploy'),
         'codexdeploy@157.173.109.255','sudo -n nice -n 19 ionice -c 3 python3 -']
    for row in rows:
        path=paths[row['path']];failures=0
        while (offset:=path.stat().st_size if path.exists() else 0)<row['size']:
            count=min(64*1024**2,row['size']-offset)
            remote='import os,sys,stat\nx='+repr(row)+'\noffset='+str(offset)+'\ncount='+str(count)+'''
s=os.lstat(x['path'])
if not stat.S_ISREG(s.st_mode) or (s.st_dev,s.st_ino,s.st_nlink,s.st_size)!=(x['device'],x['inode'],x['links'],x['size']):raise RuntimeError('Source changed')
with open(x['path'],'rb') as f:
 f.seek(offset)
 while count:
  b=f.read(min(65536,count))
  if not b:raise RuntimeError('Short source')
  sys.stdout.buffer.write(b);count-=len(b)
'''
            p=subprocess.Popen(ssh,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.PIPE)
            p.stdin.write(remote.encode());p.stdin.close()
            with path.open('ab') as out:
                while block:=p.stdout.read(65536):out.write(block)
            err=p.stderr.read();code=p.wait()
            now=path.stat().st_size
            if code or now!=offset+count:
                failures+=1
                if failures>6:raise RuntimeError('Repeated interrupted transfer; source not deleted')
                time.sleep(2)
            else:failures=0
            print(json.dumps({'group':group,'file':rows.index(row)+1,'complete_bytes':now,'expected_bytes':row['size'],'retry':bool(code)}),flush=True)
        if path.stat().st_size!=row['size']:raise RuntimeError('Unexpected file length')
        with path.open('rb') as f:digest=hashlib.file_digest(f,'sha256').hexdigest()
        if digest!=row['sha256']:raise RuntimeError('Transferred file hash mismatch')
    archive_path=recovery/'B-files.tar.gz'
    if not archive_path.exists():
        with tarfile.open(archive_path,'w:gz',format=tarfile.PAX_FORMAT) as archive:
            for row in rows:
                member=tarfile.TarInfo(row['path'].lstrip('/'));member.size=row['size']
                member.uid=row['uid'];member.gid=row['gid'];member.mode=row['mode'];member.mtime=0
                with paths[row['path']].open('rb') as f:archive.addfile(member,f)
    with archive_path.open('rb') as f:
        p=subprocess.run(common+['backup','--stdin','--stdin-filename','B-files.tar.gz','--tag','complete-B-not-approved','--json'],stdin=f,capture_output=True,timeout=1800)
    if p.returncode:raise RuntimeError('Encrypted backup failed')
    summary=next(json.loads(line) for line in p.stdout.decode().splitlines() if json.loads(line).get('message_type')=='summary')
    check=call(common+['check','--read-data']);assert 'no errors were found' in check
    snaps=json.loads(call(common+['snapshots','--json']));snap=next(s for s in snaps if s['id'].startswith(summary['snapshot_id']))
    restore=dest/('restore-complete-'+snap['short_id'])
    call(common+['restore',snap['id'],'--target',str(restore),'--verify'])
    wanted={r['path'].lstrip('/'):r for r in rows}
    with tarfile.open(restore/'B-files.tar.gz','r|gz') as archive:
        for member in archive:
            assert member.isfile() and member.name in wanted
            row=wanted.pop(member.name)
            with archive.extractfile(member) as f:digest=hashlib.file_digest(f,'sha256').hexdigest()
            assert digest==row['sha256'] and member.size==row['size']
    assert not wanted
    result={'utc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'group':group,'snapshot_id':snap['id'],
            'repository':str(dest/'encrypted-repository'),'restored_archive':str(restore/'B-files.tar.gz'),
            'restic_read_data_passed':True,'restic_restore_verify_passed':True,'exact_files_symlinks_verified':len(rows),
            'source_allocated_bytes_upper_bound':sum(x['allocated_bytes'] for x in items),'directory_metadata':[],
            'B_deletion_authorized':False,'B_deletion_performed':False,'posix_runtime_restore_tested':False,
            'resumed_after_interrupted_ssh':True,'only_complete_verified_snapshot_acceptable':True}
    (E/f'2026-12-09-cleanup-B-{group}-backup.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
    (dest/'source-manifest.json').write_text(json.dumps(items),encoding='utf-8')
    (dest/'recovery-evidence.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
    print(json.dumps(result),flush=True)

if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('group',choices=['pplus','duplicates']);main(p.parse_args().group)
