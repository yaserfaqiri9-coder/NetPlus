"""Capture only read-only service/configuration metadata; no configuration contents leave the host."""
from remote import run
import json
SCRIPT=r'''
set -eu
test "$(hostname -s)" = vmi2995128
sudo -n python3 - <<'PY'
from pathlib import Path
import json,subprocess,hashlib,datetime
def cmd(args):
 p=subprocess.run(args,capture_output=True,text=True)
 assert p.returncode==0,'Read-only service inspection failed'
 return p.stdout
units=json.loads(cmd(['systemctl','list-units','--all','--type=service','--output=json','--no-pager']))
names=sorted(x['unit'] for x in units)
props=cmd(['systemctl','show',*names,'-p','Id','-p','ActiveState','-p','SubState','-p','MainPID','-p','ActiveEnterTimestampMonotonic'])
services={}
for block in props.strip().split('\n\n'):
 row=dict(x.split('=',1) for x in block.splitlines() if '=' in x)
 if row.get('Id'):services[row.pop('Id')]=row
configs={}
for base in ('/etc/nginx','/etc/systemd/system'):
 for p in Path(base).rglob('*'):
  if p.is_file():configs[str(p)]=hashlib.sha256(p.read_bytes()).hexdigest()
health=json.loads(cmd(['curl','-fsS','--max-time','5','http://127.0.0.1:18185/health']))
version=json.loads(cmd(['curl','-fsS','--max-time','5','http://127.0.0.1:18185/api/version']))
print(json.dumps({'utc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'host':'vmi2995128','readOnly':True,'bootId':Path('/proc/sys/kernel/random/boot_id').read_text().strip(),'services':services,'configHashes':configs,'health':health,'version':version}))
PY
'''
def capture():
 return json.loads(run(SCRIPT,capture=True,timeout=60).stdout)
if __name__=='__main__':
 value=capture()
 print(json.dumps({'readOnly':True,'servicesObserved':len(value['services']),'configurationHashes':len(value['configHashes']),'utc':value['utc']}))
