"""Server-side guard for the explicitly approved 103-file manifest only.

No recursive deletion, configuration changes, service actions or pruning.
Called over SSH stdin; small append-only execution records are persisted.
"""
import concurrent.futures
import datetime
import hashlib
import json
import os
from pathlib import Path
import re
import stat
import subprocess

RECORD=Path('/var/backups/netplus-migration-20261209/approved-A-20261209')
PROPS='ActiveState,SubState,MainPID,ActiveEnterTimestamp,NRestarts'
UNITS=['nginx','mariadb','postgresql@16-main','redis-server','docker','alshifa-api',
       'alshifa-office-api','novatechsoft-site','oil-novatechsoft','ptg-farjad',
       'ptg-zuri-demo','pm2-root','postfix','postfix@-','dovecot','lscpd','lsws']


def run(cmd):
    p=subprocess.run(cmd,capture_output=True,text=True,timeout=60)
    return {'exit':p.returncode,'out':p.stdout}


def stamp():return datetime.datetime.now(datetime.timezone.utc).isoformat()


def health(domains):
    def http(domain):
        r=run(['curl','--silent','--output','/dev/null','--connect-timeout','3','--max-time','8',
               '--write-out','%{http_code}\t%{ssl_verify_result}','https://'+domain+'/'])
        return {'domain':domain,'exit':r['exit'],'status_tls':r['out']}
    with concurrent.futures.ThreadPoolExecutor(max_workers=3) as pool:http_rows=list(pool.map(http,domains))
    db={
      'pg':run(['runuser','-u','postgres','--','psql','-X','-Atqc','SELECT 1']),
      'maria':run(['mariadb','--protocol=socket','-NBe','SELECT 1']),
      'stage':run(['docker','exec','--user','postgres','netplus_staging-db-1','psql','-X','-U','postgres','-Atqc','SELECT 1']),
      'oil':run(['docker','exec','oil-preview-db','sh','-c','PGPASSWORD="$POSTGRES_PASSWORD" psql -X -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Atqc "SELECT 1"']),
      'alshifa':run(['docker','exec','alshifa-mysql','sh','-c','MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -u root -NBe "SELECT 1"'])}
    containers=[]
    for cid in run(['docker','ps','-aq'])['out'].split():
        v=json.loads(run(['docker','inspect','--format','{{json .}}',cid])['out'])
        containers.append({'id':v['Id'],'state':v['State']['Status'],
                           'health':v['State'].get('Health',{}).get('Status'),
                           'started':v['State']['StartedAt'],'restarts':v['RestartCount']})
    return {'utc':stamp(),'services':{u:run(['systemctl','show',u,'--property='+PROPS]) for u in UNITS},
            'all_service_states':run(['systemctl','list-units','--all','--type=service','--plain','--no-legend']),
            'http':http_rows,'databases':db,'containers':containers,
            'available_bytes':os.statvfs('/').f_bavail*os.statvfs('/').f_frsize,
            'memory':run(['free','-b']),'load':run(['uptime'])}


def compare(base,current):
    differences=[]
    if base['services']!=current['services']:differences.append('service identity/state changed')
    if base['containers']!=current['containers']:differences.append('container identity/state changed')
    if base['http']!=current['http']:differences.append('HTTPS status/TLS changed')
    if any(v['exit']!=0 or v['out'].strip()!='1' for v in current['databases'].values()):differences.append('database SELECT 1 failed')
    def active(s):
        return {p[0] for line in s['out'].splitlines() if len(p:=line.split())>3 and p[2:4]==['active','running'] and not p[0].startswith(('user@','session-'))}
    gone=active(base['all_service_states'])-active(current['all_service_states'])
    if gone:differences.append('previously active services absent: '+','.join(sorted(gone)))
    return differences


def refs(items,scan_symlinks=False):
    targets={x['path']:x for x in items};inodes={(x['device'],x['inode']):x['path'] for x in items}
    found=[]
    for pid in os.listdir('/proc'):
        if not pid.isdigit():continue
        try:
            args=open('/proc/'+pid+'/cmdline','rb').read().decode(errors='replace')
            if any(p in args for p in targets):found.append({'type':'process argument','pid':int(pid)})
            for fd in os.listdir('/proc/'+pid+'/fd'):
                try:
                    s=os.stat('/proc/'+pid+'/fd/'+fd)
                    if (s.st_dev,s.st_ino) in inodes:found.append({'type':'open file','path':inodes[(s.st_dev,s.st_ino)],'pid':int(pid)})
                except OSError:pass
            for line in open('/proc/'+pid+'/maps',errors='replace'):
                if any(p in line for p in targets):found.append({'type':'mapped file','pid':int(pid)})
        except OSError:pass
    config_roots=['/etc/systemd/system','/usr/lib/systemd/system','/etc/nginx','/usr/local/lsws/conf',
                  '/etc/cron.d','/etc/cron.hourly','/etc/cron.daily','/etc/cron.weekly','/etc/cron.monthly',
                  '/var/spool/cron','/etc/crontab','/etc/rc.local','/etc/supervisor']
    config_paths=[]
    for base in config_roots:
        if os.path.isfile(base):config_paths.append(base)
        else:
            for root,dirs,files in os.walk(base):config_paths.extend(os.path.join(root,n) for n in files)
    for home in ['/root']+[os.path.join('/home',n) for n in os.listdir('/home')]:
        config_paths.extend([home+'/.pm2/dump.pm2',home+'/.pm2/dump.pm2.bak'])
    for file in config_paths:
        try:
            if os.path.getsize(file)>4*1024**2:continue
            text=open(file,errors='replace').read()
            matches=[p for p in targets if p in text]
            if matches:found.append({'type':'configuration','file':file,'paths':matches})
        except OSError:pass
    for cid in run(['docker','ps','-aq'])['out'].split():
        v=json.loads(run(['docker','inspect','--format','{{json .}}',cid])['out'])
        for mount in v.get('Mounts',[]):
            source=mount['Source'].rstrip('/')
            matches=[p for p in targets if p==source or p.startswith(source+'/')]
            if matches:found.append({'type':'container mount','container':v['Name'],'paths':matches})
    if scan_symlinks:
        p=subprocess.run(['find','/','-xdev','-type','l','-print0'],capture_output=True,timeout=900)
        if p.returncode:raise RuntimeError('Fresh full symlink scan failed')
        for raw in p.stdout.split(b'\0'):
            if not raw:continue
            path=os.fsdecode(raw)
            if os.path.realpath(path) in targets:found.append({'type':'symlink','path':path,'target':os.path.realpath(path)})
    return found


def validate(x):
    p=x['path']
    if os.path.realpath(p)!=p:raise RuntimeError('Path resolved outside its exact approved name')
    parts=Path(p).parts
    for i in range(2,len(parts)):
        if not stat.S_ISDIR(os.lstat(str(Path(*parts[:i]))).st_mode):raise RuntimeError('Parent is not ordinary directory')
    fd=os.open(p,os.O_RDONLY|os.O_NOFOLLOW)
    try:
        s=os.fstat(fd)
        if not stat.S_ISREG(s.st_mode) or (s.st_dev,s.st_ino,s.st_nlink,s.st_size)!=(x['device'],x['inode'],1,x['apparent_bytes']):raise RuntimeError('Approved file identity changed: '+x['id'])
        with os.fdopen(os.dup(fd),'rb') as f:digest=hashlib.file_digest(f,'sha256').hexdigest()
        if digest!=x['sha256']:raise RuntimeError('Approved file hash changed: '+x['id'])
    finally:os.close(fd)
    if x.get('retained_copy'):
        with open(x['retained_copy'],'rb') as f:
            if hashlib.file_digest(f,'sha256').hexdigest()!=x['sha256']:raise RuntimeError('Retained public release copy changed')


def journal(row):
    with (RECORD/'execution.jsonl').open('a') as f:
        f.write(json.dumps(dict(row,utc=stamp()))+'\n');f.flush();os.fsync(f.fileno())


def main(request):
    if os.uname().nodename!='vmi2995128':raise RuntimeError('Wrong host')
    items=request['items']
    for x in items:
        p=x['path']
        if not (p.startswith('/var/lib/snapd/cache/') or re.fullmatch(r'/root/alshifa-coordinated-202612(?:03|05)-[a-f0-9]+/alshifa-2026\.12\.(?:03\.1625|05\.1605)\.zip',p) or re.fullmatch(r'/usr/local/lsws/logs/error\.log\.2026_(?:09|10)_\d\d(?:\.\d+)?',p)):
            raise RuntimeError('Outside approved A scope')
    if request['phase']=='preflight':
        if len(items)!=103 or sum(x['allocated_bytes'] for x in items)!=1854664704:raise RuntimeError('Wrong approved manifest')
        found=refs(items,True)
        if found:raise RuntimeError('New dependencies: '+json.dumps(found))
        for x in items:validate(x)
        snap=run(['snap','changes'])
        if snap['exit'] or any(line.split()[1] not in ['Done','Error','Hold','Undone'] for line in snap['out'].splitlines()[1:] if line.strip()):raise RuntimeError('Snap operation pending')
        current=health(request['domains'])
        if any(v['exit'] or v['out'].strip()!='1' for v in current['databases'].values()):raise RuntimeError('Database baseline failed')
        RECORD.mkdir(mode=0o700,parents=True,exist_ok=True)
        if (RECORD/'baseline.json').exists():raise RuntimeError('Existing execution record requires explicit resume inspection')
        (RECORD/'baseline.json').write_text(json.dumps(current))
        (RECORD/'approved-manifest.json').write_text(json.dumps(items))
        journal({'event':'preflight_passed','manifest_sha256':request['manifest_sha256']})
        return {'phase':'preflight','dependencies':found,'files_verified':len(items),'health':current}
    baseline=json.loads((RECORD/'baseline.json').read_text())
    approved={x['path']:x for x in json.loads((RECORD/'approved-manifest.json').read_text())}
    if request['phase']!='batch' or not 1<=len(items)<=20:raise RuntimeError('Wrong execution phase/batch size')
    for x in items:
        if approved.get(x['path'])!=x:raise RuntimeError('Batch differs from approved exact manifest')
        validate(x)
    if any(x['path'].startswith('/var/lib/snapd/cache/') for x in items):
        snap=run(['snap','changes'])
        if snap['exit'] or any(line.split()[1] not in ['Done','Error','Hold','Undone'] for line in snap['out'].splitlines()[1:] if line.strip()):
            raise RuntimeError('Snap operation pending before cache batch')
    before=health(request['domains']);differences=compare(baseline,before)
    if differences:raise RuntimeError('Pre-batch health changed: '+json.dumps(differences))
    found=refs(items)
    if found:raise RuntimeError('New dependency before batch: '+json.dumps(found))
    deleted=[]
    for x in items:
        validate(x)
        # Exact ordinary parent + O_NOFOLLOW + device/inode/hash checks; no recursion.
        parent=os.open(os.path.dirname(x['path']),os.O_RDONLY|os.O_DIRECTORY|os.O_NOFOLLOW)
        try:
            s=os.stat(os.path.basename(x['path']),dir_fd=parent,follow_symlinks=False)
            if (s.st_dev,s.st_ino,s.st_nlink,s.st_size)!=(x['device'],x['inode'],1,x['apparent_bytes']):raise RuntimeError('Last-moment identity changed')
            journal({'event':'prepared','path':x['path'],'sha256':x['sha256'],'id':x['id']})
            os.unlink(os.path.basename(x['path']),dir_fd=parent)
            os.fsync(parent)
            journal({'event':'deleted','path':x['path'],'id':x['id'],'allocated_bytes':x['allocated_bytes']})
            deleted.append(x['path'])
        finally:os.close(parent)
    after=health(request['domains']);differences=compare(baseline,after)
    result={'phase':'batch','deleted':deleted,'health_before':before,'health_after':after,
            'observed_free_bytes_increase':after['available_bytes']-before['available_bytes'],'differences':differences}
    (RECORD/('batch-'+items[0]['id']+'.json')).write_text(json.dumps(result))
    journal({'event':'batch_complete','first_id':items[0]['id'],'count':len(items),'differences':differences})
    return result
