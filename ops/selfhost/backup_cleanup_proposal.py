"""Stream exact reviewed cleanup files to encrypted OFF-SERVER storage.

No deletion or production restore. Restore testing reads the tar payload on Windows.
Credentials are supplied only through the existing private password file.
"""
import argparse
import datetime
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
import tarfile

EVIDENCE = Path(__file__).resolve().parent / 'evidence'
DEST = Path('F:/NetPlusBackups/server-cleanup-20261209')
MANIFEST = EVIDENCE / '2026-12-09-cleanup-proposed-A.json'
RESTIC = Path('F:/NetPlusBackups/restic.exe')
PASSWORD_FILE = Path('F:/NetPlusBackups/restic-password')


def call(args):
    p = subprocess.run(args, capture_output=True, text=True, timeout=600)
    if p.returncode:
        raise RuntimeError(f'{Path(str(args[0])).name} failed: {p.stderr[:500]}')
    return p.stdout


def main(manifest_path=MANIFEST, destination=DEST, compressed=False):
    manifest = json.loads(manifest_path.read_text(encoding='utf-8'))
    if not 1 <= len(manifest['files']) <= 120 or any(x['links'] != 1 for x in manifest['files']):
        raise RuntimeError('Unexpected proposal; manual review required')
    for x in manifest['files']:
        if not x['path'].startswith(('/var/lib/snapd/cache/', '/root/alshifa-coordinated-', '/usr/local/lsws/logs/error.log.')):
            raise RuntimeError('Path outside reviewed cleanup proposal scope')
    if shutil.disk_usage(destination.parent).free < 4 * sum(x['apparent_bytes'] for x in manifest['files']) + 2*1024**3:
        raise RuntimeError('Insufficient off-server free space')
    destination.mkdir(exist_ok=True)
    repo = destination / 'encrypted-repository'
    common = [str(RESTIC), '--repo', str(repo), '--password-file', str(PASSWORD_FILE)]
    if not (repo/'config').exists():
        call(common + ['init'])
    remote = '''import json,os,hashlib,subprocess,sys,stat
data=json.loads(DATA)
if os.uname().nodename!='vmi2995128':raise SystemExit('Wrong host')
def validate():
 for x in data:
  s=os.lstat(x['path'])
  if not stat.S_ISREG(s.st_mode) or s.st_nlink!=1 or s.st_ino!=x['inode'] or s.st_dev!=x['device'] or s.st_size!=x['apparent_bytes']:raise SystemExit('Source metadata changed')
  with open(x['path'],'rb') as h:digest=hashlib.file_digest(h,'sha256').hexdigest()
  if digest!=x['sha256']:raise SystemExit('Source hash changed')
  if x.get('retained_copy'):
   with open(x['retained_copy'],'rb') as h:keep=hashlib.file_digest(h,'sha256').hexdigest()
   if keep!=digest:raise SystemExit('Retained copy mismatch')
validate()
p=subprocess.run(['tar','--create','--file=-','--format=pax','--numeric-owner','--no-recursion']+COMPRESSION+['-C','/','--']+[x['path'].lstrip('/') for x in data])
if p.returncode:raise SystemExit(p.returncode)
validate()
'''.replace('DATA', repr(json.dumps(manifest['files']))).replace('COMPRESSION', repr(['--gzip'] if compressed else []))
    ssh = ['ssh', '-4', '-o', 'BatchMode=yes', '-o', 'StrictHostKeyChecking=yes',
           '-o', 'IPQoS=none', '-o', 'ConnectTimeout=20', '-i',
           str(Path.home()/'.ssh/codex_contabo_deploy'), 'codexdeploy@157.173.109.255',
           'sudo -n nice -n 19 ionice -c 3 python3 -']
    archive_name='selected-files.tar.gz' if compressed else 'selected-files.tar'
    source = subprocess.Popen(ssh, stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    source.stdin.write(remote.encode())
    source.stdin.close()
    backup = subprocess.Popen(common+['backup','--stdin','--stdin-filename',archive_name,
                                      '--tag','novatech-cleanup-preapproval','--json'],
                              stdin=source.stdout, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    source.stdout.close()
    out, err = backup.communicate(timeout=3600)
    source_error = source.stderr.read()
    code = source.wait(timeout=60)
    if code or backup.returncode:
        raise RuntimeError('Encrypted stream backup failed; source remains untouched: '+
                           (source_error+err).decode(errors='replace')[:500])
    summary = next(json.loads(line) for line in out.decode().splitlines()
                   if json.loads(line).get('message_type')=='summary')
    checked = call(common+['check','--read-data'])
    snaps=json.loads(call(common+['snapshots','--json']))
    snap=next(s for s in snaps if s['id'].startswith(summary['snapshot_id']))
    restore = destination / ('restore-validation-'+snap['short_id'])
    if restore.exists():
        raise RuntimeError('Use a new empty isolated restore directory')
    call(common+['restore',snap['id'],'--target',str(restore),'--verify'])
    archive=restore/archive_name
    expected={x['path'].lstrip('/'):x for x in manifest['files']}
    verified=[]
    with tarfile.open(archive,mode='r:*') as tar:
        members=tar.getmembers()
        if {m.name for m in members} != set(expected) or len(members)!=len(expected):
            raise RuntimeError('Unexpected restore member set')
        for member in members:
            x=expected[member.name]
            if not member.isfile() or member.size!=x['apparent_bytes']:
                raise RuntimeError('Restore type/size mismatch')
            target=restore/'restored-files'/member.name
            target.parent.mkdir(parents=True,exist_ok=True)
            with tar.extractfile(member) as h, target.open('xb') as dest:
                shutil.copyfileobj(h,dest)
            with target.open('rb') as h:digest=hashlib.file_digest(h,'sha256').hexdigest()
            if digest!=x['sha256']:
                raise RuntimeError('Restored content mismatch')
            verified.append({'path':x['path'],'sha256':digest,'size':member.size,
                             'mode':oct(member.mode),'uid':member.uid,'gid':member.gid})
    # The restored payload is retained under the existing restrictive Windows ACL.
    # Nothing is restored onto production, and no server file is deleted.
    result={'checked_utc':datetime.datetime.now(datetime.timezone.utc).isoformat(),
            'offserver_repository':str(repo),'snapshot_id':snap['id'],
            'restic_full_read_check_passed':'no errors were found' in checked,
            'restic_restore_verify_passed':True,'restored_payload':str(archive),
            'restored_archive_sha256':hashlib.file_digest(archive.open('rb'),'sha256').hexdigest(),
            'exact_file_hashes_verified':verified,'production_restore_performed':False,
            'server_archive_created':False,'deletion_performed':False}
    if not result['restic_full_read_check_passed']:
        raise RuntimeError('Missing successful full repository verification')
    manifest['backup_restore_verified']=True
    manifest['backup_snapshot_id']=snap['id']
    manifest_path.write_text(json.dumps(manifest,indent=2),encoding='utf-8')
    (destination/'proposal-manifest.json').write_text(json.dumps(manifest,indent=2),encoding='utf-8')
    evidence_name='2026-12-09-cleanup-logs-offsite-restore.json' if compressed else '2026-12-09-cleanup-offsite-restore.json'
    (EVIDENCE/evidence_name).write_text(json.dumps(result,indent=2),encoding='utf-8')
    (destination/'restore-evidence.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
    print(json.dumps({k:v for k,v in result.items() if k!='exact_file_hashes_verified'},indent=2))
    print('Exact restored file hashes verified:',len(verified))


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--logs',action='store_true')
    args=parser.parse_args()
    main(EVIDENCE/'2026-12-09-cleanup-proposed-logs.json',Path('F:/NetPlusBackups/server-cleanup-logs-20261209'),True) if args.logs else main()
