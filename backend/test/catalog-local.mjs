// Synthetic catalog window/visibility regression on the existing local Docker lab.
import pg from 'pg';
import assert from 'node:assert/strict';
import {randomUUID,randomBytes} from 'node:crypto';
import {readFile,writeFile} from 'node:fs/promises';
import {createApp} from '../src/app.mjs';
import {database} from '../src/db.mjs';
import {digest} from '../src/security.mjs';
const dir=new URL('../build/optimization/',import.meta.url);
const conf=JSON.parse(await readFile((await readFile(new URL('config-path.txt',dir),'utf8')).trim(),'utf8'));
assert(conf.host==='127.0.0.1'&&conf.port===55492&&conf.database==='jahannet');
const admin=new pg.Client(conf);await admin.connect();
assert.equal((await admin.query('SELECT id FROM jahannet_native.synthetic_lab_marker')).rows[0]?.id,'local-docker-only-20261214');
const url=new URL('postgresql://127.0.0.1:55492/jahannet');url.username=conf.user;url.password=conf.password;url.searchParams.set('options','-c role=jahannet_api');
const db=database(url.toString());await db.initialize();const app=createApp(db,{writeAuthority:false});
const uid='10000000-0000-4000-8000-000000000003',sid=randomUUID(),access=randomBytes(32).toString('base64url'),prefix='SYN-CATALOG-'+randomUUID();
let template;
try{
 await admin.query("INSERT INTO auth.sessions(id,user_id,aal,not_after) VALUES($1,$2,'aal2',now()+interval '1 hour')",[sid,uid]);
 await admin.query("INSERT INTO jahannet_native.sessions(id,user_id,access_hash,refresh_hash,access_expires,refresh_expires,aal,amr) VALUES($1,$2,$3,$4,now()+interval '1 hour',now()+interval '1 hour','aal2','[{\"method\":\"password\"},{\"method\":\"totp\"}]')",[sid,uid,digest(access),digest(randomUUID())]);
 template=(await admin.query("SELECT to_jsonb(p) value FROM public.products p JOIN public.games g ON g.id=p.game_id WHERE g.is_active LIMIT 1")).rows[0]?.value;assert(template);
 await admin.query('SET ROLE jahannet_owner');
 await admin.query(`INSERT INTO public.products SELECT (jsonb_populate_record(NULL::public.products,$1::jsonb||jsonb_build_object('id',$2::text||'-'||lpad(n::text,4,'0'),'title',$2::text||CASE WHEN n=79 THEN ' literal %_' ELSE ' product' END,'is_active',false,'catalog_visible',true,'sort_order',n%3))).* FROM generate_series(1,153)n`,[template,prefix]);
 await admin.query('RESET ROLE');
 const get=async p=>{const r=await app.request('/api/catalog-pages/catalog_products?'+new URLSearchParams(p),{headers:{authorization:'Bearer '+access,'x-real-ip':'synthetic-catalog'}});assert.equal(r.status,200);return r.json();};
 const ids=[];let cursor=null,pages=0;
 do{const p=await get({q:prefix,visible:'true',...(cursor?{after_at:cursor.at,after_id:cursor.id}:{})});
 assert(p.rows.length<=50);assert(p.rows.every(x=>x.catalog_visible&&!x.is_active&&x.game?.id===template.game_id));ids.push(...p.rows.map(x=>x.id));cursor=p.next;assert(++pages<10);}while(cursor);
 assert.equal(ids.length,153);assert.equal(new Set(ids).size,153);
 const literal=await get({q:'%_'});assert(literal.rows.some(x=>x.id===prefix+'-0079'));
 const beyond=await get({id:prefix+'-0153'});assert.equal(beyond.rows[0].id,prefix+'-0153');
 const evidence={result:'pass',synthetic:true,productionModified:false,rows:153,pages,maxRowsPerResponse:50,joinedParent:true,previewWithoutSale:true,literalSearch:true,directDetailsBeyondFirstWindow:true};
 await writeFile(new URL('catalog.json',dir),JSON.stringify(evidence,null,2));console.log(JSON.stringify(evidence));
}finally{
 await admin.query('RESET ROLE');await admin.query('DELETE FROM public.products WHERE id LIKE $1',[prefix+'%']);await admin.query('DELETE FROM auth.sessions WHERE id=$1',[sid]);
 await db.pool.end();await admin.end();
}
