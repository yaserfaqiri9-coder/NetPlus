import {assert,uuidPattern} from './security.mjs';
import {json} from './json.mjs';

// Keyset windows: never materialize an entire business table in an API/client response.
const resources=new Set(['profiles','orders','ledger_transactions','deposit_requests','notifications','order_status_history']);
const searchColumns={profiles:['full_name','phone','email'],orders:['order_number','product_title','package_label','recipient_id'],ledger_transactions:['reference_id','description','amount_minor']};
const allowedFilters={profiles:['id'],orders:['id','user_id','status','service_type'],ledger_transactions:['user_id','type','direction'],
 deposit_requests:['user_id','status'],notifications:['user_id','is_read'],order_status_history:['order_id']};
const escape=value=>'%'+value.trim().replace(/[\\%_]/g,x=>'\\'+x)+'%';
export function businessPages(app,db,{withUser,manager}){
 app.get('/api/pages/:table',async c=>{
  const table=c.req.param('table');assert(resources.has(table),404,'unknown_resource');
  const params=new URL(c.req.url).searchParams,values=[],where=[];
  const bind=value=>{values.push(value);return '$'+values.length;};
  const col=name=>'t.'+db.column(table,name);
  const allowed=new Set([...allowedFilters[table],'q','from','until','recipient','after_at','after_id']);
  for(const key of params.keys())assert(allowed.has(key),400,'unsupported_filter');
  for(const key of allowedFilters[table])if(params.has(key)){
   const value=params.get(key);assert(value.length<=100);
   if(key==='status'&&table==='orders'&&value==='open')where.push(col(key)+" IN ('pending','processing')");
   else where.push(col(key)+'='+bind(value));
  }
  if(params.has('q')){
   const value=params.get('q');assert(searchColumns[table]&&value.length<=100,400,'unsupported_search');
   const normalized=table==='profiles'?value.replace(/[۰-۹٠-٩]/g,c=>String(c.charCodeAt(0)&15)).replace(/[\s()-]/g,'').replace(/^(?:\+?93|0)(?=7\d{8}$)/,''):value;
   if(value.trim()){const p=bind(escape(table==='profiles'&&/^7\d{8}$/.test(normalized)?normalized:value));where.push('('+searchColumns[table].map(k=>col(k)+'::text ILIKE '+p).join(' OR ')+')');}
  }
  for(const [key,op] of [['from','>='],['until','<']])if(params.has(key)){
   assert(table==='ledger_transactions',400,'unsupported_filter');
   const value=params.get(key);assert(value.length<=40&&Number.isFinite(Date.parse(value)));
   where.push(col('created_at')+op+bind(value)+'::timestamptz');
  }
  if(params.get('recipient')){
   assert(table==='ledger_transactions'&&params.get('recipient').length<=100,400,'unsupported_search');
   const p=bind(escape(params.get('recipient')));
   where.push('EXISTS(SELECT 1 FROM public.orders o WHERE o.order_number=t.reference_id AND o.recipient_id ILIKE '+p+')');
  }
  const ascending=table==='order_status_history';
  if(params.has('after_at')||params.has('after_id')){
   const at=params.get('after_at'),id=params.get('after_id');
   assert(at&&at.length<=40&&Number.isFinite(Date.parse(at))&&uuidPattern.test(id),400,'invalid_cursor');
   const p=bind(at)+'::timestamptz',i=bind(id)+'::uuid';
   where.push('('+col('created_at')+(ascending?'>':'<')+p+' OR ('+col('created_at')+'='+p+' AND '+col('id')+'>'+i+'))');
  }
  const profile=table==='profiles';
  const data=profile?"to_jsonb(t)||jsonb_build_object('wallet',to_jsonb(w))":table==='orders'?"to_jsonb(t)||jsonb_build_object('receipt',public.jahan_receipt_info(t.id))":'to_jsonb(t)';
  const filter=where.length?' WHERE '+where.join(' AND '):'';
  const order=' ORDER BY '+col('created_at')+(ascending?' ASC':' DESC')+','+col('id')+' ASC';
  // Bound the profile side before joining. LIMIT in the lateral lookup prevents a full RLS wallet scan.
  const sql=profile?
   'WITH page AS MATERIALIZED(SELECT t.* FROM public.profiles t'+filter+order+' LIMIT 51) SELECT '+data+
    ' value FROM page t LEFT JOIN LATERAL(SELECT w.* FROM public.wallets w WHERE w.user_id=t.id LIMIT 1) w ON true'+order:
   'SELECT '+data+' value FROM public.'+db.identifier(table)+' t'+filter+order+' LIMIT 51';
  const result=await withUser(c,q=>q.query(sql,values));
  const rows=result.rows.slice(0,50).map(r=>r.value),last=rows.at(-1);
  return json(c,{rows,next:result.rows.length>50?{at:last.created_at,id:last.id}:null});
 });
 app.get('/api/manager/order-arrivals',async c=>{
  const params=new URL(c.req.url).searchParams;
  assert([...params.keys()].every(k=>['since_ms','after_at','after_id'].includes(k)),400,'unsupported_filter');
  const values=[],where=[];
  const since=params.get('since_ms');
  if(since!==null){assert(/^\d{1,16}$/.test(since)&&Number.isSafeInteger(Number(since)));values.push(since);where.push('created_at>=to_timestamp($1::numeric/1000)');}
  else where.push("created_at>=to_timestamp((SELECT floor(extract(epoch from max(created_at))*1000) FROM public.orders)/1000)");
  if(params.has('after_at')||params.has('after_id')){
   const at=params.get('after_at'),id=params.get('after_id');assert(at&&at.length<=40&&Number.isFinite(Date.parse(at))&&uuidPattern.test(id),400,'invalid_cursor');
   values.push(at,id);const a='$'+(values.length-1)+'::timestamptz',i='$'+values.length+'::uuid';
   where.push('(created_at>'+a+' OR (created_at='+a+' AND id>'+i+'))');
  }
  return json(c,await withUser(c,async q=>{
   await manager(q);
   const out=(await q.query("SELECT jsonb_build_object('id',id,'at',created_at,'open',status IN ('pending','processing')) value FROM public.orders WHERE "+where.join(' AND ')+' ORDER BY created_at ASC,id ASC LIMIT 251',values)).rows;
   const rows=out.slice(0,250).map(x=>x.value),last=rows.at(-1);
   return {rows,next:out.length>250?{at:last.at,id:last.id}:null};
  }));
 });
}
