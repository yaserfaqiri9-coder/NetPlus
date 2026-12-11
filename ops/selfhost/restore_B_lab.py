"""Restore off-server B archives in a temporary networkless, noexec tmpfs lab.

No customer mounts/volumes, database server or restored program execution.
Only existing read-only system libraries and a previously installed image are used.
"""
import datetime
import json
from pathlib import Path
import shlex
import shutil
import subprocess
import uuid

E=Path(__file__).resolve().parent/'evidence'

LAB=r'''
import os,sys,json,tarfile,hashlib,stat
expected=json.loads(sys.stdin.buffer.readline())
seen=set();regular=0;symlinks=0;hardlinks=0
with tarfile.open(fileobj=sys.stdin.buffer,mode='r|gz') as archive:
 for m in archive:
  name=m.name.rstrip('/')
  if name.startswith('/') or '..' in name.split('/'):raise RuntimeError('Unsafe archive path')
  target='/restore/'+name
  if not os.path.realpath(os.path.dirname(target)).startswith('/restore/'):
   if os.path.dirname(target)!='/restore':raise RuntimeError('Unsafe parent resolution')
  if m.isdir():
   os.makedirs(target,exist_ok=True);os.chmod(target,m.mode);os.chown(target,m.uid,m.gid);continue
  if name not in expected or name in seen:raise RuntimeError('Unexpected restored member')
  x=expected[name];os.makedirs(os.path.dirname(target),exist_ok=True)
  if m.issym():
   if x.get('type')!='symlink' or m.linkname!=x['link']:raise RuntimeError('Wrong symlink')
   os.symlink(m.linkname,target);symlinks+=1
  elif m.islnk():
   other=m.linkname.lstrip('/')
   if other not in seen or expected[other].get('sha256')!=x.get('sha256'):raise RuntimeError('Wrong hardlink')
   os.link('/restore/'+other,target);hardlinks+=1
  elif m.isfile():
   with archive.extractfile(m) as src,open(target,'xb') as dst:
    while chunk:=src.read(1024*1024):dst.write(chunk)
   os.chmod(target,m.mode);os.chown(target,m.uid,m.gid)
   with open(target,'rb') as f:digest=hashlib.file_digest(f,'sha256').hexdigest()
   if digest!=x['sha256']:raise RuntimeError('Restored SHA-256 mismatch')
   s=os.stat(target)
   if (s.st_size,stat.S_IMODE(s.st_mode),s.st_uid,s.st_gid)!=(x['size'],x['mode'],x['uid'],x['gid']):raise RuntimeError('Restored metadata mismatch')
   regular+=1
  else:raise RuntimeError('Unsupported restored file type')
  seen.add(name)
if seen!=set(expected):raise RuntimeError('Missing restored files')
print(json.dumps({'regular_files':regular,'symlinks':symlinks,'hardlinks':hardlinks,'exact_members':len(seen),'sha256_and_posix_metadata_passed':True,'restored_programs_executed':False}))
'''


def main(group):
    source=json.loads((E/'2026-12-09-cleanup-B-candidates.json').read_text(encoding='utf-8'))
    backup_path=E/f'2026-12-09-cleanup-B-{group}-backup.json'
    backup=json.loads(backup_path.read_text(encoding='utf-8'))
    items=[x for x in source['items'] if (x['type']=='file')==(group=='pplus')]
    expected={f['path'].lstrip('/'):f for x in items for f in x['files']}
    name='netplus-cleanup-recovery-'+uuid.uuid4().hex[:12]
    prefix=['ssh','-4','-o','BatchMode=yes','-o','StrictHostKeyChecking=yes','-o','IPQoS=none','-o','ConnectTimeout=20',
            '-i',str(Path.home()/'.ssh/codex_contabo_deploy'),'codexdeploy@157.173.109.255']
    # One 1.25-GiB lab at a time; no writable disk archive and no customer volume.
    cmd=['sudo','-n','docker','run','--rm','-i','--name',name,'--label','netplus.cleanup.temporary-recovery=true',
         '--pull=never','--network=none','--read-only','--memory=1400m','--memory-swap=1400m',
         '--cpus=0.5','--pids-limit=32','--log-driver=none','--security-opt=no-new-privileges',
         '--mount','type=bind,src=/usr,dst=/usr,readonly','--mount','type=bind,src=/lib,dst=/lib,readonly',
         '--mount','type=bind,src=/lib64,dst=/lib64,readonly','--tmpfs','/restore:rw,noexec,nosuid,nodev,size=1150m',
         '--entrypoint=/usr/bin/python3','sha256:43d9d8c1f8968f09df8c1aa6c136ecc617e62d64fe4c0b24c97de4eb210bd973',
         '-I','-B','-c',LAB]
    if group=='pplus':
        # ZIP files total 1.73 GiB: restore separately, with bounded tmpfs per file.
        raise RuntimeError('Use Windows isolated regular-file restore for PPlus, not the smaller POSIX lab')
    guard="test \"$(hostname)\" = vmi2995128 && awk '/MemAvailable:/ {exit !($2 >= 3000000)}' /proc/meminfo && "+shlex.join(cmd)
    proc=subprocess.Popen(prefix+[guard],stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.PIPE)
    try:
        proc.stdin.write((json.dumps(expected)+'\n').encode())
        with open(backup['restored_archive'],'rb') as f:shutil.copyfileobj(f,proc.stdin,1024*1024)
        proc.stdin.close();out=proc.stdout.read();err=proc.stderr.read();code=proc.wait(timeout=1800)
    except Exception:
        # Stop only this UUID-named temporary recovery container, never a customer container.
        subprocess.run(prefix+[shlex.join(['sudo','-n','docker','rm','-f',name])],capture_output=True,timeout=60)
        raise
    if code:raise RuntimeError('Isolated restore failed: '+err.decode(errors='replace')[-1000:])
    result=json.loads(out)
    result.update({'utc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'group':group,
                   'offserver_snapshot_id':backup['snapshot_id'],'network':'none','filesystem':'temporary noexec tmpfs',
                   'customer_volumes_mounted':False,'server_archive_created':False,'temporary_container_removed_automatically':True})
    (E/f'2026-12-09-cleanup-B-{group}-posix-restore.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
    backup['posix_runtime_restore_tested']=True;backup['note']='Exact filesystem recovery only; restored application code was not executed'
    backup_path.write_text(json.dumps(backup,indent=2),encoding='utf-8')
    print(json.dumps(result,indent=2))


if __name__=='__main__':main('dependencies')
