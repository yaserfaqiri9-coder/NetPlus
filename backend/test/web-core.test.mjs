import test from 'node:test';
import assert from 'node:assert/strict';
import {ascii,money,minor,query,contactLink,hawalaPayload,allowedHawala,safeArtwork} from '../web/core.mjs';

test('web money keeps exact integer amounts and ASCII digits',()=>{
 assert.equal(money('9223372036854775807','USD'),'92,233,720,368,547,758.07 دالر');
 assert.equal(money('-100','AFN'),'-100 افغانی');
 assert.equal(minor('۹۲,۲۳۳,۷۲۰,۳۶۸,۵۴۷,۷۵۸.۰۷','USD'),'9223372036854775807');
 assert.equal(ascii('۰۱۲۳۴۵۶۷۸۹٠١٢٣٤٥٦٧٨٩'),'01234567890123456789');
 for(const [amount,unit]of [['1.5','AFN'],['0','USD'],['-3','TOMAN'],['1e4','USD'],['9223372036854775808','AFN'],['1,00','USD']])assert.throws(()=>minor(amount,unit));
 assert.equal(minor('0','AFN',true),'0');
});
test('web filter data is encoded as values and cannot introduce another predicate',()=>{
 const path=query('orders',{user_id:'x&limit=500','status':'pending'},'created_at.desc,id.asc',50);
 const params=new URL('https://local.invalid/'+path).searchParams;
 assert.equal(params.get('user_id'),'eq.x&limit=500');assert.equal(params.get('limit'),'50');assert.equal(params.get('offset'),'50');
 assert.throws(()=>query('orders;drop table profiles'));
});
test('configured contact links allow only E.164 numbers',()=>{
 assert.equal(contactLink('whatsapp','+93701234567'),'https://wa.me/93701234567');
 assert.equal(contactLink('imo','+93701234567'),'tel:+93701234567');
 for(const value of ['javascript:alert(1)','+93/../../','https://evil.invalid','',null])assert.equal(contactLink('whatsapp',value),null);
});
test('hawala payload keeps decimal text and requires receipt; terminal status cannot be edited',()=>{
 const data={sender_name:'فرستنده',sender_phone:'+93701234567',recipient_name:'گیرنده',recipient_phone:'+93701234568',destination_country:'افغانستان',destination_city:'کابل',amount:'۱۲۳.۴۵',currency:'USD',description:''};
 const id='11111111-1111-4111-8111-111111111111',payload=hawalaPayload(data,id);
 assert.equal(payload.amount,'123.45');assert.equal(payload.receipt_id,id);
 assert.throws(()=>hawalaPayload(data,null));assert.throws(()=>hawalaPayload({...data,amount:'1e3'},id));
 assert.deepEqual(allowedHawala.completed,[]);assert.deepEqual(allowedHawala.rejected,[]);
});
test('catalog artwork cannot redirect image requests to an external origin',()=>{
 assert.equal(safeArtwork({image_key:'https://evil.invalid/x.png'}),'/assets/ref_tools.png');
 assert.equal(safeArtwork({image_key:'np_media_'+'a'.repeat(32)+'.jpg'}),'/storage/v1/object/public/catalog-media/np_media_'+'a'.repeat(32)+'.jpg');
});

test('phone normalization and operator matching follow Android source rules',async()=>{
 const {afghanPhone,operatorCode}=await import('../web/core.mjs');
 for(const raw of ['0700123456','700123456','0093700123456','00930700123456','+93700123456','+930700123456','93700123456'])assert.equal(afghanPhone(raw),'+93700123456');
 assert.equal(operatorCode('0711123456'),'AWCC');assert.equal(operatorCode('0764123456'),'ATOMA');assert.equal(operatorCode('0750123456'),'AFGHAN_TELECOM');
 assert.equal(operatorCode('0744123456'),'SALAAM');assert.equal(operatorCode('0728123456'),'ROSHAN');
 assert.throws(()=>afghanPhone('123'));assert.throws(()=>afghanPhone('https://evil.invalid'));
});
