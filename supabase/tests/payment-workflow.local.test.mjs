import assert from 'node:assert/strict';
import fs from 'node:fs/promises';
import { PGlite } from '@electric-sql/pglite';
const db = new PGlite();
const q = (sql, args = []) => db.query(sql, args);
const n = i => 'abcdef00-1111-4444-8888-'+String(i).padStart(12,'0');
const [manager, customer, other, ms, cs, os] = [1,2,3,4,5,6].map(n);
const role = (role = 'authenticated') => db.exec('reset role; set role ' + role);
const claims = (sub,session_id,aal='aal1') => q("select set_config('request.jwt.claims',$1,false)", [
 JSON.stringify({sub,session_id,aal,amr:aal==='aal2'?[{method:'password'},{method:'totp'}]:[{method:'password'}]})
]);
const scalar = async (sql,args) => Object.values((await q(sql,args)).rows[0])[0];
await db.exec([
"create role anon; create role authenticated; create role service_role bypassrls;",
"create schema auth; create schema storage;",
"create function auth.role() returns text language sql stable as $$ select current_user::text $$;",
"create function auth.jwt() returns jsonb language sql stable as $$ select coalesce(nullif(current_setting('request.jwt.claims',true),''),'{}')::jsonb $$;",
"create function auth.uid() returns uuid language sql stable as $$ select (auth.jwt()->>'sub')::uuid $$;",
"create table auth.users(id uuid primary key,email text, phone text unique,phone_confirmed_at timestamptz,email_confirmed_at timestamptz, raw_user_meta_data jsonb,raw_app_meta_data jsonb);",
"create table auth.identities(id uuid primary key default gen_random_uuid(),user_id uuid references auth.users(id),provider text not null,identity_data jsonb);",
"create table auth.sessions(id uuid primary key,user_id uuid references auth.users(id),created_at timestamptz not null,not_after timestamptz);",
"create table storage.objects(id uuid primary key default gen_random_uuid(),bucket_id text not null,name text not null,unique(bucket_id,name));",
"alter table storage.objects enable row level security;",
"create table storage.buckets(id text primary key,name text not null,public boolean,file_size_limit bigint,allowed_mime_types text[]);",
"create function storage.foldername(name text) returns text[] language sql immutable as $$ select string_to_array(name,'/') $$;",
"create publication supabase_realtime;",
"grant usage on schema public,auth,storage to anon,authenticated,service_role;",
"grant select,insert,update,delete on storage.objects to authenticated;",
"alter default privileges in schema public grant select,insert,update,delete on tables to authenticated;"
].join('\n'));
const migrations = new URL('../migrations/',import.meta.url);
for (const name of (await fs.readdir(migrations)).sort().filter(name => /^(00[1-9]|01[0-5])_.*\.sql$/.test(name))) {
  const sql = (await fs.readFile(new URL(name,migrations),'utf8')).replace(/CREATE EXTENSION IF NOT EXISTS pgcrypto;/ig,'');
  await db.exec(sql);
}
await q("insert into auth.users(id,email,email_confirmed_at,raw_user_meta_data,raw_app_meta_data) select id,id::text||'@example.invalid',now(),'{\"full_name\":\"Test\"}','{\"provider\":\"email\"}' from unnest($1::uuid[]) id",[[manager,customer,other]]);
await q("update public.profiles set role='admin' where id=$1",[manager]);
await q("insert into auth.sessions(id,user_id,created_at) values ($1,$2,now()),($3,$4,now()),($5,$6,now())",[ms,manager,cs,customer,os,other]);
await db.exec([
"insert into public.app_settings(id,receipt_upload_enabled) values ('global',true);",
"insert into public.categories(id,slug,title,type) values ('fixture','fixture','Fixture','games');",
"insert into public.games(id,category_id,name,subtitle,service_type) values ('fixture','fixture','Fixture','','game_topup');",
"insert into public.products(id,game_id,title,price_afn,price_usd_minor,price_toman) values ('fixture','fixture','Fixture',40,125,1000);"
].join('\n'));

const image = 'payment/'+n(21)+'.png';
const receipt = customer+'/'+n(22)+'.png';
const save = (id=null,rev=null,account='Synthetic destination 1',currency='AFN',active=true,path=image) =>
 q("select * from public.admin_save_payment_method($1,'Staging only',$2,'Fixture','No payment route',$3,$4,$5,0,$6)",[id,account,path,currency,active,rev]);
const submit = (id,method,rev=1,amount=100,ref='Test ۱۲۳',path=receipt) =>
 q("select * from public.submit_deposit_request_v2($1,$2,$3,$4,$5,'test only',$6)",[id,method,rev,amount,ref,path]);
const review = (id,ok=true) => q("select public.admin_review_deposit_request($1,$2,'staging only')",[id,ok]);
const balance = id => scalar("select balance_minor::int from public.wallets where user_id=$1",[id]);
const archive = (id,rev) => scalar('select (public.admin_archive_payment_method($1,$2)).revision',[id,rev]);
const place = (key,amount) => scalar("select (public.place_order_quoted_v2('fixture','test account','fixture',$1,'AFN',$2)).id",[key,amount]);
const orderStatus = (id,st) => q("select public.admin_update_order_status($1,$2,'staging only')",[id,st]);

await role(); await claims(manager,ms);
await assert.rejects(save(),{code:'42501'});
await claims(manager,ms,'aal2');
await q("insert into storage.objects(bucket_id,name) values ('netplus-payment-media',$1)",[image]);
const method=(await save()).rows[0]; assert.equal(method.revision,1);
const usd=(await save(null,null,'Synthetic destination USD','USD',true,null)).rows[0];
await claims(customer,cs);
assert.equal(await scalar('select count(*)::int from public.payment_methods'),1);
await assert.rejects(save(),{code:'42501'});
await assert.rejects(q("insert into public.deposit_requests(user_id,user_name,currency,amount_minor,payment_reference) values ($1,'bad','AFN',20,'test')",[customer]),{code:'42501'});
await assert.rejects(submit(n(30),usd.id,1,100,'currency mismatch',null),/PAYMENT_METHOD_CHANGED/);
assert.equal(await scalar("select count(*)::int from storage.objects where bucket_id='netplus-payment-media'"),1);
await q("insert into storage.objects(bucket_id,name) values ('receipts',$1)",[receipt]);
assert.equal(await balance(customer),0);
const dep=(await submit(n(31),method.id)).rows[0]; assert.equal(dep.id,n(31)); assert.equal(dep.status,'pending');
assert.equal(dep.payment_method_snapshot.account_number,'Synthetic destination 1');
assert.equal(dep.payment_method_snapshot.revision,1);
assert.equal((await submit(n(31),method.id)).rows[0].id,dep.id);
await assert.rejects(submit(n(31),method.id,1,110),/DEPOSIT_RETRY_MISMATCH/);
await assert.rejects(submit(n(32),method.id,1,100,'test-123',null),/DEPOSIT_DUPLICATE/);
await assert.rejects(submit(n(32),method.id,1,100,'test-999'),/DEPOSIT_DUPLICATE/);
await assert.rejects(review(dep.id),{code:'42501'});
await claims(other,os);
assert.equal(await scalar('select count(*)::int from public.deposit_requests'),0);
assert.equal(await scalar("select count(*)::int from storage.objects where bucket_id='receipts'"),0);
await assert.rejects(submit(n(33),method.id,1,100,'test 123',receipt),/DEPOSIT_RECEIPT_INVALID/);
const otherDep=(await submit(n(33),method.id,1,100,'test 123',null)).rows[0];
await claims(manager,ms,'aal2');
const edited=(await save(method.id,1,'Synthetic destination 2')).rows[0]; assert.equal(edited.revision,2);
await assert.rejects(save(method.id,1),/PAYMENT_METHOD_CHANGED/);
assert.equal(await archive(method.id,2),3);
await claims(customer,cs);
assert.equal(await scalar('select count(*)::int from public.payment_methods'),0);
await assert.rejects(submit(n(34),method.id,1,100,'no longer listed',null),/PAYMENT_METHOD_CHANGED/);
assert.equal((await submit(n(31),method.id)).rows[0].payment_method_snapshot.account_number,'Synthetic destination 1');
assert.equal(await scalar("select count(*)::int from storage.objects where bucket_id='netplus-payment-media'"),1);
await claims(manager,ms,'aal2');
await review(dep.id); assert.equal(await balance(customer),100);
await review(dep.id); assert.equal(await balance(customer),100);
await assert.rejects(review(dep.id,false),/DEPOSIT_ALREADY_REVIEWED/);
await assert.rejects(review(otherDep.id),/DEPOSIT_DUPLICATE_CREDIT/);
assert.equal(await balance(other),0);
assert.equal(await scalar("select status from public.deposit_requests where id=$1",[otherDep.id]),'pending');
assert.equal(await scalar("select count(*)::int from public.ledger_transactions where user_id=$1",[other]),0);
await review(otherDep.id,false); assert.equal(await balance(other),0);
const correctionMethod=(await save(null,null,'Local fixture for correction','AFN',true,null)).rows[0];
const correctionReceipt=other+'/'+n(55)+'.jpg';
await claims(other,os);
await q("insert into storage.objects(bucket_id,name) values ('receipts',$1)",[correctionReceipt]);
await assert.rejects(submit(n(56),correctionMethod.id,1,'9007199254740992','oversized amount',null),/DEPOSIT_INPUT_INVALID/);
await assert.rejects(submit(n(56),correctionMethod.id,1,'1.9','fractional amount',null),{code:'22P02'});
const oldReceiptRequest=(await submit(n(57),correctionMethod.id,1,1,'wrong number',correctionReceipt)).rows[0];
await assert.rejects(submit(n(58),correctionMethod.id,1,1,'correct number',correctionReceipt),/DEPOSIT_DUPLICATE/);
await claims(manager,ms,'aal2'); await review(oldReceiptRequest.id,false); assert.equal(await balance(other),0);
await claims(other,os);
const correctedReceiptRequest=(await submit(n(58),correctionMethod.id,1,1,'correct number',correctionReceipt)).rows[0];
assert.equal(correctedReceiptRequest.status,'pending');
await claims(manager,ms,'aal2'); await review(correctedReceiptRequest.id,false);
await assert.rejects(q("select public.admin_adjust_wallet_balance_v2($1,100,true,'TEST-۱۲۳','','manual-extra','AFN')",[customer]),/DEPOSIT_DUPLICATE_CREDIT/);
assert.equal(await balance(customer),100);
assert.equal(await scalar("select count(*)::int from public.audit_logs where action='APPROVE_DEPOSIT'"),1);
assert.equal(await scalar("select count(*)::int from public.audit_logs where action='REJECT_DEPOSIT'"),3);

await claims(customer,cs);
await assert.rejects(place('wrong-price',39),/ORDER_PRICE_CHANGED/);
const order=await place('once-only',40); assert.equal(await balance(customer),60);
assert.equal(await place('once-only',40),order); assert.equal(await balance(customer),60);
await assert.rejects(orderStatus(order,'cancelled'),{code:'42501'});
await claims(manager,ms,'aal2');
await q("update public.products set price_afn=50 where id='fixture'");
await orderStatus(order,'cancelled'); assert.equal(await balance(customer),100);
await orderStatus(order,'cancelled'); assert.equal(await balance(customer),100);
assert.equal(await scalar("select count(*)::int from public.ledger_transactions where type='order_refund' and amount_minor=40"),1);
await claims(customer,cs);
const complete = await place('fulfill-once',50); assert.equal(await balance(customer),50);
await assert.rejects(place('second-after-spend',51),/ORDER_PRICE_CHANGED/);
await place('remaining-balance',50); assert.equal(await balance(customer),0);
await assert.rejects(place('not-enough',50),/موجودی|insufficient/i);
await claims(manager,ms,'aal2'); await orderStatus(complete,'completed');
await assert.rejects(orderStatus(complete,'cancelled'),/ORDER_ALREADY_FINAL/);
assert.equal(await balance(customer),0);
assert.equal(await scalar("select count(*)::int from public.order_status_history where order_id=$1",[complete]),2);
await db.close();
console.log('PASS payment migration 015: real PostgreSQL via PGlite, 001–015, isolated data; AAL2/live RLS, currency, receipt isolation, immutable snapshot after edit/archive, reject/retry/dedupe, 0→100→60→100 AFN, exact refund after price edit, closed-order/audit protections.');

