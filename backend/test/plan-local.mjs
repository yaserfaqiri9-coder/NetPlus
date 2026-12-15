import pg from 'pg';
import assert from 'node:assert/strict';
import {readFile,writeFile} from 'node:fs/promises';
import {spawnSync} from 'node:child_process';
const dir=new URL('../build/optimization/',import.meta.url),conf=JSON.parse(await readFile((await readFile(new URL('config-path.txt',dir),'utf8')).trim(),'utf8'));
assert(conf.host==='127.0.0.1'&&conf.port===55492&&conf.database==='jahannet');
const db=new pg.Client({...conf,statement_timeout:30000});await db.connect();
assert.equal((await db.query('select id from jahannet_native.synthetic_lab_marker')).rows[0]?.id,'local-docker-only-20261214');
const claims=JSON.stringify({sub:'10000000-0000-4000-8000-000000000003',session_id:'20000000-0000-4000-8000-000000000003',aal:'aal2',amr:[{method:'password'},{method:'totp'}]});
async function plans(){
 await db.query('BEGIN');await db.query("SELECT set_config('request.jwt.claims',$1,true)",[claims]);await db.query('SET LOCAL ROLE authenticated');
 try{
 const result={};
 for(const [name,sql] of Object.entries({recent:'SELECT * FROM public.profiles ORDER BY created_at DESC,id ASC LIMIT 50',search:"SELECT * FROM public.profiles WHERE full_name ILIKE '%Customer 999%' ORDER BY created_at DESC,id ASC LIMIT 50"}))
  result[name]=(await db.query('EXPLAIN (ANALYZE,BUFFERS,FORMAT JSON) '+sql)).rows[0]['QUERY PLAN'];
 await db.query('COMMIT');return result;
 }catch(e){await db.query('ROLLBACK');throw e;}
}
try{
 const before=await plans();
 const name='jahannet-optimization-lab';
 const inspected=spawnSync('docker',['inspect',name],{encoding:'utf8'});assert.equal(JSON.parse(inspected.stdout)[0].Config.Labels['com.novatech.jahannet.synthetic'],'20261214');
 const dump=spawnSync('docker',['exec',name,'pg_dump','-U','postgres','-Fc','jahannet'],{maxBuffer:64*1024*1024});assert.equal(dump.status,0);
 await writeFile(new URL('synthetic-before-performance.dump',dir),dump.stdout);
 assert.equal(spawnSync('docker',['exec',name,'createdb','-U','postgres','jahannet_restore'],{stdio:'ignore'}).status,0);
 const restore=spawnSync('docker',['exec','-i',name,'pg_restore','-U','postgres','--single-transaction','--exit-on-error','-d','jahannet_restore'],{input:dump.stdout,maxBuffer:1024*1024});assert.equal(restore.status,0,restore.stderr?.toString());
 const fingerprintSql="SELECT md5(string_agg(row_to_json(p)::text,'' ORDER BY id)) FROM public.profiles p";
 const restored=spawnSync('docker',['exec',name,'psql','-U','postgres','-d','jahannet_restore','-XAt','-c',fingerprintSql],{encoding:'utf8'}).stdout.trim();
 assert.equal((await db.query(fingerprintSql)).rows[0].md5,restored);
 await db.query("SET jahannet.performance_migration='reviewed'; SET ROLE jahannet_owner");
 await db.query(await readFile(new URL('../sql/20261214-profile-performance.sql',import.meta.url),'utf8'));await db.query('RESET ROLE; ANALYZE public.profiles');
 const after=await plans();
 // Customer retains only their own row; password-only admin retains only their own row.
 for(const [user,session,aal] of [['10000000-0000-4000-8000-000000000001','20000000-0000-4000-8000-000000000001','aal1'],['10000000-0000-4000-8000-000000000003','20000000-0000-4000-8000-000000000003','aal1']]){
  await db.query('BEGIN');await db.query("SELECT set_config('request.jwt.claims',$1,true)",[JSON.stringify({sub:user,session_id:session,aal})]);await db.query('SET LOCAL ROLE authenticated');
  const rows=(await db.query('SELECT id FROM public.profiles')).rows;assert.equal(rows.length,1);assert.equal(rows[0].id,user);await db.query('COMMIT');
 }
 const result={syntheticOnly:true,backupRestore:'profile fingerprint matched; full restore completed',before,after};
 await writeFile(new URL('profile-plans.json',dir),JSON.stringify(result,null,2));
 console.log(JSON.stringify({restore:'pass',rls:'pass',before:before.recent[0]['Execution Time'],after:after.recent[0]['Execution Time']}));
}finally{await db.end();}
