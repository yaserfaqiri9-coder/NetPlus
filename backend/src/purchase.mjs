import bcrypt from 'bcryptjs';
import {assert} from './security.mjs';
import {json} from './json.mjs';
export function pinDigits(raw){
 assert(typeof raw==='string'&&/^[0-9۰-۹٠-٩]{4}$/.test(raw),400,'pin_required');
 return raw.replace(/[۰-۹٠-٩]/g,c=>String(c.charCodeAt(0)&15));
}
export const purchaseNames=new Set(['place_order_quoted_v2','place_afghan_recharge_v3']);
export function pinRoutes(app,db,{body,writes,authBudget}){
 app.get('/api/purchase-pin',async c=>json(c,{configured:(await db.pool.query('SELECT 1 FROM jahannet_native.purchase_pin WHERE owner=$1',[c.get('claims').sub])).rowCount===1}));
 app.post('/api/purchase-pin',async c=>{
  writes();const user=c.get('claims').sub,b=await body(c);
  authBudget('pin-change:'+user,4);
  const pin=pinDigits(b.pin);
  assert(pin===pinDigits(b.confirmation)&&typeof b.password==='string'&&b.password.length>0&&Buffer.byteLength(b.password)<=72,400,'pin_invalid');
  await db.transaction(null,async q=>{
   const row=(await q.query("SELECT encrypted_password FROM auth.users WHERE id=$1 FOR UPDATE",[user])).rows[0];
   assert(row&&await bcrypt.compare(b.password,row.encrypted_password),403,'credentials_rejected');
   const hash=await bcrypt.hash(pin,12);
   await q.query('INSERT INTO jahannet_native.purchase_pin(owner,hash) VALUES($1,$2) ON CONFLICT(owner) DO UPDATE SET hash=excluded.hash, failures=0,blocked_until=NULL,changed_at=now()',[user,hash]);
  });return json(c,{ok:true});
 });
}
import {randomBytes,createHmac} from 'node:crypto';
import {exactJson} from './json.mjs';
const pending=new Map(),processKey=randomBytes(32);
export async function purchase(db,claims,name,input){
 // Match only byte-equivalent retries within this authenticated session. Never persist request secrets.
 const key=createHmac('sha256',processKey).update(exactJson.stringify([claims.sub,claims.session_id,name,input])).digest('hex');
 if(pending.has(key))return pending.get(key);
 const work=checkedPurchase(db,claims,name,input);
 pending.set(key,work);
 try{return await work;}finally{pending.delete(key);}
}
async function checkedPurchase(db,claims,name,input){
 assert(purchaseNames.has(name));
 const {purchase_pin,final_customer=null,...payload}=input;
 assert(final_customer===null || (typeof final_customer==='string' && [...final_customer.trim()].length>=2 &&
   [...final_customer].length<=100 && /\p{L}/u.test(final_customer) &&
   !/[\p{Cc}\p{Zl}\p{Zp}\u202a-\u202e\u2066-\u2069]/u.test(final_customer)),400,'invalid_customer');
 const customer=final_customer?.trim()||'';
 assert(purchase_pin!==undefined,426,'purchase_upgrade_required');
 const pin=pinDigits(purchase_pin);
 const result=await db.transaction(null,async q=>{
  const row=(await q.query('SELECT hash,blocked_until>now() blocked FROM jahannet_native.purchase_pin WHERE owner=$1 FOR UPDATE',[claims.sub])).rows[0];
  assert(row,403,'pin_setup_required');assert(!row.blocked,429,'pin_blocked');
  if(!await bcrypt.compare(pin,row.hash)){
   await q.query("UPDATE jahannet_native.purchase_pin SET failures=(failures+1)%5,blocked_until=CASE WHEN failures>=4 THEN now()+interval '15 minutes' END WHERE owner=$1",[claims.sub]);
   return {denied:true};
  }
  await q.query('UPDATE jahannet_native.purchase_pin SET failures=0,blocked_until=NULL WHERE owner=$1',[claims.sub]);
  await q.query("SELECT set_config('request.jwt.claims',$1,true),set_config('jahannet.purchase_owner',$2,true),set_config('jahannet.face',$3,true)",[JSON.stringify(claims),claims.sub,String(payload.p_custom_amount_minor??'')]);
  await q.query("SELECT set_config('jahannet.purchase_method',$1,true),set_config('jahannet.final_customer',$2,true)",[name,customer]);
  await q.query('SET LOCAL ROLE authenticated');
  const data=await db.rpc(q,name,payload);
  // Bind idempotent retries to the original personal/third-party choice.
  const info=(await q.query('SELECT public.jahan_receipt_info($1) info',[data.id])).rows[0].info;
  assert(info && (info.for_other?info.customer:'')===customer,409,'customer_conflict');
  return {data:{...data,receipt:info}};
 });
 assert(!result.denied,403,'pin_incorrect');return result.data;
}
