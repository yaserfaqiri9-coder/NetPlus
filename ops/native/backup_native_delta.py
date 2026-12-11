import os,json,subprocess,gzip,hashlib,datetime,io,re
from pathlib import Path
os.umask(0o077)
root=Path('/opt/netplus/native-private')
assert json.loads((root/'native-authority-handoff.json').read_text())['native_only_financial_writer']
baseline=json.loads((root/'handoff-inventory.json').read_text())
hashes={(i['schema'],i['table']):i['sha256'] for i in baseline['tables']}
def pg(q):
 return subprocess.check_output(['sudo','-n','-u','postgres','psql','-XqAt','-v','ON_ERROR_STOP=1','-d','jahannet'],input=q,text=True)
tables=[tuple(o.split('.')) for o in pg("select schemaname||'.'||tablename from pg_tables where schemaname in ('public','auth','storage','arianagame_private','jahannet_native') order by 1;").splitlines()]
assert all(re.fullmatch(r'[a-z0-9_]+',v) for t in tables for v in t)
q="BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY; SET LOCAL TIME ZONE 'UTC'; SET LOCAL statement_timeout='2min';"
for s,t in tables:
 q+=f"""select coalesce(json_agg(row_to_json(r) order by row_to_json(r)::text collate "C"),'[]'::json) from "{s}"."{t}" r;"""
lines=pg(q+'COMMIT;').splitlines();assert len(lines)==len(tables)
delta=[]
for (s,t),line in zip(tables,lines):
 rows=json.loads(line)
 h=hashlib.sha256(json.dumps(rows,sort_keys=True,separators=(',',':')).encode()).hexdigest()
 if hashes.get((s,t))!=h:delta.append({'schema':s,'table':t,'rows':rows})
dest=root/'native-current-delta.json.gz'
with (root/'native-current-delta.next').open('wb') as out:
 with gzip.GzipFile(filename='',fileobj=out,mode='wb',mtime=0) as f:f.write(json.dumps({'base':baseline['utc'],'tables':delta},separators=(',',':')).encode())
os.replace(root/'native-current-delta.next',dest)
repo='/opt/netplus/lab-private/cloud-source-encrypted'
env=dict(os.environ,RESTIC_REPOSITORY=repo,RESTIC_PASSWORD_FILE='/opt/netplus/lab-private/restic-password')
assert Path(repo,'config').is_file()
schema=root/'native-schema.sql';tmp=root/'native-schema.next'
with tmp.open('wb') as out:subprocess.run(['sudo','-n','-u','postgres','pg_dump','--schema-only','--no-owner','-d','jahannet'],stdout=out,check=True)
os.replace(tmp,schema)
paths=[dest,schema,root/'identity-encryption.key',root/'handoff-inventory.json',Path(baseline['delta_path']),root/'source-current-inventory.json',Path(json.loads((root/'source-current-inventory.json').read_text())['delta_path']),Path('/var/lib/jahannet/files')]
subprocess.run(['restic','backup','--quiet','--tag','jahannet-native-delta',*map(str,paths)],env=env,check=True)
print('native delta archived',len(delta),'changed tables',dest.stat().st_size,'bytes')
