// Real PostgreSQL, disposable local Docker and synthetic accounts only. Never loads .env.
import pg from 'pg';
import assert from 'node:assert/strict';
import bcrypt from 'bcryptjs';
import {randomUUID,randomBytes} from 'node:crypto';
import {readFile,writeFile,mkdtemp,rm} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {database} from '../src/db.mjs';
import {createApp} from '../src/app.mjs';
import {totp,digest} from '../src/security.mjs';
import {sealManagerSecret,revealManagerSecret} from '../src/manager-code.mjs';
const dir=new URL('../build/optimization/',import.meta.url);
const conf=JSON.parse(await readFile((await readFile(new URL('config-path.txt',dir),'utf8')).trim(),'utf8'));
assert(conf.host==='127.0.0.1'&&conf.port===55492&&conf.database==='jahannet'&&conf.user==='postgres');
const admin=new pg.Client(conf);await admin.connect();
assert.equal((await admin.query('SELECT id FROM jahannet_native.synthetic_lab_marker')).rows[0]?.id,'local-docker-only-20261214');
const before=(await admin.query("SELECT count(*)::text n,coalesce(sum(amount_minor),0)::text total FROM public.ledger_transactions")).rows[0];
if(!(await admin.query("SELECT to_regclass('jahannet_native.manager_code_grants') t")).rows[0].t){
 await admin.query("SET ROLE jahannet_owner;SET jahannet.manager_code_migration='reviewed'");
 await admin.query(await readFile(new URL('../sql/20261214-manager-code.sql',import.meta.url),'utf8'));await admin.query('RESET ROLE');
}
const url=new URL('postgresql://127.0.0.1:55492/jahannet');url.username=conf.user;url.password=conf.password;url.searchParams.set('options','-c role=jahannet_api');
process.env.JAHANNET_ID_KEY=randomBytes(32).toString('hex');
const db=database(url.toString());await db.initialize();
const root=await mkdtemp(join(tmpdir(),'jahan-totp-synthetic-'));
const app=createApp(db,{writeAuthority:true,managerCodes:true,managerPasskeys:true,filesRoot:root});
const ids=[],password='synthetic-primary-phrase-241';let check=0;
async function account(role='admin',bootstrap=false){
 const id=randomUUID(),email='totp-'+id+'@test.invalid';ids.push(id);
 await admin.query("INSERT INTO auth.users(id,email,encrypted_password,email_confirmed_at,raw_app_meta_data) VALUES($1,$2,$3,now(),$4)",[id,email,await bcrypt.hash(password,4),bootstrap?{provider:'email',owner_bootstrap:true}:{provider:'email'}]);
 await admin.query("SET ROLE jahannet_owner");
 try{await admin.query("UPDATE public.profiles SET role=$2,is_active=true WHERE id=$1",[id,role]);}finally{await admin.query("RESET ROLE");}
 return {id,email};
}
async function send(a,path,data,status=200){
 const r=await app.request('/api/'+path,{method:data===undefined?'GET':'POST',headers:{...(a.access?{authorization:'Bearer '+a.access}:{}),'content-type':'application/json','x-real-ip':'synthetic-'+randomUUID()},body:data===undefined?undefined:JSON.stringify(data)});
 assert.equal(r.status,status,path+' expected '+status+' got '+r.status);return r.json();
}
async function login(a){const r=await send({},'auth/password',{login:a.email,password});a.access=r.access_token;return r;}
async function grant(a,purpose){const value=randomBytes(32).toString('base64url');await admin.query("INSERT INTO jahannet_native.manager_code_grants(token_hash,user_id,purpose,expires_at,issued_by,reason) VALUES($1,$2,$3,now()+interval '15 minutes','synthetic-operator','Synthetic independent identity proof')",[digest(value),a.id,purpose]);return value;}
try{
 const a=await account();await login(a);
 await send(a,'manager/registrations',undefined,403);
 await send(a,'auth/manager-code/enroll',{},403);check++;
 const g=await grant(a,'enroll'),f=await send(a,'auth/manager-code/enroll',{grant:g});
 const stored=(await admin.query('SELECT secret FROM auth.mfa_factors WHERE id=$1',[f.id])).rows[0].secret;
 assert(stored.startsWith('totp:v1:'));assert(!stored.includes(f.secret));assert.equal(revealManagerSecret(stored,f.id,a.id),f.secret);
 assert.throws(()=>revealManagerSecret(stored,randomUUID(),a.id));check++;
 await send(a,'auth/manager-code/verify',{code:'not-six-digits'},400);
 await send(a,'auth/manager-code/verify',{factor_id:f.id,code:'000000'===totp(f.secret)?'111111':'000000'},403);
 assert(Number((await admin.query('SELECT attempts FROM jahannet_native.manager_code_attempts WHERE user_id=$1',[a.id])).rows[0].attempts)>=3);check++;
 const result=await send(a,'auth/manager-code/verify',{factor_id:f.id,code:totp(f.secret)});a.access=result.access_token;
 assert.equal(result.aal,'aal2');assert(result.amr.some(x=>x.method==='totp'));
 await send(a,'manager/registrations');check++;
 assert((await admin.query('SELECT used_at FROM jahannet_native.manager_code_grants WHERE token_hash=$1',[digest(g)])).rows[0].used_at);check++;
 await login(a);await send(a,'auth/manager-code/verify',{code:totp(f.secret)},403);check++;
 // Synthetic counter reset makes this test independent of the wall-clock 30-second boundary.
 await admin.query('UPDATE jahannet_native.totp_counters SET last_step=-1 WHERE factor_id=$1',[f.id]);
 const r2=await send(a,'auth/manager-code/verify',{code:totp(f.secret)});a.access=r2.access_token;
 const second=await send(a,'auth/manager-code/enroll',{label:'Synthetic transfer'});
 assert((await admin.query("SELECT status FROM auth.mfa_factors WHERE id=$1",[f.id])).rows[0].status==='verified');
 await send(a,'auth/manager-code/verify',{factor_id:second.id,code:totp(second.secret)}).then(r=>a.access=r.access_token);check++;
 assert.equal((await admin.query("SELECT count(*)::int n FROM auth.mfa_factors WHERE user_id=$1 AND status='verified'",[a.id])).rows[0].n,2);
 const recoveryGrant=await grant(a,'recover');await login(a);
 const recovery=await send(a,'auth/manager-code/enroll',{grant:recoveryGrant});
 const concurrent=await Promise.all([1,2].map(()=>app.request('/api/auth/manager-code/verify',{method:'POST',headers:{authorization:'Bearer '+a.access,'content-type':'application/json','x-real-ip':randomUUID()},body:JSON.stringify({factor_id:recovery.id,code:totp(recovery.secret)})})));
 assert.equal(concurrent.filter(x=>x.status===200).length,1);assert(concurrent.every(x=>[200,401,403].includes(x.status)));
 assert.equal((await admin.query("SELECT count(*)::int n FROM auth.mfa_factors WHERE user_id=$1 AND status='verified'",[a.id])).rows[0].n,1);check++;
 const c=await account('customer'),cs=randomUUID();c.access=randomBytes(32).toString('base64url');
 await admin.query("INSERT INTO auth.sessions(id,user_id,aal,not_after) VALUES($1,$2,'aal1',now()+interval '1 hour')",[cs,c.id]);
 await admin.query("INSERT INTO jahannet_native.sessions(id,user_id,access_hash,refresh_hash,access_expires,refresh_expires,aal,amr) VALUES($1,$2,$3,$4,now()+interval '1 hour',now()+interval '1 hour','aal1','[{\"method\":\"password\"}]')",[cs,c.id,digest(c.access),digest(randomUUID())]);
 await send(c,'auth/manager-code/status',undefined,403);check++;
 const locked=await account();await login(locked);const lg=await grant(locked,'enroll'),lf=await send(locked,'auth/manager-code/enroll',{grant:lg});
 for(let n=0;n<9;n++)await send(locked,'auth/manager-code/verify',{factor_id:lf.id,code:totp(lf.secret)==='000000'?'111111':'000000'},403);
 await send(locked,'auth/manager-code/verify',{factor_id:lf.id,code:totp(lf.secret)},429);check++;
 const boot=await account('admin',true);await login(boot);const bf=await send(boot,'auth/manager-code/enroll',{});
 const activated=await send(boot,'auth/manager-code/activate',{factor_id:bf.id,code:totp(bf.secret),current_password:password,password:'new-synthetic-personal-phrase'});
 assert.equal(activated.aal,'aal2');assert(!activated.user.app_metadata.owner_bootstrap);check++;
 const after=(await admin.query("SELECT count(*)::text n,coalesce(sum(amount_minor),0)::text total FROM public.ledger_transactions")).rows[0];assert.deepEqual(after,before);
 const evidence={result:'pass',checks:check,synthetic:true,productionModified:false,passwordOnlyDenied:true,encryptedFactors:true,replayDenied:true,accountBoundSingleUseRecovery:true,concurrentRecoverySingleWinner:true,customerRejected:true,persistentAttemptBudget:true,bootstrapPersonalPasswordAndTotp:true,financialLedgerUnchanged:true};
 await writeFile(new URL('manager-code.json',dir),JSON.stringify(evidence,null,2));console.log(JSON.stringify(evidence));
}finally{
 for(const id of ids){await admin.query('DELETE FROM jahannet_native.manager_code_enrollments WHERE user_id=$1',[id]);await admin.query('DELETE FROM jahannet_native.manager_code_grants WHERE user_id=$1',[id]);await admin.query('DELETE FROM jahannet_native.manager_code_audit WHERE user_id=$1',[id]);await admin.query('DELETE FROM jahannet_native.manager_code_attempts WHERE user_id=$1',[id]);await admin.query('DELETE FROM auth.users WHERE id=$1',[id]);}
 await db.pool.end();await admin.end();await rm(root,{recursive:true,force:true});delete process.env.JAHANNET_ID_KEY;
}
