"""Select one redundant archive per reviewed pair for backup only. No deletion."""
import json
from pathlib import Path
import subprocess
E=Path(__file__).resolve().parent/'evidence'
d=json.loads((E/'2026-12-09-cleanup-deep-audit.json').read_text(encoding='utf-8'))
groups=[g for g in d['duplicate_hash_groups'] if not any('/shared/backups/' in f['path'] or '/var/www/alshifa-updates/' in f['path'] or '/puppeteer/' in f['path'] for f in g['files'])]
guard=(Path(__file__).resolve().parent/'cleanup_guard.py').read_text(encoding='utf-8')
remote=guard+'\ngroups='+repr(groups)+'''
items=[]
for g in groups:
    original=g['files'][0];retained=g['files'][1]
    p=original['path'];s=os.lstat(p);t=os.lstat(retained['path'])
    if not stat.S_ISREG(s.st_mode) or not stat.S_ISREG(t.st_mode) or s.st_nlink!=1:raise RuntimeError('Not ordinary independent archives')
    if (s.st_dev,s.st_ino,s.st_size)!=(original['device'],original['inode'],original['apparent_bytes']):raise RuntimeError('Changed candidate')
    if (t.st_dev,t.st_ino,t.st_size)!=(retained['device'],retained['inode'],retained['apparent_bytes']):raise RuntimeError('Changed retained copy')
    f={'path':p,'device':s.st_dev,'inode':s.st_ino,'links':s.st_nlink,'size':s.st_size,'allocated_bytes':s.st_blocks*512,
       'mode':stat.S_IMODE(s.st_mode),'uid':s.st_uid,'gid':s.st_gid,'sha256':g['sha256']}
    items.append({'path':p,'type':'file','allocated_bytes':s.st_blocks*512,'files':[f],
                  'retained_identical_archive':retained['path'],'process_refs':[],'open_refs':[],'external_symlinks':[],'config_refs':[]})
found=refs([dict(x['files'][0]) for x in items],True)
if found:raise RuntimeError('Dependency found')
print(json.dumps({'utc':stamp(),'hostname':os.uname().nodename,'items':items,'references':found,'deletion_authorized':False}))
'''
p=subprocess.run(['ssh','-4','-o','BatchMode=yes','-o','StrictHostKeyChecking=yes','-o','IPQoS=none','-o','ConnectTimeout=20',
                  '-i',str(Path.home()/'.ssh/codex_contabo_deploy'),'codexdeploy@157.173.109.255',
                  'sudo -n nice -n 19 ionice -c 3 python3 -'],input=remote,text=True,encoding='utf-8',capture_output=True,timeout=900)
if p.returncode:raise RuntimeError('Read-only audit failed: '+p.stderr[-300:])
r=json.loads(p.stdout);assert r['hostname']=='vmi2995128'
(E/'2026-12-09-cleanup-B-duplicate-candidates.json').write_text(json.dumps(r,indent=2),encoding='utf-8')
print(json.dumps({'selected_archives':len(r['items']),'allocated_bytes':sum(x['allocated_bytes'] for x in r['items']),'references':r['references']}))
