set -eu
[ "$(hostname)" = vmi2995128 ]
sudo -n python3 - <<'PY'
from pathlib import Path
import subprocess,os,json
root=Path('/opt/netplus/cloud-source-private');work=Path('/opt/netplus/native-private')
env=dict(os.environ,PGPASSFILE=str(root/'access/cloud.pgpass'),PGSSLROOTCERT=str(root/'access/supabase-root-ca.crt'),PGSSLMODE='verify-full',PGCONNECT_TIMEOUT='15',PGOPTIONS='-c statement_timeout=20000 -c default_transaction_read_only=on')
sql="""SELECT json_build_object(
 'functions',(SELECT json_agg(json_build_object('signature',p.oid::regprocedure::text,'definition',pg_get_functiondef(p.oid))) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname IN ('public','arianagame_private') AND p.prokind='f'),
 'views',(SELECT json_agg(json_build_object('schema',schemaname,'name',viewname,'definition',definition)) FROM pg_views WHERE schemaname='public'),
 'policies',(SELECT json_agg(row_to_json(p)) FROM pg_policies p WHERE schemaname IN ('public','storage')));"""
p=subprocess.run(['psql','-X','-qAt','-w','-h','aws-1-ap-southeast-1.pooler.supabase.com','-p','5432','-U','postgres.wplwkxppjsiddwkjwlot','-d','postgres','-c',sql],env=env,capture_output=True,text=True,check=True,timeout=45)
current=json.loads(p.stdout)
(work/'source-current-application-code.json').write_text(json.dumps(current))
def target(sql):
 return subprocess.run(['sudo','-u','postgres','psql','-X','-qAt','-v','ON_ERROR_STOP=1','-d','jahannet','-c',sql],capture_output=True,text=True,check=True,timeout=30).stdout.strip()
previous=json.loads(target("SELECT coalesce(json_object_agg(p.oid::regprocedure::text,pg_get_functiondef(p.oid)),'{}') FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname IN ('public','arianagame_private') AND p.prokind='f'"))
changed=[f for f in current['functions'] if previous.get(f['signature'])!=f['definition']]
def ident(x):return '"'+x.replace('"','""')+'"'
commands=["BEGIN; SET LOCAL lock_timeout='3s'; SET LOCAL statement_timeout='20s'; SET LOCAL check_function_bodies=false; SET LOCAL ROLE jahannet_owner;"]
commands += [f['definition']+';' for f in changed]
for v in current['views'] or []:
 assert v['name'] in ('catalog_products',),'Unreviewed public view: stop rather than replace it'
 commands.append('CREATE OR REPLACE VIEW public.'+ident(v['name'])+' WITH (security_invoker=true,security_barrier=true) AS '+v['definition'].rstrip(';')+';')
for p in current['policies'] or []:
 assert set(p['roles'])<=set(['public','authenticated','anon','service_role']),'Policy role needs explicit review'
 table=ident(p['schemaname'])+'.'+ident(p['tablename'])
 commands.append('DROP POLICY IF EXISTS '+ident(p['policyname'])+' ON '+table+';')
 command='CREATE POLICY '+ident(p['policyname'])+' ON '+table+' AS '+p['permissive']+' FOR '+p['cmd']+' TO '+','.join(ident(r) for r in p['roles'])
 if p['qual']:command+=' USING ('+p['qual']+')'
 if p['with_check']:command+=' WITH CHECK ('+p['with_check']+')'
 commands.append(command+';')
commands.append('COMMIT;')
with (work/'application-code-reconcile.log').open('w') as log:
 result=subprocess.run(['sudo','-u','postgres','psql','-X','-q','-v','ON_ERROR_STOP=1','-d','jahannet'],input='\n'.join(commands),text=True,stdout=log,stderr=log,timeout=60)
assert result.returncode==0,'Source code reconciliation rolled back; private log retained'
print(json.dumps({'updated_application_functions':[f['signature'] for f in changed],'public_views':[v['name'] for v in current['views'] or []],'source_changed':False}))
PY
