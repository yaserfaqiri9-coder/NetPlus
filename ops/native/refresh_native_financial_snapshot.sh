set -eu
[ "$(hostname)" = vmi2995128 ]
curl -fsS http://127.0.0.1:18185/health | python3 -c "import json,sys; assert json.load(sys.stdin)['write_authority'] is False"
sudo -n python3 - <<'PY'
from pathlib import Path
import subprocess,json,gzip,hashlib,re
root=Path('/opt/netplus/native-private')
base=json.loads((root/'source-current-inventory.json').read_text())
snap=json.loads((root/'handoff-inventory.json').read_text())
data=json.load(gzip.open(snap['delta_path'],'rt'))
assert data['baseline']==base['utc']
def literal(x):return "'"+x.replace("'","''")+"'"
def run(s):
 return subprocess.run(['sudo','-u','postgres','psql','-XqAt','-v','ON_ERROR_STOP=1','-d','jahannet'],input=s,text=True,capture_output=True,check=True)
def failunless(expr):return "DO $$ BEGIN IF NOT ("+expr+") THEN RAISE EXCEPTION 'standby reconciliation mismatch'; END IF; END $$;"
sql=["BEGIN; SET LOCAL lock_timeout='3s'; SET LOCAL statement_timeout='15s'; SET LOCAL TIME ZONE 'UTC';",failunless("current_database()='jahannet'")]
financial={'wallets','audit_logs','ledger_transactions','notifications','orders','order_status_history','deposit_requests'}
tables=[t for t in data['tables'] if t['schema']=='public' and t['table'] in financial]
for t in tables:
 name=t['table']; full='public.'+name
 sql+=['LOCK TABLE '+full+' IN SHARE ROW EXCLUSIVE MODE;']
 query="select coalesce(json_agg(row_to_json(r) order by row_to_json(r)::text COLLATE \"C\"),'[]'::json) from "+full+" r"
 rows=json.loads(run("SET TIME ZONE 'UTC';"+query).stdout)
 desired=t['rows']; baseline=next(i for i in base['tables'] if i['schema']=='public' and i['table']==name)
 canon=lambda r:hashlib.sha256(json.dumps(r,sort_keys=True,separators=(',',':')).encode()).hexdigest()
 if canon(rows)==canon(desired):continue
 assert canon(rows)==baseline['sha256']
 # Recheck original content while holding the table lock. Never delete ledger or audit entries.
 arr=lambda r:literal(json.dumps(r,separators=(',',':'),ensure_ascii=True))+'::jsonb'
 sql+=[failunless('('+query+')::jsonb='+arr(rows))]
 pk=run("select a.attname from pg_index i join pg_attribute a on a.attrelid=i.indrelid and a.attnum=any(i.indkey) where i.indrelid="+literal(full)+"::regclass and i.indisprimary;").stdout.splitlines()
 assert len(pk)==1 and re.fullmatch('[a-z_]+',pk[0]);k=pk[0];old={r[k]:r for r in rows};new={r[k]:r for r in desired}
 assert old.keys()<=new.keys()
 for key,row in new.items():
  if old.get(key)==row:continue
  if key in old:
   assert name=='wallets' and all(row[x]==old[key][x] for x in row if x not in ('balance_minor','updated_at'))
   sql+=['UPDATE '+full+' SET balance_minor=r.balance_minor,updated_at=r.updated_at FROM jsonb_populate_record(NULL::'+full+','+arr(row)+') r WHERE '+full+'.'+k+'=r.'+k+';']
  else:
   sql+=['INSERT INTO '+full+' SELECT * FROM jsonb_populate_record(NULL::'+full+','+arr(row)+');']
 sql+=[failunless('('+query+')::jsonb='+arr(desired))]
# Replaying source rows must not execute business triggers or emit a second entry.
sql.insert(1,'SET LOCAL session_replication_role=replica;')
sql+=['COMMIT;']
try:run('\n'.join(sql))
except subprocess.CalledProcessError as e:
 print('transaction aborted, SQLSTATE diagnostic:',e.stderr.splitlines()[0][:130]);raise SystemExit(1)
print('read_only_financial_snapshot_matched',[t['table'] for t in tables],snap['utc'])
PY
