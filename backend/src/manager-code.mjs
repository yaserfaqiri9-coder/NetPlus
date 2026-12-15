import {randomUUID,randomBytes,createCipheriv,createDecipheriv} from 'node:crypto';
import bcrypt from 'bcryptjs';
import {assert,base32,verifyTotp,digest,uuidPattern} from './security.mjs';
import {json} from './json.mjs';
const aad=(id,user)=>Buffer.from('JahanNetManagerTotpV1:'+user+':'+id);
function key(){const b=Buffer.from(process.env.JAHANNET_ID_KEY||'','hex');assert(b.length===32,503,'manager_code_unavailable');return b;}
export function sealManagerSecret(secret,id,user){
 const nonce=randomBytes(12),cipher=createCipheriv('aes-256-gcm',key(),nonce);cipher.setAAD(aad(id,user));
 return 'totp:v1:'+Buffer.concat([nonce,cipher.update(secret,'ascii'),cipher.final(),cipher.getAuthTag()]).toString('base64');
}
export function revealManagerSecret(secret,id,user){
 if(!secret.startsWith('totp:v1:'))return secret; // Read existing factors without resetting accounts.
 const bytes=Buffer.from(secret.slice(8),'base64');assert(bytes.length>28,403,'mfa_rejected');
 const cipher=createDecipheriv('aes-256-gcm',key(),bytes.subarray(0,12));cipher.setAAD(aad(id,user));cipher.setAuthTag(bytes.subarray(-16));
 return Buffer.concat([cipher.update(bytes.subarray(12,-16)),cipher.final()]).toString('ascii');
}
export function managerCodeRoutes(app,db,{body,writes,sessionResponse}){
 const claims=c=>c.get('claims'),user=c=>claims(c).sub;
 async function account(q,c,{fresh=false}={}){
  const row=(await q.query(`SELECT p.role,p.is_active,u.raw_app_meta_data,n.created_at,n.amr,
   s.aal,s.factor_id FROM public.profiles p JOIN auth.users u ON u.id=p.id
   JOIN jahannet_native.sessions n ON n.user_id=p.id JOIN auth.sessions s ON s.id=n.id AND s.user_id=p.id
   WHERE p.id=$1 AND s.id=$2 AND s.not_after>now() AND n.access_expires>now()
    AND (u.banned_until IS NULL OR u.banned_until<=now()) FOR UPDATE OF u,n`,[user(c),claims(c).session_id])).rows[0];
  assert(row?.role==='admin'&&row.is_active&&row.amr.some(x=>x.method==='password')&&!row.amr.some(x=>x.method==='oauth'),403,'manager_password_required');
  assert((await q.query('SELECT public.assistance_operator_session_valid($1,$2) ok',[user(c),claims(c).session_id])).rows[0].ok,401,'session_revoked');
  if(fresh)assert(new Date(row.created_at).getTime()>Date.now()-600000,403,'primary_login_required');
  return row;
 }
 async function verified(c){return db.transaction(claims(c),async q=>(await q.query('SELECT public.is_admin() ok')).rows[0].ok===true);}
 async function budget(c){
  await db.transaction(null,q=>account(q,c));
  // Autocommit: a rejected OTP must not roll its attempt counter back.
  const r=await db.pool.query(`INSERT INTO jahannet_native.manager_code_attempts(user_id,attempts,until_at)
   VALUES($1,1,now()+interval '15 minutes') ON CONFLICT(user_id) DO UPDATE SET
   attempts=CASE WHEN manager_code_attempts.until_at<=now() THEN 1 ELSE manager_code_attempts.attempts+1 END,
   until_at=CASE WHEN manager_code_attempts.until_at<=now() THEN now()+interval '15 minutes' ELSE manager_code_attempts.until_at END RETURNING attempts`,[user(c)]);
  assert(r.rows[0].attempts<=10,429,'authentication_rate_limit');
 }
 async function audit(q,c,event){await q.query('INSERT INTO jahannet_native.manager_code_audit(user_id,session_id,event) VALUES($1,$2,$3)',[user(c),claims(c).session_id,event]);}
 app.get('/api/auth/manager-code/status',async c=>{
  const canEnroll=await verified(c);
  return json(c,await db.transaction(null,async q=>{
   const a=await account(q,c);
   const factors=(await q.query("SELECT id,friendly_name FROM auth.mfa_factors WHERE user_id=$1 AND factor_type='totp' AND status='verified' ORDER BY created_at,id",[user(c)])).rows;
   const legacy=(await q.query('SELECT 1 FROM jahannet_native.manager_passkeys WHERE user_id=$1',[user(c)])).rowCount>0;
   return {enrolled:factors.length>0,can_enroll:canEnroll,legacy_available:legacy,bootstrap:a.raw_app_meta_data?.owner_bootstrap===true,policy:'password-totp-v1'};
  }));
 });
 const enroll=async c=>{
  writes();const b=await body(c);await budget(c);
  const proven=await verified(c);
  return json(c,await db.transaction(null,async q=>{
   const a=await account(q,c,{fresh:true});
   const factors=(await q.query("SELECT id FROM auth.mfa_factors WHERE user_id=$1 AND factor_type='totp' AND status='verified' FOR UPDATE",[user(c)])).rows;
   const legacy=(await q.query('SELECT 1 FROM jahannet_native.manager_passkeys WHERE user_id=$1',[user(c)])).rowCount>0;
   let grantHash=null;
   const bootstrap=a.raw_app_meta_data?.owner_bootstrap===true&&!legacy&&factors.length===0;
   if(!proven&&!bootstrap){
    assert(typeof b.grant==='string'&&/^[A-Za-z0-9_-]{43}$/.test(b.grant),403,'secure_recovery_required');
    grantHash=digest(b.grant);
    const purpose=factors.length||legacy?'recover':'enroll';
    assert((await q.query('SELECT 1 FROM jahannet_native.manager_code_grants WHERE token_hash=$1 AND user_id=$2 AND purpose=$3 AND used_at IS NULL AND expires_at>now() FOR UPDATE',[grantHash,user(c),purpose])).rowCount,403,'secure_recovery_required');
   }
   assert(factors.length<5,409,'too_many_factors');
   // Only replace unconfirmed candidates from this very session.
   await q.query(`DELETE FROM auth.mfa_factors f USING jahannet_native.manager_code_enrollments e
    WHERE f.id=e.factor_id AND e.session_id=$1 AND e.user_id=$2 AND f.status='unverified'`,[claims(c).session_id,user(c)]);
   assert(Number((await q.query('SELECT count(*)::text n FROM auth.mfa_factors WHERE user_id=$1',[user(c)])).rows[0].n)<10,409,'too_many_factors');
   const id=randomUUID(),secret=base32(randomBytes(20)),label=String(b.label||'رمزساز شخصی جهان‌نت').slice(0,100);
   await q.query("INSERT INTO auth.mfa_factors(id,user_id,friendly_name,factor_type,status,secret,created_at,updated_at) VALUES($1,$2,$3,'totp','unverified',$4,now(),now())",[id,user(c),label,sealManagerSecret(secret,id,user(c))]);
   await q.query("INSERT INTO jahannet_native.manager_code_enrollments(factor_id,user_id,session_id,grant_hash,expires_at) VALUES($1,$2,$3,$4,now()+interval '10 minutes')",[id,user(c),claims(c).session_id,grantHash]);
   await audit(q,c,grantHash?'recovery_enrollment_started':'factor_enrollment_started');
   return {id,secret,uri:'otpauth://totp/'+encodeURIComponent('JahanNet:'+user(c))+'?secret='+secret+'&issuer=JahanNet&algorithm=SHA1&digits=6&period=30'};
  }));
 };
 const verify=activate=>async c=>{
  const b=await body(c);assert(typeof b.code==='string'&&/^[0-9]{6}$/.test(b.code));
  if(b.factor_id!==undefined)assert(typeof b.factor_id==='string'&&uuidPattern.test(b.factor_id));
  await budget(c);
  return json(c,await db.transaction(null,async q=>{
   const a=await account(q,c,{fresh:true});
   if(activate){
    writes();
    assert(a.raw_app_meta_data?.owner_bootstrap===true,409,'already_activated');
    assert(typeof b.current_password==='string'&&b.current_password.length<=128&&typeof b.password==='string'&&b.password.length>=12&&Buffer.byteLength(b.password)<=72,400,'credentials_required');
    const u=(await q.query('SELECT encrypted_password FROM auth.users WHERE id=$1',[user(c)])).rows[0];
    assert(await bcrypt.compare(b.current_password,u.encrypted_password),403,'credentials_rejected');
    assert(!(await bcrypt.compare(b.password,u.encrypted_password)),400,'personal_password_required');
   }else assert(a.raw_app_meta_data?.owner_bootstrap!==true,403,'personal_password_required');
   const factors=(await q.query(`SELECT * FROM auth.mfa_factors WHERE user_id=$1 AND factor_type='totp'
    AND ($2::uuid IS NULL OR id=$2) ORDER BY created_at,id FOR UPDATE`,[user(c),b.factor_id||null])).rows;
   assert(factors.length<=10,403,'mfa_rejected');
   let selected=null,step=null;
   for(const f of factors){
    const candidate=verifyTotp(revealManagerSecret(f.secret,f.id,user(c)),b.code);
    if(candidate!==null){selected=f;step=candidate;break;}
   }
   assert(selected,403,'mfa_rejected');const f=selected;
   let enrollment=null;
   if(f.status!=='verified'){
    enrollment=(await q.query('SELECT * FROM jahannet_native.manager_code_enrollments WHERE factor_id=$1 AND user_id=$2 AND session_id=$3 AND expires_at>now() FOR UPDATE',[f.id,user(c),claims(c).session_id])).rows[0];
    assert(enrollment,403,'enrollment_expired');
    if(enrollment.grant_hash)assert((await q.query('UPDATE jahannet_native.manager_code_grants SET used_at=now() WHERE token_hash=$1 AND user_id=$2 AND used_at IS NULL AND expires_at>now() RETURNING token_hash',[enrollment.grant_hash,user(c)])).rowCount===1,403,'secure_recovery_required');
   }
   const used=await q.query(`INSERT INTO jahannet_native.totp_counters(factor_id,last_step) VALUES($1,$2)
    ON CONFLICT(factor_id) DO UPDATE SET last_step=excluded.last_step WHERE totp_counters.last_step<excluded.last_step RETURNING factor_id`,[f.id,step]);
   assert(used.rowCount===1,403,'mfa_code_already_used');
   await q.query("UPDATE auth.mfa_factors SET status='verified',secret=$2,updated_at=now() WHERE id=$1",[f.id,sealManagerSecret(revealManagerSecret(f.secret,f.id,user(c)),f.id,user(c))]);
   if(activate)await q.query("UPDATE auth.users SET encrypted_password=$1,raw_app_meta_data=raw_app_meta_data-'owner_bootstrap'-'owner_bootstrap_until',updated_at=now() WHERE id=$2",[await bcrypt.hash(b.password,12),user(c)]);
   const session=await sessionResponse(q,user(c),'password','aal2',f.id);
   await audit(q,c,enrollment?.grant_hash?'recovery_completed':enrollment?'factor_enrollment_completed':'totp_login_verified');
   // Only after a valid new factor: revoke older sessions and their outstanding candidates.
   await q.query('DELETE FROM auth.sessions WHERE user_id=$1 AND id<>$2',[user(c),session.session_id]);
   if(enrollment?.grant_hash){
    await q.query("DELETE FROM auth.mfa_factors WHERE user_id=$1 AND id<>$2 AND factor_type='totp'",[user(c),f.id]);
   }
   return session;
  }));
 };
 app.post('/api/auth/manager-code/enroll',enroll);
 app.post('/api/auth/manager-code/verify',verify(false));
 app.post('/api/auth/manager-code/activate',verify(true));
 // Existing TOTP clients use exactly the same checks; no password-only alternate enrollment path.
 app.post('/api/auth/mfa/enroll',enroll);
 app.post('/api/auth/mfa/verify',verify(false));
}
