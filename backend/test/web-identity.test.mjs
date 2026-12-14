import test from 'node:test';
import assert from 'node:assert/strict';
import {registrationPayload,validateEvidenceFile,collectCatalogPages} from '../web/identity-core.mjs';
test('identity registration replaces the number with two private assets and an intake',()=>{
 const data={name:'Synthetic Applicant',phone:'0700123456',province:'',password:'synthetic-pass-123',confirmation:'synthetic-pass-123',nationalId:'must-not-be-sent'};
 const payload=registrationPayload(data,{id:'intake',token:'synthetic-token'},{document:{id:'document'},selfie:{id:'selfie'}});
 assert.equal(payload.phone,'+93700123456');assert.equal(payload.document_id,'document');assert.equal(payload.selfie_id,'selfie');
 assert(!Object.hasOwn(payload,'nationalId'));
 assert.throws(()=>registrationPayload(data,{id:'intake',token:'token'},{document:{id:'document'}}));
 assert.throws(()=>registrationPayload({...data,confirmation:'different'},{id:'intake',token:'token'},{document:{id:'document'},selfie:{id:'selfie'}}));
});
test('identity images reject PDF, active content, zero and oversize inputs',()=>{
 validateEvidenceFile({type:'image/jpeg',size:1024});
 for(const file of [{type:'application/pdf',size:1024},{type:'image/svg+xml',size:500},{type:'image/png',size:0},{type:'image/jpeg',size:1572865}])assert.throws(()=>validateEvidenceFile(file));
});
test('catalog pagination reads beyond 500 and deduplicates stable identifiers',async()=>{
 const source=Array.from({length:1201},(_,id)=>({id:String(id)})),offsets=[];
 const rows=await collectCatalogPages(async(offset,limit)=>{offsets.push(offset);return source.slice(offset,offset+limit)});
 assert.equal(rows.length,1201);assert.deepEqual(offsets,[0,500,1000]);
});
test('catalog reads stop when the session changes and never silently accept an invalid page',async()=>{
 let active=true;
 await assert.rejects(collectCatalogPages(async()=>{active=false;return [{id:'old-account'}]},()=>active),{name:'AbortError'});
 await assert.rejects(collectCatalogPages(async()=>({rows:[]})),/پاسخ کاتالوگ/);
});
