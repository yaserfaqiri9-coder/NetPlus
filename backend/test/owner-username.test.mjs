import test from 'node:test';
import assert from 'node:assert/strict';
import bcrypt from 'bcryptjs';
import {createApp} from '../src/app.mjs';
const owner='df3f392f-36e7-4fe7-bd4b-a92eb399e035';
const hash=bcrypt.hashSync('synthetic-owner-password',4);
function fixture(){
 let lookup;
 const app=createApp({pool:{query:async()=>({rowCount:1})},transaction:async(_,fn)=>fn({query:async(sql,v)=>{
 if(sql.includes('u.encrypted_password')){lookup={sql,v};return {rows:[{id:owner,encrypted_password:hash,is_active:true,confirmed:true,raw_app_meta_data:{owner_bootstrap:true}}]};}
 if(sql.startsWith('SELECT id,email,phone'))return {rows:[{id:owner,email:'owner@jahannet.invalid',raw_app_meta_data:{owner_bootstrap:true}}]};
 if(sql.includes('login_windows') || sql.startsWith('INSERT INTO'))return {rowCount:1};
 throw new Error('Unexpected query');
 }})},{writeAuthority:true});
 return {send:(login,password='synthetic-owner-password')=>app.request('/api/auth/password',{method:'POST',headers:{'content-type':'application/json'},body:JSON.stringify({login,password})}),lookup:()=>lookup};
}
test('owner username is normalized, bound and restricted to registered admin aliases',async()=>{
 const q=fixture(),r=await q.send(' JaHaN ');assert.equal(r.status,200);
 const b=await r.json();assert.equal(b.user.id,owner);assert.equal(b.aal,'aal1');assert.equal(b.user.app_metadata.owner_bootstrap,true);
 assert.deepEqual(q.lookup().v,['jahan']);assert.ok(q.lookup().sql.includes("p.role='admin' AND lower(btrim(u.raw_app_meta_data->>'login_username'))=$1"));
 assert(!q.lookup().sql.includes(owner));
});
test('owner alias still requires the correct password and rejects invalid identifiers',async()=>{
 const q=fixture();assert.equal((await q.send('jahan','wrong')).status,401);
 for(const login of ["jahan' OR true--",'ab','user name'])assert.equal((await q.send(login)).status,400);
});
test('existing email and confirmed phone login paths remain supported',async()=>{
 for(const login of ['admin@example.test','+93700123456'])assert.equal((await fixture().send(login)).status,200);
});
