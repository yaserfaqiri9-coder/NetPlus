"""Submit one exact-source v23 build to the existing private signer CI. No local keys."""
from pathlib import Path
import base64,datetime,hashlib,json,re,subprocess,zipfile
root=Path(__file__).resolve().parents[2];work=root/'build/release23-private';work.mkdir(exist_ok=True)
receipt=work/'ci-submission.json';assert not receipt.exists(),'Inspect existing CI submission; never rebuild blindly'
owner=json.loads((root/'build/recovery/owner-secondary23-acceptance.json').read_text())
backup=json.loads((root/'build/recovery/backup-secondary23-latest.json').read_text())
assert owner['result']=='pass' and owner['ownerConfirmedDashboard'] and owner['serverVerifiedNormalSecondaryLogin']
assert owner['method']=='dual-static-password-v2' and backup['result']=='pass' and backup['tables_verified']>=93
repo='alijoo00110011/netplus-release';branch='codex/jahannet-2.4.1-v23-20261215';calls=0
def api(method,path,payload=None):
 global calls
 args=['gh','api','--method',method,('repos/'+repo+'/'+path).rstrip('/')]
 if payload is not None:
  calls+=1;p=work/('request-'+str(calls)+'.json');p.write_text(json.dumps(payload));args+=['--input',str(p)]
 out=subprocess.run(args,capture_output=True,text=True)
 assert out.returncode==0,'Private GitHub operation failed; inspect retained preparation state'
 return json.loads(out.stdout)
assert api('GET','')['private'] is True
key=api('GET','actions/artifacts/16227801966');assert not key['expired']
old=api('GET','actions/artifacts/16866339114');assert not old['expired']
old_digest=old['digest'].removeprefix('sha256:');assert re.fullmatch('[0-9a-f]{64}',old_digest)
sha=subprocess.check_output(['git','rev-parse','HEAD'],cwd=root,text=True).strip()
paths=subprocess.check_output(['git','ls-files','-z'],cwd=root).decode().split('\0')
selected=[p for p in paths if p and (p.startswith(('app/','gradle/')) or p in ['gradlew','gradlew.bat','build.gradle.kts','settings.gradle.kts','gradle.properties','.env.example'])]
assert selected and 'app/build.gradle.kts' in selected
archive=work/'android-source.zip';assert not archive.exists(),'Preserve existing reviewed source archive'
with zipfile.ZipFile(archive,'w',zipfile.ZIP_DEFLATED,compresslevel=6) as z:
 for name in selected:
  p=Path(name);assert not any(x in p.parts for x in ['build','.gradle','.git','node_modules'])
  assert p.suffix.lower() not in ['.jks','.keystore','.p12','.pfx','.pem','.key','.apk','.aab'] and p.name not in ['.env','google-services.json','local.properties']
  data=subprocess.check_output(['git','show',sha+':'+name],cwd=root)
  if p.suffix.lower() in ['.kt','.kts','.xml','.properties','.toml']:
   assert not any(re.search(x,data) for x in [rb'-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----',rb'\bgithub_pat_[A-Za-z0-9_]{30,}',rb'\bgh[pousr]_[A-Za-z0-9]{25,}',rb'postgres(?:ql)?://[^/\s:]+:[^@\s]+@'])
  z.writestr(name,data)
source_hash=hashlib.sha256(archive.read_bytes()).hexdigest()
policy_hash=hashlib.sha256((root/'docs/MANAGER-DUAL-PASSWORD-POLICY-20261215.fa.md').read_bytes()).hexdigest()
old_values={}
for line in (root/'build/release241-private/release-evidence.properties').read_text().splitlines():
 if '=' in line:k,v=line.split('=',1);old_values[k]=v
assert old_values['version_code']=='22' and old_values['customer_data_transition']=='existing_accounts'
values={k:v for k,v in old_values.items() if k not in ['selfhosted_existing_manager_mfa_verified','manager_mfa_basis','owner_review_basis','device_update_acceptance']}
values.update({'format':'ArianaGameReleaseEvidenceV2','manager_auth_policy':'dual-static-password-v2','version_code':'23','version_name':'2.4.1','production_backup_manifest_sha256':backup['manifest_sha256'],'highest_distributed_version_code':'22','owner_approved_non_mfa_manager_policy':'true','independent_owner_identity_verified':'true','manager_two_password_login_verified':'true','manager_auth_policy_review_sha256':policy_hash,'source_revision':sha,'android_source_sha256':source_hash,'validation_report':'docs/RECOVERY-SECONDARY-23-20261215.fa.md','owner_review_basis':'owner_confirmed_real_dashboard_and_server_verified_secondary_login_20261215','manager_unenrolled_legacy_transition_preserved':'true','device_update_acceptance':'pending_exact_signed_v23_artifact_before_publication'})
evidence=work/'release-evidence.properties';evidence.write_text('\n'.join(k+'='+v for k,v in values.items())+'\n',encoding='ascii')
evidence_git_hash=subprocess.check_output(['git','hash-object','--no-filters',str(evidence)],cwd=root,text=True).strip()
template=(root/'build/release241-private/.github/workflows/jahannet-official-v22.yml').read_text()
signed=template.split('  upgrade-acceptance:\n',1)[0].replace('v22','v23').replace("ARIANAGAME_VERSION_CODE: '22'","ARIANAGAME_VERSION_CODE: '23'").replace("versionCode='22'","versionCode='23'")
signed=signed.replace('9afe2a40c8b508902e840c578a0308bda2fa8f575b04ee3f992b707ca157a832',source_hash).replace('8cd6f541908370b97c9010c87a4df32eceb7e206',evidence_git_hash)
signed=signed.replace('git hash-object release-evidence.properties','git hash-object --no-filters release-evidence.properties')
signed=signed.replace('JahanNet-2.4.1.apk','JahanNet-2.4.1-v23.apk')
upgrade=(root/'build/release241-private/.github/workflows/jahannet-upgrade-v22.yml').read_text().split('  upgrade-acceptance:\n',1)[1]
upgrade='    needs: signed-apk\n'+upgrade
upgrade=upgrade.replace('16737234082','16866339114').replace('f3a369dd61c991aa40c9389242a18721be7e3655fa4e7505166271b3bd2cea42',old_digest)
upgrade=upgrade.replace('"49517597491"','"${{ github.run_id }}"').replace('JahanNet-official-2.4.1-v22','JahanNet-official-2.4.1-v23')
upgrade=upgrade.replace('JahanNet-2.4.1.apk','JahanNet-2.4.1-v23.apk')
upgrade=upgrade.replace('          echo "fab327e842fc1987218dd5bdd028a12a35a8dd9db7a371c9b5d33d9de9828e75  $RUNNER_TEMP/new/JahanNet-2.4.1-v23.apk" | sha256sum --check --status\n','          (cd "$RUNNER_TEMP/new" && sha256sum --check --status SHA256SUMS)\n          echo "fab327e842fc1987218dd5bdd028a12a35a8dd9db7a371c9b5d33d9de9828e75  $RUNNER_TEMP/old/JahanNet-2.4.1.apk" | sha256sum --check --status\n')
upgrade=upgrade.replace('versionCode=22','versionCode=23').replace('versionCode=21','versionCode=22').replace('acceptance-241.txt','acceptance-secondary23.txt').replace('isolated-upgrade-2.4.1-v22','isolated-upgrade-2.4.1-v23')
workflow=signed+'  upgrade-acceptance:\n'+upgrade
assert 'versionCode=23' in workflow and 'versionCode=22' in workflow and '49517597491' not in workflow
assert 'ArianaGameReleaseEvidenceV2' in evidence.read_text() and 'selfhosted_existing_manager_mfa_verified' not in evidence.read_text()
wf=work/'jahannet-official-v23.yml';wf.write_text(workflow,encoding='utf-8')
state={'status':'prepared','branch':branch,'sourceRevision':sha,'sourceSha256':source_hash,'evidenceGitHash':evidence_git_hash,'versionCode':23,'ownerAcceptance':True,'freshBackupManifest':backup['manifest_sha256']};(work/'preparation.json').write_text(json.dumps(state,indent=2))
base=api('GET','git/ref/heads/codex/jahannet-2.4.1-v22-20261215')['object']['sha']
base_tree=api('GET','git/commits/'+base)['tree']['sha'];entries=[]
for name,p in [('android-source.zip',archive),('release-evidence.properties',evidence),('.github/workflows/jahannet-official-v23.yml',wf)]:
 blob=api('POST','git/blobs',{'content':base64.b64encode(p.read_bytes()).decode(),'encoding':'base64'})
 entries.append({'path':name,'mode':'100644','type':'blob','sha':blob['sha']})
tree=api('POST','git/trees',{'base_tree':base_tree,'tree':entries})['sha']
commit=api('POST','git/commits',{'message':'Build guarded dual-password Android 2.4.1 v23 and exact v22 upgrade acceptance','tree':tree,'parents':[base]})['sha']
state.update({'status':'commit_prepared','commit':commit});(work/'preparation.json').write_text(json.dumps(state,indent=2))
api('POST','git/refs',{'ref':'refs/heads/'+branch,'sha':commit})
state.update({'status':'submitted','repo':repo,'utc':datetime.datetime.now(datetime.timezone.utc).isoformat()});receipt.write_text(json.dumps(state,indent=2));print(json.dumps(state))
