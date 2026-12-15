import pg from 'pg';
import assert from 'node:assert/strict';
import {readFile,writeFile} from 'node:fs/promises';
import {createHash} from 'node:crypto';
import {database} from '../src/db.mjs';
import {exactJson} from '../src/json.mjs';
const dir=new URL('../build/optimization/',import.meta.url),conf=JSON.parse(await readFile((await readFile(new URL('pre-finance-config-path.txt',dir),'utf8')).trim(),'utf8'));
assert(conf.host==='127.0.0.1'&&conf.port===55492&&conf.database==='jahannet');
const admin=new pg.Client({...conf,database:'jahannet_1k_lab'});await admin.connect();
assert.equal((await admin.query('SELECT id FROM jahannet_native.synthetic_lab_marker')).rows[0]?.id,'local-docker-only-20261214');
const user='10000000-0000-4000-8000-000000000003';
const session=(await admin.query("SELECT n.id FROM jahannet_native.sessions n JOIN auth.sessions s ON s.id=n.id WHERE n.user_id=$1 AND n.aal='aal2' AND s.not_after>now() ORDER BY n.created_at DESC LIMIT 1",[user])).rows[0]?.id;assert(session);
const url=new URL('postgresql://127.0.0.1:55492/jahannet_1k_lab');url.username=conf.user;url.password=conf.password;url.searchParams.set('options','-c role=jahannet_api');
const db=database(url.toString()),claims={sub:user,session_id:session,aal:'aal2',amr:[{method:'password'},{method:'totp'}]};
const queries={
 before:"SELECT to_jsonb(t)||jsonb_build_object('wallet',to_jsonb(w)) value FROM public.profiles t LEFT JOIN public.wallets w ON w.user_id=t.id ORDER BY t.created_at DESC,t.id ASC LIMIT 51",
 after:"WITH page AS MATERIALIZED(SELECT t.* FROM public.profiles t ORDER BY t.created_at DESC,t.id ASC LIMIT 51) SELECT to_jsonb(t)||jsonb_build_object('wallet',to_jsonb(w)) value FROM page t LEFT JOIN LATERAL(SELECT w.* FROM public.wallets w WHERE w.user_id=t.id LIMIT 1) w ON true ORDER BY t.created_at DESC,t.id ASC"
};
try{
 const result={synthetic:true,productionModified:false,endpoint:'/api/pages/profiles',plans:{},rowsEqual:false},rows={};
 for(const [name,sql] of Object.entries(queries)){
  result.plans[name]=(await db.transaction(claims,q=>q.query('EXPLAIN (ANALYZE,BUFFERS,FORMAT JSON) '+sql))).rows[0]['QUERY PLAN'];
  rows[name]=(await db.transaction(claims,q=>q.query(sql))).rows;
 }
 const hash=x=>createHash('sha256').update(exactJson.stringify(x)).digest('hex');
 assert.equal(rows.before.length,51);assert.equal(hash(rows.before),hash(rows.after));result.rowsEqual=true;
 result.beforeMs=result.plans.before[0]['Execution Time'];result.afterMs=result.plans.after[0]['Execution Time'];
 await writeFile(new URL('profile-join-plans.json',dir),JSON.stringify(result,null,2));console.log(JSON.stringify({beforeMs:result.beforeMs,afterMs:result.afterMs,rowsEqual:true}));
}finally{await db.pool.end();await admin.end();}
