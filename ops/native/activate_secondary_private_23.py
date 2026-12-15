"""Activate only reviewed private enrollment after fresh independent owner proof/backup."""
from pathlib import Path
import datetime, hashlib, json, re, subprocess, tarfile, sys
from remote import run, SSH
from capture_other_services_241 import capture

root=Path(__file__).resolve().parents[2]
receipt=root/'build/recovery/secondary23-private-activation.json'
assert not receipt.exists(), 'Private activation receipt exists; inspect instead of repeating'
assert sys.argv[1:] in ([],['--resume-reviewed-migration'])
resume=bool(sys.argv[1:])
proof=json.loads((root/'build/recovery/provider-secondary23-latest.json').read_text())
backup=json.loads((root/'build/recovery/backup-secondary23-latest.json').read_text())
assert proof['result']=='verified' and proof['scope']=='manager-secondary-enrollment-only'
assert backup['result']=='pass' and backup['production_writes'] is False
sha=subprocess.check_output(['git','rev-parse','HEAD'],cwd=root,text=True).strip()
baseline_revision='46fa03d3b67ad93f632eb6bc12a28873b86bba3c'
names=subprocess.check_output(['git','ls-tree','-r','--name-only',baseline_revision,'backend/src'],cwd=root,text=True).splitlines()
baseline={Path(n).name:hashlib.sha256(subprocess.check_output(['git','show',baseline_revision+':'+n],cwd=root).replace(b'\r\n',b'\n')).hexdigest() for n in names if n.endswith('.mjs')}
files=[root/'backend/package.json',root/'backend/package-lock.json',*sorted((root/'backend/src').glob('*.mjs')),root/'backend/tools/issue-manager-secondary-grant.mjs',root/'backend/sql/20261215-manager-secondary.sql']
private_web=['manager-private-setup.html','manager-private-setup.mjs','manager-secondary.mjs']
files += [root/'backend/web'/n for n in private_web]
manifest={p.relative_to(root).as_posix():hashlib.sha256(p.read_bytes()).hexdigest() for p in files}
for p in files:
 assert p.suffix in ('.mjs','.json','.sql','.html') and p.name!='.env'
 assert not any(re.search(x,p.read_bytes()) for x in [rb'-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----',rb'\bgithub_pat_[A-Za-z0-9_]{30,}',rb'\bgh[pousr]_[A-Za-z0-9]{25,}',rb'postgres(?:ql)?://[^/\s:]+:[^@\s]+@'])
archive=root/'build/recovery'/('secondary23-private-'+sha+'.tar.gz')
if not resume:
 with tarfile.open(archive,'w:gz') as t:
  for p in files:t.add(p,arcname=p.relative_to(root).as_posix(),recursive=False)
else:assert archive.is_file(),'Original reviewed archive must be retained'
archive_sha=hashlib.sha256(archive.read_bytes()).hexdigest()
if not resume:
 snapshot=capture();(root/'build/recovery/secondary23-private-services-before.json').write_text(json.dumps(snapshot,indent=2))
remote='/home/codexdeploy/secondary23-private-'+sha+'.tar.gz'
if not resume:
 with archive.open('rb') as f:subprocess.run(SSH+['umask 077; test ! -e '+remote+' && cat > '+remote],stdin=f,check=True,timeout=90)
script=r'''
set -eu
test "$(hostname -s)" = vmi2995128
sudo -n python3 - <<'PY'
from pathlib import Path
import subprocess,json,hashlib,tarfile,datetime,os,time
os.umask(0o077)
proof=PROOF
backup=BACKUP
sha=SOURCE_SHA
manifest=SOURCE_MANIFEST
baseline=BASELINE
archive=Path(REMOTE_ARCHIVE)
web_names=WEB_NAMES
resume=RESUME
policy_hash=POLICY_HASH
now=datetime.datetime.now(datetime.timezone.utc)
assert proof['method']=='dual-static-password-v2' and proof['scope']=='manager-secondary-enrollment-only'
assert proof['targetIp']=='157.173.109.255' and proof['targetHost']=='vmi2995128'
facts=proof['facts'];response=facts['response']
assert facts['trustedOrigin'] and facts['secureContext'] and facts['targetIpVisible'] and facts['targetHostVisible']
assert not facts['loginFormVisible'] and not facts['captchaVisible']
assert response['observed'] and response['status']==200 and response['trustedOrigin'] and response['targetIp'] and response['targetHost']
assert 0<=(now-datetime.datetime.fromisoformat(proof['verified_at'].replace('Z','+00:00'))).total_seconds()<600,'Fresh provider proof required'
def cmd(args,**kw):
 p=subprocess.run(args,stdout=subprocess.PIPE,stderr=subprocess.PIPE,**kw)
 assert p.returncode==0,'Scoped private activation command failed'
 return p.stdout
db='jahannet_initial_20261211_153243'
def pg(sql):return cmd(['sudo','-n','-u','postgres','psql','-XqAt','-v','ON_ERROR_STOP=1','-d',db],input=sql,text=True).strip()
dest=Path(backup['backup_directory']);assert dest.parent==Path('/opt/netplus/native-private')
assert hashlib.file_digest((dest/'manifest.json').open('rb'),'sha256').hexdigest()==backup['manifest_sha256']
evidence=json.loads((dest/'manifest.json').read_text())
assert evidence['restore']=='pass' and evidence['production_writes'] is False
age=(now-datetime.datetime.strptime(evidence['utc'],'%Y%m%dT%H%M%SZ').replace(tzinfo=datetime.timezone.utc)).total_seconds()
assert 0<=age<3600,'Fresh verified backup required'
assert hashlib.file_digest((dest/'database.dump').open('rb'),'sha256').hexdigest()==evidence['files']['database.dump']['sha256']
current=Path(cmd(['systemctl','show','-p','WorkingDirectory','--value','jahannet-api.service'],text=True).strip()).resolve()
assert str(current)=='/opt/netplus/releases/v241-46fa03d3b67ad93f632eb6bc12a28873b86bba3c/backend'
assert {p.name:hashlib.sha256(p.read_bytes().replace(b'\r\n',b'\n')).hexdigest() for p in (current/'src').glob('*.mjs')}==baseline,'Live API drift; stop'
assert pg("SELECT to_regclass('jahannet_native.manager_auth_policy') IS NULL")==('f' if resume else 't'),'Unexpected migration state; inspect'
if resume:assert pg("SELECT owner_review_sha256 FROM jahannet_native.manager_auth_policy WHERE NOT enforce_secondary")==policy_hash
web=Path('/opt/netplus/releases/web241-024d019d7737c18c0848755a8b41cf218579162c')
nginx=Path('/etc/nginx/sites-enabled/netplus.novatechsoft.com').resolve()
nginx_hash=hashlib.sha256(nginx.read_bytes()).hexdigest()
assert nginx.read_text().count(str(web))==1 and web.is_dir()
assert all(not (web/n).exists() for n in web_names),'Private asset exists; inspect instead of overwriting'
protected_tables=[x for x in evidence['table_fingerprint'] if x['schema']=='public' or (x['schema']=='auth' and x['table'] in ('users','mfa_factors')) or (x['schema']=='jahannet_native' and x['table']=='manager_passkeys')]
def protected():
 result={}
 for old in protected_tables:
  s,t=old['schema'],old['table'];assert all(c.isalnum() or c=='_' for c in s+t)
  q="""SELECT json_build_object('rows',count(*),'sha256',encode(sha256(convert_to(coalesce(string_agg(row_to_json(r)::text,E'\n' ORDER BY row_to_json(r)::text COLLATE "C"),''),'UTF8')),'hex')) FROM """+'"'+s+'"."'+t+'" r'
  result[s+'.'+t]=json.loads(pg("SET TIME ZONE 'UTC';"+q))
 return result
before=protected()
assert all(before[x['schema']+'.'+x['table']]=={'rows':x['rows'],'sha256':x['sha256']} for x in protected_tables),'Protected data changed since backup; stop'
assert hashlib.file_digest(archive.open('rb'),'sha256').hexdigest()==ARCHIVE_SHA
release=Path('/opt/netplus/releases')/('secondary23-private-'+sha)
if not resume:
 assert not release.exists(),'Candidate exists; inspect before retry'
 release.mkdir(mode=0o755)
 with tarfile.open(archive) as t:
  for item in t.getmembers():assert item.isfile() and item.name in manifest and '..' not in Path(item.name).parts
  t.extractall(release,filter='data')
else:assert release.is_dir(),'Original candidate missing'
for name,digest in manifest.items():assert hashlib.file_digest((release/name).open('rb'),'sha256').hexdigest()==digest
for p in [release,*release.rglob('*')]:p.chmod(0o755 if p.is_dir() else 0o644)
assert (current/'package-lock.json').read_bytes().replace(b'\r\n',b'\n')==(release/'backend/package-lock.json').read_bytes().replace(b'\r\n',b'\n')
if not resume:(release/'backend/node_modules').symlink_to(current/'node_modules')
else:assert (release/'backend/node_modules').resolve()==(current/'node_modules').resolve()
for p in (release/'backend/src').glob('*.mjs'):cmd(['node','--check',str(p)])
dropin=Path('/etc/systemd/system/jahannet-api.service.d/zzzz-secondary23-private.conf')
assert not dropin.exists()
if not resume:(dest/'secondary23-private-before.json').write_text(json.dumps({'current':str(current),'protected':before,'privateWeb':web_names,'nginxSha256':nginx_hash,'sourceManifest':manifest},indent=2))
else:
 prior=json.loads((dest/'secondary23-private-before.json').read_text())
 assert prior['protected']==before and prior['sourceManifest']==manifest and prior['nginxSha256']==nginx_hash
if not resume:pg("SET jahannet.manager_secondary_migration='owner-approved-v2';SET jahannet.manager_secondary_review_sha256='"+policy_hash+"';\n"+(release/'backend/sql/20261215-manager-secondary.sql').read_text())
assert pg('SELECT enforce_secondary FROM jahannet_native.manager_auth_policy')=='f'
assert protected()==before,'Protected data changed after additive migration; inspect'
active=False
try:
 dropin.write_text('[Service]\nWorkingDirectory='+str(release/'backend')+'\nExecStart=\nExecStart=/usr/bin/node --max-old-space-size=128 '+str(release/'backend/src/server.mjs')+'\nEnvironment=JAHANNET_MANAGER_SECONDARY_ENROLLMENT=enabled\nEnvironment=JAHANNET_RELEASE_SHA='+sha+'\n')
 cmd(['systemctl','daemon-reload']);cmd(['systemctl','restart','jahannet-api.service'])
 for _ in range(30):
  try:
   version=json.loads(cmd(['curl','-fsS','--max-time','3','http://127.0.0.1:18185/api/version'],text=True))
   if version['revision']==sha:break
  except Exception:pass
  time.sleep(.5)
 else:raise RuntimeError('Private candidate health did not pass')
 policy=json.loads(cmd(['curl','-fsS','--max-time','5','http://127.0.0.1:18185/api/manager-auth-policy'],text=True))
 assert policy['policy']=='password-totp-v1','Public policy must remain unchanged pending acceptance'
 for n in web_names:
  with (web/n).open('xb') as f:f.write((release/'backend/web'/n).read_bytes())
  (web/n).chmod(0o644)
 for n in web_names:
  body=cmd(['curl','-fsS','--max-time','10','--resolve','netplus.novatechsoft.com:443:127.0.0.1','https://netplus.novatechsoft.com/'+n])
  assert hashlib.sha256(body).hexdigest()==manifest['backend/web/'+n]
 assert hashlib.sha256(nginx.read_bytes()).hexdigest()==nginx_hash,'Nginx must not change'
 assert protected()==before,'Protected data changed during private activation; inspect'
 active=True
 result={'result':'private_enrollment_ready','sourceRevision':sha,'release':str(release),'backup':str(dest),'backupManifestSha256':backup['manifest_sha256'],'ownerIdentityVerified':True,'publicPolicyPreserved':True,'enforceSecondary':False,'protectedDataUnchanged':True,'nginxUnchanged':True,'privateForm':'https://netplus.novatechsoft.com/manager-private-setup.html','onlyRestartedService':'jahannet-api.service','rollbackDropin':str(dropin)}
 (dest/'secondary23-private-activation.json').write_text(json.dumps(result,indent=2));print(json.dumps(result))
finally:
 if not active and dropin.exists():
  dropin.rename(dest/('failed-secondary23-private-dropin-'+str(time.time_ns())+'.conf'))
  cmd(['systemctl','daemon-reload']);cmd(['systemctl','restart','jahannet-api.service'])
PY
'''
values={'PROOF':proof,'BACKUP':backup,'SOURCE_SHA':sha,'SOURCE_MANIFEST':manifest,'BASELINE':baseline,'REMOTE_ARCHIVE':remote,'ARCHIVE_SHA':archive_sha,'WEB_NAMES':private_web,'RESUME':resume,'POLICY_HASH':hashlib.sha256((root/'docs/MANAGER-DUAL-PASSWORD-POLICY-20261215.fa.md').read_bytes()).hexdigest()}
for key,value in values.items():script=re.sub(r'\b'+key+r'\b',lambda _:repr(value),script)
try:result=run(script,capture=True,timeout=240)
except subprocess.CalledProcessError as e:
 text=(e.stderr or b'').decode(errors='replace');message=next((x for x in reversed(text.splitlines()) if x.startswith(('AssertionError:','RuntimeError:'))),'Private activation failed; inspect retained state; do not retry blindly')
 raise SystemExit(message) from None
value=json.loads(result.stdout);receipt.write_text(json.dumps(value,indent=2));print(json.dumps(value))
