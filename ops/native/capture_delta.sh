set -eu
[ "$(hostname)" = vmi2995128 ]
sudo -n python3 - <<'PY'
from pathlib import Path
import subprocess,os,json,gzip,hashlib,datetime
root=Path('/opt/netplus/cloud-source-private'); dest=Path('/opt/netplus/native-private')
expected=json.loads((root/'expected-inventory.json').read_text())
tables=[t for t in expected['tables'] if (t['schema'] in ('public','auth','storage','arianagame_private'))]
# Also inventory the private finance/session fences, omitted by the original Cloud inventory.
names=[(t['schema'],t['table']) for t in tables]
env=dict(os.environ,PGPASSFILE=str(root/'access/cloud.pgpass'),PGSSLROOTCERT=str(root/'access/supabase-root-ca.crt'),PGSSLMODE='verify-full',PGCONNECT_TIMEOUT='15',PGOPTIONS='-c statement_timeout=30000 -c default_transaction_read_only=on')
cmd=['psql','-X','-At','-w','-h','aws-1-ap-southeast-1.pooler.supabase.com','-p','5432','-U','postgres.wplwkxppjsiddwkjwlot','-d','postgres']
p=subprocess.run(cmd+['-c',"select tablename from pg_tables where schemaname='arianagame_private' order by tablename"],env=env,capture_output=True,text=True,check=True,timeout=30)
names += [('arianagame_private',t) for t in p.stdout.splitlines()]
def ident(s):return '"'+s.replace('"','""')+'"'
parts=[]
for s,t in names:
 parts.append("select json_build_object('schema',%s,'table',%s,'rows',coalesce(json_agg(row_to_json(r) order by row_to_json(r)::text COLLATE \"C\"),'[]'::json)) from %s.%s r"%("'"+s+"'","'"+t+"'",ident(s),ident(t)))
query='BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY;\n'+';\n'.join(parts)+';\nCOMMIT;'
p=subprocess.run(cmd+['-q','-v','ON_ERROR_STOP=1'],input=query,env=env,capture_output=True,text=True,check=True,timeout=90)
current=[json.loads(x) for x in p.stdout.splitlines() if x.startswith('{')]
assert len(current)==len(names)
# Compare against the existing imported baseline, without creating another DB.
changed=[]; inventory=[]
for table in current:
 s,t=table['schema'],table['table']
 q='select coalesce(json_agg(row_to_json(r) order by row_to_json(r)::text COLLATE "C"),\'[]\'::json) from '+ident(s)+'.'+ident(t)+' r'
 old=subprocess.run(['docker','exec','netplus_migration-db-1','psql','-X','-qAt','-U','supabase_admin','-d','postgres','-c',q],capture_output=True,text=True,timeout=15)
 baseline=json.loads(old.stdout) if old.returncode==0 else None
 if baseline!=table['rows']:changed.append(table)
 inventory.append({'schema':s,'table':t,'rows':len(table['rows']),'sha256':hashlib.sha256(json.dumps(table['rows'],sort_keys=True,separators=(',',':')).encode()).hexdigest()})
stamp=datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%dT%H%M%SZ')
delta=dest/('mutable-delta-'+stamp+'.json.gz')
with gzip.open(delta,'wt',encoding='utf-8',compresslevel=6) as f:json.dump({'format':'JahanNetMutableDeltaV1','baseline':'existing netplus_migration snapshot','tables':changed},f,separators=(',',':'))
(dest/'source-current-inventory.json').write_text(json.dumps({'utc':stamp,'tables':inventory,'delta_path':str(delta)},indent=2))
print(json.dumps({'delta_bytes':delta.stat().st_size,'changed_tables':[t['schema']+'.'+t['table'] for t in changed],'source_order_count':next(len(t['rows']) for t in current if t['schema']=='public' and t['table']=='orders'),'cloud_modified':False}),flush=True)
PY
