import { readFileSync } from 'node:fs';
import { isAbsolute } from 'node:path';
import { GoogleAuth } from 'google-auth-library';
import { assert, uuidPattern } from './security.mjs';
import { json } from './json.mjs';

const release='com.aistudio.arianagame.k7m2px';
const projectId='jahan-net-865a1';
const senderId='696740191280';
const scope='https://www.googleapis.com/auth/firebase.messaging';

// Fail closed on this non-GCE host. Only a workload federation configuration can
// authorize impersonation of the dedicated sender. No service-account key or user refresh token.
export function configuredPush(env) {
  const isolated=env.JAHANNET_FCM_STAGE==='isolated';
  const packageName=isolated?release+'.staging':release;
  if ((!isolated && env.JAHANNET_FCM_STAGE!=='release') || env.JAHANNET_FCM_PACKAGE!==packageName ||
      !env.GOOGLE_APPLICATION_CREDENTIALS || !isAbsolute(env.GOOGLE_APPLICATION_CREDENTIALS)) return null;
  const email=env.JAHANNET_FCM_PRINCIPAL;
  if(!/^[a-z][a-z0-9-]{4,28}[a-z0-9]@jahan-net-865a1\.iam\.gserviceaccount\.com$/.test(email??''))return null;
  const identity=JSON.parse(readFileSync(env.GOOGLE_APPLICATION_CREDENTIALS,'utf8'));
  const source=identity.credential_source;
  if(identity.type!=='external_account'||identity.private_key||identity.client_secret||
      !/^\/\/iam\.googleapis\.com\/projects\/696740191280\/locations\/global\/workloadIdentityPools\/[\w-]+\/providers\/[\w-]+$/.test(identity.audience)||
      identity.token_url!=='https://sts.googleapis.com/v1/token' ||
      identity.service_account_impersonation_url!=='https://iamcredentials.googleapis.com/v1/projects/-/serviceAccounts/'+email+':generateAccessToken' ||
      !source?.file || !isAbsolute(source.file) || source.executable || source.url || source.environment_id ||
      identity.subject_token_type!=='urn:ietf:params:oauth:token-type:jwt') return null;
  const auth=new GoogleAuth({credentials:identity,scopes:[scope],projectId});
  const appId='1:'+senderId+':android:'+(isolated?'15a40a7dbb9c62e5f821f5':'a283f483e936ac8ef821f5');
  return {options:{packageName,projectId,senderId,appId}, async send(item) {
    if(item.package_name!==packageName) return 'failed';
    let timeout;
    const access=await Promise.race([auth.getAccessToken(),new Promise((_,reject)=>{
      timeout=setTimeout(()=>reject(Error('FCM authorization timeout')),8000);
    })]).finally(()=>clearTimeout(timeout));
    if(!access)throw Error('FCM authorization unavailable');
    const response=await fetch('https://fcm.googleapis.com/v1/projects/'+projectId+'/messages:send',{
      method:'POST',redirect:'error',signal:AbortSignal.timeout(6000),
      headers:{authorization:'Bearer '+access,'content-type':'application/json'},
      body:JSON.stringify(payload(item))});
    const body=await response.json();
    if(response.ok && body.name) return 'accepted';
    if(body.error?.details?.some(d=>d.errorCode==='UNREGISTERED'))return 'invalid';
    return [400,403,404].includes(response.status)?'failed':'pending';
  }};
}

export function payload(row) {
  return {message:{fid:row.registration,android:{priority:'HIGH',ttl:'3600s',
    restricted_package_name:row.package_name},data:{event:row.event_id,binding:row.binding,
    order:row.order_id??'',channel:'orders-v1'}}};
}

export function pushRoutes(app,db,{body,writes,config,authBudget}) {
  const push=config.push;
  app.get('/api/push/config',c=>{c.header('Cache-Control','no-store');
    return json(c,push?{enabled:true,...push.options}:{enabled:false});});
  app.post('/api/push/register',async c=>{
    writes();
    const who=c.get('claims'), b=await body(c);
    authBudget('push:'+who.session_id,30);
    assert(push && b.packageName===push.options.packageName,409,'push_not_configured');
    assert(b.sessionId===who.session_id && uuidPattern.test(b.binding) &&
      typeof b.registration==='string' && /^[A-Za-z0-9_-]{22}$/.test(b.registration),400,'invalid_device');
    await db.transaction(null,async q=>{
      const valid=await q.query("SELECT id FROM public.profiles WHERE id=$1 AND role='customer' AND is_active",[who.sub]);
      assert(valid.rowCount===1,403,'customer_required');
      await q.query('DELETE FROM jahannet_native.push_devices WHERE (registration=$1 OR session_id=$2) AND binding<>$3',
        [b.registration,who.session_id,b.binding]);
      const write=await q.query(`INSERT INTO jahannet_native.push_devices AS d(binding,session_id,registration,package_name)
        VALUES ($1,$2,$3,$4) ON CONFLICT(binding) DO UPDATE SET registration=excluded.registration,renewed=now()
        WHERE d.session_id=excluded.session_id RETURNING binding`,[b.binding,who.session_id,b.registration,b.packageName]);
      assert(write.rowCount===1,409,'device_changed');
    });
    return json(c,{ok:true});
  });
  app.post('/api/push/unregister',async c=>{
    writes();
    await db.pool.query('DELETE FROM jahannet_native.push_devices WHERE session_id=$1',[c.get('claims').session_id]);
    return json(c,{ok:true});
  });
}

// Leases survive worker crashes. No send happens inside a database transaction.
export async function dispatch(db,push) {
  if(!push)return;
  const {pool}=db;
  await pool.query(`DELETE FROM jahannet_native.push_devices d WHERE d.renewed < now()-interval '45 days'
    OR NOT EXISTS (SELECT 1 FROM jahannet_native.sessions s JOIN auth.sessions a ON a.id=s.id
    JOIN public.profiles p ON p.id=s.user_id JOIN auth.users u ON u.id=s.user_id
    WHERE s.id=d.session_id AND s.refresh_expires>now() AND a.not_after>now() AND p.is_active
    AND p.role='customer' AND (u.banned_until IS NULL OR u.banned_until<now()))`);
  await pool.query("DELETE FROM jahannet_native.push_queue WHERE expires<=now()");
  await pool.query('SELECT jahannet_native.collect_push()');
  const {rows}=await pool.query(`WITH batch AS (
    SELECT q.binding,q.event_id FROM jahannet_native.push_queue q
    WHERE state IN ('pending','sending') AND retry_at<=now() AND attempts<6
    ORDER BY retry_at LIMIT 8 FOR UPDATE SKIP LOCKED)
    UPDATE jahannet_native.push_queue q SET state='sending',attempts=attempts+1,retry_at=now()+interval '2 minutes'
    FROM batch b WHERE q.binding=b.binding AND q.event_id=b.event_id RETURNING q.*`);
  for(const item of rows){
    const device=(await pool.query(`SELECT d.registration,d.package_name FROM jahannet_native.push_devices d
      JOIN jahannet_native.sessions s ON s.id=d.session_id JOIN auth.sessions a ON a.id=s.id
      JOIN public.profiles p ON p.id=s.user_id JOIN auth.users u ON u.id=s.user_id
      WHERE d.binding=$1 AND d.package_name=$2 AND a.not_after>now() AND s.refresh_expires>now()
      AND p.is_active AND p.role='customer' AND (u.banned_until IS NULL OR u.banned_until<now())`,
      [item.binding,push.options.packageName])).rows[0];
    if(!device)continue;
    let state='pending';
    try {state=await push.send({...item,...device});} catch { /* bounded retry without logging data */ }
    if(state==='invalid'){
      await pool.query('DELETE FROM jahannet_native.push_devices WHERE binding=$1 AND registration=$2',[item.binding,device.registration]);
      state='failed';
    }
    if(item.attempts>=6 && state==='pending')state='failed';
    await pool.query(`UPDATE jahannet_native.push_queue SET state=$3,retry_at=now()+make_interval(secs=>$4)
      WHERE binding=$1 AND event_id=$2 AND state='sending' AND attempts=$5`,
      [item.binding,item.event_id,state,30*2**item.attempts,item.attempts]);
  }
}
export function startDelivery(db,push){
  if(!push)return ()=>{};
  let active=false;
  const timer=setInterval(async()=>{
    if(active)return;
    active=true;
    try{await dispatch(db,push);}catch{console.error('push_dispatch_deferred');}finally{active=false;}
  },2500);
  timer.unref();
  return ()=>clearInterval(timer);
}
