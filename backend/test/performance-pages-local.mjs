// Real HTTP + separate bounded Node server + real PostgreSQL. No production target is accepted.
import pg from 'pg';
import assert from 'node:assert/strict';
import {fork,spawnSync} from 'node:child_process';
import {readFile,writeFile} from 'node:fs/promises';
import {once} from 'node:events';
import {performance} from 'node:perf_hooks';
import {exactJson} from '../src/json.mjs';
const dir=new URL('../build/optimization/',import.meta.url);
const configPath=(await readFile(new URL('pre-finance-config-path.txt',dir),'utf8')).trim();
const conf=JSON.parse(await readFile(configPath,'utf8'));
assert(conf.host==='127.0.0.1'&&conf.port===55492&&conf.database==='jahannet');
const name='jahannet-optimization-lab-before-finance-source';
const inspected=spawnSync('docker',['inspect',name],{encoding:'utf8'});assert.equal(inspected.status,0);
const info=JSON.parse(inspected.stdout)[0];assert.equal(info.Config.Labels['com.novatech.jahannet.synthetic'],'20261214');assert(info.State.Running);
assert.equal(info.HostConfig.Memory,768*1024*1024);assert.equal(info.HostConfig.NanoCpus,1500000000);
const stats=values=>{const a=values.slice().sort((x,y)=>x-y);return a.length?{samples:a.length,p50:a[Math.ceil(a.length*.5)-1],p95:a[Math.ceil(a.length*.95)-1],p99:a[Math.ceil(a.length*.99)-1]}:null;};
const containerSnapshot=()=>{
 const r=spawnSync('docker',['stats','--no-stream','--format','{{json .}}',name],{encoding:'utf8'});
 return r.status===0?JSON.parse(r.stdout):null;
};
const result={scope:'Loopback HTTP; separate Node server with 128 MiB heap plus local PostgreSQL. No TLS/Internet or Android rendering. Short batches, not a sustained capacity guarantee.',
 productionModified:false,synthetic:true,postgresCpuLimit:1.5,postgresMemoryMiB:768,nodeCpuLimit:'host',endpoint:'/api/pages/profiles',rejectionsAreSuccesses:false,cases:[]};
for(const [target,customers] of [['jahannet_1k_lab',1000],['jahannet_restore',10000],['jahannet',100000]]){
 const admin=new pg.Client({...conf,database:target,statement_timeout:30000});await admin.connect();
 let child;
 try{
  assert.equal((await admin.query('SELECT id FROM jahannet_native.synthetic_lab_marker')).rows[0]?.id,'local-docker-only-20261214');
  const loaded=Number((await admin.query("SELECT count(*)::text n FROM auth.users WHERE email LIKE 'perf-%@test.invalid'")).rows[0].n);
  const total=Number((await admin.query('SELECT count(*)::text n FROM public.profiles')).rows[0].n);
  assert.equal(loaded,customers);assert.equal(total,customers+4);
  const before=(await admin.query("SELECT count(*)::text n,coalesce(sum(amount_minor),0)::text total FROM public.ledger_transactions")).rows[0];
  const idx=(await admin.query("SELECT 1 FROM pg_indexes WHERE schemaname='public' AND indexname='profiles_recent_page'")).rowCount;
  if(!idx){
   await admin.query("SET jahannet.performance_migration='reviewed'");
   await admin.query(await readFile(new URL('../sql/20261214-profile-performance.sql',import.meta.url),'utf8'));
   await admin.query('RESET ROLE');
  }
  await admin.query('ANALYZE public.profiles;ANALYZE public.wallets');
  child=fork(new URL('pages-benchmark-server.mjs',import.meta.url),[],{execArgv:['--max-old-space-size=128'],env:{...process.env,JAHAN_PAGES_BENCH:'synthetic-only',JAHAN_PAGES_BENCH_CONFIG:configPath,JAHAN_PAGES_BENCH_DATABASE:target},stdio:['ignore','ignore','pipe','ipc']});
  let childError='';child.stderr.on('data',b=>{childError+=b.toString().slice(0,2048)});
  const ready=await Promise.race([once(child,'message').then(x=>x[0]),once(child,'exit').then(()=>{throw Error('Synthetic server failed before ready: '+childError.slice(0,300));})]);
  assert(ready.ready);const base='http://127.0.0.1:'+ready.port;
  const metrics=reset=>fetch(base+'/__synthetic_metrics'+(reset?'?reset=1':''),{headers:{'x-synthetic-control':ready.control}}).then(r=>r.json());
  // Warm-up is explicit and is excluded from the timed batches.
  const warm=await fetch(base+'/api/pages/profiles',{headers:{authorization:'Bearer '+ready.access,'x-real-ip':'synthetic-warm'}});assert.equal(warm.status,200);await warm.arrayBuffer();
  const batches=[],resourcesBefore=containerSnapshot();
  for(const concurrency of [1,4,8,16,32]){
   const prior=await metrics(true),successful=[],status={};let cursor=0,totalResponseBytes=0;
   const started=performance.now();
   await Promise.all(Array.from({length:concurrency},async()=>{
    while(cursor++<96){
     const at=performance.now();
     const response=await fetch(base+'/api/pages/profiles',{headers:{authorization:'Bearer '+ready.access,'x-real-ip':'synthetic-'+customers+'-'+concurrency}});
     const body=await response.text();status[response.status]=(status[response.status]||0)+1;
     if(response.status===200){
      const page=exactJson.parse(body);assert.equal(page.rows.length,50);assert(page.next);assert(page.rows.every(x=>x.wallet?.user_id===x.id));
      successful.push(performance.now()-at);totalResponseBytes+=Buffer.byteLength(body);
     }else if(response.status===503)assert.equal(response.headers.get('retry-after'),'1');
     else throw Error('Unexpected HTTP status '+response.status);
    }
   }));
   const elapsedMs=performance.now()-started,after=await metrics(false);
   const batch={concurrency,requests:96,status,allRequestsSucceeded:successful.length===96,successfulLatencyMs:stats(successful),
    rejectedRequests:96-successful.length,acceptedRps:successful.length/(elapsedMs/1000),elapsedMs,totalSuccessfulResponseBytes:totalResponseBytes,
    serverRssBytes:after.rssBytes,serverHeapBytes:after.heapUsedBytes,serverCpuMs:((after.cpu.user-prior.cpu.user)+(after.cpu.system-prior.cpu.system))/1000,eventLoopP99Ms:after.eventLoopP99Ms};
   batches.push(batch);console.log(JSON.stringify({customers,...batch}));
  }
  const after=(await admin.query("SELECT count(*)::text n,coalesce(sum(amount_minor),0)::text total FROM public.ledger_transactions")).rows[0];assert.deepEqual(after,before);
  result.cases.push({loadedCustomers:loaded,totalProfiles:total,extraFixtures:4,batches,testedConcurrencyWithNoErrors:batches.filter(x=>x.allRequestsSucceeded).map(x=>x.concurrency),financialLedgerUnchanged:true,resourcesBefore,resourcesAfter:containerSnapshot()});
  await writeFile(new URL('performance-pages-http.json',dir),JSON.stringify(result,null,2));
 }finally{
  if(child?.connected){child.send('stop');await Promise.race([once(child,'exit'),new Promise(resolve=>setTimeout(()=>{child.kill();resolve()},5000))]);}
  await admin.end();
 }
}
console.log(JSON.stringify({result:'measured',scales:result.cases.map(x=>x.loadedCustomers),rejectionsCountedAsSuccess:false}));
