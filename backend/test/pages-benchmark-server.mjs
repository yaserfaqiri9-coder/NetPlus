// Spawned only by the synthetic loopback benchmark. Tokens travel over private IPC, never stdout.
import pg from 'pg';
import assert from 'node:assert/strict';
import {readFile} from 'node:fs/promises';
import {randomUUID,randomBytes} from 'node:crypto';
import {monitorEventLoopDelay} from 'node:perf_hooks';
import {once} from 'node:events';
import {serve} from '@hono/node-server';
import {database} from '../src/db.mjs';
import {createApp} from '../src/app.mjs';
import {digest} from '../src/security.mjs';
assert(process.send&&process.env.JAHAN_PAGES_BENCH==='synthetic-only');
const conf=JSON.parse(await readFile(process.env.JAHAN_PAGES_BENCH_CONFIG,'utf8'));
assert(conf.host==='127.0.0.1'&&conf.port===55492&&conf.database==='jahannet');
const target=process.env.JAHAN_PAGES_BENCH_DATABASE;
assert(['jahannet','jahannet_restore','jahannet_1k_lab'].includes(target));
const admin=new pg.Client({...conf,database:target});await admin.connect();
assert.equal((await admin.query('SELECT id FROM jahannet_native.synthetic_lab_marker')).rows[0]?.id,'local-docker-only-20261214');
const uid='10000000-0000-4000-8000-000000000003',sid=randomUUID(),access=randomBytes(32).toString('base64url'),control=randomBytes(32).toString('base64url');
assert.equal((await admin.query('SELECT role FROM public.profiles WHERE id=$1',[uid])).rows[0]?.role,'admin');
await admin.query("INSERT INTO auth.sessions(id,user_id,aal,not_after) VALUES($1,$2,'aal2',now()+interval '20 minutes')",[sid,uid]);
await admin.query("INSERT INTO jahannet_native.sessions(id,user_id,access_hash,refresh_hash,access_expires,refresh_expires,aal,amr) VALUES($1,$2,$3,$4,now()+interval '20 minutes',now()+interval '20 minutes','aal2','[{\"method\":\"password\"},{\"method\":\"totp\"}]')",[sid,uid,digest(access),digest(randomUUID())]);
const url=new URL('postgresql://127.0.0.1:55492/'+target);url.username=conf.user;url.password=conf.password;url.searchParams.set('options','-c role=jahannet_api');
const db=database(url.toString());await db.initialize();
const app=createApp(db,{writeAuthority:false,filesRoot:'unused'}),lag=monitorEventLoopDelay({resolution:10});lag.enable();
const server=serve({hostname:'127.0.0.1',port:18189,fetch:req=>{
 const u=new URL(req.url);
 if(u.pathname==='/__synthetic_metrics'&&req.headers.get('x-synthetic-control')===control){
  const result={rssBytes:process.memoryUsage().rss,heapUsedBytes:process.memoryUsage().heapUsed,cpu:process.cpuUsage(),eventLoopP99Ms:lag.percentile(99)/1e6};
  if(u.searchParams.has('reset'))lag.reset();
  return Response.json(result);
 }
 return app.fetch(req);
}});
server.maxConnections=64;
if(!server.listening)await once(server,'listening');
process.send({ready:true,access,control,port:18189});
process.on('message',async message=>{
 if(message!=='stop')return;
 server.close(async()=>{
  lag.disable();await db.pool.end();
  await admin.query('UPDATE auth.sessions SET not_after=now() WHERE id=$1',[sid]);
  await admin.end();process.exit(0);
 });
});
