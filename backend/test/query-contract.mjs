// Read-only contract inventory, restricted to the disposable local lab.
import pg from 'pg';
import assert from 'node:assert/strict';
import {readFile,writeFile} from 'node:fs/promises';
const dir=new URL('../build/optimization/',import.meta.url),conf=JSON.parse(await readFile((await readFile(new URL('config-path.txt',dir),'utf8')).trim(),'utf8'));
assert(conf.host==='127.0.0.1'&&conf.port===55492&&conf.database==='jahannet');
const client=new pg.Client(conf);await client.connect();
try{
 assert.equal((await client.query('select id from jahannet_native.synthetic_lab_marker')).rows[0]?.id,'local-docker-only-20261214');
 const required=['jahan_completed_order_change','jahan_completed_order_history'],found=(await client.query("SELECT proname FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='public' AND proname=ANY($1)",[required])).rows.map(x=>x.proname);
 const missing=required.filter(x=>!found.includes(x));
 await writeFile(new URL('schema-contract.json',dir),JSON.stringify({synthetic:true,missing,schemaComplete:missing.length===0,releaseAllowed:false,reason:'Schema inventory alone cannot authorize a release'},null,2));
 console.log(JSON.stringify({missing,schemaComplete:missing.length===0,releaseAllowed:false}));
 if(missing.length)process.exitCode=1;
}finally{await client.end();}
