"""Publish the exact CI-signed APK only after physical and isolated update acceptance."""
from pathlib import Path
import subprocess,json,hashlib,sys,re,shlex
from remote import SSH,run
root=Path(__file__).resolve().parents[2]
assert len(sys.argv)==2 and re.fullmatch('[0-9]{8,15}',sys.argv[1]),'Supply the successful exact-artifact upgrade run'
upgrade_run=sys.argv[1]
def api(path):return json.loads(subprocess.check_output(['gh','api',('repos/alijoo00110011/netplus-release/'+path).rstrip('/')],text=True))
assert api('')['private'] is True
sign_jobs=api('actions/runs/49517597491/jobs')['jobs']
assert next(x for x in sign_jobs if x['name']=='signed-apk')['conclusion']=='success'
upgrade=api('actions/runs/'+upgrade_run)
assert upgrade['conclusion']=='success' and upgrade['head_branch']=='codex/jahannet-2.4.1-v22-20261215' and upgrade['name']=='JahanNet 2.4.1 exact artifact update acceptance'
acceptance=json.loads((root/'build/recovery/owner-totp-acceptance-241.json').read_text())
assert acceptance['result']=='pass' and acceptance['method']=='password-totp-v1' and acceptance['ownerConfirmedLogin'] is True and acceptance['serverVerifiedFreshTotp'] is True,'Owner TOTP acceptance required before public APK publication'
fresh=json.loads((root/'build/recovery/backup-owner-totp-241.json').read_text())
assert fresh['result']=='pass' and fresh['tables_verified']>=86 and fresh['production_writes'] is False
subprocess.run([sys.executable,str(root/'ops/native/verify_other_services_241.py')],cwd=root,check=True)
infrastructure=json.loads((root/'build/recovery/other-services-latest-241.json').read_text())
assert infrastructure['result']=='pass' and infrastructure['sameBoot'] and not infrastructure['changedOtherServices'] and not infrastructure['changedConfigurationFiles'] and not infrastructure['newFailedServices']
grant=json.loads((root/'build/recovery/owner-grant-241.json').read_text())
assert grant['result']=='issued' and grant['ownerProofVerified'] and grant['financialAndOtherProtectedDataUnchanged']
activation=json.loads((root/'build/recovery/activation-241.json').read_text())
assert activation['result']=='published' and activation['financial_data_unchanged'] and activation['mfa_gate_unchanged'] and activation['storage']['missingReferencedFiles']==0 and activation['storage']['filesDeleted']==0
device=json.loads((root/'build/recovery/device-upgrade-241.json').read_text())
assert device['result']=='pass' and device['sameUid'] and device['sameFirstInstallTime'] and device['matchingPermanentSigner'] and device['launch']=='ok' and not device['uninstallOrClearData']
apk=root/'delivery/official-release-2.4.1/JahanNet-2.4.1.apk'
digest=hashlib.sha256(apk.read_bytes()).hexdigest()
assert digest==device['apkSha256']=='fab327e842fc1987218dd5bdd028a12a35a8dd9db7a371c9b5d33d9de9828e75'
remote='/opt/netplus/distribution/incoming-private/JahanNet-2.4.1-'+digest+'.apk'
upload="from pathlib import Path; import os,stat,sys,shutil; os.umask(0o077); p=Path("+repr(remote)+"); p.parent.mkdir(mode=0o700,exist_ok=True); s=p.parent.stat(); assert s.st_uid==0 and stat.S_IMODE(s.st_mode)==0o700; f=p.open('xb'); shutil.copyfileobj(sys.stdin.buffer,f); f.flush(); os.fsync(f.fileno()); f.close()"
with apk.open('rb') as f:subprocess.run(SSH+['sudo -n python3 -c '+shlex.quote(upload)],stdin=f,check=True,timeout=90)
script=r"""
set -eu
[ "$(hostname)" = vmi2995128 ]
sudo -n python3 - <<'PY'
from pathlib import Path
import subprocess,json,hashlib,os,shutil,datetime
source=Path(REMOTE_APK)
expected=APK_HASH
backup=Path(BACKUP_DIR)
revision=ACTIVE_REVISION
backup_hash=FRESH_BACKUP_HASH
assert hashlib.file_digest((backup/'manifest.json').open('rb'),'sha256').hexdigest()==backup_hash
backup_evidence=json.loads((backup/'manifest.json').read_text())
assert backup_evidence['restore']=='pass' and backup_evidence['production_writes'] is False
now=datetime.datetime.now(datetime.timezone.utc)
assert 0<=(now-datetime.datetime.strptime(backup_evidence['utc'],'%Y%m%dT%H%M%SZ').replace(tzinfo=datetime.timezone.utc)).total_seconds()<3600,'Fresh verified backup required'
receipt_path=Path(GRANT_RECEIPT)
assert receipt_path.parent.parent==Path('/opt/netplus') and receipt_path.parent.name.startswith('manager-recovery-private-241-')
receipt=json.loads(receipt_path.read_text())
assert receipt['result']=='issued' and receipt['ownerProofVerified'] and receipt['financialAndOtherProtectedDataUnchanged']
user='df3f392f-36e7-4fe7-bd4b-a92eb399e035'
assert receipt['user_id']==user
issued=datetime.datetime.fromisoformat(receipt['issued_at']).isoformat()
def pg(sql):
 p=subprocess.run(['sudo','-n','-u','postgres','psql','-XqAt','-v','ON_ERROR_STOP=1','-d','jahannet_initial_20261211_153243'],input="BEGIN READ ONLY; SET LOCAL statement_timeout='5s'; SET LOCAL TIME ZONE 'UTC';"+sql+";COMMIT;",text=True,capture_output=True)
 assert p.returncode==0,'Read-only release acceptance verification failed'
 return p.stdout.strip()
assert pg("SELECT EXISTS(SELECT 1 FROM jahannet_native.manager_code_audit WHERE user_id='"+user+"' AND event='recovery_completed' AND created_at>='"+issued+"') AND EXISTS(SELECT 1 FROM jahannet_native.manager_code_audit WHERE user_id='"+user+"' AND event='totp_login_verified' AND created_at>='"+issued+"' AND created_at>now()-interval '15 minutes')")=='t','Real owner recovery and subsequent TOTP login required'
assert pg("SELECT EXISTS(SELECT 1 FROM auth.sessions s JOIN jahannet_native.sessions n ON n.id=s.id JOIN auth.mfa_factors f ON f.id=s.factor_id WHERE s.user_id='"+user+"' AND s.not_after>now() AND n.access_expires>now() AND n.aal='aal2' AND n.amr @> '[{\"method\":\"password\"},{\"method\":\"totp\"}]'::jsonb AND f.user_id=s.user_id AND f.status='verified' AND f.secret LIKE 'totp:v1:%')")=='t'
for table in ('wallets','ledger_transactions','orders'):
 actual=json.loads(pg('''SELECT json_build_object('rows',count(*),'sha256',encode(sha256(convert_to(coalesce(string_agg(row_to_json(r)::text,E'\n' ORDER BY row_to_json(r)::text COLLATE "C"),''),'UTF8')),'hex')) FROM public.'''+table+" r"))
 prior=next(x for x in backup_evidence['table_fingerprint'] if x['schema']=='public' and x['table']==table)
 assert actual['rows']==prior['rows'] and actual['sha256']==prior['sha256'],'Financial data changed since backup; publication stopped'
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
 # Retain this JahanNet-only incoming copy and any failed candidate; no file cleanup.
PY
"""
for key,value in {'REMOTE_APK':remote,'APK_HASH':digest,'BACKUP_DIR':fresh['backup_directory'],'ACTIVE_REVISION':activation['revision'],'UPGRADE_RUN':int(upgrade_run),'FRESH_BACKUP_HASH':fresh['manifest_sha256'],'GRANT_RECEIPT':str(Path(grant['privateGrantPath']).with_name('receipt.json')).replace('\\','/')}.items():script=script.replace(key,repr(value))
try:result=run(script,capture=True,timeout=120)
except subprocess.CalledProcessError as error:
 print((error.stderr or b'').decode('utf-8',errors='replace')[-1200:]);raise SystemExit(error.returncode) from None
(root/'build/recovery/apk-publication-241.json').write_bytes(result.stdout)
print(result.stdout.decode().strip())
subprocess.run([sys.executable,str(root/'ops/native/verify_other_services_241.py')],cwd=root,check=True)
