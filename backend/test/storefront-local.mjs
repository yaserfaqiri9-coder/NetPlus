// Public projection keysets, using only the pre-existing synthetic local database.
import pg from 'pg';
import assert from 'node:assert/strict';
import {readFile,writeFile} from 'node:fs/promises';
import {createApp} from '../src/app.mjs';
import {database} from '../src/db.mjs';
const dir=new URL('../build/optimization/',import.meta.url),conf=JSON.parse(await readFile((await readFile(new URL('config-path.txt',dir),'utf8')).trim(),'utf8'));
assert(conf.host==='127.0.0.1'&&conf.port===55492&&conf.database==='jahannet');
const admin=new pg.Client(conf);await admin.connect();assert.equal((await admin.query('SELECT id FROM jahannet_native.synthetic_lab_marker')).rows[0]?.id,'local-docker-only-20261214');
const u=new URL('postgresql://127.0.0.1:55492/jahannet');u.username=conf.user;u.password=conf.password;u.searchParams.set('options','-c role=jahannet_api');
const db=database(u.toString()),app=createApp(db,{writeAuthority:false});
try{
 for(const kind of ['service','product','banner']){
  const all=[];let cursor=null;
  do{const p=new URLSearchParams({kind});if(cursor){p.set('after_at',cursor.at);p.set('after_id',cursor.id);}
   const r=await app.request('/api/storefront-page?'+p);assert.equal(r.status,200);const page=await r.json();assert(page.rows.length<=50);all.push(...page.rows.map(x=>x.id));cursor=page.next;
  }while(cursor);
  assert.equal(all.length,new Set(all).size);assert.equal(all.length,Number((await admin.query('SELECT count(*) n FROM jahannet_native.guest_catalog WHERE kind=$1',[kind])).rows[0].n));
 }
 const evidence={result:'pass',synthetic:true,productionModified:false,unauthenticatedPublicProjectionOnly:true,allKindsPaged:true};
 await writeFile(new URL('storefront.json',dir),JSON.stringify(evidence,null,2));console.log(JSON.stringify(evidence));
}finally{await db.pool.end();await admin.end();}
