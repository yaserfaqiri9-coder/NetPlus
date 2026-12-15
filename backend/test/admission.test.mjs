import test from 'node:test';
import assert from 'node:assert/strict';
import {createApp} from '../src/app.mjs';

test('overload rejects before a DB queue and releases capacity after completion and errors',async()=>{
 let finish;
 const wait=new Promise(resolve=>{finish=resolve;});
 let entered=0;
 const db={pool:{query:async()=>{entered++;await wait;return {rows:[]};}}};
 const app=createApp(db,{writeAuthority:false});
 const pending=Array.from({length:16},()=>app.request('/health'));
 while(entered<16)await new Promise(resolve=>setImmediate(resolve));
 const rejected=await app.request('/health');
 assert.equal(rejected.status,503);assert.equal(rejected.headers.get('retry-after'),'1');
 assert.equal(rejected.headers.get('cache-control'),'no-store');assert.equal(entered,16);
 finish();assert((await Promise.all(pending)).every(r=>r.status===200));
 assert.equal((await app.request('/health')).status,200);
 // No capacity leak when a downstream handler throws.
 for(let n=0;n<20;n++)assert.equal((await app.request('/api/data/wallets')).status,401);
 assert.equal((await app.request('/health')).status,200);
});
