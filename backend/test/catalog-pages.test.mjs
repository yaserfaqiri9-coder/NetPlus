import test from 'node:test';
import assert from 'node:assert/strict';
import {Hono} from 'hono';
import {catalogPages} from '../src/catalog-pages.mjs';
test('catalog keysets keep visibility separate from sale, return joined windows and bind literal filters',async()=>{
 let call;
 const db={identifier:x=>x,column:(_,x)=>x};
 const app=new Hono();app.onError((e,c)=>c.json({code:e.code},e.status||500));
 catalogPages(app,db,{withUser:async(_,fn)=>fn({query:async(sql,values)=>{call={sql,values};return {rows:Array.from({length:51},(_,i)=>({value:{id:'p'+String(i).padStart(3,'0'),sort_order:i>>1,catalog_visible:true,is_active:false,game:{id:'g'}}}))};}})});
 const r=await app.request('/api/catalog-pages/catalog_products?visible=true&q=%25_&validity=ماه');assert.equal(r.status,200);
 const p=await r.json();assert.equal(p.rows.length,50);assert.equal(p.next.id,'p049');assert(p.rows.every(x=>x.catalog_visible&&!x.is_active&&x.game));
 assert(call.sql.includes('LIMIT 51'));assert(call.sql.includes('t.catalog_visible AND g.is_active'));assert(!call.sql.includes('t.is_active'));
 assert(call.values.includes('%\\%\\_%'));assert(call.values.includes('ماه'));
 assert.equal((await app.request('/api/catalog-pages/catalog_products?after_at=9999999999&after_id=p')).status,400);
 assert.equal((await app.request('/api/catalog-pages/catalog_products?after_at=0')).status,400);
 assert.equal((await app.request('/api/catalog-pages/wallets')).status,404);
 assert.equal((await app.request('/api/catalog-pages/catalog_products?order=price_afn')).status,400);
});
