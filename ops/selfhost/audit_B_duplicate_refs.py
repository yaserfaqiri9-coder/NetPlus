"""Recheck known archive duplicate identities/references; never delete or follow symlinks."""
import json
from pathlib import Path
import subprocess
E=Path(__file__).resolve().parent/'evidence'
d=json.loads((E/'2026-12-09-cleanup-deep-audit.json').read_text(encoding='utf-8'))
groups=d['duplicate_hash_groups']
guard=(Path(__file__).resolve().parent/'cleanup_guard.py').read_text(encoding='utf-8')
remote=guard+'\ngroups='+repr(groups)+'''
items=[f for g in groups for f in g['files']]
references=refs(items)
states=[]
for g in groups:
    row={'historical_sha256':g['sha256'],'files':[]}
    for f in g['files']:
        try:
            s=os.lstat(f['path'])
            same=(s.st_dev,s.st_ino,s.st_nlink,s.st_size)==(f['device'],f['inode'],f['links'],f['apparent_bytes'])
            row['files'].append({'path':f['path'],'exists':True,'identity_matches_original_audit':same,'allocated_bytes':s.st_blocks*512,'links':s.st_nlink})
        except FileNotFoundError:row['files'].append({'path':f['path'],'exists':False})
    states.append(row)
print(json.dumps({'utc':stamp(),'hostname':os.uname().nodename,'groups':states,'references':references,'hashes_from_original_audit_not_recomputed':True,'new_deletion_authorized':False}))
'''
p=subprocess.run(['ssh','-4','-o','BatchMode=yes','-o','StrictHostKeyChecking=yes','-o','IPQoS=none','-o','ConnectTimeout=20',
                  '-i',str(Path.home()/'.ssh/codex_contabo_deploy'),'codexdeploy@157.173.109.255',
                  'sudo -n nice -n 19 ionice -c 3 python3 -'],input=remote,text=True,encoding='utf-8',capture_output=True,timeout=240)
if p.returncode:raise RuntimeError('Read-only audit failed')
r=json.loads(p.stdout);assert r['hostname']=='vmi2995128'
(E/'2026-12-09-cleanup-B-duplicate-refs-recheck.json').write_text(json.dumps(r,indent=2),encoding='utf-8')
print(json.dumps({'groups':len(r['groups']),'references':r['references'],'missing_files':sum(not f['exists'] for g in r['groups'] for f in g['files'])},indent=2))
