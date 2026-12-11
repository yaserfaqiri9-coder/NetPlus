"""Read-only targeted reference audit, including parent .trash path."""
import json
from pathlib import Path
import subprocess

E=Path(__file__).resolve().parent/'evidence'
guard=(Path(__file__).resolve().parent/'cleanup_guard.py').read_text(encoding='utf-8')
remote=guard+'''
target='/home/ppluscent.com/.trash'
s=os.lstat(target)
result=refs([{'path':target,'device':s.st_dev,'inode':s.st_ino}])
for pid in os.listdir('/proc'):
    if not pid.isdigit():continue
    for kind in ['cwd','exe']:
        try:
            path=os.path.realpath('/proc/'+pid+'/'+kind)
            if path==target or path.startswith(target+'/'):
                result.append({'type':kind,'pid':pid,'path':path})
        except OSError:pass
print(json.dumps({'utc':stamp(),'hostname':os.uname().nodename,'parent_path':target,'references':result,'read_only':True}))
'''
p=subprocess.run(['ssh','-4','-o','BatchMode=yes','-o','StrictHostKeyChecking=yes','-o','IPQoS=none','-o','ConnectTimeout=20',
                  '-i',str(Path.home()/'.ssh/codex_contabo_deploy'),'codexdeploy@157.173.109.255',
                  'sudo -n nice -n 19 ionice -c 3 python3 -'],input=remote,text=True,encoding='utf-8',capture_output=True,timeout=180)
if p.returncode:raise RuntimeError('Read-only audit failed')
d=json.loads(p.stdout)
assert d['hostname']=='vmi2995128'
(E/'2026-12-09-cleanup-B-trash-parent-refs.json').write_text(json.dumps(d,indent=2),encoding='utf-8')
print(json.dumps(d,indent=2))
