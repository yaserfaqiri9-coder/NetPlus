"""Publish the exact CI-signed APK only after physical and isolated update acceptance."""
from pathlib import Path
import subprocess,json,hashlib,sys,re
from remote import SSH,run
root=Path(__file__).resolve().parents[2]
assert len(sys.argv)==2 and re.fullmatch('[0-9]{8,15}',sys.argv[1]),'Supply the successful exact-artifact upgrade run'
upgrade_run=sys.argv[1]
def api(path):return json.loads(subprocess.check_output(['gh','api','repos/alijoo00110011/netplus-release/'+path],text=True))
assert api('')['private'] is True
sign_jobs=api('actions/runs/49517597491/jobs')['jobs']
assert next(x for x in sign_jobs if x['name']=='signed-apk')['conclusion']=='success'
upgrade=api('actions/runs/'+upgrade_run)
assert upgrade['conclusion']=='success' and upgrade['head_branch']=='codex/jahannet-2.4.1-v22-20261215' and upgrade['name']=='JahanNet 2.4.1 exact artifact update acceptance'
acceptance=json.loads((root/'build/recovery/owner-totp-acceptance-241.json').read_text())
assert acceptance['result']=='pass' and acceptance['method']=='password-totp-v1' and acceptance['ownerConfirmedLogin'] is True and acceptance['serverVerifiedFreshTotp'] is True,'Owner TOTP acceptance required before public APK publication'
activation=json.loads((root/'build/recovery/activation-241.json').read_text())
assert activation['result']=='published' and activation['financial_data_unchanged'] and activation['mfa_gate_unchanged'] and activation['storage']['missingReferencedFiles']==0 and activation['storage']['filesDeleted']==0
device=json.loads((root/'build/recovery/device-upgrade-241.json').read_text())
assert device['result']=='pass' and device['sameUid'] and device['sameFirstInstallTime'] and device['matchingPermanentSigner'] and device['launch']=='ok' and not device['uninstallOrClearData']
apk=root/'delivery/official-release-2.4.1/JahanNet-2.4.1.apk'
digest=hashlib.sha256(apk.read_bytes()).hexdigest()
assert digest==device['apkSha256']=='fab327e842fc1987218dd5bdd028a12a35a8dd9db7a371c9b5d33d9de9828e75'
remote='/home/codexdeploy/JahanNet-2.4.1-'+digest[:12]+'.apk'
with apk.open('rb') as f:subprocess.run(SSH+['umask 077; cat > '+remote],stdin=f,check=True,timeout=90)
script=r"""
set -eu
[ "$(hostname)" = vmi2995128 ]
sudo -n python3 - <<'PY'
from pathlib import Path
import subprocess,json,hashlib,os,shutil
source=Path(REMOTE_APK)
expected=APK_HASH
backup=Path(BACKUP_DIR)
revision=ACTIVE_REVISION
def sha(p):return hashlib.file_digest(p.open('rb'),'sha256').hexdigest()
assert source.is_file() and not source.is_symlink() and sha(source)==expected
def public(path):
 p=subprocess.run(['curl','-fsS','--connect-timeout','5','--max-time','40','--resolve','netplus.novatechsoft.com:443:127.0.0.1','https://netplus.novatechsoft.com/'+path],capture_output=True)
 assert p.returncode==0,'HTTPS verification failed'
 return p.stdout
assert json.loads(public('api/version'))=={'version':'2.4.1','revision':revision}
live=Path('/opt/netplus/distribution/public/JahanNet-release.apk')
assert live.is_file() and not live.is_symlink()
old='3039560beb9a68bc97c7f302963f296b88ed072a10b650e672579162e693d424'
assert sha(live)==old,'Public artifact changed; stop'
rollback=backup/'previous-official-2.4.0.apk'
if not rollback.exists():shutil.copy2(live,rollback);rollback.chmod(0o600)
assert sha(rollback)==old
next_file=live.with_name('.JahanNet-release-'+expected[:12]+'.next')
assert not next_file.exists()
with source.open('rb') as incoming,next_file.open('xb') as out:
 shutil.copyfileobj(incoming,out);out.flush();os.fsync(out.fileno())
next_file.chmod(0o644);assert sha(next_file)==expected
published=False
try:
 os.replace(next_file,live)
 fd=os.open(str(live.parent),os.O_DIRECTORY)
 try:os.fsync(fd)
 finally:os.close(fd)
 assert hashlib.sha256(public('downloads/JahanNet-release.apk')).hexdigest()==expected,'Public APK differs'
 published=True
 result={'result':'published','versionName':'2.4.1','versionCode':22,'package':'com.aistudio.arianagame.k7m2px','apkSha256':expected,'bytes':live.stat().st_size,'signingCertificateSha256':'4e04b6a20893d9ed7c2e0cf2ccca4cacd4e4c66ea1f6869dbcfc6104bc792847','ciSignedRun':49517597491,'ciExactUpgradeRun':UPGRADE_RUN,'physicalUpgradeVerified':True,'backupPreviousApkVerified':True,'url':'https://netplus.novatechsoft.com/downloads/JahanNet-release.apk'}
 (backup/'apk-publication-241.json').write_text(json.dumps(result,indent=2));print(json.dumps(result))
finally:
 if not published:
  recovery=live.with_name('.JahanNet-rollback.next');shutil.copy2(rollback,recovery);recovery.chmod(0o644);os.replace(recovery,live)
 next_file.unlink(missing_ok=True);source.unlink(missing_ok=True)
PY
"""
for key,value in {'REMOTE_APK':remote,'APK_HASH':digest,'BACKUP_DIR':activation['backup'],'ACTIVE_REVISION':activation['revision'],'UPGRADE_RUN':int(upgrade_run)}.items():script=script.replace(key,repr(value))
try:result=run(script,capture=True,timeout=120)
except subprocess.CalledProcessError as error:
 print((error.stderr or b'').decode('utf-8',errors='replace')[-1200:]);raise SystemExit(error.returncode) from None
(root/'build/recovery/apk-publication-241.json').write_bytes(result.stdout)
print(result.stdout.decode().strip())
