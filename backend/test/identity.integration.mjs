import assert from 'node:assert/strict';
import {randomBytes} from 'node:crypto';
import {readFile} from 'node:fs/promises';
import {join} from 'node:path';
import bcrypt from 'bcryptjs';
import {encryptIdentity,decryptIdentity} from '../src/identity.mjs';

export async function identityChecks({app,admin,actors,request,ok,filesRoot,passed}) {
 const previous=process.env.JAHANNET_ID_KEY;
 process.env.JAHANNET_ID_KEY=randomBytes(32).toString('hex');
 const post=(path,input,authorization,mime='application/json')=>app.request('/api/'+path,{method:'POST',
  headers:{'content-type':mime,...(authorization?{authorization:'Bearer '+authorization}:{})},
  body:Buffer.isBuffer(input)?input:JSON.stringify(input)});
 const good=async response=>{assert(response.ok,'HTTP '+response.status+' '+await response.clone().text());return response.json();};
 // A valid small PNG, used only inside the empty isolated schema.
 const image=Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aC7sAAAAASUVORK5CYII=','base64');
 try{
  const intake=await good(await post('auth/registration-intake',{phone:'0700000099'}));
  assert.equal((await post('auth/registration-intake/'+intake.id+'/document',image)).status,401);
  assert.equal((await post('auth/registration-intake/'+intake.id+'/document',Buffer.from('<html>bad</html>'),intake.token,'image/png')).status,400);
  const doc=await good(await post('auth/registration-intake/'+intake.id+'/document',image,intake.token,'image/png'));
  const face=await good(await post('auth/registration-intake/'+intake.id+'/selfie',image,intake.token,'image/png'));
  const encrypted=await readFile(join(filesRoot,'identity',intake.id,doc.id+'.enc'));
  assert(!encrypted.equals(image));assert.deepEqual(decryptIdentity(encrypted,doc.id,'document'),image);
  const tampered=Buffer.from(encrypted);tampered[15]^=1;
  assert.throws(()=>decryptIdentity(tampered,doc.id,'document'));
  assert.throws(()=>decryptIdentity(encrypted,doc.id,'selfie'));
  passed('identity intake token, MIME protection, encrypted files and authenticated tamper rejection');
  const input={name:'Synthetic Photo Applicant',phone:'+93700000099',province:'Lab',password:'synthetic-photo-only-12',confirmation:'synthetic-photo-only-12',
   intake_id:intake.id,intake_token:intake.token,document_id:doc.id,selfie_id:face.id};
  assert.equal((await post('auth/register',{...input,selfie_id:doc.id})).status,400);
  const sent=await Promise.all([post('auth/register',input),post('auth/register',input)]);
  assert(sent.every(r=>r.status===202));
  assert.equal((await post('auth/register',{...input,name:'Changed Applicant'})).status,409);
  assert.equal((await post('auth/registration-intake/'+intake.id+'/selfie',image,intake.token,'image/png')).status,401);
  const reg=(await admin.query('SELECT * FROM jahannet_native.registrations WHERE identity_intake_id=$1',[intake.id])).rows;
  assert.equal(reg.length,1);assert.equal(reg[0].document,null);assert(await bcrypt.compare(input.password,reg[0].password_hash));
  assert.equal(Number((await admin.query("SELECT count(*) n FROM auth.users WHERE phone='93700000099' OR phone='+93700000099'")).rows[0].n),0);
  passed('photo registration is atomic, retry-safe, immutable and creates no account before review');
  const id=reg[0].id,path='manager/registrations/'+id;
  assert.equal((await request('one',path+'/documents/document')).status,403);
  const approval={action:'approve',identityVerified:true,phoneVerified:true,verifiedPhone:input.phone,documentReviewed:true,selfieReviewed:true};
  assert.equal((await request('manager',path,approval)).status,403);
  const info=await ok('manager',path,{action:'inspect'});
  assert.equal(info.identityMethod,'photos');assert.equal(info.requiresManualComparison,true);
  for(const kind of ['document','selfie']){
   const file=await request('manager',path+'/documents/'+kind);
   assert.equal(file.status,200);assert.equal(file.headers.get('cache-control'),'no-store');
   assert.match(file.headers.get('content-disposition'),/^attachment;/);
   assert.deepEqual(Buffer.from(await file.arrayBuffer()),image);
  }
  assert.equal((await request('manager',path,{...approval,selfieReviewed:false})).status,400);
  await ok('manager',path,approval);await ok('manager',path,approval);
  const approved=(await admin.query('SELECT status,customer,password_hash FROM jahannet_native.registrations WHERE id=$1',[id])).rows[0];
  assert.equal(approved.status,'approved');assert.equal(approved.password_hash,null);
  assert.equal(Number((await admin.query('SELECT balance_minor FROM public.wallets WHERE user_id=$1',[approved.customer])).rows[0].balance_minor),0);
  assert.equal(Number((await admin.query('SELECT count(*) n FROM public.ledger_transactions')).rows[0].n),0);
  passed('manual manager comparison, audited private image access, idempotent approval and empty customer wallet');
 }finally{if(previous===undefined)delete process.env.JAHANNET_ID_KEY;else process.env.JAHANNET_ID_KEY=previous;}
}
