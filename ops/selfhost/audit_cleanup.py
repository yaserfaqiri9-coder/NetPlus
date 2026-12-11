"""Read-only host cleanup audit. Emits paths/metadata, never configuration contents.

Run with nice/ionice and root read access on the verified Contabo host.
Does not delete, restart, update, reconfigure or invoke PM2 commands.
"""
import concurrent.futures
import datetime
import hashlib
import json
import os
import re
import stat
import subprocess
import sys
from collections import defaultdict


def run(args, timeout=60):
    try:
        p = subprocess.run(args, capture_output=True, text=True, timeout=timeout)
        return {"exit": p.returncode, "stdout": p.stdout, "stderr": p.stderr}
    except subprocess.TimeoutExpired:
        return {"exit": 124, "stdout": "", "stderr": "timeout"}


def walk_files(base, limit_depth=None):
    if os.path.isfile(base):
        yield base
        return
    for root, dirs, files in os.walk(base, followlinks=False):
        if limit_depth is not None and root[len(base):].count('/') >= limit_depth:
            dirs[:] = []
        for name in files:
            yield os.path.join(root, name)


def main():
    if os.uname().nodename != 'vmi2995128':
        raise SystemExit('Wrong host')
    result = {'started_utc': datetime.datetime.now(datetime.timezone.utc).isoformat(),
              'hostname': os.uname().nodename, 'mode': 'read-only; no deletion/restart/configuration'}
    result['disk_before'] = run(['df', '-B1', '/'])
    result['memory_before'] = run(['free', '-b'])
    result['services_before'] = run(['systemctl', 'list-units', '--all', '--type=service', '--no-legend', '--plain'])
    result['timers'] = run(['systemctl', 'list-timers', '--all', '--no-pager'])
    result['listeners'] = run(['ss', '-H', '-ltn'])
    result['native_postgres_select1'] = run(['runuser', '-u', 'postgres', '--', 'psql', '-X', '-Atqc', 'SELECT 1'])
    result['native_mariadb_select1'] = run(['mariadb', '--protocol=socket', '-NBe', 'SELECT 1'])
    # Config contents and process arguments stay in memory, never in the output.
    config_text = {}
    config_roots = ['/etc/systemd/system', '/usr/lib/systemd/system', '/etc/nginx',
                    '/usr/local/lsws/conf', '/etc/cron.d', '/etc/cron.daily',
                    '/etc/cron.hourly', '/etc/cron.weekly', '/etc/cron.monthly',
                    '/var/spool/cron', '/etc/crontab', '/etc/rc.local', '/etc/supervisor']
    for base in config_roots:
        for path in walk_files(base):
            try:
                if os.path.getsize(path) > 4 * 1024**2:
                    continue
                config_text[path] = open(path, errors='replace').read()
            except OSError:
                pass
    process_refs, open_files, deleted = [], set(), {}
    symlinks, errors = [], []
    for pid in os.listdir('/proc'):
        if not pid.isdigit():
            continue
        try:
            name = open(f'/proc/{pid}/comm').read().strip()
            cwd = os.readlink(f'/proc/{pid}/cwd')
            exe = os.readlink(f'/proc/{pid}/exe')
            args = open(f'/proc/{pid}/cmdline', 'rb').read().decode(errors='replace').split('\0')
            paths = [x for x in args if x.startswith(('/home/', '/root/', '/opt/', '/var/', '/tmp/')) and '=' not in x]
            process_refs.append({'pid': int(pid), 'name': name, 'cwd': cwd, 'exe': exe, 'argument_paths': paths})
            try:
                for line in open(f'/proc/{pid}/maps', errors='replace'):
                    bits = line.split(None, 5)
                    if len(bits) == 6 and bits[5].startswith('/'):
                        open_files.add(bits[5].strip().removesuffix(' (deleted)'))
            except OSError:
                pass
            for fd in os.listdir(f'/proc/{pid}/fd'):
                file = f'/proc/{pid}/fd/{fd}'
                try:
                    path = os.readlink(file)
                    s = os.stat(file)
                    if not stat.S_ISREG(s.st_mode):
                        continue
                    open_files.add(path.removesuffix(' (deleted)'))
                    if s.st_nlink == 0:
                        key = f'{s.st_dev}:{s.st_ino}'
                        item = deleted.setdefault(key, {'path': path, 'allocated_bytes': s.st_blocks*512,
                            'apparent_bytes': s.st_size, 'device': s.st_dev,
                            'root_filesystem': s.st_dev == os.stat('/').st_dev,
                            'memory_file': path.startswith('/memfd:'), 'holders': []})
                        item['holders'].append({'pid': int(pid), 'name': name, 'fd': fd})
                except OSError:
                    pass
        except OSError:
            pass
    # Read saved PM2 topology only; pm2 CLI can start a daemon and is not used.
    pm2 = []
    for home in ['/root'] + [os.path.join('/home', n) for n in os.listdir('/home')]:
        for filename in ['dump.pm2', 'dump.pm2.bak']:
            path = home+'/.pm2/'+filename
            try:
                txt = open(path).read()
                config_text[path] = txt
                for item in json.loads(txt):
                    env = item.get('pm2_env', item)
                    pm2.append({'source': path, 'name': item.get('name', env.get('name')),
                                'cwd': env.get('pm_cwd'), 'script': env.get('pm_exec_path'),
                                'saved_status': env.get('status')})
            except (OSError, ValueError, TypeError):
                pass
    result['pm2_saved_topology_not_live_status'] = pm2
    print('Process, open-file, configuration and saved PM2 inventory completed', file=sys.stderr, flush=True)
    result['process_paths'] = process_refs
    result['deleted_open_files'] = sorted(deleted.values(), key=lambda x:x['allocated_bytes'], reverse=True)
    result['deleted_open_unique_allocated_bytes'] = sum(x['allocated_bytes'] for x in deleted.values())
    result['root_disk_deleted_open_allocated_bytes'] = sum(x['allocated_bytes'] for x in deleted.values() if x['root_filesystem'])
    result['deleted_open_note'] = 'memfd is RAM, not root disk; never count its apparent size as disk reclaimable'
    # Active nginx configuration test/read; never reloads nginx.
    ng = run(['nginx', '-T'])
    result['nginx_config_test_exit'] = ng['exit']
    domains = sorted(set(x for line in re.findall(r'^\s*server_name\s+([^;]+);', ng['stdout'], re.M)
                         for x in line.split() if re.fullmatch(r'[A-Za-z0-9][A-Za-z0-9.-]*\.[A-Za-z]{2,}', x)))
    def http(domain):
        r = run(['curl', '--silent', '--output', '/dev/null', '--connect-timeout', '3', '--max-time', '8',
                 '--write-out', '%{http_code}\t%{ssl_verify_result}\t%{remote_ip}', 'https://'+domain+'/'], 12)
        return {'domain': domain, 'exit': r['exit'], 'result': r['stdout'],
                'note': 'GET / only, no login or business transaction'}
    with concurrent.futures.ThreadPoolExecutor(max_workers=3) as pool:
        result['https_baseline'] = list(pool.map(http, domains))
    containers = []
    for cid in run(['docker', 'ps', '-aq'])['stdout'].split():
        o = run(['docker', 'inspect', '--format', '{{json .}}', cid])
        try:
            v=json.loads(o['stdout'])
            containers.append({'id':v['Id'], 'name':v['Name'], 'image_id':v['Image'],
                'image_name':v['Config']['Image'], 'state':v['State']['Status'],
                'health':v['State'].get('Health',{}).get('Status'),
                'mounts':[{'source':m['Source'],'destination':m['Destination'],'type':m['Type']} for m in v.get('Mounts',[])],
                'compose_files':v['Config'].get('Labels',{}).get('com.docker.compose.project.config_files'),
                'compose_directory':v['Config'].get('Labels',{}).get('com.docker.compose.project.working_dir')})
        except (ValueError, KeyError):
            errors.append('docker inspection failed: '+cid[:12])
    result['containers'] = containers
    result['docker_df_verbose'] = run(['docker', 'system', 'df', '-v'])
    result['docker_image_listing'] = run(['docker', 'image', 'ls', '--no-trunc', '--digests'])
    result['snap_versions'] = run(['snap', 'list', '--all'])
    print('HTTPS baseline, Docker and Snap inventory completed', file=sys.stderr, flush=True)
    # Native du counts hard-linked data once in this invocation, no overlay mount traversal.
    du = run(['du', '-x', '-B1', '--max-depth=5', '/'], 900)
    dirs=[]
    for line in du['stdout'].splitlines():
        try:
            size,path=line.split('\t',1);dirs.append({'path':path,'allocated_bytes':int(size)})
        except ValueError:
            pass
    result['du_exit']=du['exit']; result['du_warning_count']=len(du['stderr'].splitlines())
    result['directories']=sorted(dirs,key=lambda x:x['allocated_bytes'],reverse=True)
    print('Allocated directory scan completed: '+str(len(dirs))+' paths', file=sys.stderr, flush=True)
    # Find potential archives/logs/large files by metadata, not content.
    find = run(['find', '/', '-xdev', '(', '-type', 'l', '-o', '(', '-type', 'f', '-size', '+10M', ')', ')',
                '-printf', r'%y\t%D\t%i\t%n\t%b\t%s\t%T@\t%p\t%l\0'], 900)
    files=[]
    for record in find['stdout'].split('\0'):
        if not record: continue
        try:
            typ,dev,ino,nlink,blocks,size,mtime,path,target=record.split('\t',8)
            if typ=='l':
                symlinks.append({'path':path,'target':os.path.realpath(path)})
                continue
            files.append({'path':path,'device':int(dev),'inode':int(ino),'links':int(nlink),
                'allocated_bytes':int(blocks)*512,'apparent_bytes':int(size),'modified_unix':float(mtime),
                'open_or_mapped':path in open_files})
        except ValueError:
            errors.append('unparseable metadata record')
    result['find_exit']=find['exit']; result['find_warning_count']=len(find['stderr'].splitlines())
    result['large_files']=sorted(files,key=lambda x:x['allocated_bytes'],reverse=True)
    result['symlinks']=symlinks
    print('File metadata scan completed: '+str(len(files))+' large files, '+str(len(symlinks))+' symlinks', file=sys.stderr, flush=True)
    # Candidate directory list uses exact paths. All remain proposals, never deletion authority.
    prefixes=['/root/.codex/packages','/root/.cache/puppeteer','/root/.pm2/logs','/var/lib/snapd/cache']
    candidates=[]
    for row in dirs:
        p=row['path']
        if row['allocated_bytes']<5*1024**2: continue
        if p in prefixes or re.fullmatch(r'/home/[^/]+/releases/[^/]+',p) or re.fullmatch(r'/opt/[^/]+/releases/[^/]+',p) or re.fullmatch(r'/opt/novatech/[^/]+/releases/[^/]+',p) or re.fullmatch(r'/var/backups/[^/]+',p) or re.fullmatch(r'/root/[^/.][^/]*',p):
            candidates.append(dict(row,kind='directory'))
    for x in files:
        if re.search(r'\.(zip|tgz|tar|gz|bz2|xz|zst|bak|backup)$',x['path'],re.I) and not x['path'].startswith(('/var/lib/docker/','/var/lib/postgresql/','/var/lib/mysql')):
            candidates.append(dict(x,kind='archive'))
    def under(p,q):return q==p or q.startswith(p+'/')
    for c in candidates:
        p=c['path']
        c['process_references']=[{'pid':x['pid'],'name':x['name']} for x in process_refs if any(under(p,q.removesuffix(' (deleted)')) for q in [x['cwd'],x['exe']]+x['argument_paths'])]
        c['open_or_mapped_file_count']=sum(under(p,q) for q in open_files)
        c['symlink_references']=[x for x in symlinks if under(p,x['target']) and not under(p,x['path'])]
        c['config_references']=[name for name,txt in config_text.items() if p in txt]
        c['container_references']=[x['name'] for x in containers if any(under(p,m['source']) for m in x['mounts']) or x['compose_directory'] and under(p,x['compose_directory'])]
    result['candidates']=sorted(candidates,key=lambda x:x['allocated_bytes'],reverse=True)
    # Hash only duplicate-sized archives and large reproducible tool binaries.
    buckets=defaultdict(list)
    for x in files:
        p=x['path']
        if p.startswith(('/var/lib/','/usr/')) or '/node_modules/' in p or '/uploads/' in p.lower() or '/upload/' in p.lower():continue
        if re.search(r'\.(zip|tgz|tar|gz|bz2|xz|zst|bak|backup)$',p,re.I) or p.startswith(('/root/.codex/packages/','/root/.cache/puppeteer/')):
            buckets[x['apparent_bytes']].append(x)
    duplicates=[]; hash_count=0; hash_bytes=0
    for size,group in buckets.items():
        unique={(x['device'],x['inode']):x for x in group}
        if len(unique)<2:continue
        digests=defaultdict(list)
        for x in unique.values():
            try:
                before=os.stat(x['path'])
                with open(x['path'],'rb') as h:digest=hashlib.file_digest(h,'sha256').hexdigest()
                after=os.stat(x['path'])
                if (before.st_size,before.st_mtime_ns,before.st_ino)!=(after.st_size,after.st_mtime_ns,after.st_ino):continue
                digests[digest].append(x);hash_count+=1;hash_bytes+=size
            except OSError:pass
        for digest,items in digests.items():
            if len(items)>1:duplicates.append({'sha256':digest,'files':items,'note':'Same bytes does not prove deletion safe; hardlinks/open references still matter'})
    result['duplicate_hash_groups']=duplicates
    result['hash_files_checked']=hash_count;result['hash_bytes_read']=hash_bytes
    result['config_files_checked']=len(config_text)
    result['services_after_audit']=run(['systemctl','list-units','--all','--type=service','--no-legend','--plain'])
    result['disk_after_audit']=run(['df','-B1','/'])
    result['memory_after_audit']=run(['free','-b'])
    result['errors']=errors
    result['finished_utc']=datetime.datetime.now(datetime.timezone.utc).isoformat()
    print(json.dumps(result,ensure_ascii=False))


if __name__=='__main__':
    main()
