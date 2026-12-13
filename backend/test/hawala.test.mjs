import test from 'node:test';
import assert from 'node:assert/strict';
import { hawalaPayload,validateHawalaFile } from '../src/hawala.mjs';
import { createApp } from '../src/app.mjs';
const id='11111111-1111-4111-8111-111111111111';
const payload={sender_name:'Synthetic Sender',sender_phone:'+93700000001',recipient_name:'Synthetic Receiver',recipient_phone:'+93700000002',
 destination_country:'Test Country',destination_city:'Test City',amount:'123.45',currency:'USD',description:'Synthetic only',receipt_id:id};
test('hawala validates exact decimal money, phones, required fields and rejects mass assignment',()=>{
 assert.deepEqual(hawalaPayload(payload),payload);
 for(const patch of [{amount:'0'},{amount:'-1'},{amount:'1e3'},{amount:'1.234'},{amount:1.2},{currency:'BTC'},{sender_phone:'0700000001'},{sender_name:' '},{receipt_id:'../x'},{status:'approved'},{amount:'1000000000000'}])
  assert.throws(()=>hawalaPayload({...payload,...patch}));
});
test('private hawala receipts reject active content, MIME spoofing, oversize and missing signatures',()=>{
 const pdf=Buffer.from('%PDF-1.7\nsynthetic-only\n%%EOF\n');
 assert.equal(validateHawalaFile(pdf,'application/pdf'),'pdf');
 assert.throws(()=>validateHawalaFile(Buffer.from('%PDF-1.7\n/JavaScript(x)\n%%EOF'),'application/pdf'));
 assert.throws(()=>validateHawalaFile(pdf,'text/html'));
 assert.throws(()=>validateHawalaFile(Buffer.from('<svg onload="x">'),'image/png'));
 assert.throws(()=>validateHawalaFile(Buffer.alloc(2097153),'image/jpeg'));
 assert.throws(()=>validateHawalaFile(Buffer.from('%PDF-1.7'),'application/pdf'));
 const png=Buffer.alloc(24);Buffer.from([137,80,78,71,13,10,26,10]).copy(png);png.writeUInt32BE(50000,16);png.writeUInt32BE(50000,20);
 assert.throws(()=>validateHawalaFile(png,'image/png'));
});
test('every hawala route requires authentication including private receipts/settings/report',async()=>{
 const app=createApp({pool:{query:async()=>({rows:[]})}},{writeAuthority:true,filesRoot:'unused'});
 for(const [path,method] of [['hawala','GET'],['hawala','POST'],['hawala/settings','GET'],['hawala/receipts','POST'],['hawala/receipts/'+id,'GET'],['hawala/receipts/'+id,'DELETE'],['hawala/'+id,'GET'],['manager/hawala/report','GET'],['manager/hawala/settings','POST'],['manager/hawala/'+id,'POST']])
  assert.equal((await app.request('/api/'+path,{method,body:method==='POST'?'{}':undefined})).status,401,path);
});
test('hawala API never exposes generic RPC/direct-table mutations',async()=>{
 const source=await import('node:fs/promises').then(fs=>fs.readFile(new URL('../src/db.mjs',import.meta.url),'utf8'));
 assert(!source.includes("'hawala_requests'"));
 assert(!source.includes("'jahan_hawala_review'"));
});
