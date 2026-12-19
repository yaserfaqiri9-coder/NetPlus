import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';

const source=readFileSync(new URL('../web/app.js',import.meta.url),'utf8');
const handlers=source.slice(source.indexOf('function remember('),source.indexOf('async function action('));
const initial={session_id:'demo',user:{id:'local'},access_token:'first',refresh_token:'old',expires_in:900};
function browser(request){
 const env={request,DOMException,byId:()=>({}),descriptions:{session_expired:'expired'}};
 runInNewContext('let session,refreshPromise;function reset(){session=null}'+handlers+';globalThis.state=()=>session;',env);
 env.remember(initial);
 return env;
}
test('concurrent expired requests rotate once and retry only middleware denials',async()=>{
 let rotations=0,accepted=0;
 const web=browser(async(path,data,bearer)=>{
  if(path==='auth/refresh'){
   assert.equal(data.refresh_token,'old');rotations++;
   return {...initial,access_token:'next',refresh_token:'new'};
  }
  if(bearer==='first')throw {status:401,code:'session_expired'};
  assert.equal(bearer,'next');accepted++;
 });
 await Promise.all(Array.from({length:8},()=>web.auth('profile',{})));
 assert.equal(rotations,1);assert.equal(accepted,8);
});
test('business rejections do not retry mutations or sign the manager out',async()=>{
 for(const failure of [{status:409,code:'DEPOSIT_DUPLICATE_CREDIT'},{status:401,code:'invalid_password'}]){
  let count=0;
  const web=browser(async()=>{count++;throw failure;});
  await assert.rejects(web.auth('operation',{}),error=>error===failure);
  assert.equal(count,1);assert.equal(web.state().session_id,'demo');
 }
});
test('revoked sessions clear locally',async()=>{
 const web=browser(async()=>{throw {status:401,code:'session_revoked'};});
 await assert.rejects(web.auth('profile',{}));assert.equal(web.state(),null);
});
