// Run by the authorized database operator. Never sends a token or changes a password/factor.
import pg from 'pg';
import assert from 'node:assert/strict';
import {randomBytes,createHash} from 'node:crypto';
import {readFile,writeFile,unlink} from 'node:fs/promises';
import {resolve,dirname} from 'node:path';
import {fileURLToPath} from 'node:url';
const args=Object.fromEntries(process.argv.slice(2).reduce((a,x,i,all)=>{if(i%2===0)a.push([x,all[i+1]]);return a;},[]));
const root=resolve(fileURLToPath(new URL('../../',import.meta.url)));
const output=resolve(args['--output']||''),reviewPath=resolve(args['--identity-review']||'');
const outside=p=>p!==root&&!p.toLowerCase().startsWith(root.toLowerCase()+'\\')&&!p.toLowerCase().startsWith(root.toLowerCase()+'/');
assert(outside(output)&&outside(reviewPath),'Private approval and token files must be outside the source');
assert(/^[a-z][a-z0-9_]{1,62}$/.test(args['--database']||''));
assert(/^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(args['--user']||''));
assert(['enroll','recover'].includes(args['--purpose']));
const rawReview=await readFile(reviewPath,'utf8'),review=JSON.parse(rawReview);
assert(review.user_id===args['--user']&&review.method==='dual-static-password-v2'&&review.owner_review==='approved'&&review.independent_identity_verified===true);
assert(typeof review.reason==='string'&&review.reason.length>=10&&review.reason.length<=500);
assert(typeof review.operator==='string'&&review.operator.length>=3&&review.operator.length<=100);
assert(/^[0-9a-f]{64}$/i.test(review.verified_backup_manifest_sha256||''));
assert(Date.parse(review.reviewed_at)>Date.now()-3600000&&Date.parse(review.reviewed_at)<=Date.now(),'Identity approval must be recent');
const db=new pg.Client({database:args['--database'],application_name:'jahannet-authorized-mfa-grant',statement_timeout:5000,connectionTimeoutMillis:3000});
const token=randomBytes(32).toString('base64url'),hash=createHash('sha256').update(token).digest('hex');let created=false,committed=false;
try{
 await db.connect();await db.query('BEGIN');
 const role=(await db.query('SELECT current_user role')).rows[0].role;
 assert(['postgres','jahannet_owner'].includes(role),'Trusted owner/operator database role required; the API cannot issue grants');
 const manager=(await db.query("SELECT id FROM public.profiles WHERE id=$1 AND role='admin' AND is_active FOR UPDATE",[args['--user']])).rows[0];assert(manager,'Active manager not found');
 await writeFile(output,token+'\n',{mode:0o600,flag:'wx'});created=true;
 await db.query("UPDATE jahannet_native.manager_secondary_grants SET used_at=now() WHERE user_id=$1 AND used_at IS NULL",[manager.id]);
 await db.query("INSERT INTO jahannet_native.manager_secondary_grants(token_hash,user_id,purpose,expires_at,issued_by,reason) VALUES($1,$2,$3,now()+interval '15 minutes',$4,$5)",[hash,manager.id,args['--purpose'],review.operator,review.reason+' [review '+createHash('sha256').update(rawReview).digest('hex')+']']);
 await db.query("INSERT INTO jahannet_native.manager_secondary_audit(user_id,event) VALUES($1,'operator_grant_issued')",[manager.id]);
 await db.query('COMMIT');committed=true;
 console.log('One-use account-bound grant issued for 15 minutes; token is only in the private output file.');
}finally{
 if(!committed){await db.query('ROLLBACK').catch(()=>{});if(created)await unlink(output).catch(()=>{});}
 await db.end().catch(()=>{});
}
