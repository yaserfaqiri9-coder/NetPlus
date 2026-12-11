"""Execute only the owner's explicitly approved 103-file A manifest.

Each small batch is guarded by live dependency and health checks. No B deletion.
"""
import datetime
import hashlib
import json
from pathlib import Path
import subprocess

ROOT=Path(__file__).resolve().parent
E=ROOT/'evidence'
DIGEST='d7ccdb07736bcef64a479f42b3c414ecd0437ca7558b7ef8606c048563380637'


def remote(request):
    code=(ROOT/'cleanup_guard.py').read_text(encoding='utf-8')
    code+='\nif __name__=="__main__":\n print(json.dumps(main(json.loads('+repr(json.dumps(request))+'))))\n'
    cmd=['ssh','-4','-o','BatchMode=yes','-o','StrictHostKeyChecking=yes','-o','IPQoS=none',
         '-o','ConnectTimeout=20','-i',str(Path.home()/'.ssh/codex_contabo_deploy'),
         'codexdeploy@157.173.109.255','sudo -n nice -n 19 ionice -c 3 python3 -']
    p=subprocess.run(cmd,input=code,capture_output=True,text=True,encoding='utf-8',timeout=1200)
    if p.returncode:raise RuntimeError('Guard stopped: '+p.stderr[-3000:])
    return json.loads(p.stdout)


def main():
    path=E/'2026-12-09-cleanup-proposed-final.json'
    if hashlib.sha256(path.read_bytes()).hexdigest()!=DIGEST:raise RuntimeError('Approved manifest changed')
    manifest=json.loads(path.read_text(encoding='utf-8'))
    old=json.loads((E/'2026-12-09-cleanup-after-audit.json').read_text(encoding='utf-8'))
    domains=[x['domain'] for x in old['https_after_audit']]
    approval={'utc':datetime.datetime.now(datetime.timezone.utc).isoformat(),
              'scope':'Owner explicitly approved exactly the 103 A files; B/C excluded',
              'manifest_sha256':DIGEST,'external_backup_read_check_and_103_restored_hashes_reverified':True,
              'server_deletion_started':False,'batches':[]}
    record=E/'2026-12-09-cleanup-A-execution.json'
    def save():record.write_text(json.dumps(approval,indent=2),encoding='utf-8')
    if record.exists():raise RuntimeError('Execution record exists; inspect checkpoint before resume')
    save()
    request={'phase':'preflight','items':manifest['files'],'domains':domains,'manifest_sha256':DIGEST}
    print('Rechecking exact files, fresh references, full symlink inventory and health...',flush=True)
    preflight=remote(request);approval['preflight']=preflight;save()
    old_http={x['domain']:(x['exit'],'\t'.join(x['result'].split('\t')[:2])) for x in old['https_after_audit']}
    drift=[x['domain'] for x in preflight['health']['http'] if old_http[x['domain']]!=(x['exit'],x['status_tls'])]
    if drift:raise RuntimeError('HTTPS baseline drift before deletion: '+','.join(drift))
    for unit,v in preflight['health']['services'].items():
        if unit!='lsws' and 'ActiveState=active\n' not in v['out']:raise RuntimeError('Required service not active: '+unit)
    print('Fresh preflight passed. Starting exact approved files in small batches.',flush=True)
    # Archive duplicates, closed log batches, then one cache file at a time.
    archives=[x for x in manifest['files'] if x['path'].startswith('/root/')]
    logs=[x for x in manifest['files'] if x['path'].startswith('/usr/local/lsws/logs/')]
    cache=[x for x in manifest['files'] if x['path'].startswith('/var/lib/snapd/cache/')]
    batches=[archives]+[logs[i:i+20] for i in range(0,len(logs),20)]+[[x] for x in cache]
    for i,items in enumerate(batches,1):
        print(f'Batch {i}/{len(batches)}: {len(items)} exact files; checking dependencies and health.',flush=True)
        approval['server_deletion_started']=True;save()
        result=remote(dict(request,phase='batch',items=items));approval['batches'].append(result);save()
        print(f"Batch {i}: deleted {len(result['deleted'])}; health differences {len(result['differences'])}; df increase {result['observed_free_bytes_increase']} bytes.",flush=True)
        if result['differences']:raise RuntimeError('STOP: post-batch health difference; restore required before continuation')
    approval['finished_utc']=datetime.datetime.now(datetime.timezone.utc).isoformat()
    approval['deleted_count']=sum(len(x['deleted']) for x in approval['batches'])
    approval['observed_total_free_bytes_increase']=approval['batches'][-1]['health_after']['available_bytes']-preflight['health']['available_bytes']
    approval['status']='exact approved A files completed; B/C unchanged'
    save();print(json.dumps({k:v for k,v in approval.items() if k not in ['preflight','batches']},indent=2))


if __name__=='__main__':main()
