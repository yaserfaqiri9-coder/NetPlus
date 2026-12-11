"""Revalidate approved B external backup integrity and prior recovery artifacts."""
import concurrent.futures
import datetime
import hashlib
import json
from pathlib import Path
import subprocess
import tarfile

E=Path(__file__).resolve().parent/'evidence'
DIGEST='0013ec740134433d13fb7fe3c63aebd4939d1fb73d1250da4a36d16ffad90907'

def main():
    p=E/'2026-12-09-cleanup-B-exact-proposal.json'
    assert hashlib.sha256(p.read_bytes()).hexdigest()==DIGEST
    d=json.loads(p.read_text(encoding='utf-8'))
    def check(pair):
        group,b=pair
        common=['F:/NetPlusBackups/restic.exe','--repo',b['repository'],'--password-file','F:/NetPlusBackups/restic-password']
        r=subprocess.run(common+['check','--read-data'],capture_output=True,text=True,timeout=600)
        assert r.returncode==0 and 'no errors were found' in r.stdout
        r=subprocess.run(common+['snapshots','--json'],capture_output=True,text=True,timeout=60)
        assert r.returncode==0 and any(x['id']==b['snapshot_id'] for x in json.loads(r.stdout))
        return {'group':group,'snapshot_id':b['snapshot_id'],'fresh_full_repository_check':True}
    with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:checks=list(pool.map(check,d['backups'].items()))
    wanted={x['path'].lstrip('/'):x for x in d['files'] if x['backup_group']=='dependencies'}
    seen=set()
    with tarfile.open(d['backups']['dependencies']['restored_archive'],'r|gz') as archive:
        for m in archive:
            if m.name not in wanted:continue
            x=wanted[m.name]
            if x.get('type')=='symlink':assert m.issym() and m.linkname==x['link']
            else:
                assert m.isfile() and (m.size,m.mode,m.uid,m.gid)==(x['size'],x['mode'],x['uid'],x['gid'])
                with archive.extractfile(m) as f:assert hashlib.file_digest(f,'sha256').hexdigest()==x['sha256']
            seen.add(m.name)
    assert seen==set(wanted)
    count=0
    for name,key in [('trash','files'),('duplicates','physical_restored_archives')]:
        r=json.loads((E/f'2026-12-09-cleanup-B-{name}-physical-restore.json').read_text(encoding='utf-8'))
        for x in r[key]:
            path=Path(x['recovered_payload']);assert path.stat().st_size==x['size']
            with path.open('rb') as f:assert hashlib.file_digest(f,'sha256').hexdigest()==x['sha256']
            count+=1
    result={'utc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'approved_manifest_sha256':DIGEST,
            'repositories':checks,'selected_dependency_entries_reverified':len(seen),'physical_restored_files_rehashed':count,
            'prior_posix_restore_evidence':json.loads((E/'2026-12-09-cleanup-B-dependencies-posix-restore.json').read_text()),
            'all_passed':True,'server_deletion_started':False}
    (E/'2026-12-09-cleanup-B-backup-reverified.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
    print(json.dumps({k:v for k,v in result.items() if k!='prior_posix_restore_evidence'}),flush=True)

if __name__=='__main__':main()
