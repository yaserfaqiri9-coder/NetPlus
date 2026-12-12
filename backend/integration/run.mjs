import {readFile,readdir} from 'node:fs/promises';
import pg from 'pg';
import bcrypt from 'bcryptjs';
import {randomUUID,randomBytes} from 'node:crypto';
import {database} from '../src/db.mjs';
import {createApp} from '../src/app.mjs';
import assert from 'node:assert/strict';

const host=process.argv[2];
assert.match(host,/^\/tmp\/tmp\.[A-Za-z0-9]+$/);
const opts={host,port:55437,user:'postgres',database:'postgres'};
const init=new pg.Client(opts);
await init.connect();
await init.query('CREATE ROLE jahannet_owner CREATEROLE; CREATE ROLE jahannet_api LOGIN NOINHERIT; CREATE ROLE authenticated; CREATE ROLE service_role BYPASSRLS; CREATE ROLE anon');
await init.query('CREATE DATABASE jahannet OWNER jahannet_owner');
await init.end();
const q=new pg.Client({...opts,database:'jahannet'});
await q.connect();
await q.query('CREATE PUBLICATION supabase_realtime; ALTER PUBLICATION supabase_realtime OWNER TO jahannet_owner; GRANT authenticated TO jahannet_api; GRANT authenticated TO jahannet_owner WITH ADMIN OPTION; SET ROLE jahannet_owner');
async function file(path){
  try {await q.query(await readFile(path,'utf8'))} catch(e){console.error(path,e.message,e.position,e.where);throw e}
}
await file('platform.sql');
for(const f of (await readdir('../../supabase/migrations')).sort())await file('../../supabase/migrations/'+f);
for(const f of ['native','registration','manager-passkeys','treasury','order-execution','guest-catalog','api-grants'])await file('../sql/'+f+'.sql');
const pw='abcdef',hash=await bcrypt.hash(pw,4);
const ids={};
for (const alias of ['first','second','temporary','legacy','other']) {
 const id=ids[alias]=randomUUID();
 await q.query("INSERT INTO auth.users(id,email,email_confirmed_at,encrypted_password,raw_user_meta_data,raw_app_meta_data) VALUES($1,$2,now(),$3,'{}',$4)",[id,alias+'@example.invalid',hash,JSON.stringify({provider:'email',login_username:alias,owner_bootstrap:alias==='temporary'})]);
 if(!['legacy','other'].includes(alias))await q.query("UPDATE public.profiles SET role='admin' WHERE id=$1",[id]);
}
await q.query("UPDATE auth.users SET email_confirmed_at=NULL WHERE id=$1",[ids.second]);
await q.query("UPDATE auth.users SET phone='۰۷۹ ۱۲۳-۴۵۶۷',phone_confirmed_at=now() WHERE id=$1",[ids.legacy]);
// A canonical collision must stop the migration before changing either account.
await q.query("UPDATE auth.users SET phone='0791234567' WHERE id=$1",[ids.other]);
const identitySql=await readFile('../sql/identity.sql','utf8');
await assert.rejects(q.query(identitySql),e=>e.code==='23505' && e.constraint==='native_phone_identity');
await q.query('ROLLBACK');
assert.equal((await q.query('SELECT phone FROM auth.users WHERE id=$1',[ids.legacy])).rows[0].phone,'۰۷۹ ۱۲۳-۴۵۶۷');
await q.query('UPDATE auth.users SET phone=NULL WHERE id=$1',[ids.other]);
console.log('Ambiguous phone history rejected without changing legacy identity');
await file('../sql/identity.sql');
await file('../sql/finance.sql');
console.log('Native migrations applied');
async function rollbackTest(name){
  const sql=(await readFile('../sql/'+name+'.sql','utf8')).replace(/^\\set .*$/m,'');
  assert.match(sql,/ROLLBACK;/);
  try{ await q.query('RESET ROLE'); await q.query((name==='treasury-contract-rollback'?'BEGIN;':'')+sql); }
  catch(e){console.error(name,e.message,e.where);throw e}
  await q.query('SET ROLE jahannet_owner');
  console.log(name,'passed');
}
for(const test of ['registration-rollback','recovery-existing-rollback','treasury-contract-rollback'])await rollbackTest(test);

const db=database('postgresql://jahannet_api@localhost:55437/jahannet?host='+encodeURIComponent(host));
await db.initialize();
process.env.JAHANNET_ID_KEY=randomBytes(32).toString('hex');
const config={writeAuthority:true,recoveryEnabled:true};
const app=createApp(db,config);
async function api(path,data,session,status=200){
 const r=await app.request('/api/'+path,{method:data?'POST':'GET',body:data?JSON.stringify(data):undefined,
 headers:{...(session?{authorization:'Bearer '+session.access_token}:{}),'x-real-ip':path==='auth/password'?'192.0.2.1':'192.0.2.2'}});
 const value=await r.json();
 assert.equal(r.status,status,path+' '+(value?.code||'')+' '+(value?.message||''));
 return value;
}
const login=(login,password=pw,status)=>api('auth/password',{login,password},null,status);
const a=await login('First'),b=await login('second');
assert((await login('SECOND@example.invalid')).manager_access);
await api('auth/password',{login:'second',kind:'customer',password:pw},null,400);
for(let i=0;i<10;i++)await login('first','wrong',401);
const restarted=createApp(db,config);
const throttled=await restarted.request('/api/auth/password',{method:'POST',body:JSON.stringify({login:'First',password:pw})});
assert.equal(throttled.status,429);
console.log('Rate limit persisted across API instances');
assert(a.manager_access && b.manager_access);
console.log('Two managers authenticated');
const temp=await login('temporary');
assert(!temp.manager_access);
await api('manager/registrations',undefined,temp,403);
await api('auth/password/change',{current_password:pw,password:'۱۲۳۴۵۶'},temp);
await api('auth/refresh',{refresh_token:temp.refresh_token},null,401);
assert((await login('temporary','۱۲۳۴۵۶')).manager_access);
for(const value of ['0791234567','+93791234567','93791234567','0093791234567','791234567','۰۷۹ ۱۲۳ ۴۵۶۷','٠٧٩-١٢٣-٤٥٦٧']){
 assert.equal((await login(value)).user.id,ids.legacy);
}
console.log('Temporary manager blocked, session revoked, legacy number preserved');
const registration={name:'Synthetic Customer',phone:'۰۰۹۳ (۷۸) ۱۲۳-۴۵۶۷',password:pw,confirmation:pw,nationalId:'123456'};
await api('auth/register',registration,null,202);
await api('auth/register',{...registration,phone:'0781234567'},null,202);
const pending=await api('manager/registrations',undefined,a);
assert.equal(pending.length,1);
assert.equal((await login(registration.phone)).registration_status,'pending');
const approve={action:'approve',identityVerified:true,phoneVerified:true,verifiedPhone:'٠٧٨ ١٢٣–٤٥٦٧'};
await Promise.all([a,b].map(s=>api('manager/registrations/'+pending[0].id,approve,s)));
const customer=await login(registration.phone);
assert(!customer.manager_access);
const uid=customer.user.id;
await api('manager/registrations',undefined,customer,403);
assert.equal((await api('data/wallets',undefined,customer)).length,1);
console.log('Single registration and wallet after concurrent approvals');
const rpc=(name,data,s=a,status)=>api('rpc/'+name,data,s,status);
const reportArgs={p_currency:'AFN',p_from:null,p_to:null,p_customer:null,p_manager:null,p_kind:null,p_amount:null,p_offset:0};
const report=(p_currency='AFN')=>rpc('jahan_treasury_report',{...reportArgs,p_currency});
await rpc('jahan_treasury_report',{...reportArgs,p_from:'2026-01-02T00:00:00Z',p_to:'2026-01-01T00:00:00Z'},a,400);
await rpc('jahan_treasury_report',{...reportArgs,p_offset:null},a,400);
const balance=async()=>Number((await api('data/wallets',undefined,customer))[0].balance_minor);
const adjust={p_target_user_id:uid,p_amount_minor:80,p_is_credit:true,p_payment_reference:'ref-11',p_notes:'test',p_expected_currency:'AFN',p_idempotency_key:randomUUID()};
const change=(args,s,status)=>rpc('admin_adjust_wallet_balance_v2',args,s,status);
await change(adjust,a,409);
await api('auth/password/change',{password:'abcdefg',current_password:'incorrect'},customer,403);
await change(adjust,customer,403);
assert.equal(await balance(),0);
assert.equal(customer.user.phone,'+93781234567');
for (const p_currency of ['AFN','USD','TOMAN']){
 const doc={p_currency,p_kind:'opening',p_document:'open',p_amount:100,p_reason:'test',p_key:randomUUID()};
 const fund=(args,s,status)=>rpc('jahan_treasury_fund',args,s,status);
 for(const invalid of [{p_amount:null},{p_currency:null},{p_kind:null},{p_key:null},{p_document:'   '},{p_reason:'   '}])
  await fund({...doc,...invalid},a,400);
 assert.equal((await report(p_currency)).opened,false);
 config.writeAuthority=false;
 await fund(doc,a,503);
 config.writeAuthority=true;
 await Promise.all([fund(doc),fund(doc)]);
 const more={...doc,p_kind:'funding',p_document:'added',p_amount:200,p_key:randomUUID()};
 await fund(more,b);
 await fund(more,b);
 await fund({...more,p_amount:210},b,409);
 assert.equal((await report(p_currency)).balance,300);
}
console.log('Read-only fence, three currencies, duplicate documents and retries checked');
await Promise.all([change(adjust),change(adjust)]);
await change({...adjust,p_amount_minor:81},a,409);
await change({...adjust,p_amount_minor:400,p_payment_reference:'ref-12',p_idempotency_key:randomUUID()},b,409);
assert.equal(await balance(),80);
const debit={...adjust,p_is_credit:false,p_amount_minor:20,p_payment_reference:'adjust-22',p_idempotency_key:randomUUID()};
await change(debit,b);
await change(debit,b);
await change({...debit,p_idempotency_key:randomUUID()},a,409);
assert.equal(await balance(),60);
assert.equal((await report()).balance,240);
const method=await rpc('admin_save_payment_method',{p_id:null,p_name:'Fixture',p_account_number:'Synthetic only',p_account_holder:'Test',p_instructions:'Fixture only',p_currency:'AFN',p_image_path:null,p_is_active:true,p_sort_order:0,p_expected_revision:null});
const deposit={p_id:randomUUID(),p_payment_method_id:method.id,p_expected_method_revision:1,p_amount_minor:100,p_payment_reference:'transfer-44',p_notes:'',p_receipt_path:null};
await rpc('submit_deposit_request_v2',deposit,customer);
const review=(s,ok,id)=>rpc('admin_review_deposit_request',{p_deposit_id:id,p_approve:ok,p_admin_note:'test'},s);
await Promise.all([review(a,true,deposit.p_id),review(b,true,deposit.p_id)]);
const reject={...deposit,p_id:randomUUID(),p_payment_reference:'transfer-45'};
await rpc('submit_deposit_request_v2',reject,customer);
await review(b,false,reject.p_id);
assert.equal(await balance(),160);
const totals=await report();
assert.equal(totals.balance,140);
assert.equal(totals.cash_net,300);
assert.equal(totals.allocated_net,160);
assert.equal(totals.wallet_total,160);
console.log('Documented debit, credit, approval race, rejection and treasury reconciled');
await q.query("INSERT INTO public.categories(id,slug,title,type) VALUES('fixture','fixture','Fixture','games'); INSERT INTO public.games(id,category_id,name,subtitle,service_type) VALUES('fixture','fixture','Fixture','','game_topup'); INSERT INTO public.products(id,game_id,title,price_afn,price_usd_minor,price_toman,is_active,catalog_visible,amount_label) VALUES('fixture','fixture','Fixture',40,125,1000,true,true,'fixture')");
let completed;
for(const state of ['cancelled','completed']){
 const payload={p_product_id:'fixture',p_recipient_id:'test-account',p_notes:'',p_idempotency_key:randomUUID(),p_expected_currency:'AFN',p_expected_price_minor:40};
 const order=await rpc('place_order_quoted_v2',payload,customer);
 assert.equal((await rpc('place_order_quoted_v2',payload,customer)).id,order.id);
 await rpc('jahan_order_execution',{p_order_id:order.id,p_action:'claim'});
 if(state==='completed')completed=order.id;
 const done={p_order_id:order.id,p_new_status:state,p_note:'test evidence'};
 await rpc('admin_update_order_status',done,b,409);
 await rpc('admin_update_order_status',done);
 await rpc('admin_update_order_status',done);
 assert.equal(await balance(),state==='cancelled'?160:120);
}
assert.equal((await report()).sales,40);
assert.equal((await report()).profit,null);
console.log('Purchase retry, ownership, cancellation, single refund and completion checked');
await rollbackTest('essential-rollback-test');
await rpc('admin_set_fulfillment_cost',{p_order_id:completed,p_cost_minor:25,p_previous_minor:null});
assert.equal((await report()).profit,null);
await rpc('jahan_cost',{p_product:null,p_order:completed,p_currency:'AFN',p_amount:5,p_document:'proof',p_key:randomUUID(),p_previous:null});
assert.equal((await report()).profit,10);
assert.equal((await report()).expenses,5);
const summary=await rpc('admin_financial_summary',{});
assert.equal(summary.find(x=>x.currency==='AFN').gross_profit_minor,'15');
assert.equal((await rpc('admin_dashboard_counts',{}))[0].completed_orders,1);
console.log('Sales 40, cost 25, expenses 5, gross 15, net 10');
const raceDocs=[a,b].map((manager,index)=>({
 manager,args:{...adjust,p_target_user_id:index?ids.legacy:uid,p_amount_minor:120,p_payment_reference:'race-'+index,p_idempotency_key:randomUUID()}
}));
const attempts=await Promise.all(raceDocs.map(({manager,args})=>app.request('/api/rpc/admin_adjust_wallet_balance_v2',{
 method:'POST',headers:{authorization:'Bearer '+manager.access_token},body:JSON.stringify(args)
})));
assert.deepEqual(attempts.map(x=>x.status).sort(),[200,409]);
const afterRace=await report();
assert.equal(afterRace.balance,20);
assert.equal(afterRace.wallet_total,240);
const entry=afterRace.entries.find(x=>x.reference.startsWith('race-'));
const undo={p_entry:entry.id,p_reason:'reverse test',p_key:randomUUID()};
const firstUndo=await rpc('jahan_treasury_reverse',undo);
assert.equal(await rpc('jahan_treasury_reverse',undo),firstUndo);
assert.equal((await report()).balance,140);
assert.equal(await balance(),120);
await change({...debit,p_amount_minor:121,p_payment_reference:'insufficient',p_idempotency_key:randomUUID()},a,400);
assert.equal(await balance(),120);
assert.equal((await report()).wallet_total,120);
assert.equal((await report('USD')).balance,300);
assert.equal((await report('TOMAN')).balance,300);
console.log('Two wallets competed for one treasury balance; one transfer, one refusal, one linked reversal');
const rotated=await api('auth/refresh',{refresh_token:a.refresh_token});
await api('auth/refresh',{refresh_token:a.refresh_token},null,401);
await api('manager/registrations',undefined,a,401);
const legacy=await login('0791234567');
const recovery=await api('assistance',{action:'initiate_verified_recovery',identityVerified:true,phone:'۰۷۹۱۲۳۴۵۶۷'},b);
await api('assistance',{action:'redeem',password:'۱۲۳۴۵۶',code:recovery.code});
await api('auth/refresh',{refresh_token:legacy.refresh_token},null,401);
assert.equal((await login('0791234567','۱۲۳۴۵۶')).user.id,ids.legacy);
console.log('Six-character recovery reused identity and revoked the prior session');
await api('auth/logout',{},rotated);
await api('manager/registrations',undefined,rotated,401);
await api('manager/registrations',undefined,a,401);
if(process.env.BROWSER_TEST) {
 await api("auth/register",{...registration,name:"مشتری آزمایشی",phone:"0700000011"},null,202);
 await rpc("submit_deposit_request_v2",{...deposit,p_id:randomUUID(),p_payment_reference:"transfer-46"},customer);
 await (await import("./browser.mjs")).checkWeb(createApp(db,config));
 const evidence=await q.query("SELECT delta FROM jahannet_native.treasury_entry WHERE reference='browser-fixture'");
 assert.equal(evidence.rowCount,1);
 assert.equal(Number(evidence.rows[0].delta),10);
 console.log('Single committed funding entry after lost response and browser reload');
}
await db.pool.end();
await q.end();
