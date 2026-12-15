// Isolated PostgreSQL integration for keyset windows. Synthetic accounts only; no .env.
import pg from 'pg';
import assert from 'node:assert/strict';
import {readFile,writeFile,mkdtemp,rm} from 'node:fs/promises';
import {randomUUID,randomBytes} from 'node:crypto';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {database} from '../src/db.mjs';
import {createApp} from '../src/app.mjs';
import {digest} from '../src/security.mjs';
import {exactJson} from '../src/json.mjs';
const dir=new URL('../build/optimization/',import.meta.url);
const conf=JSON.parse(await readFile((await readFile(new URL('config-path.txt',dir),'utf8')).trim(),'utf8'));
assert(conf.host==='127.0.0.1'&&conf.port===55492&&conf.database==='jahannet'&&conf.user==='postgres');
const admin=new pg.Client(conf);await admin.connect();
assert.equal((await admin.query('SELECT id FROM jahannet_native.synthetic_lab_marker')).rows[0]?.id,'local-docker-only-20261214');
const url=new URL('postgresql://127.0.0.1:55492/jahannet');url.username=conf.user;url.password=conf.password;url.searchParams.set('options','-c role=jahannet_api');
const db=database(url.toString()),root=await mkdtemp(join(tmpdir(),'jahan-pages-'));
const app=createApp(db,{writeAuthority:true,filesRoot:root,managerPasskeys:false});
const actors={};
let checks=0;
async function get(actor,path,status=200){
 const r=await app.request('/api/'+path,{headers:{authorization:'Bearer '+actors[actor].access,'x-real-ip':'pages-'+actor}});
 assert.equal(r.status,status,path+': '+await r.clone().text());
 if(status===200)return exactJson.parse(await r.text());
}
async function all(actor,table,filters={}){
 const rows=[];let cursor=null,pages=0;
 do{
  const p=new URLSearchParams(filters);if(cursor){p.set('after_at',cursor.at);p.set('after_id',cursor.id);}
  const page=await get(actor,'pages/'+table+'?'+p);assert(page.rows.length<=50);rows.push(...page.rows);
  assert(!page.next||JSON.stringify(page.next)!==JSON.stringify(cursor));cursor=page.next;assert(++pages<30);
 }while(cursor);
 return rows;
}
try{
 for(const [name,role] of [['one','customer'],['two','customer'],['manager','admin']]){
  const id=randomUUID(),sid=randomUUID(),access=randomBytes(32).toString('base64url');
  await admin.query("INSERT INTO auth.users(id,email,email_confirmed_at,raw_app_meta_data,raw_user_meta_data) VALUES($1,$2,now(),jsonb_build_object('provider','email'),$3)",[id,'pages-'+id+'@test.invalid',JSON.stringify({full_name:name==='one'?'Synthetic %_ literal':'Synthetic pages '+name})]);
  if(role==='admin'){await admin.query('SET ROLE jahannet_owner');try{await admin.query("UPDATE public.profiles SET role='admin' WHERE id=$1",[id]);}finally{await admin.query('RESET ROLE');}}
  const aal=role==='admin'?'aal2':'aal1',amr=JSON.stringify([{method:'password'},...(role==='admin'?[{method:'totp'}]:[])]);
  await admin.query("INSERT INTO auth.sessions(id,user_id,aal,not_after) VALUES($1,$2,$3,now()+interval '1 hour')",[sid,id,aal]);
  await admin.query("INSERT INTO jahannet_native.sessions(id,user_id,access_hash,refresh_hash,access_expires,refresh_expires,aal,amr) VALUES($1,$2,$3,$4,now()+interval '1 hour',now()+interval '1 hour',$5,$6)",[sid,id,digest(access),digest(randomUUID()),aal,amr]);
  actors[name]={id,sid,access};
 }
 await db.initialize();
 const expected=(await admin.query(`INSERT INTO public.notifications(id,user_id,title,body,type,is_read,created_at)
 SELECT gen_random_uuid(),$1,'Synthetic page '||n,'No customer data','system',false,
 '2026-12-14T01:00:00Z'::timestamptz+((n%3)::text||' microseconds')::interval FROM generate_series(1,153)n RETURNING id,created_at`,[actors.one.id])).rows;
 await admin.query("INSERT INTO public.notifications(id,user_id,title,body,type,is_read) VALUES(gen_random_uuid(),$1,'Other owner','synthetic','system',false)",[actors.two.id]);
 const result=await all('one','notifications',{user_id:actors.one.id});
 assert.equal(result.length,153);assert.equal(new Set(result.map(r=>r.id)).size,153);assert.deepEqual(new Set(result.map(r=>r.id)),new Set(expected.map(r=>r.id)));
 assert.equal((await all('two','notifications',{user_id:actors.one.id})).length,0);checks++;
 const literal=await all('manager','profiles',{q:'%_',id:actors.one.id});
 assert.equal((await all('manager','profiles',{q:'%_',id:actors.two.id})).length,0);assert.equal(literal.length,1);assert.equal(literal[0].id,actors.one.id);assert.equal(literal[0].wallet.user_id,actors.one.id);checks++;
 await get('one','pages/notifications?after_at=invalid&after_id='+randomUUID(),400);
 await get('one','pages/notifications?after_at=2026-12-14T00:00:00Z',400);
 await get('one','pages/notifications?order=id.desc',400);
 await get('one','pages/wallets',404);checks++;
 const ledgerBefore=(await admin.query("SELECT count(*)::text n,coalesce(sum(amount_minor),0)::text total FROM public.ledger_transactions")).rows[0];
 const template=(await admin.query('SELECT to_jsonb(o) value FROM public.orders o LIMIT 1')).rows[0]?.value;
 assert(template,'Run the local financial integration first for a synthetic order template');
 const fixtureAt=new Date(Date.now()+100*365*86400000).toISOString();
 const arrivals=(await admin.query(`INSERT INTO public.orders
 SELECT (jsonb_populate_record(NULL::public.orders,$1::jsonb||jsonb_build_object(
 'id',gen_random_uuid(),'order_number','SYN-PAGE-'||n||'-'||$2::text,'user_id',$3::uuid,
 'idempotency_key','page-'||gen_random_uuid()::text,'status','pending','rejection_reason',NULL,
 'price_minor',CASE WHEN n=1 THEN 9007199254740993::bigint ELSE ($1::jsonb->>'price_minor')::bigint END,
 'created_at',($4::timestamptz+interval '1 microsecond'),'updated_at',($4::timestamptz+interval '1 microsecond')))).*
 FROM generate_series(1,503)n RETURNING id`,[exactJson.stringify(template),randomUUID(),actors.one.id,fixtureAt])).rows;
 const orderRows=await all('one','orders',{q:'SYN-PAGE-',user_id:actors.one.id,status:'open'});
 assert.equal(orderRows.length,503);assert.equal(new Set(orderRows.map(x=>x.id)).size,503);
 assert.equal(orderRows.filter(x=>String(x.price_minor)==='9007199254740993').length,1);checks++;
 const compact=[];let cursor=null;
 do{const p=new URLSearchParams();if(cursor){p.set('after_at',cursor.at);p.set('after_id',cursor.id);}
 const page=await get('manager','manager/order-arrivals?'+p);assert(page.rows.length<=250);compact.push(...page.rows);cursor=page.next;}while(cursor);
 assert.equal(compact.length,503);assert.deepEqual(new Set(compact.map(x=>x.id)),new Set(arrivals.map(x=>x.id)));assert(compact.every(x=>x.open));checks++;
 const scan=[];cursor=null;
 do{const p=new URLSearchParams({since_ms:String(Date.parse(fixtureAt))});if(cursor){p.set('after_at',cursor.at);p.set('after_id',cursor.id);}
 const page=await get('manager','manager/order-arrivals?'+p);scan.push(...page.rows);cursor=page.next;}while(cursor);
 assert.equal(new Set(scan.map(x=>x.id)).size,503);
 await get('one','manager/order-arrivals',403);
 await admin.query("UPDATE jahannet_native.sessions SET aal='aal1',amr='[{\"method\":\"password\"}]' WHERE id=$1",[actors.manager.sid]);
 await get('manager','manager/order-arrivals',403);
 assert.equal((await all('manager','profiles')).length,1);checks++;
 const ledgerAfter=(await admin.query("SELECT count(*)::text n,coalesce(sum(amount_minor),0)::text total FROM public.ledger_transactions")).rows[0];
 assert.deepEqual(ledgerAfter,ledgerBefore);checks++;
 const evidence={result:'pass',checks,synthetic:true,productionModified:false,notificationRows:153,orderRows:503,businessWindow:50,arrivalWindow:250,microsecondBoundaries:true,exactBigint:true,literalWildcardSearch:true,ownerIsolation:true,managerGate:true,financialLedgerUnchanged:true};
 await writeFile(new URL('pages.json',dir),JSON.stringify(evidence,null,2));console.log(JSON.stringify(evidence));
}finally{await db.pool.end();await admin.end();await rm(root,{recursive:true,force:true});}
