import pg from 'pg';
import assert from 'node:assert/strict';
import {readFile,writeFile} from 'node:fs/promises';
import {database} from '../src/db.mjs';
const dir=new URL('../build/optimization/',import.meta.url),conf=JSON.parse(await readFile((await readFile(new URL('config-path.txt',dir),'utf8')).trim(),'utf8'));
assert(conf.host==='127.0.0.1'&&conf.port===55492&&conf.database==='jahannet');
const admin=new pg.Client(conf);await admin.connect();
assert.equal((await admin.query('select id from jahannet_native.synthetic_lab_marker')).rows[0]?.id,'local-docker-only-20261214');
const url=new URL('postgresql://127.0.0.1:55492/jahannet');url.username=conf.user;url.password=conf.password;url.searchParams.set('options','-c role=jahannet_api');
const db=database(url.toString());
try{
 await assert.rejects(()=>db.transaction(null,q=>q.query('SELECT pg_sleep(9)')),e=>e.status===503&&e.code==='server_busy');
 assert.equal((await db.transaction(null,q=>q.query('SELECT 1 n'))).rows[0].n,1);
 const outcomes=await Promise.allSettled(Array.from({length:24},()=>db.transaction(null,q=>q.query('SELECT pg_sleep(2)'))));
 for(const item of outcomes)if(item.status==='rejected')assert.equal(item.reason.status,503);
 assert(outcomes.some(x=>x.status==='rejected')&&outcomes.some(x=>x.status==='fulfilled'));
 assert.equal((await db.transaction(null,q=>q.query("SELECT nullif(current_setting('request.jwt.claims',true),'') claims"))).rows[0].claims,null);
 const result={synthetic:true,statementTimeout503:true,poolOverload503:true,recovered:true,noClaimsLeaked:true,accepted:outcomes.filter(x=>x.status==='fulfilled').length,rejected:outcomes.filter(x=>x.status==='rejected').length};
 await writeFile(new URL('pool.json',dir),JSON.stringify(result,null,2));console.log(JSON.stringify(result));
}finally{await db.pool.end();await admin.end();}
