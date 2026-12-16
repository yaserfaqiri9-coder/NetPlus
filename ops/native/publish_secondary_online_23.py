"""Final JahanNet-only API/web activation after real owner dashboard acceptance."""
from pathlib import Path
import hashlib,json,re,subprocess,tarfile,datetime,sys
from remote import run,SSH
from capture_other_services_241 import capture
root=Path(__file__).resolve().parents[2];out=root/'build/recovery/secondary23-online-activation.json'
assert not out.exists(),'Inspect existing activation instead of repeating'
assert sys.argv[1:] in ([],['--resume-fresh-backup'])
resume=bool(sys.argv[1:])
accept=json.loads((root/'build/recovery/owner-secondary23-acceptance.json').read_text())
test=json.loads((root/'backend/build/optimization/manager-secondary-transition-23.json').read_text())
backup=json.loads((root/'build/recovery/backup-secondary23-latest.json').read_text())
assert accept['result']=='pass' and accept['ownerConfirmedDashboard'] and accept['serverVerifiedNormalSecondaryLogin']
assert test['result']=='pass' and test['checks']==26 and test['enrolledLegacyDenied'] and test['unenrolledLegacyPreserved'] and test['newTotpEnrollmentDenied']
assert backup['result']=='pass' and backup['tables_verified']>=93
sha=subprocess.check_output(['git','rev-parse','HEAD'],cwd=root,text=True).strip();old='7f0786461c35ad97f28f8b0e3a1cffe6ae03e414'
names=subprocess.check_output(['git','ls-tree','-r','--name-only',old,'backend/src'],cwd=root,text=True).splitlines()
baseline={Path(n).name:hashlib.sha256(subprocess.check_output(['git','show',old+':'+n],cwd=root).replace(b'\r\n',b'\n')).hexdigest() for n in names if n.endswith('.mjs')}
web=['index.html','app.js','portal.js'];files=[root/'backend/package.json',root/'backend/package-lock.json',*sorted((root/'backend/src').glob('*.mjs')),root/'backend/sql/20261215-manager-secondary-transition.sql',*[root/'backend/web'/n for n in web]]
manifest={p.relative_to(root).as_posix():hashlib.sha256(p.read_bytes()).hexdigest() for p in files}
archive=root/'build/recovery'/('secondary23-online-'+sha+'.tar.gz')
if not resume:
 assert not archive.exists()
 with tarfile.open(archive,'w:gz') as t:
  for p in files:t.add(p,arcname=p.relative_to(root).as_posix(),recursive=False)
else:assert archive.is_file()
remote='/home/codexdeploy/secondary23-online-'+sha+'.tar.gz'
if not resume:
 before=capture();(root/'build/recovery/secondary23-final-services-before.json').write_text(json.dumps(before,indent=2))
 with archive.open('rb') as f:subprocess.run(SSH+['umask 077; test ! -e '+remote+' && cat > '+remote],stdin=f,check=True,timeout=60)
script=r'''
set -eu
test "$(hostname -s)" = vmi2995128
sudo -n python3 - <<'PY'
from pathlib import Path
import subprocess,hashlib,json,tarfile,datetime,os,shutil,time,urllib.parse
os.umask(0o077)
sha=SOURCE_SHA
manifest=SOURCE_MANIFEST
backup=BACKUP
accept=ACCEPTANCE
archive=Path(ARCHIVE)
baseline=BASELINE
assert accept['result']=='pass' and accept['method']=='dual-static-password-v2' and accept['ownerConfirmedDashboard']
def cmd(args,**kw):
 p=subprocess.run(args,stdout=subprocess.PIPE,stderr=subprocess.PIPE,**kw)
 assert p.returncode==0,'Scoped final activation command failed'
 return p.stdout
db='jahannet_initial_20261211_153243'
def pg(sql):return cmd(['sudo','-n','-u','postgres','psql','-XqAt','-v','ON_ERROR_STOP=1','-d',db],input=sql,text=True).strip()
dest=Path(backup['backup_directory']);assert dest.parent==Path('/opt/netplus/native-private')
assert hashlib.file_digest((dest/'manifest.json').open('rb'),'sha256').hexdigest()==backup['manifest_sha256']
b=json.loads((dest/'manifest.json').read_text());assert b['restore']=='pass' and b['production_writes'] is False
age=(datetime.datetime.now(datetime.timezone.utc)-datetime.datetime.strptime(b['utc'],'%Y%m%dT%H%M%SZ').replace(tzinfo=datetime.timezone.utc)).total_seconds();assert 0<=age<3600
assert hashlib.file_digest((dest/'database.dump').open('rb'),'sha256').hexdigest()==b['files']['database.dump']['sha256']
current=Path(cmd(['systemctl','show','-p','WorkingDirectory','--value','jahannet-api.service'],text=True).strip()).resolve()
assert str(current)=='/opt/netplus/releases/secondary23-private-7f0786461c35ad97f28f8b0e3a1cffe6ae03e414/backend'
assert {p.name:hashlib.sha256(p.read_bytes().replace(b'\r\n',b'\n')).hexdigest() for p in (current/'src').glob('*.mjs')}==baseline
unit=cmd(['systemctl','cat','jahannet-api.service'],text=True);targets=[]
for line in unit.splitlines():
 if line.startswith('EnvironmentFile='):
  for item in Path(line.partition('=')[2].strip().lstrip('-')).read_text().splitlines():
   if item.startswith('DATABASE_URL='):
    u=urllib.parse.urlsplit(item.partition('=')[2].strip().strip('"'));targets.append((u.hostname,u.path.lstrip('/')))
assert targets==[('127.0.0.1',db)]
assert pg("SELECT EXISTS(SELECT 1 FROM jahannet_native.manager_secondary_credentials WHERE user_id='df3f392f-36e7-4fe7-bd4b-a92eb399e035')")=='t'
assert pg("SELECT EXISTS(SELECT 1 FROM jahannet_native.manager_secondary_audit WHERE user_id='df3f392f-36e7-4fe7-bd4b-a92eb399e035' AND event='secondary_login_verified' AND created_at>='2026-12-15T16:35:07Z')")=='t'
table_refs=[x for x in b['table_fingerprint'] if x['schema']=='public' or (x['schema']=='auth' and x['table'] in ('users','mfa_factors')) or (x['schema']=='jahannet_native' and x['table'] in ('manager_passkeys','manager_secondary_credentials'))]
def protected():
 values={}
 for x in table_refs:
  s,t=x['schema'],x['table'];assert all(c.isalnum() or c=='_' for c in s+t)
  q="""SELECT json_build_object('rows',count(*),'sha256',encode(sha256(convert_to(coalesce(string_agg(row_to_json(r)::text,E'\n' ORDER BY row_to_json(r)::text COLLATE "C"),''),'UTF8')),'hex')) FROM """+'"'+s+'"."'+t+'" r'
  values[s+'.'+t]=json.loads(pg("SET TIME ZONE 'UTC';"+q))
 return values
protected_before=protected();assert all(protected_before[x['schema']+'.'+x['table']]=={'rows':x['rows'],'sha256':x['sha256']} for x in table_refs),'Protected data changed since backup; stop'
web=Path('/opt/netplus/releases/web241-024d019d7737c18c0848755a8b41cf218579162c')
nginx=Path('/etc/nginx/sites-enabled/netplus.novatechsoft.com').resolve();nginx_hash=hashlib.sha256(nginx.read_bytes()).hexdigest();assert nginx.read_text().count(str(web))==1
dropin=Path('/etc/systemd/system/jahannet-api.service.d/zzzz-secondary23-private.conf');old_dropin=dropin.read_bytes()
assert b'JAHANNET_MANAGER_SECONDARY_ENROLLMENT=enabled' in old_dropin
save=dest/'secondary23-final';save.mkdir(mode=0o700)
(save/'api-override-before.conf').write_bytes(old_dropin)
for n in WEB_NAMES:shutil.copy2(web/n,save/n)
assert hashlib.file_digest(archive.open('rb'),'sha256').hexdigest()==ARCHIVE_HASH
release=Path('/opt/netplus/releases')/('secondary23-final-'+sha);assert not release.exists();release.mkdir(mode=0o755)
with tarfile.open(archive) as t:
 for m in t.getmembers():assert m.isfile() and m.name in manifest
 t.extractall(release,filter='data')
for n,h in manifest.items():assert hashlib.file_digest((release/n).open('rb'),'sha256').hexdigest()==h
for p in [release,*release.rglob('*')]:p.chmod(0o755 if p.is_dir() else 0o644)
assert (current/'package-lock.json').read_bytes().replace(b'\r\n',b'\n')==(release/'backend/package-lock.json').read_bytes().replace(b'\r\n',b'\n')
(release/'backend/node_modules').symlink_to(current/'node_modules')
for p in (release/'backend/src').glob('*.mjs'):cmd(['node','--check',str(p)])
assert pg("SELECT pg_get_functiondef('arianagame_private.has_manager_auth_methods(jsonb)'::regprocedure) LIKE '%manager_secondary_credentials WHERE user_id::text%'")=='f','Transition already applied; inspect'
(save/'prior-method-predicate.sql').write_text(pg("SELECT pg_get_functiondef('arianagame_private.has_manager_auth_methods(jsonb)'::regprocedure)"))
pg("SET jahannet.manager_secondary_transition='owner-approved-v2';\n"+(release/'backend/sql/20261215-manager-secondary-transition.sql').read_text())
assert protected()==protected_before
assert pg('SELECT enforce_secondary FROM jahannet_native.manager_auth_policy')=='f','Unenrolled manager compatibility must be preserved'
active=False
try:
 stage=dropin.with_suffix('.next')
 stage.write_text('[Service]\nWorkingDirectory='+str(release/'backend')+'\nExecStart=\nExecStart=/usr/bin/node --max-old-space-size=128 '+str(release/'backend/src/server.mjs')+'\nEnvironment=JAHANNET_MANAGER_AUTH=dual-static-password-v2\nEnvironment=JAHANNET_MANAGER_SECONDARY_ENROLLMENT=disabled\nEnvironment=JAHANNET_RELEASE_SHA='+sha+'\n');stage.chmod(0o644);os.replace(stage,dropin)
 cmd(['systemctl','daemon-reload']);cmd(['systemctl','restart','jahannet-api.service'])
 for _ in range(30):
  try:
   version=json.loads(cmd(['curl','-fsS','--max-time','3','http://127.0.0.1:18185/api/version']))
   policy=json.loads(cmd(['curl','-fsS','--max-time','3','http://127.0.0.1:18185/api/manager-auth-policy']))
   if version['revision']==sha and policy['policy']=='dual-static-password-v2':break
  except Exception:pass
  time.sleep(.5)
 else:raise RuntimeError('Final API readiness did not pass')
 for n in WEB_NAMES:
  tmp=web/('.secondary23-'+n+'.next');tmp.write_bytes((release/'backend/web'/n).read_bytes());tmp.chmod(0o644);os.replace(tmp,web/n)
 for n in WEB_NAMES:
  value=cmd(['curl','-fsS','--max-time','15','--resolve','netplus.novatechsoft.com:443:127.0.0.1','https://netplus.novatechsoft.com/'+('' if n=='index.html' else n)+'?policy23='+sha])
  assert hashlib.sha256(value).hexdigest()==manifest['backend/web/'+n]
 assert protected()==protected_before and hashlib.sha256(nginx.read_bytes()).hexdigest()==nginx_hash
 active=True
 result={'result':'published','version':'2.4.1','sourceRevision':sha,'apiRevision':sha,'managerPolicy':'dual-static-password-v2','enrolledManagersRequireSecondaryProof':True,'unenrolledManagersRetainExistingProofDuringTransition':True,'newTotpEnrollmentEnabled':False,'financialAndProtectedDataUnchanged':True,'passwordsOrFactorsChanged':False,'nginxUnchanged':True,'onlyRestartedService':'jahannet-api.service','backup':str(dest),'backupManifestSha256':backup['manifest_sha256'],'release':str(release),'webRoot':str(web),'apkPublication':'pending_exact_artifact_acceptance'}
 (save/'receipt.json').write_text(json.dumps(result,indent=2));print(json.dumps(result))
finally:
 if not active:
  (save/'failed-api-override.conf').write_bytes(dropin.read_bytes());dropin.write_bytes(old_dropin)
  for n in WEB_NAMES:shutil.copy2(save/n,web/n);(web/n).chmod(0o644)
  cmd(['systemctl','daemon-reload']);cmd(['systemctl','restart','jahannet-api.service'])
PY
'''
values={'SOURCE_SHA':sha,'SOURCE_MANIFEST':manifest,'BACKUP':backup,'ACCEPTANCE':accept,'ARCHIVE':remote,'ARCHIVE_HASH':hashlib.sha256(archive.read_bytes()).hexdigest(),'BASELINE':baseline,'WEB_NAMES':web}
for key,value in values.items():script=re.sub(r'\b'+key+r'\b',lambda _:repr(value),script)
try:result=run(script,capture=True,timeout=180)
except subprocess.CalledProcessError as e:
 message=next((x for x in reversed((e.stderr or b'').decode(errors='replace').splitlines()) if x.startswith(('AssertionError:','RuntimeError:'))),'Final activation stopped; inspect retained state')
 raise SystemExit(message) from None
value=json.loads(result.stdout);out.write_text(json.dumps(value,indent=2));print(json.dumps(value))
