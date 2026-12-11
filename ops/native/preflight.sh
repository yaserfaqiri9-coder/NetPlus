set -eu
[ "$(hostname)" = vmi2995128 ]
sudo -n install -d -m 700 /opt/netplus/native-private
sudo -n python3 - <<'PY'
from pathlib import Path
import subprocess,os,json,hashlib
root=Path('/opt/netplus/cloud-source-private')
manifest=json.loads((root/'backup-evidence.json').read_text())
valid=[p for p in root.glob('source-*.dump') if hashlib.file_digest(p.open('rb'),'sha256').hexdigest()==manifest['archive_sha256']]
assert len(valid)==1 and manifest['encrypted_repository_read_check']=='pass'
print('existing_verified_backup',valid[0].name,valid[0].stat().st_size,flush=True)
env=dict(os.environ,PGPASSFILE=str(root/'access/cloud.pgpass'),PGSSLROOTCERT=str(root/'access/supabase-root-ca.crt'),PGSSLMODE='verify-full',PGCONNECT_TIMEOUT='15',PGOPTIONS='-c statement_timeout=15000 -c default_transaction_read_only=on')
query="select json_build_object('users',(select count(*) from auth.users),'orders',(select count(*) from public.orders),'wallets',(select count(*) from public.wallets),'objects',(select count(*) from storage.objects),'mfa',(select count(*) from auth.mfa_factors));"
p=subprocess.run(['psql','-X','-At','-w','-h','aws-1-ap-southeast-1.pooler.supabase.com','-p','5432','-U','postgres.wplwkxppjsiddwkjwlot','-d','postgres','-c',query],env=env,capture_output=True,text=True,timeout=55)
if p.returncode:
 print('cloud_current_inventory_failed',p.stderr[:500],flush=True)
else:
 Path('/opt/netplus/native-private/cloud-current-counts.json').write_text(p.stdout)
 print('cloud_current_counts',p.stdout.strip(),flush=True)
schema=Path('/opt/netplus/native-private/source-schema.sql')
with schema.open('wb') as out:
 subprocess.run(['docker','exec','netplus_migration-db-1','pg_dump','-U','supabase_admin','-d','postgres','--schema-only','--no-owner','--no-acl','-n','auth','-n','storage','-n','public','-n','arianagame_private'],stdout=out,check=True,timeout=60)
print('application_schema_bytes',schema.stat().st_size,flush=True)
PY
