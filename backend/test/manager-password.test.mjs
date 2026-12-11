import test from 'node:test';
import assert from 'node:assert/strict';
import bcrypt from 'bcryptjs';
import {createApp} from '../src/app.mjs';
import {mobile,validPassword} from '../src/security.mjs';
const actor='cccccccc-1111-4111-8111-111111111111',fid='aaaaaaaa-1111-4111-8111-111111111111',sid='bbbbbbbb-1111-4111-8111-111111111111';
const pw='synthetic-initial-phrase', next='synthetic-personal-phrase';
function fixture(pending){
 let hash=bcrypt.hashSync(pw,4),revoked=false;
 const meta=()=>pending?{owner_bootstrap:true}:{};
 const db={pool:{query:async()=>({rows:revoked?[]:[{user_id:actor,id:sid,aal:pending?'aal1':'aal2',amr:[{method:'password'}],is_active:true,raw_app_meta_data:meta()}]})},
 transaction:async(_,fn)=>fn({query:async(sql,v=[])=>{
 if(sql.includes('arianagame_has_live_session')) return {rows:[{ok:true}]};
 if(sql.includes('u.encrypted_password'))return {rows:[{role:'admin',encrypted_password:hash,raw_app_meta_data:meta()}]};
 if(sql.includes('SELECT id FROM auth.sessions'))return {rows:[{id:sid}]};
 if(sql.includes('UPDATE auth.users')){hash=v[0];pending=false}
 else if(sql.includes('DELETE FROM auth.sessions'))revoked=v[2];else throw Error('unhandled query');
 return {rowCount:1};
 }})};
 const app=createApp(db,{writeAuthority:true});const send=(path,input)=>app.request('/api/'+path,{method:input?'POST':'GET',headers:{authorization:'Bearer '+'0'.repeat(43),'content-type':'application/json'},body:input?JSON.stringify(input):undefined});
 return {send,changed:()=>bcrypt.compareSync(next,hash),complete:()=>!pending&&revoked};
}
test('first login requires current password and a new personal password, then revokes setup session',async()=>{
 const q=fixture(true),args={current_password:pw,password:next};
 assert.equal((await q.send('manager/registrations')).status,403);
 assert.equal((await q.send('auth/password/change',{...args,current_password:'incorrect'})).status,403);
 assert.equal((await q.send('auth/password/change',{...args,password:pw})).status,400);
 assert.equal(q.changed(),false);
 assert.equal((await q.send('auth/password/change',args)).status,200);assert(q.changed());assert(q.complete());
});
test('existing manager must present current password for each change; codes cannot substitute for it',async()=>{
 const q=fixture(false),args={current_password:pw,password:next};
 assert.equal((await q.send('auth/password/change',{password:next,code:'123456',factor_id:fid})).status,400);
 assert.equal((await q.send('auth/password/change',{...args,current_password:'wrong'})).status,403);
 assert.equal((await q.send('auth/password/change',{...args,password:'12345'})).status,400);
 assert.equal((await q.send('auth/password/change',args)).status,200);assert(q.changed());
 assert.equal((await q.send('auth/password/change',{...args,password:'abcdef'})).status,403);
});
test('mobile and Unicode password boundaries',()=>{
 for(const bad of ['','+930','0094000000000','+0791234567','079a1234567','07912345678'])assert.equal(mobile(bad),null);
 for(const good of ['۰۷۹۱۲۳۴۵۶۷','٠٧٩ ١٢٣-٤٥٦٧','791234567','+93791234567','93791234567','0093791234567'])assert.equal(mobile(good),'+93791234567');
 assert(validPassword('۱۲۳۴۵۶'));assert(!validPassword('😀😀😀'));
 assert(validPassword('x'.repeat(72)));assert(!validPassword('x'.repeat(73)));
});
