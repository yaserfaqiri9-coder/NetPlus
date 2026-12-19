import {randomBytes,randomUUID,createCipheriv,createDecipheriv,createHmac} from 'node:crypto';
import {mkdir,open,readFile,unlink} from 'node:fs/promises';
import {join} from 'node:path';
import {assert,digest,uuidPattern} from './security.mjs';
import {json} from './json.mjs';
import {validateHawalaFile} from './hawala.mjs';

export const normalizeRegistrationPhone=s=>String(s??'').trim().replace(/[\s()-]/g,'').replace(/[۰-۹]/g,x=>String(x.charCodeAt(0)-1776))
 .replace(/[٠-٩]/g,x=>String(x.charCodeAt(0)-1632)).replace(/^07/,'+937').replace(/^937/,'+937');
const kinds=['document','selfie'];
function secret(){const key=Buffer.from(process.env.JAHANNET_ID_KEY||'','hex');assert(key.length===32,503,'intake_unavailable');return key;}
export function identityDigest(value){return createHmac('sha256',secret()).update(value).digest('hex');}
export function encryptIdentity(bytes,id,kind){
 const nonce=randomBytes(12),cipher=createCipheriv('aes-256-gcm',secret(),nonce);
 cipher.setAAD(Buffer.from('JahanNetIdentityV1:'+id+':'+kind));
 return Buffer.concat([nonce,cipher.update(bytes),cipher.final(),cipher.getAuthTag()]);
}
export function decryptIdentity(bytes,id,kind){
 const cipher=createDecipheriv('aes-256-gcm',secret(),bytes.subarray(0,12));
 cipher.setAAD(Buffer.from('JahanNetIdentityV1:'+id+':'+kind));cipher.setAuthTag(bytes.subarray(-16));
 return Buffer.concat([cipher.update(bytes.subarray(12,-16)),cipher.final()]);
}
export async function identityManager(c,withUser){
 const c0=c.get('claims'),second=c0?.amr?.some(x=>x.method==='secondary_password');
 assert(c0?.aal==='aal2'||c0?.aal==='aal1'&&second,403,'manager_auth_required');
 await withUser(c,async q=>assert((await q.query('SELECT public.is_admin() ok')).rows[0].ok===true,403,'manager_mfa_required'));
}
export function validateIdentityImage(bytes,mime){
 assert(['image/jpeg','image/png','image/webp'].includes(mime),400,'identity_image_required');
 assert(bytes.length>0&&bytes.length<=1572864,413,'invalid_file_size');
 validateHawalaFile(bytes,mime);
}
export function identityIntakeRoutes(app,db,{body,writes,config}){
 app.post('/api/auth/registration-intake',async c=>{
  writes();const b=await body(c),phone=normalizeRegistrationPhone(b.phone);
  assert(/^\+(?:937[0-9]{8}|(?!93)[1-9][0-9]{7,14})$/.test(phone),400,'invalid_phone');
  const id=randomUUID(),token=randomBytes(32).toString('base64url'),phoneDigest=identityDigest(phone);
  await db.transaction(null,async q=>{
   // Serialise issuance per phone without retaining plaintext phone numbers in abandoned drafts.
   await q.query('SELECT pg_advisory_xact_lock(hashtextextended($1,0))',[phoneDigest]);
   const count=Number((await q.query("SELECT count(*) n FROM jahannet_native.registration_intakes WHERE phone_digest=$1 AND created_at>now()-interval '1 hour'",[phoneDigest])).rows[0].n);
   assert(count<5,429,'intake_rate_limit');
   await q.query("INSERT INTO jahannet_native.registration_intakes(id,token_hash,phone_digest,expires_at) VALUES($1,$2,$3,now()+interval '20 minutes')",[id,digest(token),phoneDigest]);
  });
  return json(c,{id,token,expires_in:1200},201);
 });
 app.post('/api/auth/registration-intake/:id/:kind',async c=>{
  writes();const id=c.req.param('id'),kind=c.req.param('kind'),authorization=c.req.header('authorization')||'';
  assert(uuidPattern.test(id)&&kinds.includes(kind));
  assert(/^Bearer [A-Za-z0-9_-]{43}$/.test(authorization),401,'intake_required');
  const bytes=Buffer.from(await c.req.arrayBuffer()),mime=c.req.header('content-type')?.split(';')[0];
  validateIdentityImage(bytes,mime);
  const asset=randomUUID(),directory=join(config.filesRoot,'identity',id),file=join(directory,asset+'.enc');
  let created=false,old=null;
  try{
   await db.transaction(null,async q=>{
    const intake=(await q.query('SELECT id,submitted_at,expires_at>now() valid FROM jahannet_native.registration_intakes WHERE id=$1 AND token_hash=$2 FOR UPDATE',[id,digest(authorization.slice(7))])).rows[0];
    assert(intake?.valid&&!intake.submitted_at,401,'intake_expired');
    old=(await q.query('SELECT id FROM jahannet_native.registration_assets WHERE intake_id=$1 AND kind=$2',[id,kind])).rows[0]?.id;
    const encrypted=encryptIdentity(bytes,asset,kind);
    await mkdir(directory,{recursive:true,mode:0o700});
    const fd=await open(file,'wx',0o600);created=true;
    try{await fd.writeFile(encrypted);await fd.sync();}finally{await fd.close();}
    await q.query('INSERT INTO jahannet_native.registration_assets(id,intake_id,kind,mime,size) VALUES($1,$2,$3,$4,$5) ON CONFLICT(intake_id,kind) DO UPDATE SET id=excluded.id,mime=excluded.mime,size=excluded.size,created_at=now()',[asset,id,kind,mime,bytes.length]);
   });
  }catch(e){if(created)await unlink(file).catch(()=>{});throw e;}
  if(old)await unlink(join(directory,old+'.enc')).catch(()=>{});
  return json(c,{id:asset,kind,mime,size:bytes.length},201);
 });
}
export function identityReviewRoutes(app,db,{withUser,writes,config}){
 app.get('/api/manager/registrations/:id/documents/:kind',async c=>{
  const id=c.req.param('id'),kind=c.req.param('kind');assert(uuidPattern.test(id)&&kinds.includes(kind));
  await identityManager(c,withUser);const claims=c.get('claims');
  const asset=await db.transaction(null,async q=>{
   const row=(await q.query('SELECT a.* FROM jahannet_native.registration_assets a JOIN jahannet_native.registrations r ON r.identity_intake_id=a.intake_id WHERE r.id=$1 AND a.kind=$2',[id,kind])).rows[0];
   assert(row,404,'identity_image_not_found');
   return row;
  });
  const plaintext=decryptIdentity(await readFile(join(config.filesRoot,'identity',asset.intake_id,asset.id+'.enc')),asset.id,kind);
  await withUser(c,q=>q.query('SELECT public.jahan_registration_evidence_access($1,$2)',[id,kind]));
  c.header('Content-Type',asset.mime);c.header('X-Content-Type-Options','nosniff');
  c.header('Content-Disposition','attachment; filename="'+kind+'.'+({'image/jpeg':'jpg','image/png':'png','image/webp':'webp'}[asset.mime])+'"');
  c.header('Content-Length',String(plaintext.length));return c.body(plaintext);
 });
}
