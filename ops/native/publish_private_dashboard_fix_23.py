"""Publish only private owner UI assets; no DB writes, API restart or public-root replacement."""
from pathlib import Path
import hashlib,json,re,subprocess,tarfile,datetime
from remote import run,SSH
root=Path(__file__).resolve().parents[2]
evidence=json.loads((root/'build/recovery/private-dashboard23-browser.json').read_text())
assert evidence['result']=='pass' and evidence['checks']==7 and evidence['realDashboardRendererLoaded']
assert evidence['primaryOnlyDenied'] and evidence['wrongSecondaryDenied'] and evidence['ownerIsolation']
sha=subprocess.check_output(['git','rev-parse','HEAD'],cwd=root,text=True).strip()
stamp=datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%dT%H%M%SZ')
assets={'manager-private-app.js':root/'backend/web/app.js','manager-private-portal.mjs':root/'backend/web/portal.js','manager-private-setup.html':root/'backend/web/manager-private-setup.html'}
manifest={n:hashlib.sha256(p.read_bytes()).hexdigest() for n,p in assets.items()}
prior=hashlib.sha256(subprocess.check_output(['git','show','7f0786461c35ad97f28f8b0e3a1cffe6ae03e414:backend/web/manager-private-setup.html'],cwd=root).replace(b'\r\n',b'\n')).hexdigest()
for p in assets.values():
 assert not any(re.search(x,p.read_bytes()) for x in [rb'-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----',rb'\bgithub_pat_[A-Za-z0-9_]{30,}',rb'\bgh[pousr]_[A-Za-z0-9]{25,}',rb'postgres(?:ql)?://[^/\s:]+:[^@\s]+@'])
archive=root/'build/recovery'/('private-dashboard-fix23-'+stamp+'.tar.gz')
assert not archive.exists()
with tarfile.open(archive,'w:gz') as t:
 for name,p in assets.items():t.add(p,arcname=name,recursive=False)
remote='/home/codexdeploy/private-dashboard-fix23-'+stamp+'.tar.gz'
with archive.open('rb') as f:subprocess.run(SSH+['umask 077; test ! -e '+remote+' && cat > '+remote],stdin=f,check=True,timeout=60)
script=r'''
set -eu
test "$(hostname -s)" = vmi2995128
sudo -n python3 - <<'PY'
from pathlib import Path
import subprocess,hashlib,tarfile,json,os,shutil
os.umask(0o077)
stamp=STAMP
sha=SOURCE_SHA
manifest=MANIFEST
archive=Path(ARCHIVE)
assert hashlib.file_digest(archive.open('rb'),'sha256').hexdigest()==ARCHIVE_HASH
web=Path('/opt/netplus/releases/web241-024d019d7737c18c0848755a8b41cf218579162c')
nginx=Path('/etc/nginx/sites-enabled/netplus.novatechsoft.com').resolve()
assert nginx.read_text().count(str(web))==1
def digest(p):return hashlib.file_digest(p.open('rb'),'sha256').hexdigest()
def cmd(args):
 p=subprocess.run(args,capture_output=True)
 assert p.returncode==0,'Private UI-only operation failed'
 return p.stdout
nginx_before=digest(nginx)
public_before={n:digest(web/n) for n in ('index.html','app.js','portal.js')}
service_before=cmd(['systemctl','show','jahannet-api.service','-p','MainPID','-p','ActiveEnterTimestampMonotonic','-p','WorkingDirectory'])
version_before=cmd(['curl','-fsS','--max-time','5','http://127.0.0.1:18185/api/version'])
assert json.loads(version_before)['revision']=='7f0786461c35ad97f28f8b0e3a1cffe6ae03e414'
assert hashlib.sha256((web/'manager-private-setup.html').read_bytes().replace(b'\r\n',b'\n')).hexdigest()==PRIOR_HTML_HASH,'Private HTML changed; inspect before replacing'
assert all(not (web/n).exists() for n in ('manager-private-app.js','manager-private-portal.mjs')),'Private aliases already exist; inspect before retry'
backup=Path('/opt/netplus/native-private')/('private-dashboard-fix23-'+stamp)
backup.mkdir(mode=0o700)
shutil.copy2(web/'manager-private-setup.html',backup/'original-manager-private-setup.html')
(backup/'original-manager-private-setup.html').chmod(0o600)
reviewed=backup/'reviewed';reviewed.mkdir(mode=0o700)
with tarfile.open(archive) as t:
 for m in t.getmembers():assert m.isfile() and m.name in manifest
 t.extractall(reviewed,filter='data')
for name,value in manifest.items():assert digest(reviewed/name)==value
for name in ('manager-private-app.js','manager-private-portal.mjs'):cmd(['node','--check',str(reviewed/name)])
applied=False
try:
 for name in ('manager-private-app.js','manager-private-portal.mjs','manager-private-setup.html'):
  stage=web/('.'+name+'.'+stamp+'.stage')
  with stage.open('xb') as f:f.write((reviewed/name).read_bytes());f.flush();os.fsync(f.fileno())
  stage.chmod(0o644);os.replace(stage,web/name)
 for name,value in manifest.items():
  body=cmd(['curl','-fsS','--max-time','15','--resolve','netplus.novatechsoft.com:443:127.0.0.1','https://netplus.novatechsoft.com/'+name+'?privateFix='+stamp])
  assert hashlib.sha256(body).hexdigest()==value,'Private UI asset mismatch'
 assert {n:digest(web/n) for n in public_before}==public_before
 assert digest(nginx)==nginx_before
 assert cmd(['systemctl','show','jahannet-api.service','-p','MainPID','-p','ActiveEnterTimestampMonotonic','-p','WorkingDirectory'])==service_before
 assert cmd(['curl','-fsS','--max-time','5','http://127.0.0.1:18185/api/version'])==version_before
 applied=True
 result={'result':'private_ui_fixed','sourceRevision':sha,'privateAssets':manifest,'backupDirectory':str(backup),'apiUnchanged':True,'apiRestarted':False,'publicRootAssetsUnchanged':True,'nginxUnchanged':True,'databaseWrites':False,'passwordsChanged':False,'ownerDashboardAcceptance':'pending_retest','retestUrl':'https://netplus.novatechsoft.com/manager-private-setup.html?privateFix='+stamp}
 (backup/'receipt.json').write_text(json.dumps(result,indent=2));print(json.dumps(result))
finally:
 if not applied:
  shutil.copy2(web/'manager-private-setup.html',backup/'failed-manager-private-setup.html')
  stage=web/('.restore-private-'+stamp)
  shutil.copy2(backup/'original-manager-private-setup.html',stage);stage.chmod(0o644);os.replace(stage,web/'manager-private-setup.html')
PY
'''
values={'STAMP':stamp,'SOURCE_SHA':sha,'MANIFEST':manifest,'ARCHIVE':remote,'ARCHIVE_HASH':hashlib.sha256(archive.read_bytes()).hexdigest(),'PRIOR_HTML_HASH':prior}
for key,value in values.items():script=re.sub(r'\b'+key+r'\b',lambda _:repr(value),script)
try:result=run(script,capture=True,timeout=120)
except subprocess.CalledProcessError as e:
 message=next((x for x in reversed((e.stderr or b'').decode(errors='replace').splitlines()) if x.startswith('AssertionError:')),'Private UI publication stopped; inspect retained evidence before retry')
 raise SystemExit(message) from None
value=json.loads(result.stdout)
(root/'build/recovery'/('private-dashboard-fix23-'+stamp+'.json')).write_text(json.dumps(value,indent=2))
(root/'build/recovery/private-dashboard-fix23-latest.json').write_text(json.dumps(value,indent=2));print(json.dumps(value))
