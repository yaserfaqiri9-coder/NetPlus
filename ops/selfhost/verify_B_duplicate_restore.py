"""Physically recover nine redundant archives, then hash retained server copies."""
import datetime
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
import tarfile
E=Path(__file__).resolve().parent/'evidence'
source=json.loads((E/'2026-12-09-cleanup-B-duplicate-candidates.json').read_text(encoding='utf-8'))
b=json.loads((E/'2026-12-09-cleanup-B-duplicates-backup.json').read_text(encoding='utf-8'))
assert b['restic_read_data_passed'] and b['restic_restore_verify_passed']
target=Path('F:/NetPlusBackups/server-cleanup-B-duplicates-physical-restore-20261209')
target.mkdir(exist_ok=False)
expected={x['path'].lstrip('/'):x['files'][0] for x in source['items']}
rows=[]
with tarfile.open(b['restored_archive'],'r|gz') as archive:
    for member in archive:
        assert member.isfile() and member.name in expected
        meta=expected.pop(member.name)
        path=target/('archive-%02d.bin'%len(rows))
        with archive.extractfile(member) as f,path.open('xb') as out:shutil.copyfileobj(f,out)
        with path.open('rb') as f:digest=hashlib.file_digest(f,'sha256').hexdigest()
        assert digest==meta['sha256'] and path.stat().st_size==meta['size']
        rows.append(dict(meta,recovered_payload=str(path)))
assert not expected
remote='import hashlib,json\nitems='+repr(source['items'])+'''
rows=[]
for x in items:
 with open(x['retained_identical_archive'],'rb') as f:digest=hashlib.file_digest(f,'sha256').hexdigest()
 if digest!=x['files'][0]['sha256']:raise RuntimeError('Retained archive hash changed')
 rows.append({'path':x['retained_identical_archive'],'sha256':digest})
print(json.dumps(rows))
'''
p=subprocess.run(['ssh','-4','-o','BatchMode=yes','-o','StrictHostKeyChecking=yes','-o','IPQoS=none','-o','ConnectTimeout=20',
                  '-i',str(Path.home()/'.ssh/codex_contabo_deploy'),'codexdeploy@157.173.109.255',
                  'sudo -n nice -n 19 ionice -c 3 python3 -'],input=remote,text=True,encoding='utf-8',capture_output=True,timeout=600)
if p.returncode:raise RuntimeError('Retained hash recheck failed')
result={'utc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'physical_restored_archives':rows,
        'fresh_retained_archive_sha256':json.loads(p.stdout),'all_9_archive_hashes_and_sizes_verified':True,
        'B_deletion_performed':False,'restored_code_executed':False}
(target/'recovery-map.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
(E/'2026-12-09-cleanup-B-duplicates-physical-restore.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
print(json.dumps({'archives_restored':len(rows),'retained_server_archives_rehashed':len(result['fresh_retained_archive_sha256'])}))
