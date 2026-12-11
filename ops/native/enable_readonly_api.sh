set -eu
[ "$(hostname)" = vmi2995128 ]
curl -fsS --max-time 10 http://127.0.0.1:18185/health
sudo -n python3 - <<'PY'
from pathlib import Path
import subprocess,hashlib,json,os
root=Path('/opt/netplus/native-private');config=Path('/etc/nginx/sites-available/netplus.novatechsoft.com')
before=config.read_text(); assert 'server_name netplus.novatechsoft.com netplus-staging.novatechsoft.com;' in before
backup=root/'nginx-before-native-api.conf'
if not backup.exists():backup.write_text(before);backup.chmod(0o600)
if '# Jahan Net native read-only acceptance API' in before:
 print('native API routes already installed');raise SystemExit(0)
assert before.count('ssl_certificate_key ')==1
locations='\n# Jahan Net native read-only acceptance API\n'
locations+='if ($host = netplus-staging.novatechsoft.com) { return 503; }\nclient_max_body_size 3m;\n'
for location in ['^~ /api/','= /auth/v1/callback','^~ /storage/v1/object/public/catalog-media/']:
 locations+='location '+location+' {\n proxy_pass http://127.0.0.1:18185;\n proxy_http_version 1.1;\n proxy_set_header Host $host;\n proxy_set_header X-Real-IP $remote_addr;\n proxy_set_header X-Forwarded-For $remote_addr;\n proxy_set_header X-Forwarded-Proto https;\n proxy_set_header Connection "";\n proxy_connect_timeout 3s;\n proxy_read_timeout 20s;\n}\n'
lines=before.splitlines(keepends=True)
for i,line in enumerate(lines):
 if 'ssl_certificate_key ' in line:lines.insert(i+1,locations);break
updated=''.join(lines)
temporary=config.with_suffix('.native-pending')
temporary.write_text(updated);temporary.chmod(0o644);os.replace(temporary,config)
with (root/'nginx-native-check.log').open('w') as log:
 test=subprocess.run(['nginx','-t'],stdout=log,stderr=log)
 if test.returncode==0:test=subprocess.run(['systemctl','reload','nginx'],stdout=log,stderr=log)
if test.returncode:
 temporary.write_text(before);os.replace(temporary,config)
 subprocess.run(['nginx','-t'],stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL,check=True)
 subprocess.run(['systemctl','reload','nginx'],check=True)
 raise RuntimeError('Native nginx change rolled back')
(root/'nginx-native-route-evidence.json').write_text(json.dumps({'root':'maintenance','native_api':'enabled, authenticated, financial writes disabled','other_vhosts_changed':False,'before_sha256':hashlib.sha256(before.encode()).hexdigest(),'after_sha256':hashlib.sha256(updated.encode()).hexdigest()},indent=2))
print('own-host native API routes enabled; website maintenance and financial write fence retained')
PY
curl -sS --max-time 10 --resolve netplus.novatechsoft.com:443:127.0.0.1 -o /dev/null -w 'protected_api=%{http_code}\n' https://netplus.novatechsoft.com/api/data/profiles
