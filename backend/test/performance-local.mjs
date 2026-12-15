// Synthetic load only; fixed loopback port and marker prevent a production target.
import pg from 'pg';
import assert from 'node:assert/strict';
import {readFile,writeFile,mkdir} from 'node:fs/promises';
import {performance,monitorEventLoopDelay} from 'node:perf_hooks';
import {database} from '../src/db.mjs';
import {createApp} from '../src/app.mjs';
import {randomUUID} from 'node:crypto';
const directory=new URL('../build/optimization/',import.meta.url);
const path=(await readFile(new URL('config-path.txt',directory),'utf8')).trim(),conf=JSON.parse(await readFile(path,'utf8'));
assert(conf.host==='127.0.0.1'&&conf.port===55492&&conf.database==='jahannet');
const target=process.env.JAHAN_PERFORMANCE_CASE==='1k'?'jahannet_1k_lab':'jahannet';
const admin=new pg.Pool({...conf,database:target,max:2,statement_timeout:120000});
assert.equal((await admin.query('select id from jahannet_native.synthetic_lab_marker')).rows[0]?.id,'local-docker-only-20261214');
const url=new URL('postgresql://127.0.0.1:55492/'+target);url.username=conf.user;url.password=conf.password;url.searchParams.set('options','-c role=jahannet_api');
const db=database(url.toString());await db.initialize();
const manager='10000000-0000-4000-8000-000000000003',sid='20000000-0000-4000-8000-000000000003';
assert.equal((await admin.query("SELECT role FROM public.profiles WHERE id=$1",[manager])).rows[0]?.role,'admin','Seed the synthetic integration fixtures first');
const claims={sub:manager,session_id:sid,aal:'aal2',amr:[{method:'password'},{method:'totp'}]};
const percentile=(a,p)=>a.slice().sort((x,y)=>x-y)[Math.min(a.length-1,Math.ceil(a.length*p)-1)];
const stats=a=>({samples:a.length,p50:percentile(a,.5),p95:percentile(a,.95),p99:percentile(a,.99)});
const results=[];
try{
 await admin.query("UPDATE auth.sessions SET not_after=now()+interval '2 hours' WHERE id=$1",[sid]);
 await admin.query("UPDATE jahannet_native.sessions SET access_expires=now()+interval '2 hours',refresh_expires=now()+interval '2 hours',aal='aal2' WHERE id=$1",[sid]);
 const {token,digest}=await import('../src/security.mjs'),access=token();
 await admin.query('UPDATE jahannet_native.sessions SET access_hash=$1 WHERE id=$2',[digest(access),sid]);
 for(const count of (target==='jahannet_1k_lab'?[1000]:[1000,10000,100000])){
  const existing=Number((await admin.query("select count(*) n from auth.users where email like 'perf-%@test.invalid'")).rows[0].n);
  assert(existing<=count,'Lab already exceeds this scenario; use a fresh synthetic lab rather than mislabel its scale');
  for(let first=existing+1;first<=count;first+=1000){
   const last=Math.min(first+999,count);
   await admin.query(`INSERT INTO auth.users(id,email,email_confirmed_at,raw_app_meta_data,raw_user_meta_data)
    SELECT ('70000000-0000-4000-8000-'||lpad(n::text,12,'0'))::uuid,'perf-'||n||'@test.invalid',now(),
    '{"provider":"email"}'::jsonb,jsonb_build_object('full_name','Synthetic Load Customer '||n)
    FROM generate_series($1::int,$2::int) n`,[first,last]);
  }
  await admin.query('ANALYZE public.profiles; ANALYZE public.wallets');
  const actualCount=Number((await admin.query("select count(*) n from auth.users where email like 'perf-%@test.invalid'")).rows[0].n);
  assert.equal(actualCount,count,'Scenario count must be measured, not assumed');
  const plans={};
  for(const [key,sql,args] of [
   ['recent','SELECT * FROM public.profiles ORDER BY created_at DESC,id ASC LIMIT 50',[]],
   ['search',"SELECT * FROM public.profiles WHERE full_name ILIKE $1 OR phone ILIKE $1 OR email ILIKE $1 ORDER BY created_at DESC,id ASC LIMIT 50",['%Customer 999%']]]){
    plans[key]=(await db.transaction(claims,q=>q.query('EXPLAIN (ANALYZE,BUFFERS,FORMAT JSON) '+sql,args))).rows[0]['QUERY PLAN'];
  }
  const app=createApp(db,{writeAuthority:false,filesRoot:'unused'});
  const batches=[];
  // Keep within the real per-IP limit; overload is counted, never hidden as success.
  for(const concurrency of [1,4,16,32]){
   let next=0;const durations=[],successful=[],codes={};const start=performance.now(),cpu=process.cpuUsage(),lag=monitorEventLoopDelay({resolution:10});lag.enable();
   await Promise.all(Array.from({length:concurrency},async()=>{
    while(next++<48){
     const begin=performance.now();
     const response=await app.request('/api/data/profiles?order=created_at.desc,id.asc&limit=50',{
      headers:{authorization:'Bearer '+access,'x-real-ip':'127.0.0.1'}});
     await response.arrayBuffer();const duration=performance.now()-begin;durations.push(duration);if(response.ok)successful.push(duration);codes[response.status]=(codes[response.status]||0)+1;
    }
   }));
   lag.disable();const used=process.cpuUsage(cpu),elapsed=performance.now()-start;
   batches.push({concurrency,...stats(durations),successful:successful.length?stats(successful):null,status:codes,elapsedMs:elapsed,rps:48/(elapsed/1000),
    acceptedRps:successful.length/(elapsed/1000),cpuMs:(used.user+used.system)/1000,rssBytes:process.memoryUsage().rss,eventLoopP99Ms:lag.percentile(99)/1e6});
  }
  assert.equal(Number((await admin.query("select count(*) n from auth.users where email like 'perf-%@test.invalid'")).rows[0].n),count,'Dataset changed during measurement');
  results.push({customers:actualCount,plans,batches,databaseBytes:Number((await admin.query('select pg_database_size(current_database()) n')).rows[0].n)});
  await writeFile(new URL(target==='jahannet_1k_lab'?'performance-1k.json':'performance-local.json',directory),JSON.stringify({kind:'in-process Hono plus real PostgreSQL; not network or production capacity',data:'synthetic',results},null,2));
  console.log(JSON.stringify({customers:count,status:'measured',batches:batches.map(({concurrency,successful,status,rssBytes})=>({concurrency,successful,status,rssBytes}))}));
 }
}finally{await db.pool.end();await admin.end();}
