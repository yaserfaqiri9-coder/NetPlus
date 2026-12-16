"""Publish the exact verified v23 APK; owner explicitly deferred physical acceptance."""
from pathlib import Path
import datetime,hashlib,json,re,shlex,subprocess,sys,urllib.request
from remote import run,SSH

ROOT=Path(__file__).resolve().parents[2]
HASH='2fb82d67590e1332e443727475d139b24cea2d77ffed3c0a7a6b9d2a6d903cd2'
OLD='3039560beb9a68bc97c7f302963f296b88ed072a10b650e672579162e693d424'
REV='dba660169a1ad09793eecafda00b72374224562a'
APK=ROOT/'delivery/official-release-2.4.1-v23/JahanNet-2.4.1-v23.apk'
def load(name):return json.loads((ROOT/'build/recovery'/name).read_text(encoding='utf-8'))
verified=load('official-secondary23-verification.json')
owner=load('owner-secondary23-acceptance.json')
backup=load('backup-secondary23-latest.json')
deferred=load('physical-secondary23-owner-deferral.json')
infra=load('secondary23-final-services-after.json')['comparison']
assert deferred['ownerAuthorizedPublicationWithoutPhysicalTest'] and not deferred['physicalTestPerformed']
assert verified['result']=='pass' and verified['apkSha256']==HASH and verified['isolatedExactArtifactUpgrade']=='success'
assert owner['result']=='pass' and owner['ownerConfirmedDashboard'] and owner['serverVerifiedNormalSecondaryLogin'] and owner['method']=='dual-static-password-v2'
assert backup['result']=='pass' and backup['tables_verified']>=93 and backup['restore_retained']
assert infra['result']=='pass' and not infra['changedOtherServices'] and not infra['unexpectedConfigChanges']
assert hashlib.file_digest(APK.open('rb'),'sha256').hexdigest()==HASH
incoming='/opt/netplus/distribution/incoming-private/JahanNet-v23-'+HASH+'.apk'
upload="from pathlib import Path; import sys,os,hashlib; os.umask(0o077); p=Path("+repr(incoming)+"); p.parent.mkdir(mode=0o700,exist_ok=True); data=sys.stdin.buffer.read(); assert hashlib.sha256(data).hexdigest()=="+repr(HASH)+"; assert not p.is_symlink(); assert not p.exists() or p.read_bytes()==data; f=None if p.exists() else p.open('xb'); f is None or (f.write(data),f.flush(),os.fsync(f.fileno()),f.close())"
with APK.open('rb') as f:subprocess.run(SSH+['sudo -n python3 -c '+shlex.quote(upload)],stdin=f,check=True,timeout=120)
script=r'''
set -eu
test "$(hostname -s)" = vmi2995128
sudo -n python3 - <<'PY'
from pathlib import Path
import datetime,hashlib,json,os,shutil,subprocess
expected=EXPECTED
old=OLD_HASH
backup=BACKUP
revision=REVISION
source=Path(INCOMING)
def sha(p):return hashlib.file_digest(p.open('rb'),'sha256').hexdigest()
def cmd(args):
 p=subprocess.run(args,capture_output=True);assert p.returncode==0,'Scoped read-only release verification failed';return p.stdout
def public(path):return cmd(['curl','-fsS','--connect-timeout','5','--max-time','60','--resolve','netplus.novatechsoft.com:443:127.0.0.1','https://netplus.novatechsoft.com/'+path])
assert json.loads(public('api/version'))=={'version':'2.4.1','revision':revision}
assert json.loads(public('api/manager-auth-policy'))=={'policy':'dual-static-password-v2'}
assert json.loads(cmd(['curl','-fsS','http://127.0.0.1:18185/health']))['status']=='ok'
dest=Path(backup['backup_directory']);assert dest.parent==Path('/opt/netplus/native-private')
assert sha(dest/'manifest.json')==backup['manifest_sha256']
b=json.loads((dest/'manifest.json').read_text());assert b['restore']=='pass' and b['production_writes'] is False
age=(datetime.datetime.now(datetime.timezone.utc)-datetime.datetime.strptime(b['utc'],'%Y%m%dT%H%M%SZ').replace(tzinfo=datetime.timezone.utc)).total_seconds()
assert 0<=age<3600,'Fresh verified backup required'
assert sha(dest/'database.dump')==b['files']['database.dump']['sha256']
def pg(sql):
 return cmd(['sudo','-n','-u','postgres','psql','-XqAt','-v','ON_ERROR_STOP=1','-d','jahannet_initial_20261211_153243','-c',"BEGIN READ ONLY; SET LOCAL statement_timeout='5s'; "+sql+'; COMMIT;']).decode().strip()
assert pg("SELECT EXISTS(SELECT 1 FROM jahannet_native.manager_secondary_credentials WHERE user_id='df3f392f-36e7-4fe7-bd4b-a92eb399e035') AND EXISTS(SELECT 1 FROM jahannet_native.manager_secondary_audit WHERE user_id='df3f392f-36e7-4fe7-bd4b-a92eb399e035' AND event='secondary_login_verified' AND created_at>='2026-12-15T16:35:07Z')")=='t'
assert pg("SELECT pg_get_functiondef('arianagame_private.has_manager_auth_methods(jsonb)'::regprocedure) LIKE '%manager_secondary_credentials WHERE user_id::text%'")=='t'
assert sha(source)==expected and not source.is_symlink()
folder=Path('/opt/netplus/distribution/public');assert folder.is_dir() and not folder.is_symlink()
live=folder/'JahanNet-release.apk';versioned=folder/'JahanNet-2.4.1-v23.apk'
assert not live.is_symlink() and sha(live) in (old,expected)
assert sha(folder/'JahanNet-2.4.0.apk')==old
stamp=datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%dT%H%M%SZ')
prior=sorted(Path('/opt/netplus/native-private').glob('apk23-publication-*/previous-stable.apk'))
retained=next((p for p in prior if sha(p)==old),None)
save=retained.parent if retained else Path('/opt/netplus/native-private')/('apk23-publication-'+stamp)
if retained is None:
 save.mkdir(mode=0o700);shutil.copy2(live,save/'previous-stable.apk');(save/'previous-stable.apk').chmod(0o600)
def publish(path,data):
 if path.exists():
  assert not path.is_symlink()
  if path.read_bytes()==data:return
  assert path==live,'Never overwrite another versioned artifact'
 tmp=path.with_name('.'+path.name+'.'+stamp+'.next')
 with tmp.open('xb') as f:f.write(data);f.flush();os.fsync(f.fileno())
 tmp.chmod(0o644);os.replace(tmp,path)
data=source.read_bytes()
publish(versioned,data);publish(live,data)
fd=os.open(str(folder),os.O_DIRECTORY);os.fsync(fd);os.close(fd)
assert hashlib.sha256(public('downloads/'+live.name)).hexdigest()==expected
assert sha(versioned)==expected
assert sha(folder/'JahanNet-2.4.0.apk')==old
result={'result':'published','utc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'versionCode':23,'versionName':'2.4.1','package':'com.aistudio.arianagame.k7m2px','apkSha256':expected,'bytes':len(data),'ciRun':49596754878,'physicalTestPerformed':False,'physicalTestDeferredByOwner':True,'isolatedExactArtifactUpgrade':'pass','databaseWrites':False,'servicesRestarted':False,'previousApkPreserved':True,'backup':backup['backup_directory'],'publicationRecoveryDirectory':str(save),'url':'https://netplus.novatechsoft.com/downloads/JahanNet-release.apk','versionedUrl':'https://netplus.novatechsoft.com/downloads/JahanNet-2.4.1-v23.apk'}
result.pop('versionedUrl')
result['versionedServerFile']=str(versioned)
result['versionedPublicRoute']='not exposed by existing nginx configuration; unchanged'
(save/'receipt.json').write_text(json.dumps(result,indent=2));print(json.dumps(result))
PY
'''
for key,val in {'EXPECTED':HASH,'OLD_HASH':OLD,'BACKUP':backup,'REVISION':REV,'INCOMING':incoming}.items():script=re.sub(r'\b'+key+r'\b',lambda _:repr(val),script)
try:response=run(script,capture=True,timeout=180)
except subprocess.CalledProcessError as e:
 print((e.stderr or b'').decode(errors='replace')[-1200:]);raise SystemExit('Publication stopped; inspect exact public hashes before retry') from None
receipt=json.loads(response.stdout)
(ROOT/'build/recovery/apk-publication-secondary23.json').write_text(json.dumps(receipt,indent=2))
with (ROOT/'PROJECT-CHECKPOINT.md').open('a',encoding='utf-8') as f:f.write('\n## Official APK23 published\n\n- Stable and versioned downloads now serve exact SHA256 '+HASH+'. Previous21 preserved; no DB writes, service restart or unrelated change. Receipt apk-publication-secondary23.json. Physical handset test explicitly deferred by owner; successful isolated exact-artifact upgrade used honestly. Next: independent external download/signature/version verification and final docs/source push.\n')
print(json.dumps(receipt))
