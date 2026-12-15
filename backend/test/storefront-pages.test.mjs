import test from 'node:test';
import assert from 'node:assert/strict';
import {Hono} from 'hono';
import {storefrontPages} from '../src/storefront-pages.mjs';
test('guest catalog pages expose only the public projection with bounded literal filters',async()=>{
 let call;
 const app=new Hono();app.onError((e,c)=>c.json({code:e.code},e.status||500));
 storefrontPages(app,{pool:{query:async(sql,values)=>{call={sql,values};return {rows:Array.from({length:51},(_,i)=>({id:'p'+i,sort_order:i,kind:'product',price_afn:null}))};}}});
 const r=await app.request('/api/storefront-page?kind=product&q=%25_');assert.equal(r.status,200);
 const p=await r.json();assert.equal(p.rows.length,50);assert.equal(p.next.id,'p49');
 assert(call.sql.includes('jahannet_native.guest_catalog'));assert(call.sql.includes('LIMIT 51'));
 assert(call.values.includes('%\\%\\_%'));assert(p.rows.every(x=>x.price_afn===null));
 assert.equal((await app.request('/api/storefront-page?kind=wallets')).status,400);
 assert.equal((await app.request('/api/storefront-page?after_id=x')).status,400);
 assert.equal((await app.request('/api/storefront-page?after_at=9999999999&after_id=x')).status,400);
});
