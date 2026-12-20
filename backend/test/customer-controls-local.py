"""Fresh local PG cluster; never accepts a database URL or an existing data directory."""
import tempfile, os, pathlib, subprocess, socket, secrets, hashlib
P=pathlib.Path
root=P(__file__).resolve().parents[2]
os.chdir(root)
bin=P(os.environ.get('PG_BIN','C:/Program Files/PostgreSQL/18/bin'))
env={k:v for k,v in os.environ.items() if not k.startswith('PG')}
env.update(PGPASSWORD=secrets.token_urlsafe(32),PGCLIENTENCODING='UTF8')
def run(cmd,*args,sql=None):
 subprocess.run([bin/(cmd+'.exe'),*args],input=sql,encoding='utf-8',check=True,env=env)
def read(p):return P(p).read_text(encoding='utf-8-sig')
with tempfile.TemporaryDirectory(dir='build') as tmp:
 data=P(tmp).resolve()/'data'
 with socket.socket() as sock:
  sock.bind(('127.0.0.1',0));port=str(sock.getsockname()[1])
 pw=data.parent/'pw'
 pw.write_text(env['PGPASSWORD'])
 run('initdb','-D',data,'-U','postgres','--auth=scram-sha-256','--pwfile',pw,'--locale=C','-E','UTF8','--no-sync')
 pw.unlink()
 run('pg_ctl','-D',data,'-l',data.parent/'pg.log','-o','-h 127.0.0.1 -p '+port,'-w','start')
 try:
  def execute(sql):run('psql','-X','-q','-h','127.0.0.1','-p',port,'-U','postgres','-d','postgres','-v','ON_ERROR_STOP=1',sql=sql)
  bootstrap=read('backend/test/local-postgres.mjs').split('const bootstrap=' + chr(96))[1].split(chr(96)+';')[0]
  files=sorted(P('supabase/migrations').glob('[0-9]*_*.sql'))
  base='native order-execution treasury guest-catalog registration manager-passkeys api-grants 20261213-hawala 20261213-registration-photos 20261214-wallet-retry completed-order-contract'.split()
  sql="CREATE DATABASE jahannet;\n\\connect jahannet\n"+bootstrap+'\n'+'\n'.join(map(read,files))
  sql+="\nSET jahannet.hawala_migration='reviewed'; SET jahannet.financial_migration='reviewed';\n"
  sql+='\n'.join(read('backend/sql/'+p+'.sql') for p in base)
  secondary=read('backend/sql/20261215-manager-secondary.sql')
  sql+="\nRESET ROLE; SET jahannet.manager_secondary_migration='owner-approved-v2'; SET jahannet.manager_secondary_review_sha256='"+hashlib.sha256(secondary.encode()).hexdigest()+"';\n"+secondary
  sql+="\nSET ROLE jahannet_owner; SET search_path=public,extensions;\n"
  sql+='\n'.join(read('backend/sql/'+p+'.sql') for p in ['20261217-customer-currency','20261217-catalog-rates','20261217-afghan-recharge','20261217-manager-corrections'])
  sql+="\nRESET ROLE; SET jahannet.synthetic_fx='isolated';\n"+read('backend/test/afghan-recharge.synthetic.sql').split('RESET ROLE;\nSELECT set_config')[0]+"\nCOMMIT; RESET ROLE;\n"
  sql+="\nBEGIN;\n"+'\n'.join(read('backend/test/afghan-recharge.synthetic.sql').splitlines()[40:55])+"\nCOMMIT; RESET ROLE;\n"
  marker=secrets.token_hex(24)
  sql+="\nCREATE TABLE public.synthetic_lab AS SELECT '"+marker+"' AS marker;\n"
  sql+="""
CREATE TEMP VIEW financial_inventory AS SELECT jsonb_build_object(
 'profiles',(SELECT jsonb_agg(id ORDER BY id) FROM public.profiles),
 'orders',(SELECT jsonb_agg(id ORDER BY id) FROM public.orders),
 'hawalas',(SELECT jsonb_agg(id ORDER BY id) FROM public.hawala_requests),
 'receipts',(SELECT jsonb_agg(id ORDER BY id) FROM public.hawala_receipts),
 'objects',(SELECT jsonb_agg(id ORDER BY id) FROM storage.objects),
 'assets',(SELECT jsonb_agg(id ORDER BY id) FROM jahannet_native.registration_assets),
 'ledger',(SELECT jsonb_agg(id ORDER BY id) FROM public.ledger_transactions),
 'balances',(SELECT jsonb_agg(a ORDER BY currency) FROM (SELECT currency,sum(balance_minor),count(*) FROM public.wallets GROUP BY currency)a),
 'totals',(SELECT jsonb_agg(a ORDER BY currency,direction) FROM (SELECT currency,direction,sum(amount_minor),count(*) FROM public.ledger_transactions GROUP BY currency,direction)a)
) AS state;
CREATE TEMP TABLE old_inventory AS SELECT * FROM financial_inventory;
"""
  sql+="\nSET ROLE jahannet_owner;\n"+read('backend/sql/20261218-toman-adoption.sql')+'\n'+read('backend/sql/20261218-customer-controls.sql')
  sql+="\nSET ROLE jahannet_owner; SET jahannet.push_migration='reviewed';\n"+read("backend/sql/20261219-push.sql")
  sql+="\nRESET ROLE;\n"
  sql+="""DO $$ BEGIN IF (SELECT state FROM old_inventory) IS DISTINCT FROM (SELECT state FROM financial_inventory) THEN RAISE EXCEPTION 'migration drift'; END IF; END $$;
SELECT 'PASS migration inventory', (SELECT count(*) FROM public.orders) prior_orders;"""
  sql+="\nSET ROLE jahannet_owner; SET jahannet.financial_migration='reviewed';\n"+read("backend/sql/20261219-order-customer.sql")+"\nRESET ROLE;\n"
  sql+="\nRESET ROLE; ALTER TABLE jahannet_native.registrations OWNER TO postgres; GRANT SELECT ON jahannet_native.registrations TO jahannet_owner; ALTER FUNCTION public.jahan_treasury_report(text,timestamptz,timestamptz,uuid,uuid,text,bigint,integer) OWNER TO postgres;\n"+read('backend/sql/20261219-account-country.sql')
  sql+="\n"+read('backend/sql/20261220-legacy-package-providers.sql')+"\n"+read('backend/test/legacy-package-providers.synthetic.sql')
  sql+="\nRESET ROLE;\n"+read('backend/sql/20261220-catalog37.sql')
  execute(sql)
  print('SCHEMA OK',flush=True)
  subprocess.run(['node','backend/test/customer-controls-local.mjs'],env={**env,'PGPORT':port,'PGHOST':'127.0.0.1','PGDATABASE':'jahannet','PGUSER':'postgres','NETPLUS_FIXTURE':marker,'JAHANNET_ID_KEY':secrets.token_hex(32),'LAB_FILES':str(data.parent/'uploads')},check=True)
 finally:run('pg_ctl','-D',data,'-m','fast','-w','stop')
