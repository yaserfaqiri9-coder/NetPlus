import test from 'node:test';
import assert from 'node:assert/strict';
import {accountPhone,countries} from '../web/account-country.mjs';
import {accountPhone as validate, countries as serverList} from '../src/account-country.mjs';

test('registration dialing data matches server and preserves Afghanistan numbers',()=>{
 assert.deepEqual(countries,serverList);
 for(const [country,raw,full] of [['AF','۰۷۰۰۰۰۰۰۵۵','+93700000055'],['IR','09120000055','+989120000055'],['TR','00905000000000','+905000000000']]){
  assert.equal(accountPhone(raw,country),full);assert.equal(validate(full,country),full);
 }
 assert.throws(()=>validate('+989120000055','AF'));
 assert.throws(()=>validate('+93000000000','AF'));
 assert.throws(()=>validate('123','TR'));
 assert.throws(()=>validate('+989120000055','??'));
});
