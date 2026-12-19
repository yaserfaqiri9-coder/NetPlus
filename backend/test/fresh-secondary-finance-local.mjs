// Reconstruct only schema in a new disposable database; preserve every existing lab.
import assert from 'node:assert/strict';
import {spawnSync} from 'node:child_process';
import {readFile,writeFile,mkdtemp,rm} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
const dir=new URL('../build/optimization/',import.meta.url);
const conf=JSON.parse(await readFile((await readFile(new URL('config-path.txt',dir),'utf8')).trim(),'utf8'));
assert(conf.host==='127.0.0.1'&&conf.port===55492&&conf.database==='jahannet'&&conf.user==='postgres');
const name='jahannet-optimization-lab',target='jahannet_secondary_finance_'+Date.now(),privateDir=await mkdtemp(join(tmpdir(),'jahan-integration-'));
const run=(args,input)=>{const p=spawnSync('docker',args,{input,encoding:'utf8',maxBuffer:8*1024*1024});assert.equal(p.status,0,p.stderr.slice(0,500));return p.stdout;};
const info=JSON.parse(run(['inspect',name]))[0];assert.equal(info.Config.Labels['com.novatech.jahannet.synthetic'],'20261214');assert(info.State.Running);
assert.equal(run(['exec',name,'psql','-U','postgres','-d','jahannet','-Atc','SELECT id FROM jahannet_native.synthetic_lab_marker']).trim(),'local-docker-only-20261214');
let created=false;
try{
 run(['exec',name,'createdb','-U','postgres','-O','jahannet_owner','-T','template0',target]);created=true;
 // Schema only; no customer, account, ledger or document row is copied.
 run(['exec',name,'sh','-c','pg_dump --schema-only -U postgres -d jahannet | psql -q -v ON_ERROR_STOP=1 -U postgres -d '+target]);
 run(['exec',name,'psql','-U','postgres','-d',target,'-v','ON_ERROR_STOP=1','-c',"INSERT INTO jahannet_native.synthetic_lab_marker VALUES('local-docker-only-20261214')"]);
 run(['exec',name,'psql','-U','postgres','-d',target,'-v','ON_ERROR_STOP=1','-c',"INSERT INTO public.hawala_settings(id) VALUES(true); INSERT INTO public.app_settings(id) VALUES('global'); INSERT INTO storage.buckets(id,name,public) VALUES('receipts','receipts',false),('catalog-media','catalog-media',true),('netplus-payment-media','netplus-payment-media',false);"]);
 const migration=await readFile(new URL('../sql/20261215-manager-secondary.sql',import.meta.url),'utf8');
 run(['exec','-i',name,'psql','-U','postgres','-d',target,'-v','ON_ERROR_STOP=1'],"SET jahannet.manager_secondary_migration='owner-approved-v2'; SET jahannet.manager_secondary_review_sha256='"+'2'.repeat(64)+"';\n"+migration+"\nUPDATE jahannet_native.manager_auth_policy SET enforce_secondary=true;");
 const currencyMigration=await readFile(new URL('../sql/20261217-customer-currency.sql',import.meta.url),'utf8');
 run(['exec','-i',name,'psql','-U','postgres','-d',target,'-v','ON_ERROR_STOP=1'],
   "SET ROLE jahannet_owner; SET jahannet.financial_migration='reviewed';\n"+currencyMigration);
 const path=join(privateDir,'connection.json');await writeFile(path,JSON.stringify({...conf,database:target}),{mode:0o600});
 const p=spawnSync(process.execPath,['test/hawala.integration.mjs'],{cwd:new URL('../',import.meta.url),env:{...process.env,JAHAN_MANAGER_POLICY_TEST:'dual-static-password-v2',JAHAN_LOCAL_SYNTHETIC_CONFIG:path,JAHAN_HAWALA_SYNTHETIC_LAB:target},encoding:'utf8',maxBuffer:4*1024*1024});
 process.stdout.write(p.stdout);if(p.status!==0){process.stderr.write(p.stderr);process.exitCode=1;}
 else await writeFile(new URL('fresh-secondary-finance-23.json',dir),JSON.stringify({result:'pass',synthetic:true,productionModified:false,schemaOnlyCopy:true,originalLabPreserved:true},null,2));
}finally{if(created)run(['exec',name,'dropdb','-U','postgres','--force',target]);await rm(privateDir,{recursive:true,force:true});}
