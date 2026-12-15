// Financial overload/reconnection contract. Real PostgreSQL, disposable local marker only.
import pg from 'pg';
import assert from 'node:assert/strict';
import {readFile,writeFile,mkdtemp,rm} from 'node:fs/promises';
import {randomUUID,randomBytes} from 'node:crypto';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {performance} from 'node:perf_hooks';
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
const db=database(url.toString()),root=await mkdtemp(join(tmpdir(),'jahan-finance-load-'));
const app=createApp(db,{writeAuthority:true,filesRoot:root,managerPasskeys:false}),actors={};
async function post(actor,name,payload,ip='local-finance-load'){
 const r=await app.request('/api/rpc/'+name,{method:'POST',headers:{authorization:'Bearer '+actors[actor].access,'content-type':'application/json','x-real-ip':ip},body:exactJson.stringify(payload)});
 return {status:r.status,body:exactJson.parse(await r.text())};
}
async function ok(actor,name,payload){const r=await post(actor,name,payload);assert.equal(r.status,200,exactJson.stringify(r));return r.body;}
const balance=async()=>BigInt((await admin.query('SELECT balance_minor FROM public.wallets WHERE user_id=$1',[actors.customer.id])).rows[0].balance_minor);
try{
 for(const name of ['customer','manager']){
  const id=randomUUID(),sid=randomUUID(),access=randomBytes(32).toString('base64url'),manager=name==='manager';
  await admin.query("INSERT INTO auth.users(id,email,email_confirmed_at,raw_app_meta_data,raw_user_meta_data) VALUES($1,$2,now(),jsonb_build_object('provider','email'),jsonb_build_object('full_name','Synthetic financial load'))",[id,'finance-load-'+id+'@test.invalid']);
  await admin.query('SET ROLE jahannet_owner');
  try{await admin.query("UPDATE public.profiles SET currency='AFN',currency_selection_pending=false,role=$2 WHERE id=$1",[id,manager?'admin':'customer']);}finally{await admin.query('RESET ROLE');}
  const aal=manager?'aal2':'aal1',amr=JSON.stringify([{method:'password'},...(manager?[{method:'totp'}]:[])]);
  await admin.query("INSERT INTO auth.sessions(id,user_id,aal,not_after) VALUES($1,$2,$3,now()+interval '1 hour')",[sid,id,aal]);
  await admin.query("INSERT INTO jahannet_native.sessions(id,user_id,access_hash,refresh_hash,access_expires,refresh_expires,aal,amr) VALUES($1,$2,$3,$4,now()+interval '1 hour',now()+interval '1 hour',$5,$6)",[sid,id,digest(access),digest(randomUUID()),aal,amr]);actors[name]={id,sid,access};
 }
 await db.initialize();
 const opened=(await admin.query("SELECT 1 FROM jahannet_native.treasury_entry WHERE currency='AFN' AND kind='opening'")).rowCount>0;
 const doc='synthetic-load-'+randomUUID();
 await ok('manager','jahan_treasury_fund',{p_currency:'AFN',p_kind:opened?'funding':'opening',p_amount:25000,p_document:doc,p_reason:'Synthetic isolated test only',p_key:randomUUID()});
 await ok('manager','admin_adjust_wallet_balance_v2',{p_target_user_id:actors.customer.id,p_amount_minor:10000,p_is_credit:true,p_payment_reference:doc,p_notes:'Synthetic load allocation',p_idempotency_key:randomUUID(),p_expected_currency:'AFN'});
 assert.equal(await balance(),10000n);
 const price=BigInt((await admin.query("SELECT price_afn FROM public.products WHERE id='synthetic-product'")).rows[0].price_afn);
 const key=randomUUID(),payload={p_product_id:'synthetic-product',p_recipient_id:'12345678',p_notes:'Synthetic overloaded retry',p_idempotency_key:key,p_expected_currency:'AFN',p_expected_price_minor:price,p_custom_amount_minor:null};
 const start=performance.now(),first=await Promise.all(Array.from({length:32},()=>post('customer','place_order_quoted_v2',payload)));
 assert(first.some(x=>x.status===503));assert(first.some(x=>x.status===200));assert(first.every(x=>[200,503].includes(x.status)),exactJson.stringify(first));
 // Simulate losing the successful response: resend the exact persisted key/payload after overload.
 const recovered=await ok('customer','place_order_quoted_v2',payload),orderId=recovered.id;
 assert(first.filter(x=>x.status===200).every(x=>x.body.id===orderId));
 assert.equal(await balance(),10000n-price);
 const changed=await post('customer','place_order_quoted_v2',{...payload,p_notes:'changed intent'});
 assert.equal(changed.status,409);
 const count=await admin.query('SELECT count(*)::text n FROM public.orders WHERE user_id=$1 AND idempotency_key=$2',[actors.customer.id,key]);assert.equal(count.rows[0].n,'1');
 await ok('manager','jahan_order_execution',{p_order_id:orderId,p_action:'claim',p_note:'Synthetic claim'});
 const cancel={p_order_id:orderId,p_new_status:'cancelled',p_note:'Synthetic cancellation'};
 const cancels=await Promise.all(Array.from({length:16},()=>post('manager','admin_update_order_status',cancel)));
 assert(cancels.every(x=>[200,503].includes(x.status)),exactJson.stringify(cancels));
 await ok('manager','admin_update_order_status',cancel);
 assert.equal(await balance(),10000n);
 const ledger=(await admin.query("SELECT type,count(*)::text n FROM public.ledger_transactions WHERE user_id=$1 AND reference_id=$2 GROUP BY type",[actors.customer.id,recovered.order_number])).rows;
 assert.equal(ledger.find(x=>x.type==='order_refund')?.n,'1');
 assert.equal(ledger.filter(x=>x.type!=='order_refund').reduce((n,x)=>n+Number(x.n),0),1);
 assert.equal((await admin.query('SELECT count(*)::text n FROM public.ledger_transactions WHERE user_id=$1 AND balance_before_minor::numeric+CASE WHEN direction=\'credit\' THEN amount_minor ELSE -amount_minor END<>balance_after_minor',[actors.customer.id])).rows[0].n,'0');
 const evidence={result:'pass',synthetic:true,productionModified:false,purchaseConcurrency:32,cancelConcurrency:16,firstStatus:Object.fromEntries([200,503].map(s=>[s,first.filter(x=>x.status===s).length])),oneOrder:true,oneCharge:true,oneRefund:true,sameKeyRecovery:true,changedRetryDenied:true,arithmeticReconciled:true,elapsedMs:performance.now()-start,rssBytes:process.memoryUsage().rss,scope:'in-process Hono + PostgreSQL; not Internet/device or long-duration capacity'};
 await writeFile(new URL('finance-load.json',dir),JSON.stringify(evidence,null,2));console.log(JSON.stringify(evidence));
}finally{await db.pool.end();await admin.end();await rm(root,{recursive:true,force:true});}
