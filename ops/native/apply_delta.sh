set -eu
[ "$(hostname)" = vmi2995128 ]
sudo -n python3 - <<'PY'
from pathlib import Path
import subprocess,json,gzip,hashlib,re
root=Path('/opt/netplus/native-private')
inventory=json.loads((root/'source-current-inventory.json').read_text())
delta=json.load(gzip.open(inventory['delta_path'],'rt',encoding='utf-8'))
assert delta['format']=='JahanNetMutableDeltaV1'
def query(sql):
 return subprocess.run(['sudo','-u','postgres','psql','-X','-qAt','-v','ON_ERROR_STOP=1','-d','jahannet'],input="SET TIME ZONE 'UTC';\n"+sql,text=True,capture_output=True,check=True,timeout=60).stdout.strip()
assert query('select current_database()')=='jahannet'
def ident(x):
 assert re.fullmatch('[a-z_][a-z0-9_]*',x);return '"'+x+'"'
commands=["BEGIN; SET LOCAL statement_timeout='20s'; SET LOCAL session_replication_role=replica;"]
for table in delta['tables']:
 schema,name=table['schema'],table['table'];assert schema in ('public','auth','storage','arianagame_private')
 full=ident(schema)+'.'+ident(name)
 attrs=json.loads(query("select json_agg(json_build_object('name',attname,'generated',attgenerated)) from pg_attribute where attrelid='"+schema+'.'+name+"'::regclass and attnum>0 and not attisdropped"))
 cols=[a['name'] for a in attrs if not a['generated']]
 expected=set(a['name'] for a in attrs)
 assert all(set(row)<=expected for row in table['rows']),'Source columns missing from final schema'
 commands.append('DELETE FROM '+full+';')
 if table['rows']:
  payload=json.dumps(table['rows'],separators=(',',':'),ensure_ascii=True).replace("'","''")
  fields=','.join(map(ident,cols))
  commands.append('INSERT INTO '+full+'('+fields+') SELECT '+fields+' FROM json_populate_recordset(NULL::'+full+", '"+payload+"'::json);")
commands.append('COMMIT;')
with (root/'delta-apply.log').open('w') as log:
 p=subprocess.run(['sudo','-u','postgres','psql','-X','-q','-v','ON_ERROR_STOP=1','-d','jahannet'],input='\n'.join(commands),text=True,stdout=log,stderr=log,timeout=90)
assert p.returncode==0,'Delta transaction failed; private log retained'
fail=[];matched=0
for t in inventory['tables']:
 if (t['schema'],t['table']) in [('auth','schema_migrations'),('storage','migrations')]:continue
 full=ident(t['schema'])+'.'+ident(t['table'])
 rows=json.loads(query('select coalesce(json_agg(row_to_json(r) order by row_to_json(r)::text COLLATE "C"),\'[]\'::json) from '+full+' r'))
 digest=hashlib.sha256(json.dumps(rows,sort_keys=True,separators=(',',':')).encode()).hexdigest()
 if len(rows)!=t['rows'] or digest!=t['sha256']:fail.append(t['schema']+'.'+t['table'])
 else:matched+=1
order_count=next(t['rows'] for t in inventory['tables'] if t['schema']=='public' and t['table']=='orders')
result={'scope':'native-final-database','source_snapshot':inventory['utc'],'tables_matched':matched,'mismatched':fail,'new_order_preserved':int(query('select count(*) from public.orders'))==order_count,'public_cutover':False}
(root/'reconciliation.json').write_text(json.dumps(result,indent=2))
print(json.dumps(result));assert not fail,'Do not cut over: reconciliation mismatch'
PY
