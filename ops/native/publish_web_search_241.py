"""Publish the reviewed web search correction without restarting API or touching PostgreSQL."""
from pathlib import Path
import json,subprocess,hashlib,tarfile,re
from remote import run,SSH
root=Path(__file__).resolve().parents[2]
assert not subprocess.check_output(['git','status','--porcelain'],cwd=root,text=True).strip()
sha=subprocess.check_output(['git','rev-parse','HEAD'],cwd=root,text=True).strip()
activation=json.loads((root/'build/recovery/activation-241.json').read_text())
web=root/'backend/web'
files=sorted(p for p in web.rglob('*') if p.is_file())
manifest={p.relative_to(web).as_posix():hashlib.sha256(p.read_bytes()).hexdigest() for p in files}
before={n:hashlib.sha256(subprocess.check_output(['git','show',activation['revision']+':backend/web/'+n],cwd=root)).hexdigest() for n in manifest}
archive=root/'build/recovery/web-search-241.tar.gz'
with tarfile.open(archive,'w:gz') as t:
 for p in files:t.add(p,arcname=p.relative_to(web).as_posix(),recursive=False)
remote='/home/codexdeploy/web-search-241-'+sha+'.tar.gz'
with archive.open('rb') as f:subprocess.run(SSH+['umask 077; cat > '+remote],stdin=f,check=True,timeout=90)
script=r'''
set -eu
test "$(hostname -s)" = vmi2995128
sudo -n python3 - <<'PY'
from pathlib import Path
import json,hashlib,tarfile,subprocess,time,os
os.umask(0o077)
sha=SOURCE_SHA
archive=Path(ARCHIVE)
old_root=Path(OLD_ROOT)/'backend/web'
manifest=MANIFEST
before=BEFORE
assert hashlib.file_digest(archive.open('rb'),'sha256').hexdigest()==ARCHIVE_HASH
def digest(p):return hashlib.file_digest(p.open('rb'),'sha256').hexdigest()
def prior_digest(p):
 data=p.read_bytes()
 if p.suffix in ('.js','.mjs','.css','.html'):data=data.replace(b'\r\n',b'\n')
 return hashlib.sha256(data).hexdigest()
# Reviewed source differs from the deployed Windows archive only in CRLF line endings.
assert {p.relative_to(old_root).as_posix():prior_digest(p) for p in old_root.rglob('*') if p.is_file()}==before,'Live web drift; stop'
nginx=Path('/etc/nginx/sites-enabled/netplus.novatechsoft.com').resolve()
old=nginx.read_text()
assert old.count(str(old_root))==1
release=Path('/opt/netplus/releases')/('web241-'+sha)
assert not release.exists()
release.mkdir(mode=0o755)
with tarfile.open(archive) as t:
 for m in t.getmembers():assert m.isfile() and not m.name.startswith('/') and '..' not in Path(m.name).parts
 t.extractall(release,filter='data')
for p in [release,*release.rglob('*')]:p.chmod(0o755 if p.is_dir() else 0o644)
assert {p.relative_to(release).as_posix():digest(p) for p in release.rglob('*') if p.is_file()}==manifest
backup=Path(BACKUP)/('nginx-before-web-search-'+sha+'.conf')
assert not backup.exists()
backup.write_text(old);backup.chmod(0o600)
def cmd(args):
 p=subprocess.run(args,capture_output=True)
 assert p.returncode==0,'Web command failed'
 return p.stdout
def public(n):return cmd(['curl','-fsS','--max-time','15','--resolve','netplus.novatechsoft.com:443:127.0.0.1','https://netplus.novatechsoft.com/'+n+'?release='+sha])
success=False
try:
 nginx.write_text(old.replace(str(old_root),str(release),1))
 cmd(['nginx','-t']);cmd(['systemctl','reload','nginx'])
 for n in ('index.html','app.js','portal.js','manager-code.mjs','app.css'):
  for attempt in range(30):
   try:
    if hashlib.sha256(public('' if n=='index.html' else n)).hexdigest()==manifest[n]:break
   except Exception:pass
   time.sleep(.5)
  else:raise RuntimeError('Public web byte mismatch')
 assert json.loads(public('api/version'))=={'version':'2.4.1','revision':API_REVISION}
 success=True
 evidence={'result':'published','webRevision':sha,'apiRevision':API_REVISION,'webRoot':str(release),'databaseChanges':False,'apiRestarted':False,'nginxBackup':str(backup),'verifiedAssets':5}
 (Path(BACKUP)/('web-search-'+sha+'.json')).write_text(json.dumps(evidence))
 print(json.dumps(evidence))
finally:
 if not success:
  nginx.write_text(old);cmd(['nginx','-t']);cmd(['systemctl','reload','nginx'])
 archive.unlink(missing_ok=True)
PY
'''
mapping={'SOURCE_SHA':sha,'ARCHIVE':remote,'ARCHIVE_HASH':hashlib.sha256(archive.read_bytes()).hexdigest(),'OLD_ROOT':activation['release'],'MANIFEST':manifest,'BEFORE':before,'BACKUP':activation['backup'],'API_REVISION':activation['revision']}
for k,v in mapping.items():script=re.sub(r'\b'+k+r'\b',lambda m:repr(v),script)
try:r=run(script,capture=True,timeout=240)
except subprocess.CalledProcessError as e:
 print((e.stderr or b'').decode('utf-8',errors='replace')[-1400:]);raise SystemExit(e.returncode) from None
(root/'build/recovery/web-search-publication-241.json').write_bytes(r.stdout)
print(r.stdout.decode().strip())
