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

import urllib.request,time,re
assert json.load(urllib.request.urlopen('http://127.0.0.1:18185/health'))['write_authority'] is False
env['PGOPTIONS']='-c statement_timeout=45000 -c lock_timeout=4000'
def cloud(q):
 p=subprocess.run(cmd+['-qAt','-v','ON_ERROR_STOP=1'],input=q,env=env,text=True,capture_output=True,timeout=60)
 if p.returncode:raise RuntimeError('source failed: '+p.stderr.splitlines()[0][:150])
 return p.stdout.strip()
def target(q):
 p=subprocess.run(['sudo','-u','postgres','psql','-XqAt','-d','jahannet','-v','ON_ERROR_STOP=1'],input=q,text=True,capture_output=True,timeout=60)
 if p.returncode:raise RuntimeError('target failed: '+p.stderr.splitlines()[0][:150])
 return p.stdout.strip()
assert target("select current_database()")=='jahannet'
assert cloud("select current_user||':'||current_database()")=='postgres:postgres'
objs=cloud("select n.nspname||'.'||c.relname from pg_class c join pg_namespace n on n.oid=c.relnamespace where c.relkind='r' and n.nspname in ('public','arianagame_private') order by 1;").splitlines()
assert 'public.wallets' in objs and 'public.ledger_transactions' in objs and len(objs)==len(set(objs)) and all(re.fullmatch(r'(public|arianagame_private)\.[a-z_]+',x) for x in objs)
assert cloud("select count(*) from pg_trigger where tgname='jahannet_handoff_lock'")=='0'
assert cloud("select count(*) from storage.objects")=='0'
name='arianagame_private.jahannet_handoff_readonly'
fence='BEGIN; CREATE FUNCTION '+name+"() RETURNS trigger LANGUAGE plpgsql SET search_path='' AS $$ BEGIN RAISE EXCEPTION 'Jahan Net moved to native API' USING ERRCODE='25006'; END $$; "
undo='BEGIN; '
for o in objs:
 fence+='CREATE TRIGGER jahannet_handoff_lock BEFORE INSERT OR UPDATE OR DELETE OR TRUNCATE ON '+o+' FOR EACH STATEMENT EXECUTE FUNCTION '+name+'(); ALTER TABLE '+o+' ENABLE ALWAYS TRIGGER jahannet_handoff_lock; '
 undo+='DROP TRIGGER jahannet_handoff_lock ON '+o+'; '
undo+='DROP FUNCTION '+name+'(); COMMIT;'
f=Path('/etc/jahannet/api.env')
old=f.read_text();assert 'WRITE_AUTHORITY=disabled' in old and old.count('WRITE_AUTHORITY=')==1
def putenv(txt):
 p=f.with_suffix('.next');p.write_text(txt);os.chmod(p,0o600);os.replace(p,f)
os.umask(0o077)
(dest/'undo-source-fence-after-native-writes-disabled.sql').write_text(undo)
# Check both sessions see the same business contents. No PII leaves the databases.
def comparison():
 queries=[]
 for o in objs+['auth.users','auth.identities','auth.mfa_factors','storage.objects']:
  expr='to_jsonb(x)'
  if o=='auth.users':expr+=" - 'last_sign_in_at' - 'updated_at'"
  if o=='auth.mfa_factors':expr+=" - 'last_challenged_at' - 'updated_at'"
  queries.append("select '"+o+":'||encode(sha256(convert_to(coalesce(string_agg(("+expr+")::text,'' order by ("+expr+")::text collate \"C\"),''),'UTF8')),'hex') from "+o+" x;")
 q="BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY; SET LOCAL TIME ZONE 'UTC'; "+' '.join(queries)+' COMMIT;'
 a=cloud(q).splitlines();b=target(q).splitlines()
 assert len(a)==len(b)==len(queries)
 return [x.split(':')[0] for x,y in zip(a,b) if x!=y]
diff=comparison();assert not diff,'source has outstanding changes '+str(diff)
cloud(fence+'COMMIT;')
publishing=False
try:
 assert cloud("select count(*) from pg_trigger where tgname='jahannet_handoff_lock' and tgenabled='A'")==str(len(objs))
 # Exercise the actual trigger without touching any row.
 cloud("DO $$ BEGIN BEGIN UPDATE public.wallets SET balance_minor=balance_minor WHERE false; RAISE EXCEPTION 'fence missing'; EXCEPTION WHEN read_only_sql_transaction THEN NULL; END; END $$;")
 diff=comparison();assert not diff,'fenced comparison differs '+str(diff)
 # Once native writes might have been served, never automatically reopen the old source.
 publishing=True
 putenv(old.replace('WRITE_AUTHORITY=disabled','WRITE_AUTHORITY=jahannet'))
 subprocess.run(['systemctl','restart','jahannet-api'],check=True)
 for _ in range(20):
  try:
   if json.load(urllib.request.urlopen('http://127.0.0.1:18185/health',timeout=2))['write_authority'] is True:break
  except OSError:pass
  time.sleep(1)
 else:raise RuntimeError('source remains fenced; verify native service')
 result={'source_app_tables_fenced':len(objs),'matched_tables':len(objs)+4,'native_only_financial_writer':True,'utc':datetime.datetime.now(datetime.timezone.utc).isoformat()}
 (dest/'native-authority-handoff.json').write_text(json.dumps(result));print(json.dumps(result))
except BaseException:
 if not publishing:cloud(undo)
 raise
PY
