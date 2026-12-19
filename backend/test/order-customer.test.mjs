import {test} from 'node:test';
import assert from 'node:assert/strict';
import {randomInt} from 'node:crypto';
import bcrypt from 'bcryptjs';
import {purchase} from '../src/purchase.mjs';
import {operatorCode, afghanPhone} from '../web/core.mjs';

test('local and international numbers, carrier change and partial input',()=>{
  for(const [raw,network] of [
    ['۰۷۰ ۰۰۰ ۰۰۰۰','AWCC'],['+٩٣٧٨٠٠٠٠٠٠٠','ETISALAT'],['0093 79 000 0000','ROSHAN'],
    ['0744000000','SALAAM'],['0770000000','ATOMA'],['0712000000',null]
  ]){
    assert.equal(operatorCode(raw),network);
    assert.equal(operatorCode(afghanPhone(raw)),network);
  }
  assert.equal(operatorCode('07'),null);
  assert.throws(()=>afghanPhone('079'));
});

test('the server rejects invalid customer names before opening the transaction',async()=>{
  for(const final_customer of ['','1','12345','a\nb','a\u202eb','a'.repeat(101),true,{}]){
    await assert.rejects(purchase({}, {}, 'place_order_quoted_v2',{final_customer}),e=>e.code==='invalid_customer');
  }
});

test('customer and PIN stay outside the legacy RPC payload and a replay cannot change identity',async()=>{
  const pin=String(randomInt(1000,10000)),hash=await bcrypt.hash(pin,4);
  const claims={sub:'fixture',session_id:'synthetic'};
  const queries=[];
  const fixture={
    transaction:(_,run)=>run({query:async(text,params)=>{
      queries.push([text,params]);
      if(text.includes('SELECT hash'))return {rows:[{hash,blocked:false}]};
      if(text.includes('jahan_receipt_info'))return {rows:[{info:{customer:'نام آزمایشی',for_other:true}}]};
      return {rows:[]};
    }}),
    rpc:async(q,name,args)=>{
      assert.deepEqual(args,{p_recipient_id:'+93700000000'});
      return {id:'test'};
    }
  };
  const input={purchase_pin:pin,p_recipient_id:'+93700000000',final_customer:'نام آزمایشی'};
  const submit=data=>purchase(fixture,claims,'place_order_quoted_v2',data);
  const results=await Promise.all(Array.from({length:10},()=>submit(input)));
  assert.equal(results[0].receipt.customer,input.final_customer);
  assert.equal(queries.filter(([sql])=>sql.includes('SELECT hash')).length,1);
  assert.deepEqual(queries.find(([sql])=>sql.includes('jahannet.final_customer'))[1],['place_order_quoted_v2',input.final_customer]);
  await assert.rejects(submit({...input,final_customer:'نام تازه'}),e=>e.code==='customer_conflict');
});
