import bcrypt from 'bcryptjs';
import {assert,digest} from './security.mjs';
import {json} from './json.mjs';
const validPassword=x=>typeof x==='string'&&x.length>=12&&Buffer.byteLength(x)<=72;
export function managerSecondaryRoutes(app,db,{body,writes,sessionResponse,allowPrimaryChange=true}){
 const claims=c=>c.get('claims'),uid=c=>claims(c).sub;
 async function account(q,c,{fresh=false}={}){
  const a=(await q.query(`SELECT p.role,p.is_active,u.encrypted_password,u.raw_app_meta_data,n.created_at,n.amr
   FROM public.profiles p JOIN auth.users u ON u.id=p.id
   JOIN jahannet_native.sessions n ON n.user_id=p.id JOIN auth.sessions s ON s.id=n.id AND s.user_id=p.id
   WHERE p.id=$1 AND s.id=$2 AND s.not_after>now() AND n.access_expires>now()
   AND (u.banned_until IS NULL OR u.banned_until<=now()) FOR UPDATE OF u,n`,[uid(c),claims(c).session_id])).rows[0];
  assert(a?.role==='admin'&&a.is_active&&a.amr.some(x=>x.method==='password')&&!a.amr.some(x=>x.method==='oauth'),403,'manager_password_required');
  assert((await q.query('SELECT public.assistance_operator_session_valid($1,$2) ok',[uid(c),claims(c).session_id])).rows[0].ok,401,'session_revoked');
  assert((await q.query("SELECT 1 FROM jahannet_native.manager_auth_policy WHERE policy='dual-static-password-v2'")).rowCount,503,'manager_policy_unavailable');
  if(fresh)assert(new Date(a.created_at).getTime()>Date.now()-600000,403,'primary_login_required');
  return a;
 }
 async function reserve(c){
  await db.transaction(null,q=>account(q,c,{fresh:true}));
  // The trusted reverse proxy supplies x-real-ip. Persist a digest, never the address.
  // IP and account reservations survive rejection and API restarts.
  const ip=(await db.pool.query(`INSERT INTO jahannet_native.manager_secondary_ip_attempts(ip_hash,attempts,until_at)
   VALUES($1,1,now()+interval '15 minutes') ON CONFLICT(ip_hash) DO UPDATE SET
   attempts=CASE WHEN manager_secondary_ip_attempts.until_at<=now() THEN 1 ELSE manager_secondary_ip_attempts.attempts+1 END,
   until_at=CASE WHEN manager_secondary_ip_attempts.until_at<=now() THEN now()+interval '15 minutes' ELSE manager_secondary_ip_attempts.until_at END RETURNING attempts`,[digest(c.req.header('x-real-ip')||'local')])).rows[0];
  assert(ip.attempts<=30,429,'authentication_rate_limit');
  // A reservation survives rejected credentials; successful verification resets the account failure streak.
  const row=(await db.pool.query(`INSERT INTO jahannet_native.manager_secondary_attempts(user_id,attempts,until_at)
   VALUES($1,1,now()+interval '15 minutes') ON CONFLICT(user_id) DO UPDATE SET
   attempts=CASE WHEN manager_secondary_attempts.until_at<=now() THEN 1 ELSE manager_secondary_attempts.attempts+1 END,
   until_at=CASE WHEN manager_secondary_attempts.until_at<=now() THEN now()+interval '15 minutes' ELSE manager_secondary_attempts.until_at END RETURNING attempts`,[uid(c)])).rows[0];
  assert(row.attempts<=10,429,'authentication_rate_limit');
 }
 async function success(q,c){await q.query('UPDATE jahannet_native.manager_secondary_attempts SET attempts=0 WHERE user_id=$1',[uid(c)]);}
 async function audit(q,c,event){await q.query('INSERT INTO jahannet_native.manager_secondary_audit(user_id,session_id,event) VALUES($1,$2,$3)',[uid(c),claims(c).session_id,event]);}
 async function credential(q,c){return (await q.query('SELECT * FROM jahannet_native.manager_secondary_credentials WHERE user_id=$1 FOR UPDATE',[uid(c)])).rows[0];}
 async function completed(q,c,revision,event){
  const session=await sessionResponse(q,uid(c),'password','aal1',null,'secondary_password');
  await q.query("INSERT INTO jahannet_native.manager_secondary_sessions(session_id,user_id,credential_revision) VALUES($1,$2,$3)",[session.session_id,uid(c),revision]);
  await audit(q,c,event);await success(q,c);
  // A normal second-password verification consumes just its own first-step session.
  // Recovery, enrollment and credential changes still revoke every other session.
  if(event==='secondary_login_verified'){
   const consumed=await q.query('DELETE FROM auth.sessions WHERE user_id=$1 AND id=$2',[uid(c),claims(c).session_id]);
   assert(consumed.rowCount===1,401,'session_revoked');
  }else await q.query('DELETE FROM auth.sessions WHERE user_id=$1 AND id<>$2',[uid(c),session.session_id]);
  return {...session,manager_auth_policy:'dual-static-password-v2'};
 }
 app.get('/api/auth/manager-secret/status',async c=>json(c,await db.transaction(null,async q=>{
  const a=await account(q,c);const existing=await credential(q,c);
  const legacy=(await q.query('SELECT public.jahan_legacy_manager_auth($1::jsonb) ok',[JSON.stringify(claims(c))])).rows[0].ok;
  return {policy:'dual-static-password-v2',enrolled:!!existing,can_enroll:!existing&&legacy===true,bootstrap:a.raw_app_meta_data?.owner_bootstrap===true};
 })));
 app.post('/api/auth/manager-secret/verify',async c=>{
  const b=await body(c);assert(validPassword(b.second_password),400,'secondary_password_format');await reserve(c);
  return json(c,await db.transaction(null,async q=>{
   await account(q,c,{fresh:true});const stored=await credential(q,c);
   assert(stored&&await bcrypt.compare(b.second_password,stored.secret_hash),403,'secondary_password_rejected');
   return completed(q,c,stored.revision,'secondary_login_verified');
  }));
 });
 app.post('/api/auth/manager-secret/enroll',async c=>{
  writes();const b=await body(c);assert(validPassword(b.second_password),400,'secondary_password_format');await reserve(c);
  return json(c,await db.transaction(null,async q=>{
   const a=await account(q,c,{fresh:true});
   const bootstrap=a.raw_app_meta_data?.owner_bootstrap===true;
   if(bootstrap){
    assert(validPassword(b.password)&&typeof b.current_password==='string'&&b.current_password.length<=128,400,'credentials_required');
    assert(await bcrypt.compare(b.current_password,a.encrypted_password),403,'credentials_rejected');
    assert(!(await bcrypt.compare(b.password,a.encrypted_password))&&b.password!==b.second_password,400,'independent_password_required');
   }
   const stored=await credential(q,c);
   assert(!(await bcrypt.compare(b.second_password,a.encrypted_password)),400,'independent_password_required');
   const legacy=!stored&&(await q.query('SELECT public.jahan_legacy_manager_auth($1::jsonb) ok',[JSON.stringify(claims(c))])).rows[0].ok===true;
   if(!legacy){
    assert(typeof b.grant==='string'&&/^[A-Za-z0-9_-]{43}$/.test(b.grant),403,'secondary_recovery_required');
    const used=await q.query(`UPDATE jahannet_native.manager_secondary_grants SET used_at=now()
      WHERE token_hash=$1 AND user_id=$2 AND purpose=$3 AND used_at IS NULL AND expires_at>now() RETURNING token_hash`,
      [digest(b.grant),uid(c),stored?'recover':'enroll']);
    assert(used.rowCount===1,403,'secondary_recovery_required');
   }
   if(bootstrap)await q.query("UPDATE auth.users SET encrypted_password=$2,raw_app_meta_data=raw_app_meta_data-'owner_bootstrap'-'owner_bootstrap_until',updated_at=now() WHERE id=$1",[uid(c),await bcrypt.hash(b.password,12)]);
   const hash=await bcrypt.hash(b.second_password,12);
   const row=(await q.query(`INSERT INTO jahannet_native.manager_secondary_credentials(user_id,secret_hash)
    VALUES($1,$2) ON CONFLICT(user_id) DO UPDATE SET secret_hash=excluded.secret_hash,
    revision=manager_secondary_credentials.revision+1,updated_at=now() RETURNING revision`,[uid(c),hash])).rows[0];
   return completed(q,c,row.revision,stored?'secondary_recovery_completed':'secondary_enrollment_completed');
  }));
 });
 app.post('/api/auth/manager-secret/change',async c=>{
  writes();const b=await body(c);
  assert(typeof b.current_password==='string'&&b.current_password.length<=128&&validPassword(b.current_second_password)&&validPassword(b.second_password),400,'credentials_required');
  await reserve(c);
  return json(c,await db.transaction(null,async q=>{
   const a=await account(q,c,{fresh:true}),stored=await credential(q,c);
   assert(stored&&await bcrypt.compare(b.current_password,a.encrypted_password)&&await bcrypt.compare(b.current_second_password,stored.secret_hash),403,'secondary_password_rejected');
   assert(!(await bcrypt.compare(b.second_password,a.encrypted_password))&&!(await bcrypt.compare(b.second_password,stored.secret_hash)),400,'independent_password_required');
   const row=(await q.query('UPDATE jahannet_native.manager_secondary_credentials SET secret_hash=$2,revision=revision+1,updated_at=now() WHERE user_id=$1 RETURNING revision',[uid(c),await bcrypt.hash(b.second_password,12)])).rows[0];
   return completed(q,c,row.revision,'secondary_password_changed');
  }));
 });
 // Customers retain the existing password-change handler unchanged.
 if(allowPrimaryChange)app.post('/api/auth/password/change',async(c,next)=>{
  const role=(await db.pool.query('SELECT role FROM public.profiles WHERE id=$1',[uid(c)])).rows[0]?.role;
  if(role!=='admin')return next();
  writes();const b=await body(c);
  assert(validPassword(b.password)&&typeof b.current_password==='string'&&b.current_password.length<=128&&validPassword(b.second_password),400,'credentials_required');
  await reserve(c);
  await db.transaction(null,async q=>{
   const a=await account(q,c,{fresh:true}),stored=await credential(q,c);
   assert(stored&&await bcrypt.compare(b.current_password,a.encrypted_password)&&await bcrypt.compare(b.second_password,stored.secret_hash),403,'secondary_password_rejected');
   assert(!(await bcrypt.compare(b.password,a.encrypted_password))&&!(await bcrypt.compare(b.password,stored.secret_hash)),400,'independent_password_required');
   await q.query('UPDATE auth.users SET encrypted_password=$2,updated_at=now() WHERE id=$1',[uid(c),await bcrypt.hash(b.password,12)]);
   await audit(q,c,'primary_password_changed');await success(q,c);
   await q.query('DELETE FROM auth.sessions WHERE user_id=$1 AND id<>$2',[uid(c),claims(c).session_id]);
  });
  return json(c,{ok:true});
 });
}
