import test from 'node:test';
import assert from 'node:assert/strict';
import { totp, verifyTotp, mediaPath } from '../src/security.mjs';
import { exactJson } from '../src/json.mjs';
import { createApp } from '../src/app.mjs';
import bcrypt from 'bcryptjs';

test('TOTP preserves RFC 6238 SHA1 counters and rejects wrong codes',()=>{
  const secret='GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ';
  assert.equal(totp(secret,1),'287082');
  assert.equal(verifyTotp(secret,'287082',59000),1);
  assert.equal(verifyTotp(secret,'123456',59000),null);
});
test('financial JSON preserves BIGINT amounts beyond JavaScript integer precision',()=>{
  const source='{"amount_minor":9223372036854775807,"negative":-9223372036854775808}';
  assert.equal(exactJson.stringify(exactJson.parse(source)),source);
  assert.throws(()=>exactJson.parse('{"__proto__":{"admin":true}}'));
});
test('private files reject traversal, alternate buckets and active content names',()=>{
  for(const [bucket,name]of [['receipts','../secret'],['receipts','x.html'],['catalog-media','../../etc/passwd'],['private','a.jpg']])assert.throws(()=>mediaPath(bucket,name));
  assert.equal(mediaPath('receipts','11111111-1111-4111-8111-111111111111/a.jpg'),'receipts/11111111-1111-4111-8111-111111111111/a.jpg');
});
function fixture(){
  const password=bcrypt.hashSync('synthetic-password-only',4);
  const db={pool:{query:async sql=>({rows:[],rowCount:sql.includes('login_windows')?1:0})},transaction:async(_claims,fn)=>fn({query:async(sql)=>{
    if(sql.includes('u.encrypted_password'))return {rows:[{id:'11111111-1111-4111-8111-111111111111',encrypted_password:password,is_active:true,confirmed:true}]};
    if(sql.includes('raw_app_meta_data'))return {rows:[{id:'11111111-1111-4111-8111-111111111111',email:'fixture@example.test',raw_app_meta_data:{provider:'email'}}]};
    return {rows:[]};
  }})};
  return createApp(db,{baseUrl:'https://netplus.novatechsoft.com',writeAuthority:false,filesRoot:'/never-used'});
}
test('unauthenticated financial, manager and private-file routes are denied',async()=>{
  const app=fixture();
  for(const path of ['/api/data/wallets','/api/data/profiles','/api/auth/mfa/factors','/api/files/receipts/a.jpg']){
    const result=await app.request(path);assert.equal(result.status,401);
  }
  const result=await app.request('/api/rpc/admin_adjust_wallet_balance_v2',{method:'POST',body:'{}',headers:{'content-type':'application/json'}});assert.equal(result.status,401);
});
test('password login rejects a wrong password and never returns hashes or MFA secrets',async()=>{
  const app=fixture();
  let result=await app.request('/api/auth/password',{method:'POST',body:JSON.stringify({login:'fixture@example.test',password:'wrong'}),headers:{'content-type':'application/json'}});
  assert.equal(result.status,401);
  result=await app.request('/api/auth/password',{method:'POST',body:JSON.stringify({login:'fixture@example.test',password:'synthetic-password-only'}),headers:{'content-type':'application/json'}});
  assert.equal(result.status,200);const text=await result.text();const value=JSON.parse(text);
  assert.equal(value.aal,'aal1');assert.match(value.access_token,/^[A-Za-z0-9_-]{43}$/);assert(!text.includes('encrypted_password'));assert(!text.includes('secret'));
});
test('removed OAuth callback is unavailable; read-only target rejects invitations',async()=>{
  const app=fixture();assert.equal((await app.request('/auth/v1/callback?state=bad&code=bad')).status,404);
  const result=await app.request('/api/assistance',{method:'POST',body:'{"action":"redeem","code":"x","password":"x"}',headers:{'content-type':'application/json'}});
  assert.equal(result.status,503);
});
test('registration queues encrypted ID and bcrypt without creating an account; managers require authentication',async()=>{
  const data=[];const db={pool:{query:async(sql,args)=>{assert.match(sql,/^INSERT INTO jahannet_native.registrations/);data.push(args);return {rows:[]}}}};
  const key=process.env.JAHANNET_ID_KEY;process.env.JAHANNET_ID_KEY='ab'.repeat(32);
  try {
    const app=createApp(db,{writeAuthority:true});
    const input={name:'Test Applicant',phone:'0701234567',nationalId:'123456789',province:'',password:'synthetic-only-12',confirmation:'synthetic-only-12'};
    const send=b=>app.request('/api/auth/register',{method:'POST',body:JSON.stringify(b)});
    assert.equal((await send({...input,confirmation:'different'})).status,400);
    assert.equal((await send(input)).status,202);assert.equal(data.length,1);assert.equal(data[0][2],'+93701234567');assert(!data[0][3].includes(Buffer.from(input.nationalId)));assert(await bcrypt.compare(input.password,data[0][5]));
    assert.equal((await app.request('/api/manager/registrations')).status,401);
    assert.equal((await createApp(db,{writeAuthority:false}).request('/api/auth/register',{method:'POST',body:JSON.stringify(input)})).status,503);
  } finally {if(key===undefined)delete process.env.JAHANNET_ID_KEY;else process.env.JAHANNET_ID_KEY=key}
});
