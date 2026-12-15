"""Read-only comparison against the saved pre-recovery service/configuration snapshot."""
from pathlib import Path
import ast,json,subprocess
from remote import run
root=Path(__file__).resolve().parents[2]
baseline=root/'build/recovery/other-services-before-241-owner.json'
before=json.loads(baseline.read_text())
from capture_other_services_241 import capture
try:current=capture()
except subprocess.CalledProcessError:
 raise SystemExit('Read-only infrastructure inspection failed; no corrective action performed')
config_changes=sorted(k for k in before['configHashes'].keys()|current['configHashes'].keys() if before['configHashes'].get(k)!=current['configHashes'].get(k))
service_changes=[]
for name,old in before['services'].items():
 if name=='jahannet-api.service':continue
 now=current['services'].get(name)
 if now!=old:service_changes.append(name)
new_failures=sorted(k for k,v in current['services'].items() if v['ActiveState']=='failed' and before['services'].get(k,{}).get('ActiveState')!='failed')
# SSH opens/closes per-user systemd managers naturally. Confirm the standard
# system unit templates and retain their observed changes separately.
login_changes=[]
for name in service_changes:
 if not (name.startswith('user@') or name.startswith('user-runtime-dir@')):continue
 if not name.removesuffix('.service').split('@')[-1].isdigit():continue
 raw=run('systemctl show '+name+' -p FragmentPath -p Result',capture=True,timeout=30).stdout.decode()
 properties=dict(line.split('=',1) for line in raw.splitlines() if '=' in line)
 expected='/usr/lib/systemd/system/'+('user@.service' if name.startswith('user@') else 'user-runtime-dir@.service')
 if properties.get('FragmentPath')==expected and properties.get('Result')=='success':login_changes.append(name)
business_changes=[n for n in service_changes if n not in login_changes]
same_boot=current['bootId']==before['bootId']
evidence={'result':'pass' if same_boot and not config_changes and not business_changes and not new_failures else 'review_required','readOnly':True,'sameBoot':same_boot,'servicesObserved':len(current['services']),'configurationHashes':len(current['configHashes']),'changedConfigurationFiles':config_changes,'changedOtherServices':business_changes,'observedLoginSessionLifecycleChanges':login_changes,'newFailedServices':new_failures,'existingFailedCount':sum(x['ActiveState']=='failed' for x in before['services'].values()),'utc':current['utc']}
stamp=current['utc'].replace(':','').replace('+','_')
(root/'build/recovery'/('other-services-after-241-'+stamp+'.json')).write_text(json.dumps({'comparison':evidence,'snapshot':current},indent=2))
(root/'build/recovery/other-services-latest-241.json').write_text(json.dumps(evidence,indent=2))
print(json.dumps(evidence))
if evidence['result']!='pass':raise SystemExit(2)
