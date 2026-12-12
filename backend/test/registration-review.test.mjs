import test from 'node:test';
import assert from 'node:assert/strict';
import { Hono } from 'hono';
import { reviewRequests } from '../src/registration.mjs';
import { ApiError } from '../src/security.mjs';

const id = '11111111-1111-4111-8111-111111111111';
const actor = '22222222-2222-4222-8222-222222222222';
const sid = '33333333-3333-4333-8333-333333333333';
const phone = '+93781234567';

function fixture(phoneOnRecord = phone) {
  const state = { status:'pending', customers:[], writes:0 };
  const app = new Hono();
  app.use('*', async (c,next) => { c.set('claims',{sub:actor,session_id:sid}); await next(); });
  app.onError((e,c) => e instanceof ApiError ? c.json({code:e.code},e.status) : Promise.reject(e));
  const client = {query:async (sql,args) => {
    if(sql.includes('assistance_operator_session_valid')) return {rows:[{ok:true}]};
    if(sql.includes('FROM jahannet_native.registrations')) return {rows:[{phone:phoneOnRecord,status:state.status,password_hash:'fixture-hash'}]};
    if(sql.includes('issue_verified_account_invitation')) { assert.equal(args[2],phone); return {rows:[]}; }
    if(sql.includes('consume_account_assistance_token')) return {rows:[{phone_e164:phone}]};
    if(sql.startsWith('INSERT INTO auth.users')) { state.customers.push(args[1]); return {rows:[]}; }
    if(sql.startsWith('UPDATE jahannet_native.registrations')) { state.status=args[1]; state.writes++; return {rows:[]}; }
    assert.fail('Unexpected fixture statement');
  }};
  reviewRequests(app,{transaction:async(_actor,fn)=>fn(client)},{body:c=>c.req.json(),writes:()=>{},manager:()=>{},withUser:async(c,fn)=>fn(client)});
  const send = body => app.request('/api/manager/registrations/'+id,{method:'POST',headers:{'content-type':'application/json'},body:JSON.stringify(body)});
  return {send,state};
}

test('manager approval accepts the confirmed Afghan mobile written with local digits exactly once',async()=>{
  const {send,state} = fixture('0781234567');
  const approve={action:'approve',identityVerified:true,phoneVerified:true,verifiedPhone:'۰۰۹۳ (۷۸) ۱۲۳–۴۵۶۷'};
  assert.equal((await send(approve)).status,200);
  assert.equal((await send(approve)).status,200);
  assert.equal(state.status,'approved');
  assert.deepEqual(state.customers,[phone]);
  assert.equal(state.writes,1);
});

test('a normal decline stores one human-readable reason and creates no wallet owner',async()=>{
  const {send,state} = fixture();
  const decline={action:'reject',reason:'شماره با سند مطابقت نداشت'};
  assert.equal((await send(decline)).status,200);
  assert.equal((await send(decline)).status,200);
  assert.equal(state.status,'rejected');
  assert.equal(state.writes,1);
  assert.deepEqual(state.customers,[]);
});
