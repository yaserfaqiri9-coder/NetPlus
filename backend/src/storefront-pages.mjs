import {assert} from './security.mjs';
import {json} from './json.mjs';
// The guest view exposes public service IDs, not privileged games/provider rows.
const countries={af:['افغانستان','+93'],ir:['ایران','+98'],pk:['پاکستان','+92'],tr:['ترکیه','+90'],tj:['تاجیکستان','+992']};
function countryServices(kind){
 return new Map(Object.entries(countries).map(([iso,[country_name,dial_prefix]])=>[
  iso==='af'?'svc_jn_'+kind:'svc_jn_market_'+iso+'_'+kind,
  {country_name,dial_prefix,market_kind:kind}
 ]));
}
export function storefrontPages(app,db){
 app.get('/api/storefront-page',async c=>{
  const p=new URL(c.req.url).searchParams,kind=p.get('kind')||'product',values=[kind],where=['kind=$1'];
  assert(['service','product','banner'].includes(kind));assert([...p.keys()].every(k=>['kind','q','service','after_at','after_id','market'].includes(k)));
  const bind=x=>{values.push(x);return '$'+values.length;};
  const market=p.get('market');
  assert(market===null||['base','internet','voice','sms'].includes(market));
  const options=market&&market!=='base'?countryServices(market):null;
  if(options)where.push('service_id=ANY('+bind([...options.keys()])+'::text[])');
  if(market==='base')where.push("NOT starts_with(service_id,'svc_jn_market_')");
  for(const key of ['q','service'])if(p.get(key)){
   const value=p.get(key);assert(value.length<=(key==='q'?100:200));
   if(key==='service')where.push('service_id='+bind(value));
   else{const q=bind('%'+value.trim().replace(/[\\%_]/g,x=>'\\'+x)+'%');where.push('(title ILIKE '+q+' OR description ILIKE '+q+')');}
  }
  if(p.has('after_at')||p.has('after_id')){
   const at=p.get('after_at'),id=p.get('after_id');assert(at!==null&&/^-?\d{1,10}$/.test(at)&&Number(at)>=-2147483648&&Number(at)<=2147483647&&id&&id.length<=200);
   const a=bind(at)+'::integer',i=bind(id);where.push('(sort_order>'+a+' OR(sort_order='+a+' AND id>'+i+'))');
  }
  const rows=(await db.pool.query('SELECT * FROM jahannet_native.guest_catalog WHERE '+where.join(' AND ')+' ORDER BY sort_order,id LIMIT 51',values)).rows;
  const visible=rows.slice(0,50),last=visible.at(-1);
  if(options&&kind==='service')for(const row of visible)Object.assign(row,options.get(row.service_id));
  return json(c,{rows:visible,next:rows.length>50?{at:String(last.sort_order),id:last.id}:null});
 });
}
