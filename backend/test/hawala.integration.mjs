// Real Hono + PostgreSQL integration, synthetic schema-only lab. No production connection accepted.
import assert from 'node:assert/strict';
import pg from 'pg';
import bcrypt from 'bcryptjs';
import {mkdtemp,rm,readFile} from 'node:fs/promises';
import {serve} from '@hono/node-server';
import {fileURLToPath} from 'node:url';
import {resolve,extname} from 'node:path';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {randomUUID,randomBytes} from 'node:crypto';
import {database} from '../src/db.mjs';
import {createApp} from '../src/app.mjs';
import {digest} from '../src/security.mjs';
import {identityChecks} from './identity.integration.mjs';
import {financeChecks} from './finance.integration.mjs';
const local=process.env.JAHAN_LOCAL_SYNTHETIC_CONFIG ? JSON.parse(await readFile(process.env.JAHAN_LOCAL_SYNTHETIC_CONFIG,'utf8')) : null;
if(local)assert(local.host==='127.0.0.1'&&local.port===55492&&(local.database==='jahannet'||/^(jahannet_recovery_241_|jahannet_secondary_finance_)[0-9]{13}$/.test(local.database))&&local.user==='postgres','only the disposable local Docker lab is accepted');
const target=local?local.database:'jahan_hawala_api_20261213';
assert.equal(process.env.JAHAN_HAWALA_SYNTHETIC_LAB,target);
const admin=new pg.Pool(local?{...local,max:2}:{host:'/var/run/postgresql',database:target,user:'postgres',max:2});
if(local)assert.equal((await admin.query('select id from jahannet_native.synthetic_lab_marker')).rows[0]?.id,'local-docker-only-20261214');
assert.equal((await admin.query('select current_database() name')).rows[0].name,target);
assert.equal(Number((await admin.query('select count(*) n from auth.users')).rows[0].n),0,'lab must start empty');
const localUrl=new URL('postgresql://127.0.0.1:55492/'+target);
if(local){localUrl.username=local.user;localUrl.password=local.password;localUrl.searchParams.set('options','-c role=jahannet_api');}
const db=database(local?localUrl.toString():'postgresql://postgres@localhost/'+target+'?host=%2Fvar%2Frun%2Fpostgresql&options=-c%20role%3Djahannet_api');
const filesRoot=await mkdtemp(join(tmpdir(),'jahan-hawala-integration-'));
if(process.env.JAHAN_HAWALA_BROWSER_LAB==='synthetic-only')process.env.JAHANNET_ID_KEY=randomBytes(32).toString('hex');
const secondaryPolicy=process.env.JAHAN_MANAGER_POLICY_TEST==='dual-static-password-v2';
assert(!secondaryPolicy||local,'Policy-v2 fixtures require the isolated Docker configuration');
const app=createApp(db,{writeAuthority:true,filesRoot,managerPasskeys:false,managerSecondary:secondaryPolicy});
const actors={};
let tests=0;
function passed(name){tests++;console.log('PASS '+name);}
async function seed(){
 for(const [name,n] of [['one',1],['two',2],['manager',3]]){
  const id='10000000-0000-4000-8000-00000000000'+n,sid='20000000-0000-4000-8000-00000000000'+n;
  await admin.query("INSERT INTO auth.users(id,email,email_confirmed_at,raw_app_meta_data,raw_user_meta_data) VALUES($1,$2,now(),'{\"provider\":\"email\"}','{\"full_name\":\"Synthetic API Test\"}')",[id,'hawala-api-'+n+'@test.invalid']);
  if(name==='manager'){
   const q=await admin.connect();try{await q.query('BEGIN');await q.query('SET LOCAL ROLE jahannet_owner');await q.query("UPDATE public.profiles SET role='admin' WHERE id=$1",[id]);await q.query('COMMIT');}finally{q.release();}
  }
  await admin.query("INSERT INTO auth.sessions(id,user_id,created_at,updated_at,aal,not_after) VALUES($1,$2,now(),now(),$3,now()+interval '10 minutes')",[sid,id,name==='manager'&&!secondaryPolicy?'aal2':'aal1']);
  const access=randomBytes(32).toString('base64url'),amr=[{method:'password'},...(name==='manager'?[{method:secondaryPolicy?'secondary_password':'totp'}]:[])];
  await admin.query("INSERT INTO jahannet_native.sessions(id,user_id,access_hash,refresh_hash,access_expires,refresh_expires,aal,amr) VALUES($1,$2,$3,$4,now()+interval '10 minutes',now()+interval '10 minutes',$5,$6)",[sid,id,digest(access),digest(randomUUID()),name==='manager'&&!secondaryPolicy?'aal2':'aal1',JSON.stringify(amr)]);
  const policyClaims={sub:id,session_id:sid,aal:name==='manager'&&!secondaryPolicy?'aal2':'aal1',amr};
  if(secondaryPolicy&&name==='manager'){
   await admin.query('INSERT INTO jahannet_native.manager_secondary_credentials(user_id,secret_hash) VALUES($1,$2)',[id,await bcrypt.hash(randomBytes(24).toString('base64url'),12)]);
   await admin.query('INSERT INTO jahannet_native.manager_secondary_sessions(session_id,user_id,credential_revision) VALUES($1,$2,1)',[sid,id]);
  }
  actors[name]={id,sid,access,claims:policyClaims};
 }
 await db.initialize();
}
async function request(actor,path,body,method=body===undefined?'GET':'POST',mime='application/json'){
 const headers={authorization:'Bearer '+actors[actor].access};
 if(body!==undefined)headers['content-type']=mime;
 return app.request('/api/'+path,{method,headers,body:body===undefined?undefined:Buffer.isBuffer(body)?body:JSON.stringify(body)});
}
async function ok(actor,path,body,method,mime){const r=await request(actor,path,body,method,mime);assert(r.ok,'HTTP '+r.status+' '+path+' '+await r.clone().text());return r.json();}
const payload=receipt_id=>({sender_name:'Synthetic Sender',sender_phone:'+93700000001',recipient_name:'Synthetic Receiver',recipient_phone:'+93700000002',destination_country:'Test Country',destination_city:'Test City',amount:'123.45',currency:'USD',description:'synthetic only',receipt_id});
const pdf=Buffer.from('%PDF-1.7\nsynthetic-only-receipt\n%%EOF\n');
try{
 await seed();
 assert.equal((await ok('one','hawala/settings')).enabled,false);
 assert.equal((await request('one','hawala/receipts',pdf,'POST','application/pdf')).status,409);
 passed('disabled service blocks receipt and submission');
 assert.equal((await request('one','manager/hawala/settings',{enabled:true,whatsapp:'',imo:'',revision:0})).status,403);
 await ok('manager','manager/hawala/settings',{enabled:true,whatsapp:'+93700000001',imo:'+93700000002',revision:0});
 assert.equal((await request('one','hawala/receipts',Buffer.from('<html>bad</html>'),'POST','application/pdf')).status,400);
 const receipt=await ok('one','hawala/receipts',pdf,'POST','application/pdf');
 assert.equal((await request('two','hawala/receipts/'+receipt.id)).status,404);
 assert.equal((await request('one','hawala/receipts/'+receipt.id)).headers.get('content-disposition').startsWith('attachment;'),true);
 passed('private file upload MIME validation, owner download and cross-customer denial');
 const key=randomUUID(),input={key,payload:payload(receipt.id)};
 const both=await Promise.all([ok('one','hawala',input),ok('one','hawala',input)]);
 assert.equal(both[0].id,both[1].id);
 const id=both[0].id;
 assert.equal((await request('one','hawala',{key,payload:{...input.payload,amount:'124.00'}})).status,409);
 assert.equal((await request('one','hawala/receipts/'+receipt.id,undefined,'DELETE')).status,409);
 assert.equal((await ok('two','hawala')).length,0);
 assert.equal((await request('two','hawala/'+id)).status,404);
 assert.equal((await request('two','hawala',{key:randomUUID(),payload:input.payload})).status,404);
 passed('concurrent submission, changed retry, immutable receipt and ownership');
 const changes=await Promise.all([request('manager','manager/hawala/'+id,{status:'approved',revision:0,note:'reviewed',reason:''}),request('manager','manager/hawala/'+id,{status:'rejected',revision:0,note:'reviewed',reason:'synthetic reason'})]);
 assert.equal(changes.filter(r=>r.ok).length,1);assert.equal(changes.filter(r=>r.status===409).length,1);
 let row=(await ok('manager','hawala/'+id)).request;
 if(row.status==='approved'){
  await ok('manager','manager/hawala/'+id,{status:'processing',revision:row.revision,note:'progress',reason:''});
  row=(await ok('manager','hawala/'+id)).request;
  await ok('manager','manager/hawala/'+id,{status:'completed',revision:row.revision,note:'done',reason:''});
 }
 const receipt2=await ok('one','hawala/receipts',pdf,'POST','application/pdf');
 const second=await ok('one','hawala',{key:randomUUID(),payload:payload(receipt2.id)});
 assert.equal((await request('manager','manager/hawala/'+second.id,{status:'rejected',revision:0,note:'',reason:''})).status,400);
 await ok('manager','manager/hawala/'+second.id,{status:'rejected',revision:0,note:'manual review',reason:'synthetic rejection'});
 assert.equal((await ok('one','hawala/'+second.id)).request.rejection_reason,'synthetic rejection');
 assert.equal((await request('manager','manager/hawala/'+second.id,{status:'approved',revision:1,note:'',reason:''})).status,409);
 passed('manager concurrent review, reasoned rejection and terminal-state enforcement');
 const notes=await admin.query("SELECT count(*)::int n FROM public.notifications WHERE type='hawala_status'");
 assert(notes.rows[0].n>=2);
 const report=await ok('manager','manager/hawala/report?currency=USD');
 assert(report.every(r=>typeof r.amount==='string'&&typeof r.count==='string'));
 assert.equal((await request('one','manager/hawala/report')).status,403);
 const wallets=await admin.query('SELECT count(*)::int n FROM public.wallets WHERE balance_minor<>0');
 assert.equal(wallets.rows[0].n,0);
 assert.equal(Number((await admin.query('SELECT count(*) n FROM public.ledger_transactions')).rows[0].n),0);
 passed('customer notifications, exact currency report and zero financial movement');
 const claims=actors.manager.claims;
 await assert.rejects(()=>db.transaction(claims,q=>q.query("SELECT public.jahan_hawala_review($1,NULL,'approved','','')",[id])),e=>e.code==='22023');
 await assert.rejects(()=>db.transaction(claims,q=>q.query("SELECT public.jahan_hawala_save_settings(NULL,true,'','')")),e=>e.code==='22023');
 const ownerOnly=await ok('one','data/profiles?q=Synthetic&order=id.asc&limit=10');
 assert.equal(ownerOnly.length,1);assert.equal(ownerOnly[0].id,actors.one.id);
 assert.equal((await request('one','data/wallets?q=test')).status,400);
 passed('null revision denied at SQL boundary and generic search retains RLS');
 await identityChecks({app,admin,actors,request,ok,filesRoot,passed});
 await financeChecks({admin,actors,db,passed});
 if(secondaryPolicy) {
   const {currencyChecks}=await import('./currency.integration.mjs');
   await currencyChecks({admin,actors,db,passed,request,ok});
 }
 await admin.query("UPDATE jahannet_native.sessions SET aal='aal1',amr='[{\"method\":\"password\"}]' WHERE id=$1",[actors.manager.sid]);
 assert.equal((await request('manager','manager/hawala/report')).status,403);
 assert.equal((await request('manager','manager/hawala/'+id,{status:'approved',revision:5,note:'',reason:''})).status,403);
 passed('password-only manager is denied despite weaker legacy manager predicate');
 console.log(JSON.stringify({result:'pass',tests,data:'synthetic-only',production_modified:false}));
 if(process.env.JAHAN_HAWALA_BROWSER_LAB==='synthetic-only'){
  await admin.query("UPDATE jahannet_native.sessions SET aal='aal2',amr='[{\"method\":\"password\"},{\"method\":\"totp\"}]' WHERE id=$1",[actors.manager.sid]);
  const webRoot=fileURLToPath(new URL('../web/',import.meta.url));
  let finish;
  const done=new Promise(r=>finish=r);
  const types={'.html':'text/html; charset=utf-8','.js':'text/javascript','.mjs':'text/javascript','.css':'text/css','.ttf':'font/ttf','.png':'image/png','.webp':'image/webp'};
  const server=serve({hostname:'127.0.0.1',port:18187,fetch:async req=>{
    const url=new URL(req.url);
    if(url.pathname.startsWith('/api/')||url.pathname==='/health')return app.fetch(req);
    if(url.pathname.startsWith('/__synthetic_session/')){
      const name=url.pathname.split('/').pop(),a=actors[name];
      if(!a)return new Response('missing',{status:404});
      return Response.json({access_token:a.access,refresh_token:randomBytes(32).toString('base64url'),expires_in:900,
       user:{id:a.id,email:'hawala-api-'+(name==='manager'?3:name==='one'?1:2)+'@test.invalid',app_metadata:{}},
       aal:name==='manager'&&!secondaryPolicy?'aal2':'aal1',session_id:a.sid});
    }
    if(url.pathname==='/__synthetic_shutdown'&&req.method==='POST'){
      setTimeout(()=>server.close(finish),30);return Response.json({ok:true});
    }
    const path=resolve(webRoot,'.'+decodeURIComponent(url.pathname==='/'?'/index.html':url.pathname));
    if(!path.startsWith(webRoot)||!types[extname(path)])return new Response('missing',{status:404});
    try{return new Response(await readFile(path),{headers:{'Content-Type':types[extname(path)],'Cache-Control':'no-store'}});}
    catch{return new Response('missing',{status:404});}
  }});
  console.log('SYNTHETIC_BROWSER_READY localhost:18187');
  const timeout=setTimeout(()=>server.close(finish),180000);
  await done;clearTimeout(timeout);
 }
} finally {
 await db.pool.end();await admin.end();await rm(filesRoot,{recursive:true,force:true});
}
