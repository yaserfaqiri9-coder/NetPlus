// Fresh schema-only Docker database. Never loads production config or copies data.
import assert from 'node:assert/strict';
import pg from 'pg';import bcrypt from 'bcryptjs';
import {randomUUID,randomBytes} from 'node:crypto';
import {spawnSync} from 'node:child_process';
import {readFile,writeFile,mkdtemp,rm} from 'node:fs/promises';import {tmpdir} from 'node:os';import {join} from 'node:path';
import {database} from '../src/db.mjs';import {createApp} from '../src/app.mjs';import {digest} from '../src/security.mjs';
const dir=new URL('../build/optimization/',import.meta.url);
const conf=JSON.parse(await readFile((await readFile(new URL('config-path.txt',dir),'utf8')).trim(),'utf8'));
assert(conf.host==='127.0.0.1'&&conf.port===55492&&conf.database==='jahannet'&&conf.user==='postgres');
const container='jahannet-optimization-lab',target='jahannet_secondary_23_'+Date.now();
const docker=(args,input)=>{const r=spawnSync('docker',args,{input,encoding:'utf8',maxBuffer:12*1024*1024});assert.equal(r.status,0,r.stderr.slice(0,800));return r.stdout;};
const info=JSON.parse(docker(['inspect',container]))[0];assert.equal(info.Config.Labels['com.novatech.jahannet.synthetic'],'20261214');assert(info.State.Running);
assert.equal(docker(['exec',container,'psql','-U','postgres','-d','jahannet','-Atc','SELECT id FROM jahannet_native.synthetic_lab_marker']).trim(),'local-docker-only-20261214');
let admin,db,created=false;const files=await mkdtemp(join(tmpdir(),'jahan-secondary-test-'));let checks=0;
try{
 docker(['exec',container,'createdb','-U','postgres','-O','jahannet_owner','-T','template0',target]);created=true;
 docker(['exec',container,'sh','-c','pg_dump --schema-only -U postgres -d jahannet | psql -q -v ON_ERROR_STOP=1 -U postgres -d '+target]);
 admin=new pg.Client({...conf,database:target});await admin.connect();
 await admin.query("INSERT INTO jahannet_native.synthetic_lab_marker VALUES('local-docker-only-20261214'); INSERT INTO public.hawala_settings(id) VALUES(true); INSERT INTO public.app_settings(id) VALUES('global'); INSERT INTO storage.buckets(id,name,public) VALUES('receipts','receipts',false),('catalog-media','catalog-media',true),('netplus-payment-media','netplus-payment-media',false)");
 await admin.query("SET jahannet.manager_secondary_migration='owner-approved-v2'; SET jahannet.manager_secondary_review_sha256='"+'1'.repeat(64)+"'");
 await admin.query(await readFile(new URL('../sql/20261215-manager-secondary.sql',import.meta.url),'utf8'));
 const transition=process.argv.includes('--transition');
 if(transition){
  await admin.query("SET jahannet.manager_secondary_transition='owner-approved-v2'");
  await admin.query(await readFile(new URL('../sql/20261215-manager-secondary-transition.sql',import.meta.url),'utf8'));
 }
 await admin.query('UPDATE jahannet_native.manager_auth_policy SET enforce_secondary=true');
 const url=new URL('postgresql://127.0.0.1:55492/'+target);url.username=conf.user;url.password=conf.password;url.searchParams.set('options','-c role=jahannet_api');
 db=database(url.toString());await db.initialize();
 const enrollmentOnly=process.argv.includes('--enrollment-only');
 const appConfig={writeAuthority:true,managerSecondary:!enrollmentOnly,managerSecondaryEnrollment:enrollmentOnly,managerCodes:enrollmentOnly,filesRoot:files};
 let app=createApp(db,appConfig);
 const policy=await app.request('/api/manager-auth-policy').then(r=>r.json());
 assert.equal(policy.policy,enrollmentOnly?'password-totp-v1':'dual-static-password-v2');
 const primary='synthetic-primary-password-23',second='synthetic-independent-second-23';const accounts=[];
 async function account(role='admin',bootstrap=false){
  const id=randomUUID(),email=id+'@test.invalid',phone='+937'+String(parseInt(id.slice(0,8),16)%100000000).padStart(8,'0');accounts.push(id);
  await admin.query('INSERT INTO auth.users(id,email,encrypted_password,email_confirmed_at,raw_app_meta_data) VALUES($1,$2,$3,now(),$4)',[id,email,await bcrypt.hash(primary,4),bootstrap?{provider:'email',owner_bootstrap:true}:{provider:'email'}]);
  await admin.query('SET ROLE jahannet_owner');try{await admin.query("UPDATE public.profiles SET role=$2,is_active=true,currency='AFN',currency_selection_pending=false WHERE id=$1",[id,role]);}finally{await admin.query('RESET ROLE');}
  if(role==='customer')await admin.query("UPDATE auth.users SET phone=$2,phone_confirmed_at=now(),raw_app_meta_data=$3::jsonb WHERE id=$1",[id,phone,JSON.stringify({provider:'phone'})]);
  return {id,email,login:role==='customer'?phone:email};
 }
 async function send(a,path,data,status=200,ip='synthetic-'+randomUUID()){
  const r=await app.request('/api/'+path,{method:data===undefined?'GET':'POST',headers:{...(a?.access?{authorization:'Bearer '+a.access}:{}),'content-type':'application/json','x-real-ip':ip},body:data===undefined?undefined:JSON.stringify(data)});
  if(Array.isArray(status)){assert(status.includes(r.status),path+' unexpected '+r.status);await r.json();return r.status;}
  assert.equal(r.status,status,path+' expected '+status+' got '+r.status);return r.json();
 }
 async function login(a,password=primary){const s=await send(null,'auth/password',{login:a.login||a.email,password});a.access=s.access_token;a.session=s.session_id;return s;}
 async function grant(a,purpose='enroll'){const value=randomBytes(32).toString('base64url');await admin.query("INSERT INTO jahannet_native.manager_secondary_grants(token_hash,user_id,purpose,expires_at,issued_by,reason) VALUES($1,$2,$3,now()+interval '15 minutes','synthetic','Synthetic independently verified owner')",[digest(value),a.id,purpose]);return value;}
 async function managerProof(a){
  const n=(await admin.query('SELECT * FROM jahannet_native.sessions WHERE id=$1',[a.session])).rows[0];
  return db.transaction({sub:a.id,role:'authenticated',session_id:a.session,aal:n.aal,amr:n.amr},async q=>(await q.query('SELECT public.is_admin() ok,public.jahan_hawala_is_manager() hawala')).rows[0]);
 }
 const a=await account();await login(a);
 assert.equal((await send(a,'auth/manager-secret/status')).enrolled,false);
 await send(a,'manager/registrations',undefined,403);assert.equal((await managerProof(a)).ok,false);checks++;
 await send(a,'auth/manager-secret/enroll',{second_password:second},403);
 const g=await grant(a);await send(a,'auth/manager-secret/enroll',{second_password:primary,grant:g},400);
 assert.equal((await admin.query('SELECT used_at FROM jahannet_native.manager_secondary_grants WHERE token_hash=$1',[digest(g)])).rows[0].used_at,null);checks++;
 const first=await send(a,'auth/manager-secret/enroll',{second_password:second,grant:g});a.access=first.access_token;a.session=first.session_id;
 assert.equal(first.aal,'aal1');assert(first.amr.some(x=>x.method==='secondary_password'));assert(!first.amr.some(x=>['totp','webauthn'].includes(x.method)));
 const stored=(await admin.query('SELECT * FROM jahannet_native.manager_secondary_credentials WHERE user_id=$1',[a.id])).rows[0];assert(stored.secret_hash.startsWith('$2b$12$'));assert.notEqual(stored.secret_hash,second);assert(await bcrypt.compare(second,stored.secret_hash));
 assert((await admin.query('SELECT used_at FROM jahannet_native.manager_secondary_grants WHERE token_hash=$1',[digest(g)])).rows[0].used_at);checks++;
 assert.deepEqual(await managerProof(a),{ok:true,hawala:true});
 await send(a,'manager/registrations');await send(a,'rpc/admin_financial_summary',{});checks++;
 const old=a.access;await login(a);await send(a,'auth/manager-secret/verify',{second_password:'incorrect-secondary-password'},403);
 assert.equal(Number((await admin.query('SELECT attempts FROM jahannet_native.manager_secondary_attempts WHERE user_id=$1',[a.id])).rows[0].attempts),1);
 const good=await send(a,'auth/manager-secret/verify',{second_password:second});a.access=good.access_token;a.session=good.session_id;
 assert.equal(Number((await admin.query('SELECT attempts FROM jahannet_native.manager_secondary_attempts WHERE user_id=$1',[a.id])).rows[0].attempts),0);
 await send({access:old},'manager/registrations',undefined,401);checks++;
 const refreshed=await send(a,'auth/refresh',{refresh_token:good.refresh_token});a.access=refreshed.access_token;assert(refreshed.amr.some(x=>x.method==='secondary_password'));assert.equal((await managerProof(a)).ok,true);checks++;
 // A fabricated AMR without the DB proof cannot authorize management.
 await admin.query('DELETE FROM jahannet_native.manager_secondary_sessions WHERE session_id=$1',[a.session]);assert.equal((await managerProof(a)).ok,false);await send(a,'manager/registrations',undefined,403);checks++;
 await login(a);await send(a,'auth/manager-secret/verify',{second_password:second}).then(s=>{a.access=s.access_token;a.session=s.session_id;});
 const prior=a.access;const changed=await send(a,'auth/manager-secret/change',{current_password:primary,current_second_password:second,second_password:'changed-independent-second-23'});a.access=changed.access_token;a.session=changed.session_id;
 await send({access:prior},'manager/registrations',undefined,401);assert.equal((await managerProof(a)).ok,true);checks++;
 await login(a);await send(a,'auth/manager-secret/verify',{second_password:second},403);
 const rg=await grant(a,'recover');const recovered=await send(a,'auth/manager-secret/enroll',{second_password:second,grant:rg});a.access=recovered.access_token;a.session=recovered.session_id;checks++;
 const c=await account('customer');await login(c);await send(c,'auth/manager-secret/status',undefined,403);await send(c,'auth/manager-secret/verify',{second_password:second},403);checks++;
 const wrong=await account();await login(wrong);const foreign=await grant(wrong);await login(a);await send(a,'auth/manager-secret/enroll',{second_password:second,grant:foreign},403);checks++;
 const locked=await account();await login(locked);const lg=await grant(locked);await send(locked,'auth/manager-secret/enroll',{second_password:second,grant:lg}).then(s=>locked.access=s.access_token);
 await login(locked);for(let n=0;n<10;n++)await send(locked,'auth/manager-secret/verify',{second_password:'incorrect-secondary-password'},403);
 await send(locked,'auth/manager-secret/verify',{second_password:second},429);checks++;
 const expired=await account();await login(expired);await admin.query("UPDATE jahannet_native.sessions SET created_at=now()-interval '11 minutes' WHERE id=$1",[expired.session]);
 await send(expired,'auth/manager-secret/enroll',{second_password:second,grant:await grant(expired)},403);checks++;
 const boot=await account('admin',true);await login(boot);const bg=await grant(boot);
 const activated=await send(boot,'auth/manager-secret/enroll',{grant:bg,second_password:second,current_password:primary,password:'new-personal-primary-23'});
 assert(!activated.user.app_metadata.owner_bootstrap);await login(boot,'new-personal-primary-23');checks++;
 // A new app instance loses in-memory rate buckets but must retain DB limits.
 const ipAccount=await account();await login(ipAccount);const sharedIp='synthetic-shared-ip-23';
 await send(ipAccount,'auth/manager-secret/verify',{second_password:second},403,sharedIp);
 assert.equal((await admin.query('SELECT attempts FROM jahannet_native.manager_secondary_ip_attempts WHERE ip_hash=$1',[digest(sharedIp)])).rows[0].attempts,1);
 assert.equal((await admin.query('SELECT count(*)::int n FROM jahannet_native.manager_secondary_ip_attempts WHERE ip_hash=$1',[sharedIp])).rows[0].n,0);checks++;
 await admin.query('UPDATE jahannet_native.manager_secondary_ip_attempts SET attempts=29 WHERE ip_hash=$1',[digest(sharedIp)]);
 app=createApp(db,appConfig);
 await send(ipAccount,'auth/manager-secret/verify',{second_password:second},403,sharedIp);
 const peer=await account();await login(peer);
 await send(peer,'auth/manager-secret/verify',{second_password:second},429,sharedIp);
 assert.equal((await admin.query('SELECT attempts FROM jahannet_native.manager_secondary_ip_attempts WHERE ip_hash=$1',[digest(sharedIp)])).rows[0].attempts,31);checks++;
 await admin.query("UPDATE jahannet_native.manager_secondary_ip_attempts SET until_at=now()-interval '1 second' WHERE ip_hash=$1",[digest(sharedIp)]);
 await send(peer,'auth/manager-secret/verify',{second_password:second},403,sharedIp);
 assert.equal((await admin.query('SELECT attempts FROM jahannet_native.manager_secondary_ip_attempts WHERE ip_hash=$1',[digest(sharedIp)])).rows[0].attempts,1);checks++;
 await send(locked,'auth/manager-secret/verify',{second_password:second},429);checks++;
 // Concurrent reservations are atomic even when different accounts share an IP.
 await admin.query('UPDATE jahannet_native.manager_secondary_ip_attempts SET attempts=29 WHERE ip_hash=$1',[digest(sharedIp)]);
 const concurrent=await Promise.all([
  send(ipAccount,'auth/manager-secret/verify',{second_password:second},[403,429],sharedIp),
  send(peer,'auth/manager-secret/verify',{second_password:second},[403,429],sharedIp)
 ]);
 assert.deepEqual(concurrent.sort(),[403,429]);
 assert.equal((await admin.query('SELECT attempts FROM jahannet_native.manager_secondary_ip_attempts WHERE ip_hash=$1',[digest(sharedIp)])).rows[0].attempts,31);
 checks++;
 const staleGrant=await grant(peer);await admin.query("UPDATE jahannet_native.manager_secondary_grants SET expires_at=now()-interval '1 second' WHERE token_hash=$1",[digest(staleGrant)]);
 await send(peer,'auth/manager-secret/enroll',{second_password:second,grant:staleGrant},403);checks++;
 await login(a);await send(a,'auth/manager-secret/enroll',{second_password:second,grant:rg},403);checks++;
 if(transition){
  await admin.query('UPDATE jahannet_native.manager_auth_policy SET enforce_secondary=false');
  const legacy=await account();await login(legacy);
  const methods=[{method:'password'},{method:'totp'}];
  // Synthetic DB fixtures only: exercise legacy compatibility, never real release MFA evidence.
  await admin.query("UPDATE jahannet_native.sessions SET aal='aal2',amr=$2 WHERE id=$1",[legacy.session,JSON.stringify(methods)]);
  await admin.query("UPDATE auth.sessions SET aal='aal2' WHERE id=$1",[legacy.session]);
  assert.deepEqual(await managerProof(legacy),{ok:true,hawala:true});checks++;
  await send(legacy,'auth/mfa/enroll',{label:'must-not-enable-new-totp'},403);checks++;
  await login(a);await send(a,'auth/mfa/factors',undefined,403);checks++;
  const fake={sub:a.id,role:'authenticated',session_id:a.session,aal:'aal2',amr:methods};
  const denied=await db.transaction(fake,async q=>(await q.query('SELECT public.is_admin() ok,public.jahan_hawala_is_manager() hawala')).rows[0]);
  assert.deepEqual(denied,{ok:false,hawala:false});checks++;
  await send(a,'auth/manager-secret/verify',{second_password:second}).then(s=>{a.access=s.access_token;a.session=s.session_id;});
  assert.deepEqual(await managerProof(a),{ok:true,hawala:true});assert.deepEqual(await managerProof(legacy),{ok:true,hawala:true});checks++;
 }
 const totals=(await admin.query("SELECT count(*)::int n FROM public.ledger_transactions")).rows[0];assert.equal(totals.n,0);
 const evidence={result:'pass',checks,synthetic:true,productionModified:false,enrollmentOnly,publicPolicyPreserved:enrollmentOnly,freshSchemaOnlyDatabase:true,originalLabPreserved:true,independentSaltedHash:true,honestAal1:true,serverSessionProofRequired:true,primaryOnlyDenied:true,customerUnchanged:true,persistentFailureBudget:true,persistentIpBudget:true,ipBudgetCrossAccount:true,ipAndAccountBudgetSurvivesAppRestart:true,expiredIpWindowResets:true,atomicIpReservations:true,expiredAndReplayedGrantsDenied:true,successDoesNotConsumeFailureBudget:true,grantSingleUseAccountBound:true,recoveryAndRotation:true,financialGateAndHawalaVerified:true};
 Object.assign(evidence,{scopedTransition:transition,enrolledLegacyDenied:transition,unenrolledLegacyPreserved:transition,newTotpEnrollmentDenied:transition});
 await writeFile(new URL(transition?'manager-secondary-transition-23.json':enrollmentOnly?'manager-secondary-enrollment-23.json':'manager-secondary-23.json',dir),JSON.stringify(evidence,null,2));console.log(JSON.stringify(evidence));
}finally{if(db)await db.pool.end();if(admin)await admin.end();if(created)docker(['exec',container,'dropdb','-U','postgres','--force',target]);await rm(files,{recursive:true,force:true});}
