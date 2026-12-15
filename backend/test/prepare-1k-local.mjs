import pg from 'pg';
import assert from 'node:assert/strict';
import {readFile,writeFile} from 'node:fs/promises';
const dir=new URL('../build/optimization/',import.meta.url),conf=JSON.parse(await readFile((await readFile(new URL('config-path.txt',dir),'utf8')).trim(),'utf8'));
assert(conf.host==='127.0.0.1'&&conf.port===55492&&conf.database==='jahannet');
const original=new pg.Client(conf);await original.connect();
try{
 assert.equal((await original.query('select id from jahannet_native.synthetic_lab_marker')).rows[0]?.id,'local-docker-only-20261214');
 // Keep the original 100k fixture and financial records intact. Only a disposable copy is reduced.
 await original.query('CREATE DATABASE jahannet_1k_lab TEMPLATE jahannet');
}finally{await original.end();}
const lab=new pg.Client({...conf,database:'jahannet_1k_lab'});await lab.connect();
try{
 assert.equal((await lab.query('select current_database() name')).rows[0].name,'jahannet_1k_lab');
 assert.equal((await lab.query('select id from jahannet_native.synthetic_lab_marker')).rows[0]?.id,'local-docker-only-20261214');
 const prefix="user_id IN (SELECT id FROM auth.users WHERE email ~ '^perf-[0-9]+@test[.]invalid$')";
 assert.equal(Number((await lab.query('select count(*) n from public.ledger_transactions where '+prefix)).rows[0].n),0);
 assert.equal(Number((await lab.query('select count(*) n from public.orders where '+prefix)).rows[0].n),0);
 assert.equal(Number((await lab.query('select count(*) n from public.wallets where balance_minor<>0 AND '+prefix)).rows[0].n),0);
 const before=(await lab.query("select md5(string_agg(row_to_json(x)::text,'' ORDER BY id)) hash from public.ledger_transactions x")).rows[0].hash;
 const deleted=await lab.query("DELETE FROM auth.users WHERE email ~ '^perf-[0-9]+@test[.]invalid$' AND id::text LIKE '70000000-0000-4000-8000-%' AND substring(email from '^perf-([0-9]+)')::int>1000");
 assert.equal(Number((await lab.query("select count(*) n from auth.users where email like 'perf-%@test.invalid'")).rows[0].n),1000);
 assert.equal((await lab.query("select md5(string_agg(row_to_json(x)::text,'' ORDER BY id)) hash from public.ledger_transactions x")).rows[0].hash,before);
 const result={syntheticCloneOnly:true,originalUnchanged:true,removedUnreferencedSyntheticAccounts:deleted.rowCount,ledgerUnchanged:true};
 await writeFile(new URL('prepare-1k.json',dir),JSON.stringify(result,null,2));console.log(JSON.stringify(result));
}finally{await lab.end();}
