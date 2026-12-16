"""Inspect final JahanNet cutover and unrelated services without changing them."""
from pathlib import Path
import datetime,json,re
from capture_other_services_241 import capture
from remote import run

ROOT=Path(__file__).resolve().parents[2]

def verify():
    baseline=ROOT/'build/recovery/secondary23-quiesced-services-before.json'
    before=json.loads(baseline.read_text())
    after=capture()
    allowed='/etc/systemd/system/jahannet-api.service.d/zzzz-secondary23-private.conf'
    changed=sorted(k for k in before['configHashes'].keys()|after['configHashes'].keys() if before['configHashes'].get(k)!=after['configHashes'].get(k))
    lifecycle=[];unexpected=[]
    for name in before['services'].keys()|after['services'].keys():
        if name=='jahannet-api.service' or before['services'].get(name)==after['services'].get(name):continue
        if re.fullmatch(r'user(?:-runtime-dir)?@\d+\.service',name):
            raw=run('systemctl show '+name+' -p FragmentPath -p Result',capture=True,timeout=30).stdout.decode()
            props=dict(line.split('=',1) for line in raw.splitlines() if '=' in line)
            template='user-runtime-dir@.service' if name.startswith('user-runtime-dir') else 'user@.service'
            if props.get('FragmentPath')=='/usr/lib/systemd/system/'+template and props.get('Result')=='success':
                lifecycle.append(name);continue
        unexpected.append(name)
    failed=sorted(k for k,v in after['services'].items() if v['ActiveState']=='failed' and before['services'].get(k,{}).get('ActiveState')!='failed')
    result={'result':'pass','utc':after['utc'],'readOnly':True,'baseline':baseline.name,'sameBoot':before['bootId']==after['bootId'],'observedConfigChanges':changed,'unexpectedConfigChanges':[x for x in changed if x!=allowed],'changedOtherServices':unexpected,'loginSessionLifecycle':lifecycle,'newFailedServices':failed,'nginxUnchanged':not any(x.startswith('/etc/nginx/') for x in changed),'version':after['version'],'health':after['health']}
    ok=result['sameBoot'] and not result['unexpectedConfigChanges'] and not unexpected and not failed and result['nginxUnchanged']
    result['result']='pass' if ok else 'review_required'
    (ROOT/'build/recovery/secondary23-final-services-after.json').write_text(json.dumps({'comparison':result,'snapshot':after},indent=2))
    print(json.dumps(result))
    assert ok,'Inspect service drift; never automatically correct unrelated services'
    return result

if __name__=='__main__':verify()
