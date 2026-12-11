"""Complete B restore verification, including POSIX hardlink members."""
import datetime
import hashlib
import json
from pathlib import Path
import subprocess
import tarfile

E=Path(__file__).resolve().parent/'evidence'
BASE=Path('F:/NetPlusBackups')


def main(group='dependencies'):
    dest=BASE/f'server-cleanup-B-{group}-20261209'
    args=[str(BASE/'restic.exe'),'--repo',str(dest/'encrypted-repository'),'--password-file',str(BASE/'restic-password')]
    p=subprocess.run(args+['check','--read-data'],capture_output=True,text=True,timeout=600)
    if p.returncode or 'no errors were found' not in p.stdout:raise RuntimeError('Full encrypted backup check failed')
    p=subprocess.run(args+['snapshots','--json'],capture_output=True,text=True,timeout=60)
    snap=max(json.loads(p.stdout),key=lambda x:x['time'])
    archive=dest/('restore-'+snap['short_id'])/'B-files.tar.gz'
    if not archive.is_file():raise RuntimeError('Previously verified Restic restore payload missing')
    source=json.loads((E/'2026-12-09-cleanup-B-candidates.json').read_text(encoding='utf-8'))
    items=[x for x in source['items'] if (x['type']=='file')==(group=='pplus')]
    expected={f['path'].lstrip('/'):f for x in items for f in x['files']}
    seen=set();directories=[];links=0
    with tarfile.open(archive,'r|gz') as tar:
        for m in tar:
            name=m.name.rstrip('/')
            if name.startswith('/') or '..' in name.split('/'):raise RuntimeError('Unsafe archive member')
            if m.isdir():
                directories.append({'path':'/'+name,'mode':m.mode,'uid':m.uid,'gid':m.gid});continue
            if name not in expected or name in seen:raise RuntimeError('Unexpected or repeated archive member')
            x=expected[name]
            if m.issym():
                if x.get('type')!='symlink' or m.linkname!=x['link']:raise RuntimeError('Symlink mismatch')
            elif m.islnk():
                target=m.linkname.lstrip('/')
                if target not in seen or expected[target].get('sha256')!=x.get('sha256'):raise RuntimeError('Hardlink mismatch')
                links+=1
            elif m.isfile():
                with tar.extractfile(m) as f:digest=hashlib.file_digest(f,'sha256').hexdigest()
                if digest!=x['sha256'] or m.size!=x['size']:raise RuntimeError('File content mismatch')
            else:raise RuntimeError('Unsupported member')
            seen.add(name)
    if seen!=set(expected):raise RuntimeError('Incomplete archive')
    result={'utc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'group':group,'snapshot_id':snap['id'],
            'repository':str(dest/'encrypted-repository'),'restored_archive':str(archive),
            'restic_read_data_passed':True,'restic_restore_verify_passed':True,
            'exact_files_symlinks_verified':len(seen),'hardlink_members_verified':links,
            'source_roots':[x['path'].lstrip('/') for x in items],
            'source_allocated_bytes_upper_bound':sum(x['allocated_bytes'] for x in items),
            'directory_metadata':directories,'B_deletion_authorized':False,'B_deletion_performed':False,
            'posix_runtime_restore_tested':False}
    (E/f'2026-12-09-cleanup-B-{group}-backup.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
    (dest/'source-manifest.json').write_text(json.dumps(items),encoding='utf-8')
    (dest/'recovery-evidence.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
    print(json.dumps({k:v for k,v in result.items() if k!='directory_metadata'},indent=2))


if __name__=='__main__':main()
