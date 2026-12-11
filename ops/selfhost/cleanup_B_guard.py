"""Server-side exact B manifest guard. No recursive deletion or service actions.

Loaded after cleanup_guard.py for its read-only health collectors. Deletes only
ordinary files and symbolic links explicitly approved in the immutable manifest.
Empty directory skeletons are deliberately retained.
"""
B_RECORD=Path('/var/backups/netplus-migration-20261209/approved-B-20261209')
B_DIGEST='0013ec740134433d13fb7fe3c63aebd4939d1fb73d1250da4a36d16ffad90907'
B_ROOTS=[
 '/home/hekmatcompany.novatechsoft.com/releases/20261111_1535_local_update/node_modules',
 '/home/tazarotein.novatechsoft.com/releases/20261201_update_r1/node_modules',
 '/home/novatech.novatechsoft.com/releases/20261110T141200Z_editing_sharing_fixed/backend/node_modules']

def b_under(path,root):return path==root or path.startswith(root+'/')

def b_parent(path):
    # Open every directory component without following any symbolic link.
    parts=Path(path).parts
    fd=os.open('/',os.O_RDONLY|os.O_DIRECTORY)
    try:
        for component in parts[1:-1]:
            nxt=os.open(component,os.O_RDONLY|os.O_DIRECTORY|os.O_NOFOLLOW,dir_fd=fd)
            os.close(fd);fd=nxt
        return fd
    except BaseException:os.close(fd);raise

def b_identity(s):return [s.st_dev,s.st_ino,s.st_nlink,s.st_size,s.st_mtime_ns,s.st_ctime_ns]

def b_validate(x,expected_live=None):
    fd=b_parent(x['path'])
    try:
        name=os.path.basename(x['path']);s=os.stat(name,dir_fd=fd,follow_symlinks=False)
        if expected_live and b_identity(s)!=expected_live:raise RuntimeError('Live source changed: '+x['path'])
        if x.get('type')=='symlink':
            if not stat.S_ISLNK(s.st_mode) or os.readlink(name,dir_fd=fd)!=x['link']:raise RuntimeError('Symbolic link changed')
        else:
            if not stat.S_ISREG(s.st_mode) or [s.st_dev,s.st_ino,s.st_nlink,s.st_size]!=[x['device'],x['inode'],1,x['size']]:raise RuntimeError('File identity changed: '+x['path'])
            f=os.open(name,os.O_RDONLY|os.O_NOFOLLOW,dir_fd=fd)
            with os.fdopen(f,'rb') as stream:
                if hashlib.file_digest(stream,'sha256').hexdigest()!=x['sha256']:raise RuntimeError('Source hash changed: '+x['path'])
                if b_identity(os.fstat(stream.fileno()))!=b_identity(s):raise RuntimeError('Source changed during hash')
        return b_identity(s)
    finally:os.close(fd)

def b_health(domains):
    r=health(domains);staging=set()
    for x in r['containers']:
        v=json.loads(run(['docker','inspect','--format','{{json .}}',x['id']])['out'])
        labels=v.get('Config',{}).get('Labels',{})
        migration_lab=labels.get('com.docker.compose.project')=='netplus_migration' and labels.get('com.docker.compose.project.working_dir')=='/opt/netplus/migration-staging'
        if v['Name'].startswith('/netplus_staging-') or labels.get('com.docker.compose.project')=='netplus_staging' or migration_lab:staging.add(x['id'])
    r['customer_containers']=[x for x in r['containers'] if x['id'] not in staging]
    return r

def b_compare(base,now):
    diffs=[]
    if base['services']!=now['services']:diffs.append('service identity/state changed')
    if {x['id']:x for x in base['customer_containers']}!={x['id']:x for x in now['customer_containers']}:diffs.append('customer container identity/state changed')
    if base['http']!=now['http']:diffs.append('HTTPS status/TLS changed')
    for k,v in now['databases'].items():
        if k!='stage' and (v['exit'] or v['out'].strip()!='1'):diffs.append('customer database SELECT 1 failed: '+k)
    def active(value):
        return {p[0] for line in value['out'].splitlines() if len(p:=line.split())>3 and p[2:4]==['active','running'] and not p[0].startswith(('user@','session-'))}
    gone=active(base['all_service_states'])-active(now['all_service_states'])
    if gone:diffs.append('previously active services absent: '+','.join(sorted(gone)))
    # Staging is being changed by another owner-authorized task; record it but
    # do not confuse its recreation with customer production health.
    return diffs

def b_refs(items,full=False):
    scopes=[p.rsplit('/node_modules',1)[0].removesuffix('/backend') for p in B_ROOTS]
    scopes+=['/home/ppluscent.com/.trash']
    scopes += [x['path'] for x in items if x['backup_group']=='duplicates']
    inodes={(x['device'],x['inode']) for x in items if x.get('type')!='symlink'}
    found=[]
    def hit(path):return any(b_under(path,p) for p in scopes)
    for pid in os.listdir('/proc'):
        if not pid.isdigit():continue
        try:
            args=open('/proc/'+pid+'/cmdline','rb').read().decode(errors='replace')
            if any(p in args for p in scopes):found.append({'type':'process argument','pid':pid})
            for kind in ['cwd','exe']:
                path=os.path.realpath('/proc/'+pid+'/'+kind)
                if hit(path):found.append({'type':kind,'pid':pid,'path':path})
            for n in os.listdir('/proc/'+pid+'/fd'):
                try:
                    path=os.readlink('/proc/'+pid+'/fd/'+n);s=os.stat('/proc/'+pid+'/fd/'+n)
                    if hit(path) or (s.st_dev,s.st_ino) in inodes:found.append({'type':'open file','pid':pid,'path':path})
                except OSError:pass
            for line in open('/proc/'+pid+'/maps',errors='replace'):
                if any(p in line for p in scopes):found.append({'type':'mapped file','pid':pid})
        except OSError:pass
    # Reuse configuration and Docker mount auditing with release paths, not
    # just node_modules, to detect indirect runtime dependency on a release.
    targets=[]
    for p in scopes:
        s=os.lstat(p);targets.append({'path':p,'device':s.st_dev,'inode':s.st_ino})
    found.extend(refs(targets))
    if full:
        p=subprocess.run(['find','/','-xdev','-type','l','-print0'],capture_output=True,timeout=900)
        if p.returncode:raise RuntimeError('Full symbolic link inventory failed')
        for raw in p.stdout.split(b'\0'):
            if not raw:continue
            path=os.fsdecode(raw)
            if any(b_under(path,root) for root in B_ROOTS):continue
            target=os.path.realpath(path)
            if any(b_under(target,scope) or b_under(scope,target) for scope in scopes):
                found.append({'type':'external symbolic link','path':path,'target':target})
    return found

def b_journal(row):
    with (B_RECORD/'execution.jsonl').open('a') as f:
        f.write(json.dumps(dict(row,utc=stamp()))+'\n');f.flush();os.fsync(f.fileno())

def b_main(q):
    if os.uname().nodename!='vmi2995128':raise RuntimeError('Wrong hostname')
    if q['digest']!=B_DIGEST:raise RuntimeError('Wrong approved manifest')
    if q['phase']=='preflight':
        if hashlib.sha256(q['manifest_text'].encode('utf-8')).hexdigest()!=B_DIGEST:raise RuntimeError('Approved manifest bytes changed')
        manifest=json.loads(q['manifest_text']);items=manifest['files']
        if len(items)!=32666 or manifest['allocated_unique_regular_bytes']!=3459584000:raise RuntimeError('Wrong B scope')
        if B_RECORD.exists():raise RuntimeError('Existing B record: inspect checkpoint instead of repeating')
        allowed_files={x['path'] for x in items if not any(b_under(x['path'],root) for root in B_ROOTS)}
        if len(allowed_files)!=310 or any(x.get('type')=='symlink' for x in items if x['path'] in allowed_files):raise RuntimeError('Wrong independent file selection')
        for root in B_ROOTS:
            expected={x['path'] for x in items if b_under(x['path'],root)};actual=set()
            for parent,dirs,files in os.walk(root,followlinks=False):
                for n in files:actual.add(os.path.join(parent,n))
                for n in list(dirs):
                    p=os.path.join(parent,n)
                    if os.path.islink(p):actual.add(p);dirs.remove(n)
            if actual!=expected:raise RuntimeError('Dependency tree gained/lost entries')
        refs_now=b_refs(items,True)
        if refs_now:raise RuntimeError('Dependencies found: '+json.dumps(refs_now)[:3000])
        identities={x['path']:b_validate(x) for x in items}
        for source,target in manifest['retained_archive_copies'].items():
            expected=next(x['sha256'] for x in items if x['path']==source)
            with open(target,'rb') as f:
                if hashlib.file_digest(f,'sha256').hexdigest()!=expected:raise RuntimeError('Retained copy changed')
        current=b_health(q['domains'])
        for k,v in current['databases'].items():
            if k!='stage' and (v['exit'] or v['out'].strip()!='1'):raise RuntimeError('Customer baseline database failed')
        if any('ActiveState=active\n' not in v['out'] for u,v in current['services'].items() if u!='lsws'):raise RuntimeError('Required service not active')
        B_RECORD.mkdir(mode=0o700,parents=True)
        (B_RECORD/'approved-manifest.json').write_text(json.dumps(manifest))
        (B_RECORD/'live-identities.json').write_text(json.dumps(identities))
        (B_RECORD/'baseline.json').write_text(json.dumps(current))
        b_journal({'event':'preflight_passed','digest':B_DIGEST,'entries':len(items),'backup_reverified':q['backup_reverified']})
        return {'phase':'preflight','verified_entries':len(items),'dependencies':refs_now,'health':current}
    manifest=json.loads((B_RECORD/'approved-manifest.json').read_text());approved={x['path']:x for x in manifest['files']}
    identities=json.loads((B_RECORD/'live-identities.json').read_text());base=json.loads((B_RECORD/'baseline.json').read_text())
    if q['phase']=='inspect':
        now=b_health(q['domains'])
        return {'phase':'inspect','current':now,'baseline':base,'differences':b_compare(base,now),
                'container_names':run(['docker','ps','-a','--no-trunc','--format','{{.ID}} {{.Names}}']),
                'deletion_journal_exists':(B_RECORD/'deleted-paths.jsonl').exists()}
    if q['phase']=='verify':
        batches=[json.loads(p.read_text()) for p in sorted(B_RECORD.glob('batch-B*.json'))]
        remaining=[p for p in approved if os.path.lexists(p)]
        missing_protected=[p for p in q['protected_paths'] if not os.path.lexists(p)]
        deleted=[json.loads(line)['path'] for line in (B_RECORD/'deleted-paths.jsonl').read_text().splitlines()]
        return {'utc':stamp(),'approved_entries':len(approved),'deleted_journal_entries':len(deleted),
                'deleted_set_matches_approved':len(deleted)==len(set(deleted)) and set(deleted)==set(approved),
                'approved_paths_remaining':remaining,'protected_previous_release_entries_checked':len(q['protected_paths']),
                'protected_previous_release_entries_missing':missing_protected,
                'final_available_bytes':os.statvfs('/').f_bavail*os.statvfs('/').f_frsize,
                'cpu_count':os.cpu_count(),'load_average':os.getloadavg(),
                'memory':run(['free','-b']),'load':run(['uptime']),
                'volume_names':run(['docker','volume','ls','-q']),
                'last_batch_customer_health_differences':b_compare(base,batches[-1]['health_after']),
                'last_batch_health':batches[-1]['health_after'],'empty_directory_skeletons_preserved':True}
    if q['phase']!='batch' or not 1<=len(q['paths'])<=14000:raise RuntimeError('Invalid batch')
    if (B_RECORD/('batch-'+q['batch']+'.json')).exists():raise RuntimeError('Batch already recorded')
    items=[approved[p] for p in q['paths']]
    found=b_refs(items)
    if found:raise RuntimeError('New dependency before batch: '+json.dumps(found)[:3000])
    before=b_health(q['domains']);diffs=b_compare(base,before)
    if diffs:
        (B_RECORD/('halt-'+q['batch']+'-pre-batch.json')).write_text(json.dumps({'health':before,'differences':diffs}))
        raise RuntimeError('Pre-batch health changed: '+json.dumps(diffs))
    for x in items:b_validate(x,identities[x['path']])
    for x in items:
        if x.get('retained_server_copy'):
            with open(x['retained_server_copy'],'rb') as f:
                if hashlib.file_digest(f,'sha256').hexdigest()!=x['sha256']:raise RuntimeError('Retained archive changed')
    b_journal({'event':'batch_prepared','batch':q['batch'],'paths':q['paths']})
    deleted=[]
    with (B_RECORD/'deleted-paths.jsonl').open('a') as journal:
        for x in items:
            fd=b_parent(x['path'])
            try:
                name=os.path.basename(x['path']);s=os.stat(name,dir_fd=fd,follow_symlinks=False)
                if b_identity(s)!=identities[x['path']]:raise RuntimeError('Last-moment source changed')
                if x.get('type')=='symlink' and os.readlink(name,dir_fd=fd)!=x['link']:raise RuntimeError('Last-moment link changed')
                os.unlink(name,dir_fd=fd)
                deleted.append(x['path']);journal.write(json.dumps({'path':x['path'],'batch':q['batch']})+'\n')
                if len(deleted)%128==0:journal.flush();os.fsync(journal.fileno())
            finally:os.close(fd)
        journal.flush();os.fsync(journal.fileno())
    after=b_health(q['domains']);diffs=b_compare(base,after)
    result={'phase':'batch','batch':q['batch'],'deleted_paths':deleted,'health_before':before,'health_after':after,
            'differences':diffs,'observed_free_bytes_increase':after['available_bytes']-before['available_bytes']}
    (B_RECORD/('batch-'+q['batch']+'.json')).write_text(json.dumps(result))
    b_journal({'event':'batch_complete','batch':q['batch'],'deleted_entries':len(deleted),'differences':diffs})
    return result
