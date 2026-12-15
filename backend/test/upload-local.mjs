import pg from 'pg';
import assert from 'node:assert/strict';
import {randomUUID,randomBytes} from 'node:crypto';
import {readFile,writeFile,mkdtemp,stat,rm} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {createApp} from '../src/app.mjs';
import {database} from '../src/db.mjs';
import {digest} from '../src/security.mjs';
const dir=new URL('../build/optimization/',import.meta.url);
const conf=JSON.parse(await readFile((await readFile(new URL('config-path.txt',dir),'utf8')).trim(),'utf8'));
assert(conf.host==='127.0.0.1'&&conf.port===55492&&conf.database==='jahannet');
const admin=new pg.Client(conf);await admin.connect();
assert.equal((await admin.query('SELECT id FROM jahannet_native.synthetic_lab_marker')).rows[0]?.id,'local-docker-only-20261214');
if(!(await admin.query("SELECT to_regclass('storage.storage_upload_owner_fingerprint') t")).rows[0].t){
 await admin.query("SET jahannet.upload_migration='reviewed'");
 await admin.query(await readFile(new URL('../sql/20261215-upload-dedup.sql',import.meta.url),'utf8'));
}
const url=new URL('postgresql://127.0.0.1:55492/jahannet');url.username=conf.user;url.password=conf.password;url.searchParams.set('options','-c role=jahannet_api');
const db=database(url.toString());await db.initialize();
const root=await mkdtemp(join(tmpdir(),'jahan-files-synthetic-')),app=createApp(db,{writeAuthority:true,filesRoot:root}),sessions=[],names=[];
const bytes=await readFile(new URL('fixtures/upload.jpg',import.meta.url));
try{
 const actors=[];
 for(const uid of ['10000000-0000-4000-8000-000000000001','10000000-0000-4000-8000-000000000002']){
  const sid=randomUUID(),access=randomBytes(32).toString('base64url');sessions.push(sid);actors.push({uid,access});
  await admin.query("INSERT INTO auth.sessions(id,user_id,aal,not_after) VALUES($1,$2,'aal1',now()+interval '1 hour')",[sid,uid]);
  await admin.query("INSERT INTO jahannet_native.sessions(id,user_id,access_hash,refresh_hash,access_expires,refresh_expires,aal,amr) VALUES($1,$2,$3,$4,now()+interval '1 hour',now()+interval '1 hour','aal1','[{\"method\":\"password\"}]')",[sid,uid,digest(access),digest(randomUUID())]);
 }
 const upload=async(a,name,status=201)=>{
  const r=await app.request('/api/files/receipts/'+name,{method:'POST',headers:{authorization:'Bearer '+a.access,'content-type':'image/jpeg','x-real-ip':'synthetic-upload'},body:bytes});
  assert.equal(r.status,status);return r.json();
 };
 const a=actors[0],b=actors[1],one=a.uid+'/'+randomUUID()+'.jpg',two=a.uid+'/'+randomUUID()+'.jpg',other=b.uid+'/'+randomUUID()+'.jpg';names.push(one,two,other);
 await upload(a,one);await upload(a,two);await upload(b,other);
 assert.equal((await stat(join(root,'receipts',one))).ino,(await stat(join(root,'receipts',two))).ino);
 assert.notEqual((await stat(join(root,'receipts',one))).ino,(await stat(join(root,'receipts',other))).ino);
 await upload(a,one,409);await upload(b,a.uid+'/'+randomUUID()+'.jpg',403);
 const r=await app.request('/api/files/receipts/'+one,{headers:{authorization:'Bearer '+a.access}});assert.equal(r.status,200);assert.deepEqual(Buffer.from(await r.arrayBuffer()),bytes);
 const evidence={result:'pass',synthetic:true,productionModified:false,sameOwnerDiskDedup:true,crossOwnerIsolation:true,immutablePaths:true,downloadUnchanged:true};
 await writeFile(new URL('upload-dedup.json',dir),JSON.stringify(evidence,null,2));console.log(JSON.stringify(evidence));
}finally{
 await admin.query("DELETE FROM storage.objects WHERE bucket_id='receipts' AND name=ANY($1::text[])",[names]);for(const s of sessions)await admin.query('DELETE FROM auth.sessions WHERE id=$1',[s]);
 await db.pool.end();await admin.end();await rm(root,{recursive:true,force:true});
}
