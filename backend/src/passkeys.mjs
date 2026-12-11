import bcrypt from 'bcryptjs';
import {
  generateAuthenticationOptions, generateRegistrationOptions,
  verifyAuthenticationResponse, verifyRegistrationResponse,
} from '@simplewebauthn/server';
import { ApiError, assert } from './security.mjs';
import { json } from './json.mjs';

const rpID = 'netplus.novatechsoft.com';
const cert = Buffer.from('4e04b6a20893d9ed7c2e0cf2ccca4cacd4e4c66ea1f6869dbcfc6104bc792847','hex');
const origins = ['https://' + rpID, 'android:apk-key-hash:' + cert.toString('base64url')];
const table = 'jahannet_native.passkey_challenges';
const expiry = "now()+interval '3 minutes'";

async function assertionOptions(id) {
  return generateAuthenticationOptions({rpID, userVerification:'required', timeout:120000,
    allowCredentials:[{type:'public-key',id}]});
}
async function validated(operation) {
  try { return await operation(); } catch { throw new ApiError(403,'passkey_verification_failed'); }
}
export function managerPasskeys(app, db, {body, writes, sessionResponse}) {
  function endpoint(path, run) {
    app.post('/api/auth/passkey/' + path, async c => {
      writes();
      const claims=c.get('claims'), input=await body(c);
      assert(claims.aal==='aal1' && claims.amr.some(a=>a.method==='password'),403,'password_session_required');
      return json(c,await db.transaction(null,async q=>{
        const {rows:[account]}=await q.query(`SELECT u.encrypted_password,u.raw_app_meta_data
          FROM auth.users u JOIN public.profiles p ON p.id=u.id
          JOIN auth.sessions s ON s.user_id=u.id JOIN jahannet_native.sessions n ON n.id=s.id
          WHERE u.id=$1 AND s.id=$2 AND p.role='admin' AND p.is_active AND s.not_after>now()
          AND n.access_expires>now() AND (u.banned_until IS NULL OR u.banned_until<=now())
          AND public.assistance_operator_session_valid(u.id,s.id) FOR UPDATE OF u,s`,[claims.sub,claims.session_id]);
        assert(account,403,'manager_session_required');
        const bootstrap=account.raw_app_meta_data?.owner_bootstrap===true;
        if(bootstrap) assert(Number(account.raw_app_meta_data.owner_bootstrap_until)>Date.now(),403,'initial_password_expired');
        const {rows:[key]}=await q.query('SELECT * FROM jahannet_native.manager_passkeys WHERE user_id=$1 FOR UPDATE',[claims.sub]);
        return run(q,claims,account,bootstrap,key,input);
      }));
    });
  }
  async function challenge(q,c,kind) {
    const {rows:[ch]}=await q.query(`SELECT * FROM ${table} WHERE session_id=$1 AND user_id=$2 AND expires_at>now() AND ceremony=ANY($3::text[]) FOR UPDATE`,[c.session_id,c.sub,kind]);
    assert(ch,403,'passkey_challenge_expired');return ch;
  }
  function passwordChange(path, run) {
    app.post('/api/auth/passkey/password/' + path, async c => {
      writes();
      const claims=c.get('claims'), input=await body(c);
      assert(claims.aal==='aal2' && claims.amr.some(a=>a.method==='password')
        && claims.amr.some(a=>a.method==='webauthn'),403,'verified_manager_required');
      return json(c,await db.transaction(null,async q=>{
        const {rows:[account]}=await q.query(`SELECT u.encrypted_password,k.credential_id,k.public_key,k.counter
          FROM jahannet_native.passkey_sessions proof JOIN jahannet_native.manager_passkeys k ON k.user_id=proof.user_id
          JOIN auth.users u ON u.id=k.user_id JOIN auth.sessions s ON s.id=proof.session_id AND s.user_id=k.user_id
          JOIN jahannet_native.sessions n ON n.id=s.id AND n.user_id=u.id
          WHERE proof.session_id=$1 AND proof.user_id=$2 AND s.aal='aal2' AND n.aal='aal2'
          AND s.not_after>now() AND n.access_expires>now() AND (u.banned_until IS NULL OR u.banned_until<=now())
          AND public.assistance_operator_session_valid(u.id,s.id) FOR UPDATE OF u,s,k`,[claims.session_id,claims.sub]);
        assert(account,403,'verified_manager_required');
        return run(q,claims,account,input);
      }));
    });
  }
  passwordChange('begin',async(q,c,key,{current_password:old,password:pw})=>{
    assert(typeof old==='string' && Buffer.byteLength(old)<=128 && typeof pw==='string'
      && pw.length>=12 && Buffer.byteLength(pw)<=72 && old!==pw,400,'personal_password_required');
    assert(await bcrypt.compare(old,key.encrypted_password),403,'credentials_rejected');
    const options=await assertionOptions(key.credential_id);
    await q.query(`DELETE FROM ${table} WHERE session_id=$1 OR expires_at<now()`,[c.session_id]);
    await q.query(`INSERT INTO ${table}(session_id,user_id,ceremony,challenge,expires_at,personal_hash)
      VALUES($1,$2,'rotate',$3,${expiry},$4)`,[c.session_id,c.sub,options.challenge,await bcrypt.hash(pw,12)]);
    return {options};
  });
  passwordChange('finish',async(q,c,key,input)=>{
    const ch=await challenge(q,c,['rotate']);
    assert(input.id===key.credential_id,403,'passkey_mismatch');
    const result=await validated(()=>verifyAuthenticationResponse({response:input,expectedChallenge:ch.challenge,
      expectedOrigin:origins,expectedRPID:rpID,requireUserVerification:true,
      credential:{id:key.credential_id,publicKey:new Uint8Array(key.public_key),counter:Number(key.counter)}}));
    assert(result.verified && result.authenticationInfo.userVerified,403,'user_verification_required');
    await q.query('UPDATE jahannet_native.manager_passkeys SET counter=$2 WHERE user_id=$1',[c.sub,result.authenticationInfo.newCounter]);
    await q.query('UPDATE auth.users SET encrypted_password=$2,updated_at=now() WHERE id=$1',[c.sub,ch.personal_hash]);
    await q.query('DELETE FROM auth.sessions WHERE user_id=$1 AND id<>$2',[c.sub,c.session_id]);
    await q.query(`DELETE FROM ${table} WHERE session_id=$1`,[c.session_id]);
    return {ok:true};
  });
  endpoint('begin',async(q,c,account,bootstrap,key,input)=>{
    await q.query(`DELETE FROM ${table} WHERE session_id=$1 OR expires_at<now()`,[c.session_id]);
    if(key && !bootstrap){
      const options=await assertionOptions(key.credential_id);
      await q.query(`INSERT INTO ${table}(session_id,user_id,ceremony,challenge,expires_at) VALUES($1,$2,'authenticate',$3,${expiry})`,[c.session_id,c.sub,options.challenge]);
      return {ceremony:'authenticate',options};
    }
    assert(bootstrap && !key,403,'passkey_enrollment_unavailable');
    const factors=await q.query("SELECT 1 FROM auth.mfa_factors WHERE user_id=$1 AND status='verified'",[c.sub]);
    assert(!factors.rowCount,403,'existing_factor_required');
    const {current_password:old,password:pw}=input;
    assert(typeof old==='string' && Buffer.byteLength(old)<=128 && typeof pw==='string'
      && pw.length>=12 && Buffer.byteLength(pw)<=72 && old!==pw,400,'personal_password_required');
    assert(await bcrypt.compare(old,account.encrypted_password),403,'credentials_rejected');
    const options=await generateRegistrationOptions({rpName:'Jahan Net',rpID,userName:account.raw_app_meta_data.login_username,
      userID:Buffer.from(c.sub),timeout:120000,attestationType:'none',
      authenticatorSelection:{residentKey:'required',userVerification:'required'}});
    await q.query(`INSERT INTO ${table}(session_id,user_id,ceremony,challenge,expires_at,personal_hash)
      VALUES($1,$2,'register',$3,${expiry},$4)`,[c.session_id,c.sub,options.challenge,await bcrypt.hash(pw,12)]);
    return {ceremony:'register',options};
  });
  endpoint('register',async(q,c,account,bootstrap,key,input)=>{
    assert(bootstrap && !key,403,'passkey_enrollment_unavailable');
    const ch=await challenge(q,c,['register']);
    const result=await validated(()=>verifyRegistrationResponse({response:input,expectedChallenge:ch.challenge,
      expectedOrigin:origins,expectedRPID:rpID,requireUserVerification:true}));
    assert(result.verified && result.registrationInfo.userVerified,403,'user_verification_required');
    const credential=result.registrationInfo.credential,options=await assertionOptions(credential.id);
    await q.query(`UPDATE ${table} SET ceremony='activate',challenge=$2,expires_at=${expiry},
      credential_id=$3,public_key=$4,counter=$5 WHERE session_id=$1`,
      [c.session_id,options.challenge,credential.id,Buffer.from(credential.publicKey),credential.counter]);
    return {ceremony:'authenticate',options};
  });
  endpoint('verify',async(q,c,account,bootstrap,key,input)=>{
    const ch=await challenge(q,c,['activate','authenticate']);
    const first=ch.ceremony==='activate';
    assert(first ? bootstrap && !key : !bootstrap && key,403,'passkey_state_changed');
    const stored=first?ch:key;
    assert(input.id===stored.credential_id,403,'passkey_mismatch');
    const result=await validated(()=>verifyAuthenticationResponse({response:input,expectedChallenge:ch.challenge,
      expectedOrigin:origins,expectedRPID:rpID,requireUserVerification:true,
      credential:{id:stored.credential_id,publicKey:new Uint8Array(stored.public_key),counter:Number(stored.counter)}}));
    assert(result.verified && result.authenticationInfo.userVerified,403,'user_verification_required');
    const counter=result.authenticationInfo.newCounter;
    if(first){
      await q.query('INSERT INTO jahannet_native.manager_passkeys(user_id,credential_id,public_key,counter) VALUES($1,$2,$3,$4)',
        [c.sub,ch.credential_id,ch.public_key,counter]);
      await q.query("UPDATE auth.users SET encrypted_password=$2,raw_app_meta_data=raw_app_meta_data-'owner_bootstrap'-'owner_bootstrap_until',updated_at=now() WHERE id=$1",[c.sub,ch.personal_hash]);
      await q.query('DELETE FROM auth.sessions WHERE user_id=$1',[c.sub]);
    } else {
      await q.query('UPDATE jahannet_native.manager_passkeys SET counter=$2 WHERE user_id=$1',[c.sub,counter]);
      await q.query('DELETE FROM auth.sessions WHERE id=$1',[c.session_id]);
    }
    const session=await sessionResponse(q,c.sub,'password','aal2',null,'webauthn');
    await q.query('INSERT INTO jahannet_native.passkey_sessions(session_id,user_id) VALUES($1,$2)',[session.session_id,c.sub]);
    return session;
  });
}
