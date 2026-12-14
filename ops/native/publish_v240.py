"""Owner-authorized source publication. No account edits, signer handling, or sales activation."""
from pathlib import Path
import subprocess,tarfile,hashlib,json,sys,re
from remote import SSH,run
root=Path(__file__).resolve().parents[2]
assert len(sys.argv) in (2,3) and (len(sys.argv)==2 or sys.argv[2]=='--resume-reviewed-migrations') and re.fullmatch(r'/opt/netplus/native-private/before-identity-[0-9TZ]+',sys.argv[1])
backup=sys.argv[1]
resume=len(sys.argv)==3
sha=subprocess.check_output(['git','rev-parse','HEAD'],cwd=root,text=True).strip()
assert re.fullmatch('[0-9a-f]{40}',sha)
assert not subprocess.check_output(['git','status','--porcelain'],cwd=root,text=True).strip(),'Commit reviewed source first'
files=[root/'backend/package.json',root/'backend/package-lock.json',*sorted((root/'backend/src').glob('*.mjs')),*sorted((root/'backend/web').rglob('*'))]
files=[p for p in files if p.is_file()]
baseline={p.name:hashlib.sha256(p.read_bytes().replace(b'\r\n',b'\n')).hexdigest() for p in (root/'build/safety/live-backend-baseline/src').glob('*.mjs')}
assert len(baseline)==8,'Missing reviewed live-code baseline'
migrations=['manager-passkeys.sql','20261213-hawala.sql','20261213-registration-photos.sql','20261214-wallet-retry.sql']
files += [root/'backend/sql'/name for name in migrations]
patterns=[rb'-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----',rb'\bgithub_pat_[A-Za-z0-9_]{30,}',rb'\bgh[pousr]_[A-Za-z0-9]{25,}',rb'postgres(?:ql)?://[^/\s:]+:[^@\s]+@']
for p in files:
 assert p.suffix.lower() not in ('.key','.pem','.jks','.dump','.p12') and p.name!='.env'
 if p.suffix in ('.mjs','.js','.json','.html','.css','.sql'):
  assert not any(re.search(pattern,p.read_bytes()) for pattern in patterns),'Possible secret; publication stopped'
manifest={p.relative_to(root).as_posix():hashlib.sha256(p.read_bytes()).hexdigest() for p in files}
archive=root/'build/safety/v240-publication.tar.gz'
with tarfile.open(archive,'w:gz') as tar:
 for p in files:tar.add(p,arcname=p.relative_to(root).as_posix(),recursive=False)
manifest_path=root/'build/safety/v240-source-manifest.json'
manifest_path.write_text(json.dumps({'revision':sha,'files':manifest},indent=2))
digest=hashlib.sha256(archive.read_bytes()).hexdigest()
remote_archive='/home/codexdeploy/jahannet-v240-'+sha+'.tar.gz'
with archive.open('rb') as f:subprocess.run(SSH+['umask 077; cat > '+remote_archive],stdin=f,check=True,timeout=90)
script="""set -eu
[ "$(hostname)" = vmi2995128 ]
sudo -n python3 - <<'PY'
from pathlib import Path
import os,json,tarfile,subprocess,hashlib,datetime,urllib.request,shutil,time,re
os.umask(0o077)
sha=SHA
backup=Path(BACKUP)
archive=Path(ARCHIVE)
assert hashlib.sha256(archive.read_bytes()).hexdigest()==DIGEST
evidence=json.loads((backup/'manifest.json').read_text())
assert evidence['restore']=='pass' and evidence['production_writes'] is False
age=(datetime.datetime.now(datetime.timezone.utc)-datetime.datetime.strptime(evidence['utc'],'%Y%m%dT%H%M%SZ').replace(tzinfo=datetime.timezone.utc)).total_seconds()
assert -60<=age<3600
dump=backup/'database.dump'
assert hashlib.file_digest(dump.open('rb'),'sha256').hexdigest()==evidence['files']['database.dump']['sha256']
db='jahannet_initial_20261211_153243'
def cmd(args,**kw):
 p=subprocess.run(args,stdout=subprocess.PIPE,stderr=subprocess.PIPE,**kw)
 if p.returncode:raise RuntimeError('command failed: '+args[0])
 return p.stdout
def pg(sql):
 return cmd(['sudo','-n','-u','postgres','psql','-XqAt','-v','ON_ERROR_STOP=1','-d',db],input=sql,text=True)
resume=RESUME
schema_present=pg("select (to_regclass('public.hawala_requests') IS NOT NULL AND to_regclass('jahannet_native.registration_intakes') IS NOT NULL)").strip()=='t'
assert schema_present==resume,'Migration state does not match the explicit mode'
if resume:
 assert pg("select pg_get_functiondef('arianagame_private.admin_adjust_wallet_balance(uuid,bigint,boolean,text,text,text)'::regprocedure) LIKE '%wallet retry mismatch%'").strip()=='t'
 assert pg("select pg_get_functiondef('arianagame_private.has_manager_auth_methods(jsonb)'::regprocedure) NOT LIKE '%aal1%'").strip()=='t'
unit=cmd(['systemctl','cat','jahannet-api.service'],text=True)
assert '/opt/netplus/production/backend' in unit
assert db in ''.join(Path(line.partition('=')[2].strip().lstrip('-')).read_text() for line in unit.splitlines() if line.startswith('EnvironmentFile='))
release=Path('/opt/netplus/releases')/('v240-'+sha)
assert not release.exists()
release.parent.mkdir(exist_ok=True,mode=0o755);release.parent.chmod(0o755)
release.mkdir(mode=0o755)
with tarfile.open(archive) as tar:
 for item in tar.getmembers():
  assert item.name.startswith('backend/') and '..' not in Path(item.name).parts and item.isfile()
 tar.extractall(release,filter='data')
for p in [release,*release.rglob('*')]:p.chmod(0o755 if p.is_dir() else 0o644)
current=Path('/opt/netplus/production/backend')
expected_baseline=BASELINE
assert {p.name:hashlib.sha256(p.read_bytes().replace(b'\\r\\n',b'\\n')).hexdigest() for p in (current/'src').glob('*.mjs')}==expected_baseline,'Live source changed since review; stopped'
assert (current/'package-lock.json').read_bytes().replace(b'\\r\\n',b'\\n')==(release/'backend/package-lock.json').read_bytes().replace(b'\\r\\n',b'\\n')
(release/'backend/node_modules').symlink_to(current/'node_modules')
for p in (release/'backend/src').glob('*.mjs'):cmd(['node','--check',str(p)])
nginx=Path('/etc/nginx/sites-enabled/netplus.novatechsoft.com').resolve()
old=nginx.read_text()
oldroot='/opt/netplus/production/jahan-portal-7d258d770b63e3af'
assert old.count(oldroot)==1
dropin=Path('/etc/systemd/system/jahannet-api.service.d/zz-v240-source.conf')
assert not dropin.exists()
if not resume:
 (backup/'nginx-before-v240.conf').write_text(old)
 (backup/'service-before-v240.txt').write_text(unit)
functions=pg("SELECT pg_get_functiondef(p.oid)||';' FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE (n.nspname='arianagame_private' AND p.proname IN ('admin_adjust_wallet_balance','has_manager_auth_methods')) ORDER BY p.proname;")
if not resume:(backup/'functions-before-v240.sql').write_text(functions)
before=pg("SELECT json_build_object('wallets',(SELECT md5(coalesce(string_agg(row_to_json(w)::text,E'\\n' ORDER BY id),'')) FROM public.wallets w),'ledger',(SELECT count(*) FROM public.ledger_transactions),'orders',(SELECT count(*) FROM public.orders));").strip()
# Additive DDL, strict MFA and retry checks. No balance/account statements.
sql="BEGIN; SET jahannet.hawala_migration='reviewed'; SET jahannet.financial_migration='reviewed';\\n"
for name in MIGRATIONS:
 text=(release/'backend/sql'/name).read_text()
 sql+=re.sub(r'(?m)^(?:BEGIN|COMMIT);[ \\t]*$', '', text)+'\\n'
if not resume:pg(sql+'COMMIT;')
after=pg("SELECT json_build_object('wallets',(SELECT md5(coalesce(string_agg(row_to_json(w)::text,E'\\n' ORDER BY id),'')) FROM public.wallets w),'ledger',(SELECT count(*) FROM public.ledger_transactions),'orders',(SELECT count(*) FROM public.orders));").strip()
assert before==after,'Unexpected financial change; activation stopped'
activated=False
try:
 dropin.write_text('[Service]\\nWorkingDirectory='+str(release/'backend')+'\\nExecStart=\\nExecStart=/usr/bin/node --max-old-space-size=128 '+str(release/'backend/src/server.mjs')+'\\nEnvironment=JAHANNET_MANAGER_PASSKEYS=enabled\\nEnvironment=JAHANNET_RELEASE_SHA='+sha+'\\n')
 nginx.write_text(old.replace(oldroot,str(release/'backend/web')))
 cmd(['nginx','-t'])
 cmd(['systemctl','daemon-reload'])
 cmd(['systemctl','restart','jahannet-api.service'])
 for attempt in range(20):
  try:
   with urllib.request.urlopen('http://127.0.0.1:18185/api/version',timeout=3) as r:version=json.load(r)
   if version['revision']==sha:break
  except Exception:time.sleep(.5)
 else:raise RuntimeError('new API did not become ready')
 cmd(['systemctl','reload','nginx'])
 def public_read(url):
  # Verify the HTTPS virtual host with its real certificate; DNS is checked independently by the publisher.
  return cmd(['curl','-fsS','--connect-timeout','5','--max-time','15','--resolve','netplus.novatechsoft.com:443:127.0.0.1',url])
 public=json.loads(public_read('https://netplus.novatechsoft.com/api/version'))
 assert public==version
 for name in ('app.js','portal.js','identity.js','app.css','index.html'):
  url='https://netplus.novatechsoft.com/'+('' if name=='index.html' else name)
  expected=(release/'backend/web'/name).read_bytes()
  for attempt in range(20):
   try:
    live=public_read(url+'?release='+sha)
    if live==expected:break
   except Exception:pass
   time.sleep(.5)
  else:raise RuntimeError('Public source mismatch: '+name)
 assert pg('select enabled from public.hawala_settings').strip()=='f'
 activated=True
 (backup/'activation-v240.json').write_text(json.dumps({'revision':sha,'release':str(release),'financial_before_after_equal':True,'public_source_verified':True,'hawala_enabled':False,'rollback':'remove zz-v240-source.conf and restore nginx-before-v240.conf; retain additive schema, private evidence and financial retry fix'},indent=2))
 print(json.dumps({'result':'published','version':'2.4.0','revision':sha,'release':str(release),'backup':str(backup),'financial_data_unchanged':True,'hawala_enabled':False}))
finally:
 if not activated:
  nginx.write_text(old);dropin.unlink(missing_ok=True)
  cmd(['systemctl','daemon-reload']);cmd(['systemctl','restart','jahannet-api.service']);cmd(['nginx','-t']);cmd(['systemctl','reload','nginx'])
 archive.unlink(missing_ok=True)
PY
"""
for token,value in [('sha=SHA',sha),('backup=Path(BACKUP)',backup),('archive=Path(ARCHIVE)',remote_archive)]:
 if token.startswith('sha='):script=script.replace(token,'sha='+repr(value))
 elif token.startswith('backup='):script=script.replace(token,'backup=Path('+repr(value)+')')
 else:script=script.replace(token,'archive=Path('+repr(value)+')')
script=script.replace('==DIGEST','=='+repr(digest)).replace('in MIGRATIONS:','in '+repr(migrations)+':').replace('expected_baseline=BASELINE','expected_baseline='+repr(baseline)).replace('resume=RESUME','resume='+repr(resume))
try:run(script,timeout=240)
except subprocess.CalledProcessError as error:raise SystemExit(error.returncode) from None
