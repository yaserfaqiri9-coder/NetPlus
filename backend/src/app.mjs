import {pushRoutes} from './push.mjs';
import { Readable } from 'node:stream';
import { Hono } from 'hono';
import { bodyLimit } from 'hono/body-limit';
import { secureHeaders } from 'hono/secure-headers';
import { randomBytes, randomUUID } from 'node:crypto';
import { open, mkdir, readFile, unlink } from 'node:fs/promises';
import { dirname, join } from 'node:path';
import {pinRoutes,purchase,purchaseNames} from './purchase.mjs';
import bcrypt from 'bcryptjs';
import { managerPasskeys } from './passkeys.mjs';
import { registerRequests, reviewRequests, pendingClaim } from './registration.mjs';
import { ApiError, assert, token, digest, base32, verifyTotp, boundedInteger, mediaPath, uuidPattern } from './security.mjs';
import { exactJson, json } from './json.mjs';
import { publicAssistance, managerAssistance } from './assistance.mjs';
import { hawalaRoutes } from './hawala.mjs';
import { imageDimensions } from './image-header.mjs';
import {businessPages} from './pages.mjs';
import {catalogPages} from './catalog-pages.mjs';
import {managerCodeRoutes,revealManagerSecret} from './manager-code.mjs';
import {managerSecondaryRoutes} from './manager-secondary.mjs';
import {writeUpload} from './upload-store.mjs';
import {storefrontPages} from './storefront-pages.mjs';

export function createApp(db, config) {
  const app = new Hono(); const rates = new Map(); const authBudgets=new Map();
  function authBudget(key,max=10) {
    const now=Date.now();
    for(const [k,v] of authBudgets)if(v.until<now)authBudgets.delete(k);
    assert(authBudgets.size<2048||authBudgets.has(key),429,'rate_limit');
    const item=authBudgets.get(key)||{until:now+300000,count:0};item.count++;authBudgets.set(key,item);
    assert(item.count<=max,429,'authentication_rate_limit');
  }
  app.use('*', secureHeaders());
  let activeRequests=0,activeAuthentication=0,activeUploads=0;
  // Reject overload before reading bodies or queuing work in pg.Pool. No automatic write retry.
  app.use('*',async(c,next)=>{
    c.header('Cache-Control','no-store');
    const path=c.req.path,auth=path.startsWith('/api/auth/')||path==='/api/assistance',
      upload=c.req.method==='POST'&&(path.startsWith('/api/files/')||path==='/api/hawala/receipts'||/^\/api\/auth\/registration-intake\/[^/]+\/(document|selfie)$/.test(path));
    if(activeRequests>=16 || auth&&activeAuthentication>=2 || upload&&activeUploads>=2){
      c.header('Retry-After','1');return json(c,{code:'server_busy'},503);
    }
    activeRequests++;if(auth)activeAuthentication++;if(upload)activeUploads++;
    try{await next();}finally{activeRequests--;if(auth)activeAuthentication--;if(upload)activeUploads--;}
  });
  app.use('*', bodyLimit({ maxSize: 3 * 1024 * 1024, onError: c => json(c,{code:'body_too_large'},413) }));
  app.use('*', async(c,next) => {
    c.header('Cache-Control','no-store');
    const ip = c.req.header('x-real-ip') || 'local';
    const bucket = Math.floor(Date.now()/60000);
    const authentication=c.req.path.startsWith('/api/auth/')||c.req.path==='/api/assistance'||c.req.path.startsWith('/auth/');
    const key = `${bucket}:${authentication?'auth':'api'}:${ip}`;
    if (rates.size > 2048) for (const k of rates.keys()) if (!k.startsWith(bucket+':')) rates.delete(k);
    if (rates.size >= 4096 && !rates.has(key)) throw new ApiError(429,'rate_limit');
    const limit = authentication ? 30 : 240;
    const used = (rates.get(key)||0)+1; rates.set(key,used); assert(used<=limit,429,'rate_limit');
    await next();
  });
  async function body(c) {
    const text = await c.req.text(); assert(Buffer.byteLength(text)<=65536,413,'body_too_large');
    let out; try { out=exactJson.parse(text); } catch { throw new ApiError(400,'invalid_json'); }
    assert(out && typeof out==='object' && !Array.isArray(out)); return out;
  }
  function writes() { assert(config.writeAuthority===true,503,'migration_read_only'); }
  const withUser = (c,fn) => db.transaction(c.get('claims'),fn);
  const actor = c => c.get('claims').sub;
  async function manager(client) { assert((await client.query('SELECT public.is_admin() ok')).rows[0].ok,403,'manager_mfa_required'); }
  async function sessionResponse(client,userId,method,aal='aal1',factor=null,secondMethod='totp') {
    const access=token(),refresh=token(),id=randomUUID();
    const amr=[{method,timestamp:Math.floor(Date.now()/1000)}]; if(aal==='aal2'||secondMethod==='secondary_password')amr.push({method:secondMethod,timestamp:Math.floor(Date.now()/1000)});
    await client.query(`INSERT INTO auth.sessions(id,user_id,created_at,updated_at,aal,factor_id,not_after)
      VALUES($1,$2,now(),now(),$3,$4,now()+interval '30 days')`,[id,userId,aal,factor]);
    await client.query(`INSERT INTO jahannet_native.sessions(id,user_id,access_hash,refresh_hash,access_expires,refresh_expires,aal,amr)
      VALUES($1,$2,$3,$4,now()+interval '15 minutes',now()+interval '30 days',$5,$6)`,[id,userId,digest(access),digest(refresh),aal,JSON.stringify(amr)]);
    const u=(await client.query('SELECT id,email,phone,raw_app_meta_data FROM auth.users WHERE id=$1',[userId])).rows[0];
    return {access_token:access,refresh_token:refresh,expires_in:900,user:{id:u.id,email:u.email,phone:u.phone,app_metadata:u.raw_app_meta_data},aal,session_id:id,amr};
  }
  app.get('/api/version', c => json(c,{version:'2.5.13',revision:/^[0-9a-f]{40}$/.test(config.revision??'')?config.revision:null}));
  app.get('/api/manager-auth-policy', c=>json(c,{policy:config.managerSecondary?'dual-static-password-v2':config.managerCodes?'password-totp-v1':'legacy-mfa'}));
  app.get('/health', async c => {
    await db.pool.query('SELECT 1'); return json(c,{status:'ok',architecture:'postgresql-node-hono',write_authority:config.writeAuthority===true});
  });
  app.post('/api/auth/password',async c => {
    const b=await body(c); assert(typeof b.login==='string' && b.login.length<=254 && typeof b.password==='string' && b.password.length<=128);
    const login=b.login.trim().toLowerCase();
    assert(/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(login)||/^(?:\+?937[0-9]{8}|\+(?!93)[1-9][0-9]{7,14})$/.test(login)||/^[a-z][a-z0-9_]{2,31}$/.test(login),400,'invalid_login');
    authBudget('password:'+digest(login));
    return json(c,await db.transaction(null,async client => {
      const u=(await client.query(`SELECT u.id,u.encrypted_password,u.banned_until,p.is_active,u.raw_app_meta_data,
        (u.email_confirmed_at IS NOT NULL OR u.phone_confirmed_at IS NOT NULL) confirmed FROM auth.users u JOIN public.profiles p ON p.id=u.id
        WHERE CASE WHEN position('@' in $1)>0 THEN (p.role='admin' AND lower(u.email)=$1) WHEN $1 ~ '^[a-z][a-z0-9_]{2,31}$' THEN (p.role='admin' AND u.id='df3f392f-36e7-4fe7-bd4b-a92eb399e035' AND u.raw_app_meta_data->>'login_username'=$1) ELSE (u.phone_confirmed_at IS NOT NULL AND ltrim(u.phone,'+')=ltrim($1,'+')) END LIMIT 1 FOR SHARE OF u`,[login])).rows[0];
      if(!u && /^(?:\+?937[0-9]{8}|\+(?!93)[1-9][0-9]{7,14})$/.test(login)){
        const request=(await client.query("SELECT id,password_hash,status,rejection_reason FROM jahannet_native.registrations WHERE phone=$1 ORDER BY created_at DESC LIMIT 1",['+'+login.replace(/^\+/, '')])).rows[0];
        if(request?.password_hash && await bcrypt.compare(b.password,request.password_hash)){
          if(request.status==='pending')return {registration_status:'pending',...(b.auto_activate===true?await pendingClaim(client,request.id):{})};
          if(request.status==='rejected')return {registration_status:'rejected',reason:request.rejection_reason};
        }
      }
      const valid=await bcrypt.compare(b.password,u?.encrypted_password||'$2b$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWyK');
      assert(u && valid && u.confirmed && u.is_active && (!u.banned_until || new Date(u.banned_until)<new Date()),401,'invalid_credentials');
      assert(!u.raw_app_meta_data?.owner_bootstrap_until || Date.now()<Number(u.raw_app_meta_data.owner_bootstrap_until),401,'initial_password_expired');
      return sessionResponse(client,u.id,'password');
    }));
  });
  app.post('/api/auth/refresh',async c => {
    const b=await body(c); assert(typeof b.refresh_token==='string' && b.refresh_token.length<=128);
    return json(c,await db.transaction(null,async client => {
      const s=(await client.query(`SELECT n.*,p.is_active FROM jahannet_native.sessions n JOIN public.profiles p ON p.id=n.user_id
        JOIN auth.sessions s ON s.id=n.id WHERE n.refresh_hash=$1 AND n.refresh_expires>now() AND s.not_after>now() FOR UPDATE OF n`,[digest(b.refresh_token)])).rows[0];
      assert(s && s.is_active,401,'session_expired');
      const secondary=s.amr.some(x=>x.method==='secondary_password');
      if(secondary)assert((await client.query('SELECT 1 FROM jahannet_native.manager_secondary_sessions p JOIN jahannet_native.manager_secondary_credentials c ON c.user_id=p.user_id AND c.revision=p.credential_revision WHERE p.session_id=$1 AND p.user_id=$2 AND p.expires_at>now()',[s.id,s.user_id])).rowCount===1,401,'session_revoked');
      const access=token(),refresh=token();
      await client.query(`UPDATE jahannet_native.sessions SET access_hash=$1,refresh_hash=$2,access_expires=now()+interval '15 minutes' WHERE id=$3`,[digest(access),digest(refresh),s.id]);
      const u=(await client.query('SELECT id,email,phone,raw_app_meta_data FROM auth.users WHERE id=$1',[s.user_id])).rows[0];
      return {access_token:access,refresh_token:refresh,expires_in:900,user:{id:u.id,email:u.email,phone:u.phone,app_metadata:u.raw_app_meta_data},aal:s.aal,session_id:s.id,amr:s.amr,...(secondary?{manager_auth_policy:'dual-static-password-v2'}:{})};
    }));
  });
  // Private handset update. Only a fixed, operator-installed APK can be streamed.
  app.get('/api/handset/:ticket/JahanNet-14.apk',async c=>{
    const ticket=c.req.param('ticket');
    assert(/^[0-9a-f]{48}$/.test(ticket),404,'not_found');
    const dir='/opt/netplus/distribution/handset/';
    const grant=await readFile(dir+'v14.json','utf8').then(JSON.parse).catch(()=>null);
    assert(grant && digest(ticket)===grant.digest && Date.now()<grant.until,404,'not_found');
    const fd=await open(dir+'JahanNet-14.apk','r'); const st=await fd.stat();
    c.header('Content-Type','application/vnd.android.package-archive');c.header('Content-Disposition','attachment; filename="JahanNet-14.apk"');c.header('Content-Length',String(st.size));
    if(c.req.method==='HEAD'){await fd.close();return c.body(null);}
    return c.body(Readable.toWeb(fd.createReadStream()));
  });
  storefrontPages(app,db);
  app.get('/api/storefront',async c=>json(c,(await db.pool.query('SELECT * FROM jahannet_native.guest_catalog ORDER BY kind,sort_order,id')).rows));
  registerRequests(app,db,{body,writes,config,sessionResponse});
  publicAssistance(app,db,{body,writes,config});
  app.use('/api/*',async(c,next) => {
    const auth=c.req.header('authorization')||''; assert(/^Bearer [A-Za-z0-9_-]{43}$/.test(auth),401,'authentication_required');
    const s=(await db.pool.query(`SELECT n.*,p.is_active,p.role profile_role,u.banned_until,u.email,u.raw_app_meta_data FROM jahannet_native.sessions n JOIN auth.sessions a ON a.id=n.id
      JOIN public.profiles p ON p.id=n.user_id JOIN auth.users u ON u.id=n.user_id
      WHERE n.access_hash=$1 AND n.access_expires>now() AND a.not_after>now()`,[digest(auth.slice(7))])).rows[0];
    assert(s && s.is_active && (!s.banned_until || new Date(s.banned_until)<new Date()),401,'session_expired');
    if(config.managerSecondary && s.profile_role==='admin' && (/^\/api\/auth\/(mfa|passkey|manager-code)\//.test(c.req.path))){
      const enrolled=(await db.pool.query('SELECT 1 FROM jahannet_native.manager_secondary_credentials WHERE user_id=$1',[s.user_id])).rowCount>0;
      const existingProof=(c.req.method==='GET'&&['/api/auth/mfa/factors','/api/auth/manager-code/status'].includes(c.req.path))||
        (c.req.method==='POST'&&['/api/auth/mfa/verify','/api/auth/manager-code/verify','/api/auth/passkey/begin','/api/auth/passkey/verify'].includes(c.req.path));
      assert(!enrolled&&existingProof,403,'manager_policy_upgrade_required');
    }
    if(config.managerPasskeys && !config.managerCodes && !config.managerSecondary && (c.req.path.startsWith('/api/auth/mfa/') ||
      c.req.path==='/api/manager/owner-bootstrap' || (c.req.path==='/api/auth/password/change' && s.raw_app_meta_data?.owner_bootstrap))) {
      throw new ApiError(403,'passkey_required');
    }
    if(s.raw_app_meta_data?.owner_bootstrap===true){
      const path=c.req.path, method=c.req.method;
      if(path!=='/api/auth/logout' && s.raw_app_meta_data.owner_bootstrap_until) assert(Date.now()<Number(s.raw_app_meta_data.owner_bootstrap_until),401,'initial_password_expired');
      const own=method==='GET' && path==='/api/data/profiles' && c.req.query('id')==='eq.'+s.user_id;
      const setup=(method==='POST' && ['/api/auth/logout','/api/auth/mfa/enroll','/api/auth/password/change'].includes(path)) ||
        (method==='GET' && path==='/api/auth/mfa/factors');
      const codeSetup=config.managerCodes&&path.startsWith('/api/auth/manager-code/')&&['GET','POST'].includes(method);
      const secondarySetup=(config.managerSecondary||config.managerSecondaryEnrollment)&&path.startsWith('/api/auth/manager-secret/')&&['GET','POST'].includes(method);
      assert(own||setup||codeSetup||secondarySetup||(config.managerPasskeys && method==='POST' && ['/api/auth/passkey/begin','/api/auth/passkey/register','/api/auth/passkey/verify'].includes(path)),403,'personal_password_required');
    }
    const claims={sub:s.user_id,email:s.email||'',role:'authenticated',session_id:s.id,aal:s.aal,amr:s.amr};
    const live=await db.transaction(claims,async client => (await client.query('SELECT public.arianagame_has_live_session() ok')).rows[0].ok);
    assert(live,401,'session_revoked'); c.set('claims',claims); await next();
  });
  // Authenticated sessions only. No user-supplied path or static public URL.
  app.get('/api/android/update',async c=>{
    assert(config.androidUpgrade===true,404,'not_found');
    const fd=await open(config.androidUpgradePath??'/opt/netplus/distribution/release38/JahanNet-2.5.13-v38-release.apk','r');
    const st=await fd.stat();
    c.header('Content-Type','application/vnd.android.package-archive');
    c.header('Content-Disposition','attachment; filename="JahanNet-2.5.13-v38-release.apk"');
    c.header('Content-Length',String(st.size));
    if(c.req.method==='HEAD'){await fd.close();return c.body(null);}
    return c.body(Readable.toWeb(fd.createReadStream()));
  });
  // A bounded, single-process wakeup. No order, phone or device token leaves this channel.
  const signals=new Map();
  const wake=owner=>{for(const notify of [...(signals.get(owner)||[])])notify(true);};
  app.get('/api/order-events',c=>{
    const owner=actor(c),listeners=signals.get(owner)||new Set();
    assert(listeners.size<5&&signals.size<32,429,'busy');
    let release;
    const stream=new ReadableStream({
      start(controller){
        const signal=c.req.raw.signal;
        const finish=changed=>{
          if(!listeners.delete(finish))return;
          if(!listeners.size)signals.delete(owner);
          clearTimeout(timer);signal.removeEventListener('abort',abort);
          if(changed!==null&&!signal.aborted){controller.enqueue(new TextEncoder().encode(JSON.stringify({changed})));controller.close();}
        };
        const abort=()=>finish(null);
        const timer=setTimeout(()=>finish(false),9000);
        release=abort;
        signals.set(owner,listeners);listeners.add(finish);signal.addEventListener('abort',abort,{once:true});
      },cancel(){release();}
    });
    c.header('Content-Type','application/json');return c.body(stream);
  });
  pushRoutes(app,db,{body,writes,config,authBudget});
  pinRoutes(app,db,{body,writes,authBudget});
  app.get('/api/ledger-summary',async c=>{
    const {from,until}=c.req.query();
    for(const date of [from,until])if(date!==undefined)
      assert(/^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:[.]\d{1,9})?(?:Z|[+-]\d\d:\d\d)$/.test(date)&&Number.isFinite(Date.parse(date)),400,'invalid_date');
    assert(!from||!until||Date.parse(from)<Date.parse(until),400,'invalid_range');
    return json(c,await withUser(c,async q=>(await q.query(
     `SELECT currency,count(*)::text AS count,
      coalesce(sum(amount_minor) FILTER(WHERE direction='credit'),0)::text AS credit,
      coalesce(sum(amount_minor) FILTER(WHERE direction='debit'),0)::text AS debit
      FROM public.ledger_transactions WHERE user_id=$1 AND ($2::timestamptz IS NULL OR created_at >= $2)
      AND ($3::timestamptz IS NULL OR created_at < $3) GROUP BY currency ORDER BY currency`,
      [actor(c),from??null,until??null])).rows));
  });
  app.get('/api/receipts/:id',async c=>{
    const id=c.req.param('id');assert(uuidPattern.test(id));
    const value=await withUser(c,async q=>(await q.query('SELECT public.jahan_receipt_info($1) info',[id])).rows[0].info);
    assert(value,404,'not_found');return json(c,value);
  });
  app.get('/api/recharges/summary',async c=>json(c,await withUser(c,async q=>(await q.query(
    "SELECT currency,count(*)::text AS count,sum(price_minor)::text AS debit,info->>'unit' AS unit,sum((info->>'face')::numeric)::text AS face FROM public.orders o CROSS JOIN LATERAL public.jahan_receipt_info(o.id) info WHERE user_id=$1 AND service_type='mobile_recharge' AND status='completed' GROUP BY currency,info->>'unit' ORDER BY currency,unit",[actor(c)])).rows)));
  businessPages(app,db,{withUser,manager});
  catalogPages(app,db,{withUser});
  if(config.managerSecondary||config.managerSecondaryEnrollment) managerSecondaryRoutes(app,db,{body,writes,sessionResponse,allowPrimaryChange:config.managerSecondary===true});
  if(config.managerCodes||config.managerSecondary) managerCodeRoutes(app,db,{body,writes,sessionResponse});
  if(config.managerPasskeys) managerPasskeys(app,db,{body,writes,sessionResponse});
  reviewRequests(app,db,{body,writes,manager,withUser,config});
  managerAssistance(app,db,{body,writes,config,withUser,manager});
  hawalaRoutes(app,db,{body,writes,config,withUser,manager});
  app.post('/api/auth/logout',async c => {
    await db.pool.query('DELETE FROM auth.sessions WHERE id=$1 AND user_id=$2',[c.get('claims').session_id,actor(c)]); return json(c,{ok:true});
  });
  app.post('/api/auth/password/change',async c => {
    writes();
    const b=await body(c); assert(typeof b.password==='string' && b.password.length>=12 && Buffer.byteLength(b.password)<=72);
    authBudget('password-change:'+actor(c));
    await db.transaction(null,async client => {
      const u=(await client.query(`SELECT p.role,u.phone_confirmed_at,u.encrypted_password,u.raw_app_meta_data FROM auth.users u JOIN public.profiles p ON p.id=u.id WHERE u.id=$1 AND p.is_active FOR UPDATE OF u`,[actor(c)])).rows[0];
      assert(u && c.get('claims').amr.some(x=>x.method==='password'),403,'verified_authentication_required');
      const pending=u.raw_app_meta_data?.owner_bootstrap===true;
      if(u.role==='admin'){
        const s=(await client.query('SELECT aal,factor_id FROM auth.sessions WHERE id=$1 AND user_id=$2 AND not_after>now() FOR UPDATE',[c.get('claims').session_id,actor(c)])).rows[0];
        assert(s && (pending||s.aal==='aal2'),403,'manager_mfa_required');
        assert(typeof b.current_password==='string' && b.current_password.length<=128 && typeof b.code==='string' && /^[0-9]{6}$/.test(b.code),400,'credentials_required');
        assert(await bcrypt.compare(b.current_password,u.encrypted_password),403,'credentials_rejected');
        assert(!(await bcrypt.compare(b.password,u.encrypted_password)),400,'personal_password_required');
        const id=pending?b.factor_id:s.factor_id;assert(typeof id==='string'&&uuidPattern.test(id),403,'credentials_rejected');
        const f=(await client.query("SELECT id,secret,status FROM auth.mfa_factors WHERE id=$1 AND user_id=$2 AND factor_type='totp' FOR UPDATE",[id,actor(c)])).rows[0];
        assert(f && (f.status==='verified'||(pending && !(await client.query("SELECT 1 FROM auth.mfa_factors WHERE user_id=$1 AND status='verified'",[actor(c)])).rowCount)),403,'credentials_rejected');
        const step=verifyTotp(revealManagerSecret(f.secret,f.id??id,actor(c)),b.code);assert(step!==null,403,'credentials_rejected');
        const used=await client.query(`INSERT INTO jahannet_native.totp_counters(factor_id,last_step) VALUES($1,$2)
          ON CONFLICT(factor_id) DO UPDATE SET last_step=excluded.last_step WHERE jahannet_native.totp_counters.last_step<excluded.last_step RETURNING factor_id`,[id,step]);
        assert(used.rowCount===1,403,'fresh_code_required');
        if(pending)await client.query("UPDATE auth.mfa_factors SET status='verified',updated_at=now() WHERE id=$1",[id]);
      }else assert(u.role==='customer'&&u.phone_confirmed_at,403,'verified_authentication_required');
      const hash=await bcrypt.hash(b.password,12);
      if(pending)await client.query("UPDATE auth.users SET encrypted_password=$1,raw_app_meta_data=raw_app_meta_data-'owner_bootstrap'-'owner_bootstrap_until',updated_at=now() WHERE id=$2",[hash,actor(c)]);
      else await client.query('UPDATE auth.users SET encrypted_password=$1,updated_at=now() WHERE id=$2',[hash,actor(c)]);
      await client.query('DELETE FROM auth.sessions WHERE user_id=$1 AND (id<>$2 OR $3)',[actor(c),c.get('claims').session_id,pending]);
    }); return json(c,{ok:true});
  });
  app.post('/api/manager/owner-bootstrap',async c=>{
    writes();await withUser(c,manager);authBudget('owner-handover:'+actor(c),3);
    const id='df3f392f-36e7-4fe7-bd4b-a92eb399e035';assert(id!==actor(c),403,'not_available');
    const initial=randomBytes(16).toString('base64url');
    await db.transaction(null,async q=>{
      const u=(await q.query("SELECT u.raw_app_meta_data FROM auth.users u JOIN public.profiles p ON p.id=u.id WHERE u.id=$1 AND p.role='admin' AND p.is_active FOR UPDATE OF u",[id])).rows[0];
      assert(u?.raw_app_meta_data?.owner_bootstrap===true,409,'already_activated');
      assert(!(await q.query("SELECT 1 FROM auth.mfa_factors WHERE user_id=$1 AND status='verified'",[id])).rowCount,409,'factor_already_active');
      await q.query("UPDATE auth.users SET encrypted_password=$1,raw_app_meta_data=raw_app_meta_data||jsonb_build_object('owner_bootstrap_until',$2::bigint,'owner_invitation_issuer',$4::text),updated_at=now() WHERE id=$3",[await bcrypt.hash(initial,12),Date.now()+1800000,id,actor(c)]);
      await q.query('DELETE FROM auth.sessions WHERE user_id=$1',[id]);
      await q.query("DELETE FROM auth.mfa_factors WHERE user_id=$1 AND status='unverified'",[id]);
    }); return json(c,{initial});
  });
  app.get('/api/auth/mfa/factors',async c => json(c,(await db.pool.query(`SELECT id,friendly_name,factor_type,status FROM auth.mfa_factors WHERE user_id=$1 AND factor_type='totp'`,[actor(c)])).rows));
  app.post('/api/auth/mfa/enroll',async c => {
    writes();
    const b=await body(c),id=randomUUID(),secret=base32(randomBytes(20));
    assert(c.get('claims').amr.some(x=>x.method==='password'),403,'manager_password_required');
    await db.transaction(null,async client => {
      const p=(await client.query('SELECT role FROM public.profiles WHERE id=$1',[actor(c)])).rows[0]; assert(p?.role==='admin',403,'manager_required');
      const owner=(await client.query('SELECT raw_app_meta_data FROM auth.users WHERE id=$1 FOR UPDATE',[actor(c)])).rows[0];
      if(owner?.raw_app_meta_data?.owner_bootstrap===true){
        assert((await client.query('SELECT 1 FROM auth.sessions WHERE id=$1 AND user_id=$2',[c.get('claims').session_id,actor(c)])).rowCount,401,'session_revoked');
        await client.query("DELETE FROM auth.mfa_factors WHERE user_id=$1 AND status='unverified'",[actor(c)]);
      }
      const count=(await client.query('SELECT count(*)::int n FROM auth.mfa_factors WHERE user_id=$1',[actor(c)])).rows[0].n; assert(count<10,409,'too_many_factors');
      const existing=(await client.query("SELECT 1 FROM auth.mfa_factors WHERE user_id=$1 AND status='verified'",[actor(c)])).rowCount;
      assert(!existing || c.get('claims').aal==='aal2',403,'existing_mfa_required');
      await client.query(`INSERT INTO auth.mfa_factors(id,user_id,friendly_name,factor_type,status,secret,created_at,updated_at)
        VALUES($1,$2,$3,'totp','unverified',$4,now(),now())`,[id,actor(c),String(b.label||'Jahan Net Manager').slice(0,100),secret]);
    }); return json(c,{id,secret});
  });
  app.post('/api/auth/mfa/verify',async c => {
    const b=await body(c); assert(uuidPattern.test(b.factor_id) && typeof b.code==='string');
    authBudget('mfa:'+actor(c));
    assert(c.get('claims').amr.some(x=>x.method==='password'),403,'manager_password_required');
    return json(c,await db.transaction(null,async client => {
      const f=(await client.query("SELECT * FROM auth.mfa_factors WHERE id=$1 AND user_id=$2 AND factor_type='totp' FOR UPDATE",[b.factor_id,actor(c)])).rows[0];
      assert(f,403,'mfa_rejected'); const step=verifyTotp(revealManagerSecret(f.secret,f.id??id,actor(c)),b.code); assert(step!==null,403,'mfa_rejected');
      const used=await client.query(`INSERT INTO jahannet_native.totp_counters(factor_id,last_step) VALUES($1,$2)
        ON CONFLICT(factor_id) DO UPDATE SET last_step=excluded.last_step WHERE jahannet_native.totp_counters.last_step<excluded.last_step RETURNING factor_id`,[f.id,step]);
      assert(used.rowCount===1,403,'mfa_code_already_used');
      await client.query("UPDATE auth.mfa_factors SET status='verified',updated_at=now() WHERE id=$1",[f.id]);
      await client.query('DELETE FROM auth.sessions WHERE id=$1',[c.get('claims').session_id]);
      return sessionResponse(client,actor(c),'password','aal2',f.id);
    }));
  });
  app.delete('/api/auth/mfa/factors/:id',async c => {
    writes();
    const id=c.req.param('id'); assert(uuidPattern.test(id)); assert(c.get('claims').aal==='aal2',403,'manager_mfa_required');
    await db.transaction(null,async client => {
      const fs=(await client.query("SELECT id,status FROM auth.mfa_factors WHERE user_id=$1 AND factor_type='totp' FOR UPDATE",[actor(c)])).rows;
      const f=fs.find(x=>x.id===id); assert(f,404,'factor_not_found');
      assert(f.status!=='verified'||fs.some(x=>x.id!==id&&x.status==='verified'),409,'cannot_remove_last_factor');
      await client.query('DELETE FROM auth.mfa_factors WHERE id=$1',[id]);
    }); return json(c,{ok:true});
  });
  app.get('/api/data/:table',async c => {
    const table=c.req.param('table'); assert(db.dataTables.has(table),404,'unknown_resource');
    const params=new URL(c.req.url).searchParams; const filters=[]; const values=[];
    if(table==='telecom_providers'&&!params.has('id'))
      filters.push(params.get('is_active')==='eq.true'?"NOT starts_with(id,'prov_jn_country_')":"(NOT starts_with(id,'prov_jn_country_') OR public.is_admin())");
    for(const [key,value]of params) {
      if(['order','limit','offset','q','from','until','recipient'].includes(key))continue;
      const col=db.column(table,key); assert(value.startsWith('eq.'),400,'unsupported_filter');
      values.push(value.slice(3)); filters.push(`${col}=$${values.length}`);
    }
    if(params.has('q')) {
      const searchColumns={profiles:['full_name','phone','email'],orders:['order_number','product_title','recipient_id'],ledger_transactions:['reference_id','description','amount_minor']};
      const term=params.get('q'); assert(Object.hasOwn(searchColumns,table) && term.length<=100,400,'unsupported_search');
      if(term.trim()) {
        const digits=term.trim().replace(/[۰-۹٠-٩]/g,d=>String(d.charCodeAt(0)&15)).replace(/[\s()-]/g,'').replace(/^(?:[+]?93|0)(?=7[0-9]{8}$)/,'');
        values.push('%'+(table==='profiles'&&/^7[0-9]{8}$/.test(digits)?digits:term.trim()).replace(/[\\%_]/g,x=>'\\'+x)+'%');
        filters.push('('+searchColumns[table].map(key=>db.column(table,key)+'::text ILIKE $'+values.length).join(' OR ')+')');
      }
    }
    for(const key of ['from','until']) if(params.has(key)) {
      const value=params.get(key);
      assert(table==='ledger_transactions' && /^\d{4}-\d{2}-\d{2}(T\d{2}:\d{2}:\d{2}(?:\.\d{1,3})?Z)?$/.test(value) && Number.isFinite(Date.parse(value)),400,'invalid_date');
      values.push(value);
      filters.push(db.column(table,'created_at')+(key==='from'?'>=':'<')+'$'+values.length+'::timestamptz');
    }
    if(params.has('recipient')) {
      const recipient=params.get('recipient');
      assert(table==='ledger_transactions' && recipient.length<=100,400,'unsupported_search');
      if(recipient.trim()) {
        values.push('%'+recipient.trim().replace(/[\\%_]/g,x=>'\\'+x)+'%');
        filters.push('EXISTS(SELECT 1 FROM public.orders o WHERE o.order_number=public.ledger_transactions.reference_id AND o.recipient_id ILIKE $'+values.length+')');
      }
    }
    const order=(params.get('order')||'id.asc').split(',').map(part=>{
      const [key,dir]=part.split('.'); assert(['asc','desc'].includes(dir)); return `${db.column(table,key)} ${dir}`;
    });
    const limit=boundedInteger(params.get('limit')??undefined,500,250),offset=boundedInteger(params.get('offset')??undefined,100000,0);
    values.push(limit,offset);
    const result=await withUser(c,client=>client.query(`SELECT *${table==='orders'?',public.jahan_receipt_info(orders.id) AS receipt':''} FROM public.${db.identifier(table)} ${filters.length?'WHERE '+filters.join(' AND '):''}
      ORDER BY ${order.join(',')} LIMIT $${values.length-1} OFFSET $${values.length}`,values)); return json(c,result.rows);
  });
  app.post('/api/rpc/:name',async c => {
    const name=c.req.param('name'),payload=await body(c);
    if(!['afghan_recharge_rate','jahan_treasury_report','admin_sales_week','admin_dashboard_counts','admin_financial_summary','admin_report_ledger','admin_report_audit','admin_fulfillment_cost'].includes(name) && !(name==='jahan_order_execution' && payload.p_action==='read'))writes();
    if(purchaseNames.has(name)){
      writes();authBudget('purchase:'+actor(c),20);
      return json(c,await purchase(db,c.get('claims'),name,payload));
    }
    const out=await withUser(c,client=>db.rpc(client,name,payload));
    // No financial retry. Inactive devices reconcile through the persistent inbox.
    if(signals.size&&['admin_update_order_status','jahan_completed_order_change','jahan_open_order_change','jahan_order_execution'].includes(name)&&payload.p_action!=='read'){
      const id=payload.p_order_id??payload.p_order;
      if(uuidPattern.test(id))try{
        const row=await withUser(c,async q=>(await q.query('SELECT user_id FROM public.orders WHERE id=$1',[id])).rows[0]);
        if(row)wake(row.user_id);
      }catch{ /* next inbox refresh reconciles missed events */ }
    }
    return json(c,out);
  });
  app.post('/api/data/:table',async c => {
    writes(); const table=c.req.param('table'),b=await body(c); assert(db.catalog.has(table),403,'direct_write_forbidden');
    const keys=Object.keys(b); assert(keys.length>0&&keys.length<=50&&keys.includes('id')); keys.forEach(k=>db.column(table,k));
    const out=await withUser(c,async client=>{
      await manager(client);
      if(table==='products'||table==='games'){
        const target='public.'+db.identifier(table);
        if(Object.hasOwn(b,'is_archived')){
          assert(keys.length===2&&typeof b.is_archived==='boolean',400,'invalid_archive');
          const flag=table==='products'?',catalog_visible=false':'';
          const changed=await client.query(`UPDATE ${target} SET is_archived=$2,is_active=false${flag}
            WHERE id=$1 AND is_archived<>$2 RETURNING *`,[b.id,b.is_archived]);
          assert(changed.rowCount,409,'conflict');
          if(table==='games'&&b.is_archived){
            await client.query('UPDATE public.products SET is_active=false,catalog_visible=false WHERE game_id=$1 AND (is_active OR catalog_visible)',[b.id]);
            await client.query('UPDATE public.banners SET is_active=false WHERE target_game_id=$1 AND is_active',[b.id]);
          }
          return changed.rows[0];
        }
        if(table==='products'&&b.game_id)
          assert((await client.query('SELECT id FROM public.games WHERE id=$1 AND NOT is_archived FOR SHARE',[b.game_id])).rowCount,409,'conflict');
        if(Object.hasOwn(b,'requires_player_id'))assert(typeof b.requires_player_id==='boolean'||(table==='products'&&b.requires_player_id===null));
        const old=await client.query(`SELECT is_archived FROM ${target} WHERE id=$1 FOR UPDATE`,[b.id]);
        assert(!old.rows[0]?.is_archived,409,'conflict');
      }
      const update=keys.filter(k=>k!=='id').map(k=>`${db.column(table,k)}=EXCLUDED.${db.column(table,k)}`);
      assert(update.length>0); return (await client.query(`INSERT INTO public.${db.identifier(table)} (${keys.map(k=>db.column(table,k))})
        VALUES(${keys.map((_,i)=>'$'+(i+1))}) ON CONFLICT(id) DO UPDATE SET ${update.join(',')} RETURNING *`,keys.map(k=>b[k]))).rows[0];
    }); return json(c,out);
  });
  app.patch('/api/data/:table',async c => {
    writes(); const table=c.req.param('table'),b=await body(c),keys=Object.keys(b),id=c.req.query('id'),userId=c.req.query('user_id');
    assert((table==='profiles'&&keys.every(k=>['full_name','phone'].includes(k))&&id===actor(c)) ||
      (table==='notifications'&&keys.length===1&&b.is_read===true&&(id||userId===actor(c))),403,'direct_write_forbidden');
    assert(keys.length>0); const values=keys.map(k=>b[k]); values.push(id||userId);
    const out=await withUser(c,client=>client.query(`UPDATE public.${db.identifier(table)} SET ${keys.map((k,i)=>db.column(table,k)+'=$'+(i+1))}
      WHERE ${db.column(table,id?'id':'user_id')}=$${values.length} RETURNING *`,values)); return json(c,out.rows);
  });
  app.delete('/api/data/banners/:id',async c => {
    writes(); const result=await withUser(c,async client=>{await manager(client);return client.query('DELETE FROM public.banners WHERE id=$1 RETURNING *',[c.req.param('id')]);});
    assert(result.rowCount,404,'not_found'); return json(c,result.rows[0]);
  });
  app.post('/api/notifications/broadcast',async c => {
    writes(); const b=await body(c); assert(typeof b.title==='string'&&b.title.trim().length>=1&&b.title.length<=200&&typeof b.body==='string'&&b.body.length<=2000);
    assert(b.user_id === null || (typeof b.user_id==='string' && uuidPattern.test(b.user_id)),400,'invalid_recipient');
    const recipients=await withUser(c,async client=>{
      await manager(client); const r=await client.query("SELECT id FROM public.profiles WHERE role='customer' AND is_active AND ($1::uuid IS NULL OR id=$1) LIMIT 501",[b.user_id??null]);
      assert(r.rowCount>0&&r.rowCount<=500,400,'invalid_recipient_count');
      await client.query("INSERT INTO public.notifications(user_id,title,body,type) SELECT unnest($1::uuid[]),$2,$3,'admin_broadcast'",[r.rows.map(x=>x.id),b.title,b.body]);
      return r.rows.map(row=>row.id);
    });
    for(const id of recipients)wake(id);
    return json(c,{ok:true});
  });
  app.post('/api/files/:bucket/*',async c=>{
    writes(); const bucket=c.req.param('bucket'),name=c.req.path.split(`/api/files/${bucket}/`)[1]; const relative=mediaPath(bucket,name);
    const bytes=Buffer.from(await c.req.arrayBuffer()); assert(bytes.length>0&&bytes.length<=2*1024*1024,413,'invalid_file_size');
    const mime=c.req.header('content-type')?.split(';')[0];
    imageDimensions(bytes,mime);
    const file=join(config.filesRoot,relative); let created=false;
    try {
      await withUser(c,async client=>{
        const fingerprint=digest(bytes),owner=actor(c);
        await client.query('SELECT pg_advisory_xact_lock(hashtextextended($1,0))',[bucket+':'+owner+':'+fingerprint]);
        const prior=(await client.query("SELECT name FROM storage.objects WHERE bucket_id=$1 AND owner=$2 AND metadata ? 'sha256' AND metadata->>'sha256'=$3 LIMIT 1",[bucket,owner,fingerprint])).rows[0];
        await client.query(`INSERT INTO storage.objects(id,bucket_id,name,owner,metadata) VALUES($1,$2,$3,$4,$5)`,[randomUUID(),bucket,name,owner,JSON.stringify({mimetype:mime,size:bytes.length,sha256:fingerprint})]);
        await mkdir(dirname(file),{recursive:true,mode:0o700});
        await writeUpload(file,bytes,prior?join(config.filesRoot,mediaPath(bucket,prior.name)):null);created=true;
      });
    }catch(e){if(created)await unlink(file).catch(()=>{});throw e;}
    return json(c,{path:name},201);
  });
  app.get('/api/files/:bucket/*',async c=>{
    const bucket=c.req.param('bucket'),name=c.req.path.split(`/api/files/${bucket}/`)[1];const relative=mediaPath(bucket,name);
    const obj=await withUser(c,async client=>(await client.query('SELECT metadata FROM storage.objects WHERE bucket_id=$1 AND name=$2',[bucket,name])).rows[0]);
    assert(obj,404,'file_not_found');c.header('Content-Type',obj.metadata?.mimetype||'application/octet-stream');
    return c.body(await readFile(join(config.filesRoot,relative)));
  });
  app.get('/storage/v1/object/public/catalog-media/:name',async c=>{
    const name=c.req.param('name'),relative=mediaPath('catalog-media',name);
    const obj=await db.pool.query("SELECT 1 FROM storage.objects o JOIN storage.buckets b ON b.id=o.bucket_id WHERE b.public AND o.bucket_id='catalog-media' AND o.name=$1",[name]);
    assert(obj.rowCount,404,'file_not_found');c.header('Content-Type','image/jpeg');c.header('Cache-Control','public,max-age=31536000,immutable');
    return c.body(await readFile(join(config.filesRoot,relative)));
  });
  app.onError((e,c)=>{
    if(e instanceof ApiError&&e.status===426)return json(c,{code:e.code,message:'نسخهٔ تازهٔ جهان نت را از حساب کاربری در وب دریافت کنید. برنامهٔ قبلی را حذف نکنید.'},426);
    if(e instanceof ApiError){if(e.status===503)c.header('Retry-After','1');return json(c,{code:e.code,message:e.code},e.status);}
    if(e.code==='ENOENT')return json(c,{code:'not_found'},404);
    if(e.code==='EEXIST'||e.code==='23505')return json(c,{code:e.code==='23505'?'23505':'conflict'},409);
    if(e.code==='42501')return json(c,{code:'access_denied'},403);
    if(/^PT4\d\d$/.test(e.code||''))return json(c,{code:e.code,message:String(e.message).slice(0,160)},Number(e.code.slice(2)));
    if(/^(22|23|P0)/.test(e.code||''))return json(c,{code:e.code,message:String(e.message).slice(0,200)},400);
    console.error(JSON.stringify({event:'request_failed',code:e.code||e.name}));return json(c,{code:'internal_error'},500);
  });
  app.notFound(c=>json(c,{code:'not_found'},404));return app;
}
