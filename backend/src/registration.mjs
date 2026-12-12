import {digits,mobile,validPassword} from './security.mjs';
import {randomBytes,randomUUID,createCipheriv,createDecipheriv} from 'node:crypto';
import bcrypt from 'bcryptjs';
import {assert,digest,uuidPattern} from './security.mjs';
import {json} from './json.mjs';
function key(){const k=Buffer.from(process.env.JAHANNET_ID_KEY||'','hex');assert(k.length===32,503,'intake_unavailable');return k}
function seal(s){const iv=randomBytes(12),c=createCipheriv('aes-256-gcm',key(),iv);return Buffer.concat([iv,c.update(s,'utf8'),c.final(),c.getAuthTag()])}
function reveal(b){const c=createDecipheriv('aes-256-gcm',key(),b.subarray(0,12));c.setAuthTag(b.subarray(-16));return Buffer.concat([c.update(b.subarray(12,-16)),c.final()]).toString()}
export function registerRequests(app,db,{body,writes}){
 let hashing=0;
 app.post('/api/auth/register',async c=>{
 writes();const b=await body(c);
 assert(['name','phone','nationalId','password','confirmation'].every(k=>typeof b[k]==='string'));
 const name=b.name.trim(),phone=mobile(b.phone),id=digits(b.nationalId.trim()),province=b.province??'';
 assert(name.length>=3&&name.length<=100&&/^\+937\d{8}$/.test(phone)&&/^[0-9 -]{5,32}$/.test(id)&&id.replace(/\D/g,'').length>=5&&typeof province==='string'&&province.length<=60);
 assert(b.password===b.confirmation&&validPassword(b.password));
 assert(hashing<2,429,'busy');hashing++;try{
 const enc=seal(id),pw=await bcrypt.hash(b.password,12);
 await db.pool.query("INSERT INTO jahannet_native.registrations(id,name,phone,document,province,password_hash) SELECT $1,$2,$3,$4,$5,$6 WHERE NOT EXISTS(SELECT 1 FROM auth.users WHERE jahannet_native.mobile(phone)=$3) ON CONFLICT DO NOTHING",[randomUUID(),name,phone,enc,province,pw]);
 return json(c,{message:'درخواست ثبت‌نام شما ارسال شد. پس از بررسی و تأیید مدیریت، حساب شما فعال خواهد شد.'},202);
 }finally{hashing--}
 });
}
export function reviewRequests(app,db,{body,writes,manager,withUser}){
 app.post('/api/manager/customers/create',async c=>{
 await withUser(c,manager);writes();const b=await body(c),claims=c.get('claims');
 b.phone=mobile(b.phone);
 assert(typeof b.name==='string'&&b.name.trim().length>=3&&b.name.length<=100&&typeof b.phone==='string'&&/^\+937[0-9]{8}$/.test(b.phone)&&b.phoneVerified===true&&b.identityVerified===true);
 assert(typeof b.nationalId==='string'&&/^[0-9 -]{5,32}$/.test(digits(b.nationalId))&&digits(b.nationalId).replace(/\D/g,'').length>=5&&['AFN','USD','TOMAN'].includes(b.currency));
 const enc=seal(digits(b.nationalId)),uid=randomUUID(),code=randomBytes(32).toString('hex'),proof=randomBytes(32).toString('hex'),recovery=randomBytes(32).toString('hex');
 const hash=await bcrypt.hash(randomBytes(32).toString('hex'),12);
 return json(c,await db.transaction(null,async q=>{
 await q.query('SELECT public.issue_verified_account_invitation($1,$2,$3,$4,$5,$6,$7,false)',[claims.sub,claims.session_id,b.phone,b.name.trim(),b.currency,digest(code),'account_provisioning']);
 const row=(await q.query('SELECT * FROM public.consume_account_assistance_token($1,$2,false)',[digest(code),digest(proof)])).rows[0];assert(row?.phone_e164===b.phone,409,'invitation_unavailable');
 await q.query("INSERT INTO auth.users(id,instance_id,aud,role,phone,phone_confirmed_at,encrypted_password,raw_app_meta_data,raw_user_meta_data,created_at,updated_at) VALUES($1,'00000000-0000-0000-0000-000000000000','authenticated','authenticated',$2,now(),$3,$4,$5,now(),now())",[uid,b.phone,hash,JSON.stringify({provider:'phone',providers:['phone']}),JSON.stringify({arianagame_server_proof:proof})]);
 await q.query("INSERT INTO jahannet_native.registrations(id,name,phone,document,province,status,reviewer,reviewed_at,customer) VALUES($1,$2,$3,$4,'','approved',$5,now(),$6)",[randomUUID(),b.name.trim(),b.phone,enc,claims.sub,uid]);
 await q.query('SELECT public.issue_verified_account_invitation($1,$2,$3,NULL,NULL,$4,$5,true)',[claims.sub,claims.session_id,b.phone,digest(recovery),'password_recovery']);
 return {code:recovery,expiresInSeconds:900};
 }));});
 app.get('/api/manager/registrations',async c=>{await withUser(c,manager);return json(c,(await db.pool.query("SELECT id,name,phone,province,created_at FROM jahannet_native.registrations WHERE status='pending' ORDER BY created_at,id LIMIT 100")).rows)});
 app.post('/api/manager/registrations/:id',async c=>{
 await withUser(c,manager);const b=await body(c),claims=c.get('claims'),id=c.req.param('id');assert(uuidPattern.test(id));
 return json(c,await db.transaction(null,async q=>{
 assert((await q.query('SELECT public.assistance_operator_session_valid($1,$2) ok',[claims.sub,claims.session_id])).rows[0].ok,403,'manager_required');
 assert(['inspect','approve','reject'].includes(b.action));
 const r=(await q.query("SELECT * FROM jahannet_native.registrations WHERE id=$1 FOR UPDATE",[id])).rows[0];assert(r,404,'request_not_found');
 if(r.status!=='pending'){assert((r.status==='approved'&&b.action==='approve')||(r.status==='rejected'&&b.action==='reject'),409,'already_reviewed');return {ok:true,status:r.status}}
 if(b.action==='inspect')return {nationalId:reveal(r.document)};
 writes();let uid=null;const reason=typeof b.reason==='string'?b.reason.trim():'';if(b.action==='reject')assert(reason.length>=1&&reason.length<=300,400,'registration_reason_required');
 if(b.action==='approve'){
 const verifiedPhone=mobile(b.verifiedPhone),registeredPhone=mobile(r.phone);
 assert(b.phoneVerified===true&&b.identityVerified===true&&registeredPhone&&verifiedPhone===registeredPhone,400,'registration_verification_required');
 assert(typeof r.password_hash==='string'&&r.password_hash.length>0,409,'registration_password_unavailable');
 const code=randomBytes(32).toString('hex'),proof=randomBytes(32).toString('hex');
 await q.query('SELECT public.issue_verified_account_invitation($1,$2,$3,$4,$5,$6,$7,false)',[claims.sub,claims.session_id,registeredPhone,r.name,'AFN',digest(code),'account_provisioning']);
 const consumed=await q.query('SELECT * FROM public.consume_account_assistance_token($1,$2,false)',[digest(code),digest(proof)]);assert(consumed.rows[0]?.phone_e164===registeredPhone);
 uid=randomUUID();await q.query("INSERT INTO auth.users(id,instance_id,aud,role,phone,phone_confirmed_at,encrypted_password,raw_app_meta_data,raw_user_meta_data,created_at,updated_at) VALUES($1,'00000000-0000-0000-0000-000000000000','authenticated','authenticated',$2,now(),$3,$4,$5,now(),now())",[uid,registeredPhone,r.password_hash,JSON.stringify({provider:'phone',providers:['phone']}),JSON.stringify({arianagame_server_proof:proof})]);
 }
 await q.query("UPDATE jahannet_native.registrations SET status=$2,password_hash=CASE WHEN $2='approved' THEN NULL ELSE password_hash END,reviewer=$3,reviewed_at=now(),customer=$4,rejection_reason=$5 WHERE id=$1",[id,b.action==='approve'?'approved':'rejected',claims.sub,uid,b.action==='reject'?reason:null]);return {ok:true}
 }));
 });
}
