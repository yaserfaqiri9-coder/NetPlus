"""Execute only the owner's explicitly approved B manifest, with health gates."""
import argparse
import base64
import datetime
import hashlib
import json
from pathlib import Path
import subprocess
import zlib

ROOT=Path(__file__).resolve().parent
E=ROOT/'evidence'
DIGEST='0013ec740134433d13fb7fe3c63aebd4939d1fb73d1250da4a36d16ffad90907'
RECORD=E/'2026-12-09-cleanup-B-execution.json'

def remote(q):
    code=(ROOT/'cleanup_guard.py').read_text(encoding='utf-8')+'\n'+(ROOT/'cleanup_B_guard.py').read_text(encoding='utf-8')
    payload=base64.b64encode(zlib.compress(json.dumps(q).encode('utf-8'))).decode()
    code+='\nimport base64,zlib\nprint(json.dumps(b_main(json.loads(zlib.decompress(base64.b64decode('+repr(payload)+')).decode("utf-8")))))\n'
    cmd=['ssh','-4','-o','BatchMode=yes','-o','StrictHostKeyChecking=yes','-o','IPQoS=none','-o','ConnectTimeout=20',
         '-o','ServerAliveInterval=15','-o','ServerAliveCountMax=3','-i',str(Path.home()/'.ssh/codex_contabo_deploy'),
         'codexdeploy@157.173.109.255','sudo -n nice -n 19 ionice -c 3 python3 -']
    p=subprocess.run(cmd,input=code,capture_output=True,text=True,encoding='utf-8',timeout=1200)
    if p.returncode:raise RuntimeError('B guard stopped: '+p.stderr[-3500:])
    return json.loads(p.stdout)

def main(phase):
    source=(E/'2026-12-09-cleanup-B-exact-proposal.json').read_bytes().decode('utf-8')
    assert hashlib.sha256(source.encode()).hexdigest()==DIGEST
    manifest=json.loads(source)
    proof=json.loads((E/'2026-12-09-cleanup-B-backup-reverified.json').read_text(encoding='utf-8'))
    assert proof['all_passed'] and proof['approved_manifest_sha256']==DIGEST
    if (datetime.datetime.now(datetime.timezone.utc)-datetime.datetime.fromisoformat(proof['utc'])).total_seconds()>3600:
        raise RuntimeError('External backup revalidation must be recent')
    previous=json.loads((E/'2026-12-09-cleanup-B-final-health.json').read_text(encoding='utf-8'))
    domains=[x['domain'] for x in previous['http']]
    def save(record):RECORD.write_text(json.dumps(record,indent=2),encoding='utf-8')
    q={'phase':phase,'digest':DIGEST,'domains':domains}
    if phase=='preflight':
        if RECORD.exists():raise RuntimeError('Existing execution record: inspect checkpoint')
        record={'utc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'owner_explicitly_approved':True,
                'scope':'Only exact B proposal approved by owner reply yes; C and excluded previous releases protected',
                'manifest_sha256':DIGEST,'backup_reverified':proof,'server_deletion_started':False,'batches':[]}
        save(record)
        print('B: fresh source hashes, process/configuration/mount references, full symlink inventory and customer baseline.',flush=True)
        pre=remote(dict(q,manifest_text=source,backup_reverified=True))
        record['preflight']=pre
        diffs=[]
        if pre['health']['services']!=previous['services']:diffs.append('service identity/state changed since review')
        if pre['health']['http']!=previous['http']:diffs.append('HTTPS status/TLS changed since review')
        inventory=json.loads((E/'2026-12-09-cleanup-deep-audit.json').read_text(encoding='utf-8'))
        customer_ids={x['id'] for x in inventory['containers'] if not x['name'].startswith('/netplus_staging-')}
        old={x['id']:x for x in previous['containers'] if x['id'] in customer_ids}
        if old!={x['id']:x for x in pre['health']['customer_containers']}:diffs.append('customer container changed since review')
        record['review_differences']=diffs;save(record)
        if diffs:raise RuntimeError('Review baseline drift: '+json.dumps(diffs))
        print(json.dumps({'preflight_passed':True,'entries_verified':pre['verified_entries'],'references':pre['dependencies'],
                          'available_bytes':pre['health']['available_bytes']}),flush=True)
        return
    record=json.loads(RECORD.read_text(encoding='utf-8'))
    if not record.get('preflight') or record.get('review_differences'):
        raise RuntimeError('Not a fresh successful preflight; inspect checkpoint')
    if record['server_deletion_started']:
        inspection=remote(dict(q,phase='inspect'))
        if record['batches'] or inspection['deletion_journal_exists'] or inspection['differences']:
            raise RuntimeError('Partial execution or unresolved drift: explicit checkpoint reconciliation required')
        record.setdefault('stopped_attempts_before_any_deletion',[]).append({
            'utc':datetime.datetime.now(datetime.timezone.utc).isoformat(),
            'cause':'New owner-confirmed concurrent netplus_migration staging project; compose directory and mounts inspected',
            'evidence':'2026-12-09-concurrent-migration-containers.json','root_deletion_journal_absent':True,
            'customer_production_health_unchanged':True})
        record['server_deletion_started']=False;save(record)
    roots=[x['path'] for x in manifest['rows'] if x['scope']=='exact archived tree']
    batches=[]
    for root in roots:batches.append([x['path'] for x in manifest['files'] if x['path'].startswith(root+'/')])
    trash=[x['path'] for x in manifest['files'] if '/.trash/' in x['path'] and not x['path'].endswith('.zip')]
    batches += [trash[i:i+100] for i in range(0,len(trash),100)]
    archives=[x['path'] for x in manifest['files'] if '/.trash/' in x['path'] and x['path'].endswith('.zip')]
    batches += [[p] for p in archives]
    dup=[x['path'] for x in manifest['files'] if x['backup_group']=='duplicates']
    batches += [dup[i:i+3] for i in range(0,len(dup),3)]
    flattened=[p for batch in batches for p in batch]
    assert len(flattened)==len(set(flattened))==32666 and set(flattened)=={x['path'] for x in manifest['files']}
    for i,paths in enumerate(batches,1):
        print(f'B batch {i}/{len(batches)}: {len(paths)} exact approved entries.',flush=True)
        record['server_deletion_started']=True;save(record)
        result=remote(dict(q,phase='batch',batch=f'B{i:02d}',paths=paths));record['batches'].append(result);save(record)
        print(json.dumps({'batch':i,'deleted':len(result['deleted_paths']),'health_differences':result['differences'],
                          'observed_free_bytes_increase':result['observed_free_bytes_increase']}),flush=True)
        if result['differences']:raise RuntimeError('STOP: post-batch health difference; assess tested recovery before continuing')
    record['finished_utc']=datetime.datetime.now(datetime.timezone.utc).isoformat()
    record['deleted_entries']=sum(len(x['deleted_paths']) for x in record['batches'])
    record['observed_total_free_bytes_increase']=record['batches'][-1]['health_after']['available_bytes']-record['preflight']['health']['available_bytes']
    record['status']='exact owner-approved B complete; empty directory skeletons retained; no C deletion'
    save(record)
    print(json.dumps({k:v for k,v in record.items() if k not in ['preflight','batches','backup_reverified']}),flush=True)

if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('phase',choices=['preflight','execute']);main(p.parse_args().phase)
