import {digits,mobile,validPassword} from './security.mjs';
import { randomBytes, randomUUID } from 'node:crypto';
import bcrypt from 'bcryptjs';
import { assert, digest, uuidPattern } from './security.mjs';
import { json } from './json.mjs';

const hexToken=()=>randomBytes(32).toString('hex');
export function publicAssistance(app,db,{body,writes,config}) {
  app.post('/api/assistance',async(c,next)=>{
    const b=await body(c);c.set('assistanceBody',b);
    if(b.action!=='redeem'&&b.action!=='submit')return next();
    writes();assert(b.action==='redeem',503,'manager_invitation_required');
    assert(typeof b.code==='string'&&/^[a-f0-9]{64}$/.test(b.code)&&typeof b.password==='string'&&validPassword(b.password));
    const proof=hexToken(),hash=await bcrypt.hash(b.password,12);
    await db.transaction(null,async client=>{
      const r=(await client.query('SELECT * FROM public.consume_account_assistance_token($1,$2,$3)',[digest(b.code),digest(proof),config.recoveryEnabled===true])).rows;
      assert(r.length===1,400,'invitation_invalid_or_expired');const row=r[0];
      if(row.request_type==='account_provisioning') {
        await client.query(`INSERT INTO auth.users(id,instance_id,aud,role,phone,phone_confirmed_at,encrypted_password,raw_app_meta_data,raw_user_meta_data,created_at,updated_at)
          VALUES($1,'00000000-0000-0000-0000-000000000000','authenticated','authenticated',$2,now(),$3,$4,$5,now(),now())`,
          [randomUUID(),row.phone_e164,hash,JSON.stringify({provider:'phone',providers:['phone']}),JSON.stringify({arianagame_server_proof:proof})]);
      } else {
        assert(row.request_type==='password_recovery'&&config.recoveryEnabled===true&&uuidPattern.test(row.target_user_id),403,'recovery_unavailable');
        await client.query('SELECT public.begin_assisted_recovery($1,$2)',[row.id,row.target_user_id]);
        await client.query('UPDATE auth.users SET encrypted_password=$1,updated_at=now() WHERE id=$2',[hash,row.target_user_id]);
        await client.query('DELETE FROM auth.sessions WHERE user_id=$1',[row.target_user_id]);
        await client.query('SELECT public.finish_assisted_recovery($1,$2)',[row.id,row.target_user_id]);
      }
    });return json(c,{ok:true});
  });
}
export function managerAssistance(app,db,{body,writes,config,withUser,manager}) {
  app.post('/api/assistance',async c=>{
    const b=c.get('assistanceBody')||await body(c),claims=c.get('claims');
    await withUser(c,manager);
    assert(['list','review','invite_verified','initiate_verified_recovery','recover_legacy_customer'].includes(b.action));
    if(b.action==='list')return json(c,await db.transaction(null,async client=>{
      const r=await client.query('SELECT * FROM public.list_pending_assistance($1)',[claims.sub]);
      return {ok:true,requests:r.rows,recoveryEnabled:config.recoveryEnabled===true,managerInvitationEnabled:config.writeAuthority===true,managerRecoveryEnabled:config.writeAuthority===true&&config.recoveryEnabled===true};
    }));
    writes();const code=hexToken();
    await db.transaction(null,async client=>{
      const valid=(await client.query('SELECT public.assistance_operator_session_valid($1,$2) ok',[claims.sub,claims.session_id])).rows[0].ok;
      assert(valid,403,'session_revoked');
      if(b.action==='review') {
        assert(uuidPattern.test(b.id)&&typeof b.approve==='boolean'&&(!b.approve||b.identityVerified===true));
        await client.query('SELECT public.admin_review_assistance_request($1,$2,$3,$4,$5)',[b.id,claims.sub,b.approve,b.approve?digest(code):null,config.recoveryEnabled===true]);
      } else {
        const recovery=b.action==='initiate_verified_recovery'||b.action==='recover_legacy_customer';
        b.phone=mobile(b.phone);
        assert(b.identityVerified===true&&typeof b.phone==='string'&&/^\+937[0-9]{8}$/.test(b.phone));
        assert(!recovery||config.recoveryEnabled===true,403,'recovery_unavailable');
        if(b.action==='recover_legacy_customer'){
          assert(uuidPattern.test(b.targetUserId)&&b.phoneOwnershipVerified===true);
          const target=(await client.query("SELECT u.phone,u.phone_confirmed_at,p.phone profile_phone FROM auth.users u JOIN public.profiles p ON p.id=u.id WHERE u.id=$1 AND p.role='customer' AND p.is_active FOR UPDATE OF u",[b.targetUserId])).rows[0];
          const same=v=>!v||mobile(v)===b.phone;
          assert(target && same(target.phone) && same(target.profile_phone),409,'identity_mismatch');
          await client.query("UPDATE auth.users SET phone=$1,phone_confirmed_at=now(),updated_at=now() WHERE id=$2",[b.phone,b.targetUserId]);
        }
        if(!recovery)assert(typeof b.name==='string'&&b.name.trim().length>=2&&b.name.trim().length<=100&&['AFN','USD','TOMAN'].includes(b.currency));
        await client.query('SELECT public.issue_verified_account_invitation($1,$2,$3,$4,$5,$6,$7,$8)',[claims.sub,claims.session_id,b.phone,recovery?null:b.name.trim(),recovery?null:b.currency,digest(code),recovery?'password_recovery':'account_provisioning',recovery]);
      }
    });return json(c,b.action==='review'&&!b.approve?{ok:true}:{ok:true,code,expiresInSeconds:900});
  });
}
