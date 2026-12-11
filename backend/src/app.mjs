import { Readable } from 'node:stream';
import { Hono } from 'hono';
import { bodyLimit } from 'hono/body-limit';
import { secureHeaders } from 'hono/secure-headers';
import { randomBytes, randomUUID } from 'node:crypto';
import { open, mkdir, readFile, unlink } from 'node:fs/promises';
import { dirname, join } from 'node:path';
import bcrypt from 'bcryptjs';
import { registerRequests, reviewRequests } from './registration.mjs';
import { ApiError, assert, token, digest, mobile, validPassword, boundedInteger, mediaPath, uuidPattern } from './security.mjs';
import { exactJson, json } from './json.mjs';
import { publicAssistance, managerAssistance } from './assistance.mjs';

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
  async function manager(client) { assert((await client.query('SELECT public.is_admin() ok')).rows[0].ok,403,'manager_required'); }
  async function sessionResponse(client,user) {
    const access=token(),refresh=token(),id=randomUUID();
    const managerAccess=user.role==='admin' && !user.raw_app_meta_data?.owner_bootstrap;
    const lifetime=user.role==='admin' ? (managerAccess?'8 hours':'30 minutes') : '30 days';
    const amr=[{method:'password',timestamp:Math.floor(Date.now()/1000)}];
    await client.query(`INSERT INTO auth.sessions(id,user_id,created_at,updated_at,aal,not_after)
      VALUES($1,$2,now(),now(),'aal1',now()+$3::interval)`,[id,user.id,lifetime]);
    await client.query(`INSERT INTO jahannet_native.sessions(id,user_id,access_hash,refresh_hash,access_expires,refresh_expires,aal,amr,manager_access)
      VALUES($1,$2,$3,$4,now()+interval '15 minutes',now()+$5::interval,'aal1',$6,$7)`,
      [id,user.id,digest(access),digest(refresh),lifetime,JSON.stringify(amr),managerAccess]);
    return {access_token:access,refresh_token:refresh,expires_in:900,manager_access:managerAccess,
      user:{id:user.id,email:user.email,phone:user.phone,app_metadata:user.raw_app_meta_data||{}},aal:'aal1',session_id:id};
  }
  app.get('/health', async c => {
    await db.pool.query('SELECT 1'); return json(c,{status:'ok',architecture:'postgresql-node-hono',write_authority:config.writeAuthority===true});
  });
  app.post('/api/auth/password',async c => {
    const b=await body(c); assert(typeof b.login==='string' && b.login.length<=254 && typeof b.password==='string' && b.password.length<=128);
    const phone=mobile(b.login);
    const login=phone || b.login.trim().toLowerCase();
    assert(phone || /^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(login) || /^[a-z][a-z0-9_]{2,31}$/.test(login),400,'invalid_login');
    assert(b.kind===undefined || b.kind===(phone?'customer':'admin'),400,'invalid_login');
    const loginKey=digest(login);
    authBudget('password:'+loginKey);
    // Commit the attempt separately so rejected password transactions cannot undo it.
    const attempt=await db.pool.query(`INSERT INTO jahannet_native.login_windows AS w(key_hash,expires,attempts)
      VALUES($1,now()+interval '5 minutes',1)
      ON CONFLICT(key_hash) DO UPDATE SET
        attempts=CASE WHEN w.expires<=now() THEN 1 ELSE w.attempts+1 END,
        expires=CASE WHEN w.expires<=now() THEN excluded.expires ELSE w.expires END
      WHERE w.attempts<10 OR w.expires<=now() RETURNING attempts`,[loginKey]);
    assert(attempt.rowCount===1,429,'authentication_rate_limit');
    return json(c,await db.transaction(null,async client => {
      const users=(await client.query(`SELECT u.id,u.email,u.phone,u.encrypted_password,u.banned_until,
        p.role,p.is_active,u.raw_app_meta_data FROM auth.users u JOIN public.profiles p ON p.id=u.id
        WHERE CASE WHEN left($1,1)='+' THEN p.role='customer' AND u.phone_confirmed_at IS NOT NULL
            AND jahannet_native.mobile(u.phone)=$1
          WHEN position('@' in $1)>0 THEN p.role='admin' AND lower(u.email)=$1
          ELSE p.role='admin' AND lower(btrim(u.raw_app_meta_data->>'login_username'))=$1 END
        LIMIT 2 FOR SHARE OF u`,[login])).rows;
      const u=users.length===1 ? users[0] : null;
      if(u) authBudget('account:'+digest(u.id),10);
      const request=!users.length && phone ? (await client.query(
        "SELECT password_hash,status,rejection_reason FROM jahannet_native.registrations WHERE phone=$1 ORDER BY created_at DESC LIMIT 1",[phone])).rows[0] : null;
      const hash=u?.encrypted_password || request?.password_hash;
      const valid=await bcrypt.compare(b.password,hash||'$2b$12$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWyK');
      if(valid && request?.password_hash && ['pending','rejected'].includes(request.status))
        return {registration_status:request.status,reason:request.rejection_reason};
      assert(u?.encrypted_password && valid && u.is_active && (!u.banned_until || new Date(u.banned_until)<new Date()),401,'invalid_credentials');
      assert(!u.raw_app_meta_data?.owner_bootstrap_until || Date.now()<Number(u.raw_app_meta_data.owner_bootstrap_until),401,'initial_password_expired');
      await client.query('DELETE FROM jahannet_native.login_windows WHERE key_hash=$1 OR expires<=now()',[loginKey]);
      authBudgets.delete('password:'+loginKey);
      authBudgets.delete('account:'+digest(u.id));
      return sessionResponse(client,u);
    }));
  });
  app.post('/api/auth/refresh',async c => {
    const b=await body(c); assert(typeof b.refresh_token==='string' && b.refresh_token.length<=128);
    return json(c,await db.transaction(null,async client => {
      const s=(await client.query(`SELECT n.*,p.is_active FROM jahannet_native.sessions n JOIN public.profiles p ON p.id=n.user_id
        JOIN auth.sessions s ON s.id=n.id AND s.user_id=n.user_id JOIN auth.users u ON u.id=n.user_id
        WHERE (u.banned_until IS NULL OR u.banned_until<=now()) AND n.refresh_hash=$1 AND n.refresh_expires>now() AND s.not_after>now() FOR UPDATE OF n`,[digest(b.refresh_token)])).rows[0];
      assert(s && s.is_active,401,'session_expired');
      const access=token(),refresh=token();
      await client.query(`UPDATE jahannet_native.sessions SET access_hash=$1,refresh_hash=$2,access_expires=now()+interval '15 minutes' WHERE id=$3`,[digest(access),digest(refresh),s.id]);
      const u=(await client.query('SELECT id,email,phone,raw_app_meta_data FROM auth.users WHERE id=$1',[s.user_id])).rows[0];
      return {access_token:access,refresh_token:refresh,expires_in:900,user:{id:u.id,email:u.email,phone:u.phone,app_metadata:u.raw_app_meta_data},aal:s.aal,manager_access:s.manager_access,session_id:s.id};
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
  app.get('/api/storefront',async c=>json(c,(await db.pool.query('SELECT * FROM jahannet_native.guest_catalog ORDER BY kind,sort_order,id')).rows));
  registerRequests(app,db,{body,writes});
  publicAssistance(app,db,{body,writes,config});
  app.use('/api/*',async(c,next) => {
    const auth=c.req.header('authorization')||''; assert(/^Bearer [A-Za-z0-9_-]{43}$/.test(auth),401,'authentication_required');
    const s=(await db.pool.query(`SELECT n.*,p.is_active,u.banned_until,u.email,u.raw_app_meta_data FROM jahannet_native.sessions n JOIN auth.sessions a ON a.id=n.id AND a.user_id=n.user_id
      JOIN public.profiles p ON p.id=n.user_id JOIN auth.users u ON u.id=n.user_id
      WHERE n.access_hash=$1 AND n.access_expires>now() AND a.not_after>now()`,[digest(auth.slice(7))])).rows[0];
    assert(s && s.is_active && (!s.banned_until || new Date(s.banned_until)<new Date()),401,'session_expired');
    if(s.raw_app_meta_data?.owner_bootstrap===true){
      const path=c.req.path, method=c.req.method;
      if(path!=='/api/auth/logout' && s.raw_app_meta_data.owner_bootstrap_until) assert(Date.now()<Number(s.raw_app_meta_data.owner_bootstrap_until),401,'initial_password_expired');
      const own=method==='GET' && path==='/api/data/profiles' && c.req.query('id')==='eq.'+s.user_id;
      const setup=method==='POST' && ['/api/auth/logout','/api/auth/password/change'].includes(path);
      assert(own||setup,403,'personal_password_required');
    }
    const claims={sub:s.user_id,email:s.email||'',role:'authenticated',session_id:s.id,aal:s.aal,amr:s.amr};
    const live=await db.transaction(claims,async client => (await client.query('SELECT public.arianagame_has_live_session() ok')).rows[0].ok);
    assert(live,401,'session_revoked'); c.set('claims',claims); await next();
  });
  reviewRequests(app,db,{body,writes,manager,withUser});
  managerAssistance(app,db,{body,writes,config,withUser,manager});
  app.post('/api/auth/logout',async c => {
    await db.pool.query('DELETE FROM auth.sessions WHERE id=$1 AND user_id=$2',[c.get('claims').session_id,actor(c)]); return json(c,{ok:true});
  });
  app.post('/api/auth/password/change',async c => {
    writes();
    const b=await body(c); assert(validPassword(b.password));
    authBudget('password-change:'+actor(c));
    await db.transaction(null,async client => {
      const u=(await client.query(`SELECT p.role,u.phone_confirmed_at,u.encrypted_password,u.raw_app_meta_data FROM auth.users u JOIN public.profiles p ON p.id=u.id WHERE u.id=$1 AND p.is_active FOR UPDATE OF u`,[actor(c)])).rows[0];
      assert(u && c.get('claims').amr.some(x=>x.method==='password'),403,'verified_authentication_required');
      const pending=u.raw_app_meta_data?.owner_bootstrap===true;
      const current=(await client.query('SELECT id FROM auth.sessions WHERE id=$1 AND user_id=$2 AND not_after>now() FOR UPDATE',[c.get('claims').session_id,actor(c)])).rows[0];
      assert(current && (u.role==='admin'||(u.role==='customer'&&u.phone_confirmed_at)),403,'verified_authentication_required');
      assert(typeof b.current_password==='string' && b.current_password.length<=128,400,'credentials_required');
      assert(await bcrypt.compare(b.current_password,u.encrypted_password),403,'credentials_rejected');
      assert(!(await bcrypt.compare(b.password,u.encrypted_password)),400,'personal_password_required');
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
  app.get('/api/data/:table',async c => {
    const table=c.req.param('table'); assert(db.dataTables.has(table),404,'unknown_resource');
    const params=new URL(c.req.url).searchParams; const filters=[]; const values=[];
    for(const [key,value]of params) {
      if(['order','limit','offset'].includes(key))continue;
      const col=db.column(table,key); assert(value.startsWith('eq.'),400,'unsupported_filter');
      values.push(value.slice(3)); filters.push(`${col}=$${values.length}`);
    }
    const order=(params.get('order')||'id.asc').split(',').map(part=>{
      const [key,dir]=part.split('.'); assert(['asc','desc'].includes(dir)); return `${db.column(table,key)} ${dir}`;
    });
    const limit=boundedInteger(params.get('limit')??undefined,500,250),offset=boundedInteger(params.get('offset')??undefined,100000,0);
    values.push(limit,offset);
    const result=await withUser(c,client=>client.query(`SELECT * FROM public.${db.identifier(table)} ${filters.length?'WHERE '+filters.join(' AND '):''}
      ORDER BY ${order.join(',')} LIMIT $${values.length-1} OFFSET $${values.length}`,values)); return json(c,result.rows);
  });
  app.post('/api/rpc/:name',async c => {
    const name=c.req.param('name'),payload=await body(c);
    if(!(name==='jahan_cost' && payload.p_amount===null) && !['jahan_treasury_report','admin_dashboard_counts','admin_financial_summary','admin_report_ledger','admin_report_audit','admin_fulfillment_cost'].includes(name) && !(name==='jahan_order_execution' && payload.p_action==='read'))writes();
    const out=await withUser(c,client=>db.rpc(client,name,payload)); return json(c,out);
  });
  app.post('/api/data/:table',async c => {
    writes(); const table=c.req.param('table'),b=await body(c); assert(db.catalog.has(table),403,'direct_write_forbidden');
    const keys=Object.keys(b); assert(keys.length>0&&keys.length<=50&&keys.includes('id')); keys.forEach(k=>db.column(table,k));
    const out=await withUser(c,async client=>{
      await manager(client); const update=keys.filter(k=>k!=='id').map(k=>`${db.column(table,k)}=EXCLUDED.${db.column(table,k)}`);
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
    await withUser(c,async client=>{
      await manager(client); const r=await client.query("SELECT id FROM public.profiles WHERE role='customer' AND is_active AND ($1::uuid IS NULL OR id=$1) LIMIT 501",[b.user_id||null]);
      assert(r.rowCount>0&&r.rowCount<=500,400,'invalid_recipient_count');
      await client.query("INSERT INTO public.notifications(user_id,title,body,type) SELECT unnest($1::uuid[]),$2,$3,'admin_broadcast'",[r.rows.map(x=>x.id),b.title,b.body]);
    }); return json(c,{ok:true});
  });
  app.post('/api/files/:bucket/*',async c=>{
    writes(); const bucket=c.req.param('bucket'),name=c.req.path.split(`/api/files/${bucket}/`)[1]; const relative=mediaPath(bucket,name);
    const bytes=Buffer.from(await c.req.arrayBuffer()); assert(bytes.length>0&&bytes.length<=2*1024*1024,413,'invalid_file_size');
    const mime=c.req.header('content-type')?.split(';')[0];
    const valid=(mime==='image/jpeg'&&bytes[0]===255&&bytes[1]===216&&bytes[2]===255)||
      (mime==='image/png'&&bytes.subarray(0,8).equals(Buffer.from([137,80,78,71,13,10,26,10])))||
      (mime==='image/webp'&&bytes.subarray(0,4).toString()==='RIFF'&&bytes.subarray(8,12).toString()==='WEBP');
    assert(valid,400,'file_type_rejected'); const file=join(config.filesRoot,relative); let created=false;
    try {
      await withUser(c,async client=>{
        await client.query(`INSERT INTO storage.objects(id,bucket_id,name,owner,metadata) VALUES($1,$2,$3,$4,$5)`,[randomUUID(),bucket,name,actor(c),JSON.stringify({mimetype:mime,size:bytes.length})]);
        await mkdir(dirname(file),{recursive:true,mode:0o700});const fd=await open(file,'wx',0o600);created=true;
        try{await fd.writeFile(bytes);await fd.sync();}finally{await fd.close();}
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
    if(e instanceof ApiError)return json(c,{code:e.code,message:e.code},e.status);
    if(e.code==='ENOENT')return json(c,{code:'not_found'},404);
    if(e.code==='EEXIST'||e.code==='23505')return json(c,{code:e.code==='23505'?'23505':'conflict'},409);
    if(e.code==='40001'||e.code==='40P01')return json(c,{code:'concurrent_change',message:'concurrent_change'},409);
    if(e.code==='42501')return json(c,{code:'access_denied'},403);
    if(/^PT4\d\d$/.test(e.code||''))return json(c,{code:e.code,message:String(e.message).slice(0,160)},Number(e.code.slice(2)));
    if(/^(22|23|P0)/.test(e.code||''))return json(c,{code:e.code,message:String(e.message).slice(0,200)},400);
    console.error(JSON.stringify({event:'request_failed',code:e.code||e.name}));return json(c,{code:'internal_error'},500);
  });
  app.notFound(c=>json(c,{code:'not_found'},404));return app;
}
