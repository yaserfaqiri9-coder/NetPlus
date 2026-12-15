"""Publish only the reviewed Jahan Net service/site after the fresh verified backup."""
from pathlib import Path
import subprocess,tarfile,hashlib,json,sys,re
from remote import SSH,run
root=Path(__file__).resolve().parents[2]
assert sys.argv[1:] in ([],['--resume-reviewed-migrations'])
resume=bool(sys.argv[1:])
backup=json.loads((root/'build/recovery/backup-241.json').read_text())
assert backup['result']=='pass' and backup['tables_verified']>=82 and backup['production_writes'] is False
sha=subprocess.check_output(['git','rev-parse','HEAD'],cwd=root,text=True).strip()
assert not subprocess.check_output(['git','status','--porcelain'],cwd=root,text=True).strip(),'Commit reviewed source first'
baseline_names=['app.mjs','assistance.mjs','db.mjs','hawala.mjs','identity.mjs','json.mjs','passkeys.mjs','registration.mjs','security.mjs','server.mjs']
baseline={n:hashlib.sha256(subprocess.check_output(['git','show','a26fc3b:backend/src/'+n],cwd=root).replace(b'\r\n',b'\n')).hexdigest() for n in baseline_names}
migrations=['20261214-manager-code.sql','20261214-profile-performance.sql','20261215-upload-dedup.sql']
files=[root/'backend/package.json',root/'backend/package-lock.json',*sorted((root/'backend/src').glob('*.mjs')),*sorted((root/'backend/web').rglob('*')),*sorted((root/'backend/tools').glob('*.mjs')),*[root/'backend/sql'/n for n in migrations]]
files=[p for p in files if p.is_file()]
patterns=[rb'-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----',rb'\bgithub_pat_[A-Za-z0-9_]{30,}',rb'\bgh[pousr]_[A-Za-z0-9]{25,}',rb'postgres(?:ql)?://[^/\s:]+:[^@\s]+@']
for p in files:
 assert p.suffix.lower() not in ('.key','.pem','.jks','.dump','.p12') and p.name!='.env'
 if p.suffix in ('.mjs','.js','.json','.html','.css','.sql'):assert not any(re.search(x,p.read_bytes()) for x in patterns),'Secret scan stopped publication'
archive=root/'build/recovery/publication-241.tar.gz'
with tarfile.open(archive,'w:gz') as tar:
 for p in files:tar.add(p,arcname=p.relative_to(root).as_posix(),recursive=False)
digest=hashlib.sha256(archive.read_bytes()).hexdigest()
remote_archive='/home/codexdeploy/jahannet-v241-'+sha+'.tar.gz'
with archive.open('rb') as f:subprocess.run(SSH+['umask 077; cat > '+remote_archive],stdin=f,check=True,timeout=90)
script=r'''
set -eu
[ "$(hostname)" = vmi2995128 ]
sudo -n python3 - <<'PY'
from pathlib import Path
import subprocess,os,json,datetime,hashlib,tarfile,urllib.parse,re,time
os.umask(0o077)
sha=SOURCE_SHA
resume=RESUME_REVIEWED
backup=Path(BACKUP_PATH)
expected_manifest=BACKUP_HASH
archive=Path(REMOTE_ARCHIVE)
assert hashlib.file_digest(archive.open('rb'),'sha256').hexdigest()==ARCHIVE_HASH
assert hashlib.file_digest((backup/'manifest.json').open('rb'),'sha256').hexdigest()==expected_manifest
evidence=json.loads((backup/'manifest.json').read_text())
assert evidence['restore']=='pass' and evidence['production_writes'] is False
age=(datetime.datetime.now(datetime.timezone.utc)-datetime.datetime.strptime(evidence['utc'],'%Y%m%dT%H%M%SZ').replace(tzinfo=datetime.timezone.utc)).total_seconds()
assert -60<=age<3600,'Fresh backup required'
assert hashlib.file_digest((backup/'database.dump').open('rb'),'sha256').hexdigest()==evidence['files']['database.dump']['sha256']
def cmd(args,**kw):
 p=subprocess.run(args,stdout=subprocess.PIPE,stderr=subprocess.PIPE,**kw)
 if p.returncode:raise RuntimeError('command failed: '+args[0])
 return p.stdout
db='jahannet_initial_20261211_153243'
def pg(sql):return cmd(['sudo','-n','-u','postgres','psql','-XqAt','-v','ON_ERROR_STOP=1','-d',db],input=sql,text=True).strip()
unit=cmd(['systemctl','cat','jahannet-api.service'],text=True)
current=Path(cmd(['systemctl','show','-p','WorkingDirectory','--value','jahannet-api.service'],text=True).strip()).resolve()
assert str(current)=='/opt/netplus/releases/v240-a26fc3b89964999158b0d6fcb0017fefc077cdc5/backend'
targets=[]
for line in unit.splitlines():
 if line.startswith('EnvironmentFile='):
  for entry in Path(line.partition('=')[2].strip().lstrip('-')).read_text().splitlines():
   if entry.startswith('DATABASE_URL='):
    u=urllib.parse.urlsplit(entry.partition('=')[2].strip().strip('"'));targets.append((u.hostname,u.path.lstrip('/')))
assert targets==[('127.0.0.1',db)]
expected_baseline=BASELINE_HASHES
assert {p.name:hashlib.sha256(p.read_bytes().replace(b'\r\n',b'\n')).hexdigest() for p in (current/'src').glob('*.mjs')}==expected_baseline,'Live code changed; stop'
assert pg("SELECT pg_get_functiondef('arianagame_private.has_manager_auth_methods(jsonb)'::regprocedure) NOT LIKE '%aal1%'")=='t'
assert int(pg("SELECT count(*) FROM jahannet_native.passkey_sessions p JOIN auth.sessions s ON s.id=p.session_id JOIN jahannet_native.sessions n ON n.id=s.id WHERE s.not_after>now() AND n.aal='aal2' AND n.amr @> '[{\"method\":\"password\"},{\"method\":\"webauthn\"}]'::jsonb"))>0,'Existing verified manager MFA proof required'
def finances():
 out={}
 for table in ('wallets','ledger_transactions','orders'):
  query="""SELECT json_build_object('rows',count(*),'sha256',encode(sha256(convert_to(coalesce(string_agg(row_to_json(r)::text,E'\n' ORDER BY row_to_json(r)::text COLLATE "C"),''),'UTF8')),'hex')) FROM public."""+table+" r"
  out[table]=json.loads(pg("SET TIME ZONE 'UTC';"+query))
 return out
before=finances()
for table,value in before.items():
 prior=next(x for x in evidence['table_fingerprint'] if x['schema']=='public' and x['table']==table)
 assert value['sha256']==prior['sha256'] and value['rows']==prior['rows'],'Financial data changed since backup; cutover stopped'
release=Path('/opt/netplus/releases')/('v241-'+sha)
assert not release.exists(),'Release path already exists; inspect before retry'
release.mkdir(mode=0o755)
with tarfile.open(archive) as tar:
 for item in tar.getmembers():assert item.isfile() and item.name.startswith('backend/') and '..' not in Path(item.name).parts
 tar.extractall(release,filter='data')
for p in [release,*release.rglob('*')]:p.chmod(0o755 if p.is_dir() else 0o644)
assert (current/'package-lock.json').read_bytes().replace(b'\r\n',b'\n')==(release/'backend/package-lock.json').read_bytes().replace(b'\r\n',b'\n')
(release/'backend/node_modules').symlink_to(current/'node_modules')
for p in (release/'backend/src').glob('*.mjs'):cmd(['node','--check',str(p)])
nginx=Path('/etc/nginx/sites-enabled/netplus.novatechsoft.com').resolve()
old=nginx.read_text()
assert old==(backup/'nginx-before.conf').read_text(),'Site configuration changed since backup'
old_web_root='/opt/netplus/production/jahan-web-62dcf29b12d04f42b6d1b802522755d7bc6a393f'
assert old.count(old_web_root)==1,'Active portal mapping differs from the reviewed release'
dropin=Path('/etc/systemd/system/jahannet-api.service.d/zz-v241-source.conf')
assert not dropin.exists()
schema=pg("SELECT json_build_array(to_regclass('jahannet_native.manager_code_grants') IS NOT NULL,to_regclass('public.profiles_recent_page') IS NOT NULL,to_regclass('storage.storage_upload_owner_fingerprint') IS NOT NULL)")
assert json.loads(schema)==([True,True,True] if resume else [False,False,False]),'Migration state differs; stop'
if resume:
 receipt=json.loads((backup/'migrations-241.json').read_text())
 assert receipt['financial_before_after_equal'] is True and receipt['migrations']==MIGRATION_NAMES
 prior=Path('/opt/netplus/releases')/('v241-'+receipt['revision'])/'backend/sql'
 for name in MIGRATION_NAMES:
  assert (prior/name).read_bytes()==(release/'backend/sql'/name).read_bytes(),'Reviewed migration bytes changed; stop'
sql="BEGIN; SET LOCAL jahannet.manager_code_migration='reviewed'; SET LOCAL jahannet.performance_migration='reviewed'; SET LOCAL jahannet.upload_migration='reviewed';\n"
for name in MIGRATION_NAMES:
 sql+=re.sub(r'(?m)^(?:BEGIN|COMMIT);[ \t]*$','',(release/'backend/sql'/name).read_text())+'\n'
if not resume:pg(sql+'COMMIT;')
assert finances()==before,'Financial change detected; activation stopped'
if not resume:(backup/'migrations-241.json').write_text(json.dumps({'revision':sha,'financial_before_after_equal':True,'migrations':MIGRATION_NAMES}))
activated=False
try:
 dropin.write_text('[Service]\nWorkingDirectory='+str(release/'backend')+'\nExecStart=\nExecStart=/usr/bin/node --max-old-space-size=128 '+str(release/'backend/src/server.mjs')+'\nEnvironment=JAHANNET_MANAGER_PASSKEYS=enabled\nEnvironment=JAHANNET_MANAGER_AUTH=totp-v1\nEnvironment=JAHANNET_RELEASE_SHA='+sha+'\n')
 nginx.write_text(old.replace(old_web_root,str(release/'backend/web'),1))
 cmd(['nginx','-t']);cmd(['systemctl','daemon-reload']);cmd(['systemctl','restart','jahannet-api.service'])
 for attempt in range(20):
  try:
   version=json.loads(cmd(['curl','-fsS','--max-time','3','http://127.0.0.1:18185/api/version'],text=True))
   if version=={'version':'2.4.1','revision':sha}:break
  except Exception:pass
  time.sleep(.5)
 else:raise RuntimeError('API readiness failed')
 cmd(['systemctl','reload','nginx'])
 def public(path):return cmd(['curl','-fsS','--connect-timeout','5','--max-time','15','--resolve','netplus.novatechsoft.com:443:127.0.0.1','https://netplus.novatechsoft.com/'+path])
 assert json.loads(public('api/version'))==version
 for name in ('index.html','app.js','portal.js','manager-code.mjs','app.css'):
  for attempt in range(30):
   try:
    if public(('' if name=='index.html' else name)+'?release='+sha)==(release/'backend/web'/name).read_bytes():break
   except Exception:pass
   time.sleep(.5)
  else:raise RuntimeError('Public asset mismatch: '+name)
 page=json.loads(public('api/storefront-page?kind=service'))
 assert isinstance(page['rows'],list) and len(page['rows'])<=50
 assert finances()==before
 audit_path=backup/'storage-readonly-241.json'
 cmd(['node',str(release/'backend/tools/storage-audit.mjs'),'--database',db,'--root','/var/lib/jahannet/files','--output',str(audit_path)])
 audit=json.loads(audit_path.read_text())['summary']
 assert audit['readOnly'] and audit['filesDeleted']==0
 activated=True
 result={'result':'published','version':'2.4.1','revision':sha,'release':str(release),'backup':str(backup),'backup_manifest_sha256':expected_manifest,'financial_data_unchanged':True,'mfa_gate_unchanged':True,'totp_enabled':True,'accounts_reset':False,'storage':audit,'rollback':'Remove zz-v241-source.conf and restore nginx-before.conf; preserve additive schema, factors and financial history.'}
 (backup/'activation-241.json').write_text(json.dumps(result,indent=2));print(json.dumps(result))
finally:
 if not activated:
  nginx.write_text(old);dropin.unlink(missing_ok=True)
  cmd(['systemctl','daemon-reload']);cmd(['systemctl','restart','jahannet-api.service']);cmd(['nginx','-t']);cmd(['systemctl','reload','nginx'])
 archive.unlink(missing_ok=True)
PY
'''
replacements={'SOURCE_SHA':sha,'BACKUP_PATH':backup['backup_directory'],'BACKUP_HASH':backup['manifest_sha256'],'REMOTE_ARCHIVE':remote_archive,'ARCHIVE_HASH':digest,'BASELINE_HASHES':baseline,'MIGRATION_NAMES':migrations,'RESUME_REVIEWED':resume}
for key,value in replacements.items():script=script.replace(key,repr(value))
try:
 result=run(script,capture=True,timeout=180)
except subprocess.CalledProcessError as error:
 (root/'build/recovery/publish-error.txt').write_bytes(error.stderr or b'')
 print((error.stderr or b'').decode('utf-8',errors='replace')[-1800:])
 raise SystemExit(error.returncode) from None
(root/'build/recovery/activation-241.json').write_bytes(result.stdout)
print(result.stdout.decode().strip())
