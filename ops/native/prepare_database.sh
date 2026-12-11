set -eu
[ "$(hostname)" = vmi2995128 ]
sudo -n python3 - <<'PY'
from pathlib import Path
import subprocess,os,json,re,secrets,gzip
os.umask(0o077)
root=Path('/opt/netplus/native-private')
def admin(sql,db='postgres',capture=True):
 return subprocess.run(['sudo','-u','postgres','psql','-X','-qAt','-v','ON_ERROR_STOP=1','-d',db],input=sql,text=True,capture_output=capture,check=True,timeout=90).stdout.strip()
names=admin("select datname from pg_database where datname='jahannet'")
if names:
 assert admin("select pg_get_userbyid(datdba) from pg_database where datname='jahannet'")=='jahannet_owner'
 assert admin("select count(*) from pg_tables where schemaname not in ('pg_catalog','information_schema')",'jahannet')=='0','Populated final database: do not overwrite'
else:
 assert not admin("select rolname from pg_roles where rolname in ('jahannet_owner','jahannet_api')"),'Unexpected existing native roles'
 password=secrets.token_urlsafe(36)
 admin("CREATE ROLE jahannet_owner NOLOGIN NOINHERIT; CREATE ROLE jahannet_api LOGIN NOINHERIT CONNECTION LIMIT 4 PASSWORD '"+password+"';")
 admin('CREATE DATABASE jahannet OWNER jahannet_owner TEMPLATE template0;')
 (root/'database-access.json').write_text(json.dumps({'url':'postgresql://jahannet_api:'+password+'@127.0.0.1:5432/jahannet'}))
for role in ['anon','authenticated','service_role']:
 if not admin("select 1 from pg_roles where rolname='"+role+"'"):admin('CREATE ROLE '+role+' NOLOGIN NOINHERIT;')
admin("ALTER ROLE jahannet_api IN DATABASE jahannet SET statement_timeout='8s'; ALTER ROLE jahannet_api IN DATABASE jahannet SET idle_in_transaction_session_timeout='10s';")
schema=(root/'source-schema.sql').read_text()
schema=re.sub(r'^\\(?:un)?restrict.*\n','',schema,flags=re.M)
schema=re.sub(r'^SET transaction_timeout.*\n','',schema,flags=re.M)
schema=schema.replace('CREATE SCHEMA public;','CREATE SCHEMA IF NOT EXISTS public;')
# Publications are legacy service wiring, not application data/financial logic.
schema=re.sub(r'^(?:CREATE|ALTER) PUBLICATION\b.*?;\n','',schema,flags=re.M|re.S)
assert not re.search(r'^\\connect|^CREATE DATABASE|^DROP DATABASE',schema,re.M)
data=Path('/opt/netplus/migration-private/data.sql').read_text()
assert not re.search(r'^\\connect|^CREATE DATABASE|^DROP DATABASE',data,re.M)
data=re.sub(r'^SET transaction_timeout.*\n','',data,flags=re.M)
data=re.sub(r'^SET session_replication_role.*\n','',data,flags=re.M|re.I)
data=re.sub(r'^\\(?:un)?restrict.*\n','',data,flags=re.M)
sql="BEGIN; SET LOCAL lock_timeout='3s'; SET LOCAL statement_timeout='25s'; SET LOCAL session_replication_role=replica; SET LOCAL ROLE jahannet_owner;\n"
sql+="CREATE SCHEMA extensions AUTHORIZATION jahannet_owner; CREATE EXTENSION pgcrypto WITH SCHEMA extensions; CREATE EXTENSION pg_trgm WITH SCHEMA extensions;\n"
sql+=schema+'\n'+data+'\nSET LOCAL session_replication_role=origin;\nCOMMIT;'
# session_replication_role can only be reset by the initial superuser, before changing role.
sql=sql.replace('SET LOCAL session_replication_role=origin;','RESET ROLE; SET LOCAL session_replication_role=origin;')
with (root/'native-restore.log').open('w') as log:
 p=subprocess.run(['sudo','-u','postgres','psql','-X','-v','ON_ERROR_STOP=1','-d','jahannet'],input=sql,text=True,stdout=log,stderr=log,timeout=120)
if p.returncode:
 print('native_schema_restore_failed_private_log_preserved');raise SystemExit(1)
print('final_database_baseline_restored; source and all other databases unchanged')
PY
