"""Install only the final native API. Does not change public routing or old services."""
from pathlib import Path
import subprocess,sys,tarfile,json,shlex
sys.path.insert(0,str(Path(__file__).parent))
from remote import SSH,run
root=Path(__file__).resolve().parents[2]
archive=root/'build/jahannet-backend.tar.gz'
with tarfile.open(archive,'w:gz',compresslevel=3) as tar:
 for p in [root/'backend/package.json',root/'backend/package-lock.json',*sorted((root/'backend/src').glob('*.mjs'))]:
  tar.add(p,arcname='backend/'+p.relative_to(root/'backend').as_posix(),recursive=False)
 tar.add(root/'ops/native/jahannet-api.service',arcname='jahannet-api.service')
 tar.add(root/'supabase/migrations/019_independent_catalog_visibility.sql',arcname='019_independent_catalog_visibility.sql')
 for name in ['api-grants.sql','registration.sql','guest-catalog.sql','order-execution.sql']:
  tar.add(root/'backend/sql'/name,arcname=name)
with archive.open('rb') as f:
 subprocess.run(SSH+['umask 077; cat > /home/codexdeploy/jahannet-backend.tar.gz'],stdin=f,check=True,timeout=60)
run('''set -eu
[ "$(hostname)" = vmi2995128 ]
sudo -n python3 - <<'PY'
import tarfile,pathlib,subprocess
root=pathlib.Path('/opt/netplus/production')
root.mkdir(exist_ok=True,mode=0o755)
with tarfile.open('/home/codexdeploy/jahannet-backend.tar.gz') as tar:tar.extractall(root,filter='data')
subprocess.run(['id','jahannet'],stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL).returncode or None
if subprocess.run(['id','jahannet'],stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL).returncode:
 subprocess.run(['useradd','--system','--home-dir','/var/lib/jahannet','--shell','/usr/sbin/nologin','jahannet'],check=True)
subprocess.run(['install','-d','-m','700','/etc/jahannet'],check=True)
subprocess.run(['install','-d','-m','700','-o','jahannet','-g','jahannet','/var/lib/jahannet','/var/lib/jahannet/files'],check=True)
subprocess.run(['install','-m','644',str(root/'jahannet-api.service'),'/etc/systemd/system/jahannet-api.service'],check=True)
PY
cd /opt/netplus/production/backend
desired=$(sha256sum package-lock.json | cut -d ' ' -f 1)
installed=$(sudo -n cat /opt/netplus/native-private/dependencies-sha256 2>/dev/null || true)
if [ "$desired" != "$installed" ]; then
 sudo -n npm ci --omit=dev --ignore-scripts --no-fund --no-audit
 printf '%s\n' "$desired" | sudo -n tee /opt/netplus/native-private/dependencies-sha256 >/dev/null
fi
sudo -n -u postgres psql -X -q -v ON_ERROR_STOP=1 -d jahannet -f /opt/netplus/production/api-grants.sql
''')
run('''set -eu
sudo -n python3 - <<'PY'
import os,json,pathlib,secrets
os.umask(0o077)
root=pathlib.Path('/opt/netplus/native-private')
p=pathlib.Path('/etc/jahannet/api.env')
old=dict(line.split('=',1) for line in p.read_text().splitlines() if '=' in line) if p.exists() else {}
assert old.get('WRITE_AUTHORITY','disabled')=='disabled'
keyfile=root/'identity-encryption.key'
if not keyfile.exists():
 import subprocess
 rows=subprocess.check_output(['sudo','-u','postgres','psql','-XAt','-d','jahannet','-c',"select coalesce(to_regclass('jahannet_native.registrations')::text,'')"],text=True).strip()
 if rows: assert subprocess.check_output(['sudo','-u','postgres','psql','-XAt','-d','jahannet','-c','select count(*) from jahannet_native.registrations'],text=True).strip()=='0'
 with keyfile.open('x') as f:f.write(secrets.token_hex(32))
key=keyfile.read_text().strip()
assert len(bytes.fromhex(key))==32
db=json.loads((root/'database-access.json').read_text())
values={'DATABASE_URL':db['url'],'PORT':'18185','WRITE_AUTHORITY':'disabled','JAHANNET_ID_KEY':key}
p.write_text(''.join(k+'='+v+chr(10) for k,v in values.items()))
os.chmod(p,0o600)
PY
for file in registration.sql 019_independent_catalog_visibility.sql guest-catalog.sql order-execution.sql; do sudo -n -u postgres psql -Xq -v ON_ERROR_STOP=1 -d jahannet -f /opt/netplus/production/$file; done
''')
run('''set -eu
sudo -n systemctl daemon-reload
sudo -n systemctl enable --now jahannet-api.service
sleep 2
curl -fsS --max-time 10 http://127.0.0.1:18185/health
sudo -n systemctl show jahannet-api -p ActiveState -p MemoryCurrent -p TasksCurrent -p NRestarts
''')
