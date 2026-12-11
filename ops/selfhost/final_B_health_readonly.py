"""Final read-only customer health comparison; concurrent staging changes disclosed."""
import json
from pathlib import Path
import subprocess
E=Path(__file__).resolve().parent/'evidence'
a=json.loads((E/'2026-12-09-cleanup-A-execution.json').read_text(encoding='utf-8'))
base=a['batches'][-1]['health_after']
domains=[x['domain'] for x in base['http']]
code=(Path(__file__).resolve().parent/'cleanup_guard.py').read_text(encoding='utf-8')
code+='\nassert os.uname().nodename=="vmi2995128"\nr=health('+repr(domains)+')\nr["hostname"]=os.uname().nodename\n'
code+='r["volume_names"]=run(["docker","volume","ls","-q"])\n'
code+='s=os.lstat("/home/ppluscent.com/.trash")\nr["trash_parent_references"]=refs([{"path":"/home/ppluscent.com/.trash","device":s.st_dev,"inode":s.st_ino}])\nprint(json.dumps(r))\n'
p=subprocess.run(['ssh','-4','-o','BatchMode=yes','-o','StrictHostKeyChecking=yes','-o','IPQoS=none','-o','ConnectTimeout=20',
                  '-i',str(Path.home()/'.ssh/codex_contabo_deploy'),'codexdeploy@157.173.109.255',
                  'sudo -n nice -n 19 ionice -c 3 python3 -'],input=code,text=True,encoding='utf-8',capture_output=True,timeout=300)
if p.returncode:raise RuntimeError('Final read-only health collection failed')
r=json.loads(p.stdout)
inventory=json.loads((E/'2026-12-09-cleanup-deep-audit.json').read_text(encoding='utf-8'))
customer_ids={x['id'] for x in inventory['containers'] if not x['name'].startswith('/netplus_staging-')}
old={x['id']:x for x in base['containers'] if x['id'] in customer_ids}
new={x['id']:x for x in r['containers'] if x['id'] in customer_ids}
r['comparison']={'customer_services_identity_unchanged':base['services']==r['services'],
                 'customer_container_identity_state_unchanged':old==new,'https_status_tls_unchanged':base['http']==r['http'],
                 'database_select1_results':{k:v['exit']==0 and v['out'].strip()=='1' for k,v in r['databases'].items()},
                 'concurrent_staging_work_confirmed':True,'staging_unchanged_claim_permitted':False,
                 'B_deletion_performed':False}
(E/'2026-12-09-cleanup-B-final-health.json').write_text(json.dumps(r,indent=2),encoding='utf-8')
print(json.dumps({'available_bytes':r['available_bytes'],'memory':r['memory'],'load':r['load'],'comparison':r['comparison'],
                  'trash_parent_references':r['trash_parent_references']},indent=2))
