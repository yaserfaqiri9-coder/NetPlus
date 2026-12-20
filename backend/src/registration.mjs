import {randomBytes,randomUUID,createCipheriv,createDecipheriv} from 'node:crypto';
import {pinDigits} from './purchase.mjs';
import bcrypt from 'bcryptjs';
import {assert,digest,uuidPattern} from './security.mjs';
import {json} from './json.mjs';
import {accountPhone} from './account-country.mjs';
import {identityDigest,normalizeRegistrationPhone,identityIntakeRoutes,identityReviewRoutes,identityManager} from './identity.mjs';
const digits=s=>s.replace(/[۰-۹]/g,x=>String(x.charCodeAt(0)-1776)).replace(/[٠-٩]/g,x=>String(x.charCodeAt(0)-1632));
function key(){const k=Buffer.from(process.env.JAHANNET_ID_KEY||'','hex');assert(k.length===32,503,'intake_unavailable');return k}
function seal(s){const iv=randomBytes(12),c=createCipheriv('aes-256-gcm',key(),iv);return Buffer.concat([iv,c.update(s,'utf8'),c.final(),c.getAuthTag()])}
function reveal(b){const c=createDecipheriv('aes-256-gcm',key(),b.subarray(0,12));c.setAuthTag(b.subarray(-16));return Buffer.concat([c.update(b.subarray(12,-16)),c.final()]).toString()}
// A claim belongs to one verified submission. Changes to its password or intake invalidate it.
function approvalKey(id,hash,intakeHash){
 return identityDigest(JSON.stringify(['customer-approval-v1',id,hash,intakeHash]));
}
export async function pendingClaim(q,id){
 const r=(await q.query(`SELECT r.password_hash,i.token_hash FROM jahannet_native.registrations r
 JOIN jahannet_native.registration_intakes i ON i.id=r.identity_intake_id
 WHERE r.id=$1 AND r.status='pending' AND i.submitted_at>now()-interval '7 days'`,[id])).rows[0];
 return r?.password_hash?{approval_id:id,approval_token:approvalKey(id,r.password_hash,r.token_hash)}:{};
}
export function registerRequests(app,db,{body,writes,config,sessionResponse}){
 app.post('/api/auth/approval',async c=>{
  writes();const b=await body(c);
  assert(typeof b.approval_id==='string'&&uuidPattern.test(b.approval_id)&&typeof b.approval_token==='string'&&/^[a-f0-9]{64}$/.test(b.approval_token));
  return json(c,await db.transaction(null,async q=>{
   const r=(await q.query(`SELECT r.id,r.status,r.password_hash,r.phone,r.customer,i.id intake,i.token_hash
    FROM jahannet_native.registrations r JOIN jahannet_native.registration_intakes i ON i.id=r.identity_intake_id
    WHERE r.id=$1 AND i.submitted_at>now()-interval '7 days' FOR UPDATE OF i`,[b.approval_id])).rows[0];
   assert(r,401,'approval_expired');
   const u=r.status==='approved'?(await q.query(`SELECT u.encrypted_password FROM auth.users u JOIN public.profiles p ON p.id=u.id
    WHERE u.id=$1 AND u.phone=$2 AND u.phone_confirmed_at IS NOT NULL AND p.role='customer' AND p.is_active
    AND (u.banned_until IS NULL OR u.banned_until<now()) FOR SHARE OF u`,[r.customer,r.phone])).rows[0]:null;
   const hash=r.status==='approved'?u?.encrypted_password:r.password_hash;
   assert(hash&&approvalKey(r.id,hash,r.token_hash)===b.approval_token,401,'approval_expired');
   if(!u||b.check_only===true)return {registration_status:r.status};
   await q.query('UPDATE jahannet_native.registration_intakes SET token_hash=$1 WHERE id=$2',[digest(randomBytes(32).toString('hex')),r.intake]);
   return sessionResponse(q,r.customer,'registration_approval');
  }));
 });
 identityIntakeRoutes(app,db,{body,writes,config});
 let hashing=0;
 app.post('/api/auth/register',async c=>{
  writes();const b=await body(c);
  assert(!Object.hasOwn(b,'nationalId'),426,'registration_update_required');
  assert(['name','phone','password','confirmation','intake_token'].every(k=>typeof b[k]==='string'));
  const name=b.name.trim(),phone=normalizeRegistrationPhone(b.phone),province=b.province??'';
  const country=b.country===undefined?'AF':b.country;
  try{assert(accountPhone(phone,country)===phone);}catch{assert(false,400,'invalid_phone');}
  assert(name.length>=3&&name.length<=100&&typeof province==='string'&&province.length<=60);
  assert(b.password===b.confirmation&&b.password.length>=12&&Buffer.byteLength(b.password)<=72);
  assert([b.intake_id,b.document_id,b.selfie_id].every(id=>typeof id==='string'&&uuidPattern.test(id))&&/^[A-Za-z0-9_-]{43}$/.test(b.intake_token));
  const pin=pinDigits(b.pin);
  assert(pin===pinDigits(b.pin_confirmation),400,'pin_invalid');
  const documentNo=digits(String(b.document_number??'')).replace(/[\s-]/g,'');
  assert(/^[0-9]{5,32}$/.test(documentNo)&&['AFN','USD','TOMAN'].includes(b.currency),400,'identity_fields_required');
  const signature=identityDigest(JSON.stringify([name,phone,province,b.password,pin,documentNo,b.currency,b.document_id,b.selfie_id,...(b.country===undefined?[]:[country])]));
  assert(hashing<2,429,'busy');hashing++;
  try{
   const password=await bcrypt.hash(b.password,12),pinHash=await bcrypt.hash(pin,12);
   const claim=await db.transaction(null,async q=>{
    const intake=(await q.query('SELECT *,expires_at>now() valid FROM jahannet_native.registration_intakes WHERE id=$1 AND token_hash=$2 FOR UPDATE',[b.intake_id,digest(b.intake_token)])).rows[0];
    assert(intake,401,'intake_expired');
    if(intake.submitted_at){assert(intake.submit_digest===signature,409,'intake_submission_conflict');
     if(b.auto_activate!==true)return {};
     const previous=(await q.query('SELECT id FROM jahannet_native.registrations WHERE identity_intake_id=$1',[intake.id])).rows[0];
     return previous?pendingClaim(q,previous.id):{};}
    assert(intake.valid&&intake.phone_digest===identityDigest(phone),401,'intake_expired');
    const assets=(await q.query('SELECT id,kind FROM jahannet_native.registration_assets WHERE intake_id=$1',[b.intake_id])).rows;
    assert(assets.some(a=>a.kind==='document'&&a.id===b.document_id)&&assets.some(a=>a.kind==='selfie'&&a.id===b.selfie_id),400,'identity_images_required');
    const id=randomUUID();
    const saved=await q.query("INSERT INTO jahannet_native.registrations(id,name,phone,document,province,password_hash,identity_intake_id,pending_pin,requested_currency,country) SELECT $1,$2,$3,$7,$4,$5,$6,$8,$9,$10 WHERE NOT EXISTS(SELECT 1 FROM auth.users WHERE ltrim(phone,'+')=ltrim($3,'+')) ON CONFLICT DO NOTHING RETURNING id",[id,name,phone,province,password,b.intake_id,seal(documentNo),pinHash,b.currency,country]);
    assert(saved.rowCount===1,409,'registration_already_exists');
    await q.query('UPDATE jahannet_native.registration_intakes SET submitted_at=now(),submit_digest=$2 WHERE id=$1',[b.intake_id,signature]);
    return b.auto_activate===true?pendingClaim(q,id):{};
   });
   return json(c,{...claim,message:'درخواست و تصاویر شما ثبت شد. پس از بررسی دستی مدیر، حساب فعال خواهد شد.'},202);
  }finally{hashing--}
 });
}
export function reviewRequests(app,db,{body,writes,manager,withUser,config}){
 identityReviewRoutes(app,db,{withUser,writes,config});
 app.post('/api/manager/customers/create',async c=>{
 await identityManager(c,withUser);writes();const b=await body(c),claims=c.get('claims');
 assert(typeof b.password==='string'&&b.password===b.confirmation&&b.password.length>=12&&Buffer.byteLength(b.password)<=72,400,'invalid_customer_password');
 b.phone=normalizeRegistrationPhone(b.phone);
 assert([b.intake_id,b.document_id,b.selfie_id].every(id=>typeof id==='string'&&uuidPattern.test(id))&&typeof b.intake_token==='string',400,'identity_images_required');
 assert(typeof b.name==='string'&&b.name.trim().length>=3&&b.name.length<=100&&typeof b.phone==='string'&&/^\+(?:937[0-9]{8}|(?!93)[1-9][0-9]{7,14})$/.test(b.phone)&&b.phoneVerified===true&&b.identityVerified===true);
 assert(typeof b.nationalId==='string'&&/^[0-9 -]{5,32}$/.test(digits(b.nationalId))&&digits(b.nationalId).replace(/\D/g,'').length>=5&&['AFN','USD','TOMAN'].includes(b.currency));
 const enc=seal(digits(b.nationalId)),uid=randomUUID(),code=randomBytes(32).toString('hex'),proof=randomBytes(32).toString('hex');
 const hash=await bcrypt.hash(b.password,12);
 return json(c,await db.transaction(null,async q=>{
 const intake=(await q.query("SELECT id FROM jahannet_native.registration_intakes WHERE id=$1 AND token_hash=$2 AND phone_digest=$3 AND submitted_at IS NULL AND expires_at>now() FOR UPDATE",[b.intake_id,digest(b.intake_token),identityDigest(b.phone)])).rows[0];
 assert(intake,409,'intake_expired');
 const images=await q.query("SELECT kind FROM jahannet_native.registration_assets WHERE intake_id=$1 AND ((kind='document' AND id=$2) OR (kind='selfie' AND id=$3))",[intake.id,b.document_id,b.selfie_id]);
 assert(images.rowCount===2,400,'identity_images_required');
 assert(!(await q.query("SELECT 1 FROM jahannet_native.registrations WHERE phone=$1 AND status='pending'",[b.phone])).rowCount,409,'registration_pending');
 assert(!(await q.query("SELECT 1 FROM auth.users WHERE ltrim(phone,'+')=ltrim($1,'+')",[b.phone])).rowCount,409,'registration_already_exists');
 await q.query("UPDATE jahannet_native.registration_intakes SET submitted_at=now(),submit_digest=$2 WHERE id=$1",[intake.id,identityDigest(uid)]);
 await q.query('SELECT public.issue_verified_account_invitation($1,$2,$3,$4,$5,$6,$7,false)',[claims.sub,claims.session_id,b.phone,b.name.trim(),b.currency,digest(code),'account_provisioning']);
 const row=(await q.query('SELECT * FROM public.consume_account_assistance_token($1,$2,false)',[digest(code),digest(proof)])).rows[0];assert(row?.phone_e164===b.phone,409,'invitation_unavailable');
 await q.query("INSERT INTO auth.users(id,instance_id,aud,role,phone,phone_confirmed_at,encrypted_password,raw_app_meta_data,raw_user_meta_data,created_at,updated_at) VALUES($1,'00000000-0000-0000-0000-000000000000','authenticated','authenticated',$2,now(),$3,$4,$5,now(),now())",[uid,b.phone,hash,JSON.stringify({provider:'phone',providers:['phone']}),JSON.stringify({arianagame_server_proof:proof})]);
 await q.query("INSERT INTO jahannet_native.registrations(id,name,phone,document,province,status,reviewer,reviewed_at,customer,identity_intake_id,requested_currency) VALUES($1,$2,$3,$4,'','approved',$5,now(),$6,$7,$8)",[randomUUID(),b.name.trim(),b.phone,enc,claims.sub,uid,intake.id,b.currency]);
 return {created:true};
 }));});
 app.get('/api/manager/customer-evidence/:id',async c=>{
  await identityManager(c,withUser);const id=c.req.param('id');assert(uuidPattern.test(id));
  const rec=(await db.pool.query("SELECT id,identity_intake_id,document,province FROM jahannet_native.registrations WHERE customer=$1 AND status='approved' ORDER BY reviewed_at DESC LIMIT 1",[id])).rows[0];
  return json(c,{nationalId:rec?.document?reveal(rec.document):null,registration:rec?.identity_intake_id?rec.id:null,province:rec?.province??''});
 });
 app.get('/api/manager/registrations',async c=>{await withUser(c,manager);return json(c,(await db.pool.query("SELECT id,name,phone,province,country,requested_currency,created_at FROM jahannet_native.registrations WHERE status='pending' ORDER BY created_at,id LIMIT 100")).rows)});
 app.post('/api/manager/registrations/:id',async c=>{
 writes();await identityManager(c,withUser);const b=await body(c),claims=c.get('claims'),id=c.req.param('id');assert(uuidPattern.test(id));
 return json(c,await db.transaction(null,async q=>{
 assert((await q.query('SELECT public.assistance_operator_session_valid($1,$2) ok',[claims.sub,claims.session_id])).rows[0].ok,403,'manager_mfa_required');
 const r=(await q.query("SELECT * FROM jahannet_native.registrations WHERE id=$1 FOR UPDATE",[id])).rows[0];assert(r,404,'request_not_found');
 if(r.status!=='pending'){assert((r.status==='approved'&&b.action==='approve')||(r.status==='rejected'&&b.action==='reject'),409,'already_reviewed');return {ok:true,status:r.status}}
 if(b.action==='inspect'){
  if(!r.identity_intake_id)return {identityMethod:'legacy_number',nationalId:reveal(r.document)};
  const rows=(await q.query('SELECT kind,mime,size FROM jahannet_native.registration_assets WHERE intake_id=$1',[r.identity_intake_id])).rows;
  return {identityMethod:'photos',nationalId:r.document?reveal(r.document):null,requiresManualComparison:true,documents:Object.fromEntries(rows.map(x=>[x.kind,{mime:x.mime,size:x.size}]))};
 }
 writes();assert(['approve','reject'].includes(b.action));let uid=null;const reason=String(b.reason??'').trim();if(b.action==='reject')assert(reason.length>=1&&reason.length<=300);
 if(b.action==='approve'){assert(b.phoneVerified===true&&b.identityVerified===true&&b.verifiedPhone===r.phone);
 if(r.identity_intake_id){
  assert(b.documentReviewed===true&&b.selfieReviewed===true,400,'identity_comparison_required');
  const seen=await q.query("SELECT kind FROM jahannet_native.registration_evidence_access WHERE registration_id=$1 AND reviewer=$2 AND session_id=$3 AND accessed_at>now()-interval '30 minutes'",[id,claims.sub,claims.session_id]);
  assert(seen.rows.some(x=>x.kind==='document')&&seen.rows.some(x=>x.kind==='selfie'),403,'inspect_both_identity_images');
 }
 const code=randomBytes(32).toString('hex'),proof=randomBytes(32).toString('hex');
 await q.query('SELECT public.issue_verified_account_invitation($1,$2,$3,$4,$5,$6,$7,false)',[claims.sub,claims.session_id,r.phone,r.name,r.requested_currency||'AFN',digest(code),'account_provisioning']);
 const consumed=await q.query('SELECT * FROM public.consume_account_assistance_token($1,$2,false)',[digest(code),digest(proof)]);assert(consumed.rows[0]?.phone_e164===r.phone);
 uid=randomUUID();await q.query("INSERT INTO auth.users(id,instance_id,aud,role,phone,phone_confirmed_at,encrypted_password,raw_app_meta_data,raw_user_meta_data,created_at,updated_at) VALUES($1,'00000000-0000-0000-0000-000000000000','authenticated','authenticated',$2,now(),$3,$4,$5,now(),now())",[uid,r.phone,r.password_hash,JSON.stringify({provider:'phone',providers:['phone']}),JSON.stringify({arianagame_server_proof:proof})]);
 }
 if(uid&&r.pending_pin)await q.query("INSERT INTO jahannet_native.purchase_pin(owner,hash) VALUES($1,$2)",[uid,r.pending_pin]);
 await q.query("UPDATE jahannet_native.registrations SET status=$2,pending_pin=NULL,password_hash=CASE WHEN $2='approved' THEN NULL ELSE password_hash END,reviewer=$3,reviewed_at=now(),customer=$4,rejection_reason=$5 WHERE id=$1",[id,b.action==='approve'?'approved':'rejected',claims.sub,uid,b.action==='reject'?reason:null]);return {ok:true}
 }));
 });
}
