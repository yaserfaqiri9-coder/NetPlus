import test from 'node:test';
import assert from 'node:assert/strict';
import bcrypt from 'bcryptjs';
import {createApp} from '../src/app.mjs';
import {totp} from '../src/security.mjs';
const actor='cccccccc-1111-4111-8111-111111111111',fid='aaaaaaaa-1111-4111-8111-111111111111',sid='bbbbbbbb-1111-4111-8111-111111111111';
const secret='GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ', pw='synthetic-initial-phrase', next='synthetic-personal-phrase';
function fixture(pending){
 let counter=-1,verified=!pending,hash=bcrypt.hashSync(pw,4),revoked=false;
 const meta=()=>pending?{owner_bootstrap:true}:{};
 const db={pool:{query:async()=>({rows:revoked?[]:[{user_id:actor,id:sid,aal:pending?'aal1':'aal2',amr:[{method:'password'}],is_active:true,raw_app_meta_data:meta()}]})},
 transaction:async(_,fn)=>fn({query:async(sql,v=[])=>{
 if(sql.includes('arianagame_has_live_session')) return {rows:[{ok:true}]};
 if(sql.includes('u.encrypted_password'))return {rows:[{role:'admin',encrypted_password:hash,raw_app_meta_data:meta()}]};
 if(sql.includes('SELECT aal,factor_id'))return {rows:[{aal:pending?'aal1':'aal2',factor_id:fid}]};
 if(sql.includes('SELECT id,secret,status'))return {rows:v[0]===fid&&v[1]===actor?[{id:fid,secret,status:verified?'verified':'unverified'}]:[]};
 if(sql.includes('SELECT 1 FROM auth.mfa_factors'))return {rowCount:verified?1:0};
 if(sql.includes('INSERT INTO jahannet_native.totp_counters')){const ok=v[1]>counter;if(ok)counter=v[1];return {rowCount:ok?1:0}}
 if(sql.includes('UPDATE auth.mfa_factors')) verified=true;
 else if(sql.includes('UPDATE auth.users')){hash=v[0];pending=false}
 else if(sql.includes('DELETE FROM auth.sessions'))revoked=v[2];else throw Error('unhandled query');
 return {rowCount:1};
 }})};
 const app=createApp(db,{writeAuthority:true});const send=(path,input)=>app.request('/api/'+path,{method:input?'POST':'GET',headers:{authorization:'Bearer '+'0'.repeat(43),'content-type':'application/json'},body:input?JSON.stringify(input):undefined});
 return {send,changed:()=>bcrypt.compareSync(next,hash),complete:()=>verified&&!pending&&revoked};
}
test('first login requires matching initial password and personal factor; blocks business before completion',async()=>{
 const q=fixture(true),args={current_password:pw,password:next,code:totp(secret),factor_id:fid};
 assert.equal((await q.send('manager/registrations')).status,403);
 assert.equal((await q.send('auth/password/change',{...args,current_password:'incorrect'})).status,403);
 assert.equal((await q.send('auth/password/change',{...args,factor_id:sid})).status,403);
 assert.equal(q.changed(),false);
 assert.equal((await q.send('auth/password/change',args)).status,200);assert(q.changed());assert(q.complete());
});
test('existing manager must present current password and fresh own TOTP for each change',async()=>{
 const q=fixture(false),args={current_password:pw,password:next,code:totp(secret)};
 assert.equal((await q.send('auth/password/change',{password:next})).status,400);
 assert.equal((await q.send('auth/password/change',{...args,current_password:'wrong'})).status,403);
 assert.equal((await q.send('auth/password/change',{...args,code:'xx'})).status,400);
 assert.equal((await q.send('auth/password/change',args)).status,200);assert(q.changed());
 assert.equal((await q.send('auth/password/change',{...args,password:pw,current_password:next})).status,403);
});
