set -eu
[ "$(hostname)" = vmi2995128 ]
curl -fsS --max-time 10 http://127.0.0.1:18185/health
sudo -n python3 - <<'PY'
from pathlib import Path
import subprocess,json,hashlib,os
os.umask(0o077)
root=Path('/opt/netplus/native-private')
proof=json.loads((root/'reconciliation.json').read_text())
assert proof['tables_matched']>=58 and not proof['mismatched'] and proof['new_order_preserved']
manifest=json.loads(Path('/opt/netplus/cloud-source-private/backup-evidence.json').read_text())
assert manifest['encrypted_repository_read_check']=='pass'
assert any(hashlib.file_digest(p.open('rb'),'sha256').hexdigest()==manifest['archive_sha256'] for p in Path('/opt/netplus/cloud-source-private').glob('source-*.dump'))
ids=[]
for project in ['netplus_staging','netplus_migration']:
 ids += subprocess.check_output(['docker','ps','-q','--filter','label=com.docker.compose.project='+project],text=True).split()
assert len(ids)<=12
if not ids:print('local legacy containers already stopped');raise SystemExit(0)
details=json.loads(subprocess.check_output(['docker','inspect',*ids],text=True))
evidence=[]
for d in details:
 project=d['Config']['Labels'].get('com.docker.compose.project')
 assert project in ['netplus_staging','netplus_migration']
 assert d['Name'].startswith('/'+project+'-')
 for m in d['Mounts']:
  if m['Type']=='bind':assert Path(m['Source']).resolve().is_relative_to(Path('/opt/netplus'))
 evidence.append({'id':d['Id'],'name':d['Name'],'project':project,'restart_before':d['HostConfig']['RestartPolicy'],'mounts':[{'type':m['Type'],'source':m['Source'],'destination':m['Destination']} for m in d['Mounts']]})
(root/'local-legacy-stop.json').write_text(json.dumps({'containers':evidence,'cloud_source_modified':False,'volumes_removed':False,'new_native_database':'jahannet'},indent=2))
# This synthetic-only timer used to restart its test containers after every cold backup.
subprocess.run(['systemctl','disable','--now','netplus-staging-backup.timer'],check=True)
subprocess.run(['docker','update','--restart=no',*ids],check=True,stdout=subprocess.DEVNULL)
# No forced kill: if a graceful shutdown stalls, retain the data and report it.
subprocess.run(['docker','stop','--time','-1',*ids],check=True,stdout=subprocess.DEVNULL,timeout=90)
remaining=subprocess.check_output(['docker','ps','--format','{{.Names}}'],text=True).splitlines()
assert not any(n.startswith(('netplus_staging-','netplus_migration-')) for n in remaining)
print(json.dumps({'local_legacy_containers_stopped':len(ids),'volumes_or_data_deleted':False,'other_containers':remaining,'cloud_source_unchanged':True}))
PY
sudo -n systemctl is-active jahannet-api nginx mariadb postgresql alshifa-api oil-novatechsoft ptg-farjad novatechsoft-site
sudo -n systemctl show jahannet-api -p MemoryCurrent -p TasksCurrent -p CPUUsageNSec -p NRestarts
df -h /
