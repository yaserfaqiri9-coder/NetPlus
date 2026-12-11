"""Copy reviewed B candidates off-server and verify restored archive contents.

No B deletion. Never follows source symlinks or creates a server-side archive.
"""
import argparse
import datetime
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
import tarfile

E=Path(__file__).resolve().parent/'evidence'
BASE=Path('F:/NetPlusBackups')


def main(group):
    filename={'extras':'2026-12-09-cleanup-B-extra-candidates.json','duplicates':'2026-12-09-cleanup-B-duplicate-candidates.json'}.get(group,'2026-12-09-cleanup-B-candidates.json')
    source=json.loads((E/filename).read_text(encoding='utf-8'))
    items=source['items'] if group in ('extras','duplicates') else [x for x in source['items'] if (x['type']=='file')==(group=='pplus')]
    if not items or any(x['process_refs'] or x['open_refs'] or x['external_symlinks'] or x['config_refs'] for x in items):
        raise RuntimeError('Candidate has references or empty selection')
    dest=BASE/f'server-cleanup-B-{group}-20261209';dest.mkdir(exist_ok=True)
    common=[str(BASE/'restic.exe'),'--repo',str(dest/'encrypted-repository'),'--password-file',str(BASE/'restic-password')]
    def call(args,timeout=1200):
        p=subprocess.run(args,capture_output=True,text=True,timeout=timeout)
        if p.returncode:raise RuntimeError('Backup utility failed: '+p.stderr[-500:])
        return p.stdout
    if not (dest/'encrypted-repository/config').exists():call(common+['init'])
    if shutil.disk_usage(BASE).free<4*sum(x['allocated_bytes'] for x in items)+2*1024**3:raise RuntimeError('Off-server disk guard')
    roots=[x['path'].lstrip('/') for x in items]
    remote='import subprocess\nraise SystemExit(subprocess.run('+repr(['tar','-czf','-','--format=pax','--numeric-owner','-C','/','--']+roots)+').returncode)\n'
    ssh=['ssh','-4','-o','BatchMode=yes','-o','StrictHostKeyChecking=yes','-o','IPQoS=none','-o','ConnectTimeout=20',
         '-i',str(Path.home()/'.ssh/codex_contabo_deploy'),'codexdeploy@157.173.109.255',
         'sudo -n nice -n 19 ionice -c 3 python3 -']
    proc=subprocess.Popen(ssh,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.PIPE)
    proc.stdin.write(remote.encode());proc.stdin.close()
    print('Streaming encrypted off-server B backup:',group,flush=True)
    backup=subprocess.Popen(common+['backup','--stdin','--stdin-filename','B-files.tar.gz','--tag','B-not-approved','--json'],
                            stdin=proc.stdout,stdout=subprocess.PIPE,stderr=subprocess.PIPE)
    proc.stdout.close();out,err=backup.communicate(timeout=7200);srcerr=proc.stderr.read();code=proc.wait(timeout=60)
    if code or backup.returncode:raise RuntimeError('Backup stream failed: '+(srcerr+err).decode(errors='replace')[-1000:])
    summary=next(json.loads(line) for line in out.decode().splitlines() if json.loads(line).get('message_type')=='summary')
    check=call(common+['check','--read-data'])
    if 'no errors were found' not in check:raise RuntimeError('Full encrypted repository check failed')
    snaps=json.loads(call(common+['snapshots','--json']));snap=next(x for x in snaps if x['id'].startswith(summary['snapshot_id']))
    restore=dest/('restore-'+snap['short_id'])
    if restore.exists():raise RuntimeError('Restore target must be new')
    call(common+['restore',snap['id'],'--target',str(restore),'--verify'])
    expected={f['path'].lstrip('/'):f for x in items for f in x['files']}
    seen=set();metadata=[]
    with tarfile.open(restore/'B-files.tar.gz','r|gz') as archive:
        for member in archive:
            name=member.name.rstrip('/')
            if name.startswith('/') or '..' in name.split('/'):raise RuntimeError('Unsafe archive path')
            if member.isdir():
                metadata.append({'path':'/'+name,'type':'directory','mode':member.mode,'uid':member.uid,'gid':member.gid})
                continue
            if name not in expected or name in seen:raise RuntimeError('Unexpected or repeated archived file')
            x=expected[name]
            if member.issym():
                if x.get('type')!='symlink' or member.linkname!=x['link']:raise RuntimeError('Symlink mismatch')
            elif member.islnk():
                target=member.linkname.lstrip('/')
                if target not in seen or target not in expected or expected[target].get('sha256')!=x.get('sha256'):
                    raise RuntimeError('Hard link target not already verified')
            elif member.isfile():
                with archive.extractfile(member) as f:digest=hashlib.file_digest(f,'sha256').hexdigest()
                if digest!=x['sha256']:raise RuntimeError('Restored file hash mismatch')
            else:raise RuntimeError('Unexpected archive member type')
            seen.add(name)
    if seen!=set(expected):raise RuntimeError('Restored archive incomplete')
    result={'utc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'group':group,
            'snapshot_id':snap['id'],'repository':str(dest/'encrypted-repository'),
            'restored_archive':str(restore/'B-files.tar.gz'),'restic_read_data_passed':True,
            'restic_restore_verify_passed':True,'exact_files_symlinks_verified':len(seen),
            'source_roots':roots,'source_allocated_bytes_upper_bound':sum(x['allocated_bytes'] for x in items),
            'directory_metadata':metadata,'B_deletion_authorized':False,'B_deletion_performed':False,
            'posix_runtime_restore_tested':False}
    (E/f'2026-12-09-cleanup-B-{group}-backup.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
    (dest/'source-manifest.json').write_text(json.dumps(items),encoding='utf-8')
    (dest/'recovery-evidence.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
    print(json.dumps({k:v for k,v in result.items() if k!='directory_metadata'},indent=2))


if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('group',choices=['dependencies','pplus','extras','duplicates']);main(p.parse_args().group)
