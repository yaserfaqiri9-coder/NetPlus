import {assert} from './security.mjs';
import {json} from './json.mjs';
const tables=new Set(['categories','banners','games','telecom_providers','catalog_products']);
const sorted=new Set(['categories','banners','catalog_products']);
const sections={
 1:{type:'other_service',terms:['تماس رایگان','free call','free voice']},
 2:{type:'other_service',terms:['telegram','instagram','تلگرام','اجتماعی','social']},
 4:{type:'game_topup'},5:{terms:['pubg','پابجی']},
 6:{type:'other_service',terms:['بین‌المللی','international']},
 7:{type:'other_service',terms:['ابزار','tool','online','آنلاین']},8:{type:'other_service'},9:{terms:['wifi','وای']}}
const durations={1:['روز','daily'],2:['هفت','weekly'],3:['ماه','monthly'],4:['شب','night'],5:['نامحدود','unlimited'],6:['ساعت','hour'],7:['ترکیبی','combo','mixed']};
const literal=s=>'%'+s.trim().replace(/[\\%_]/g,x=>'\\'+x)+'%';
export function catalogPages(app,db,{withUser}){
 app.get('/api/catalog-pages/:table',async c=>{
  const table=c.req.param('table');assert(tables.has(table),404,'unknown_resource');
  const params=new URL(c.req.url).searchParams,values=[],where=[];
  const product=table==='catalog_products',home=table==='games'&&(params.get('home')==='true'||params.has('market')),isSorted=sorted.has(table)||home,rank=home?'home_order':'sort_order';
  const filters=product?['id','game_id','provider_id','tab_group','visible','provider_or_generic','service_type','duration','validity']:
   table==='games'?['id','category_id','category_slug','service_type','is_active','section','ids','home','market']:table==='telecom_providers'?['id','is_active','for_game']:['id','is_active'];
  if(product||table==='games'){
   filters.push('is_archived');
   if(!params.get('is_archived'))where.push('NOT t.is_archived');
   else assert(['true','false'].includes(params.get('is_archived')));
  }
  const allowed=new Set([...filters,'q','after_at','after_id']);
  assert([...params.keys()].every(k=>allowed.has(k)),400,'unsupported_filter');
  const bind=x=>{values.push(x);return '$'+values.length;};
  const col=name=>'t.'+db.column(table,name);
  // A manager browsing the shop must see the same country as a customer.
  // Unfiltered editor queries still need the complete provider and service lists.
  const shop=params.get('is_active')==='true'||params.get('home')==='true';
  if(table==='games'&&shop&&!params.get('market')&&!params.get('id')&&!params.get('ids')&&!params.has('is_archived'))
   where.push("t.market_kind NOT IN ('internet','voice','sms')");
  if(table==='telecom_providers'&&!params.get('for_game')&&!params.get('id'))
   where.push(shop?"NOT starts_with(t.id,'prov_jn_country_')":"(NOT starts_with(t.id,'prov_jn_country_') OR public.is_admin())");
  if(product&&params.get('visible')==='true')
   where.push(`(t.provider_id IS NULL OR CASE WHEN starts_with(t.provider_id,'prov_jn_country_')
     THEN g.market_kind IN ('internet','voice','sms') AND g.dial_prefix='+'||split_part(t.provider_id,'_',4)
     ELSE NOT starts_with(g.id,'svc_jn_market_') END)`);
  for(const key of filters)if(params.has(key)&&params.get(key)!==''){
   const v=params.get(key);assert(v.length<=4096);
   if(key==='for_game'){
    const game=bind(v);
    where.push(`t.is_active AND CASE WHEN starts_with(t.id,'prov_jn_country_') THEN
      EXISTS(SELECT 1 FROM public.games m JOIN public.categories c ON c.id=m.category_id
       WHERE m.id=${game} AND m.is_active AND c.is_active AND m.market_kind IN ('internet','voice','sms')
       AND m.dial_prefix='+'||split_part(t.id,'_',4))
     ELSE NOT starts_with(${game}::text,'svc_jn_market_') AND EXISTS(
       SELECT 1 FROM public.products x WHERE x.provider_id=t.id AND x.catalog_visible AND x.game_id=${game}) END`);
   }else if(key==='market'){
    assert(['internet','recharge','voice','sms'].includes(v));
    where.push('t.is_active AND cat.is_active AND t.market_kind='+bind(v));
   }else if(key==='home'){
    assert(v==='true');
    where.push('t.is_popular AND t.is_active AND cat.is_active');
   }else if(key==='visible'){assert(v==='true');where.push('t.catalog_visible AND g.is_active');}
   else if(key==='provider_or_generic')where.push('(t.provider_id='+bind(v)+' OR t.provider_id IS NULL)');
   else if(key==='service_type'&&product)where.push("g.market_kind='' AND g.service_type="+bind(v));
   else if(key==='category_slug')where.push('EXISTS(SELECT 1 FROM public.categories c WHERE c.id=t.category_id AND c.slug='+bind(v)+')');
   else if(key==='ids'){
    const ids=v.split(',');assert(ids.length<=100&&ids.every(x=>x.length>0&&x.length<=200));
    where.push('t.id=ANY('+bind(ids)+'::text[])');
   }else if(key==='section'){
    const section=sections[v];assert(section,400,'invalid_section');
    if(section.type)where.push('t.service_type='+bind(section.type));
    if(section.terms)where.push('('+section.terms.map(term=>"(t.name||' '||t.subtitle||' '||t.description) ILIKE "+bind(literal(term))).join(' OR ')+')');
   }else if(key==='duration'){
    assert(durations[v],400,'invalid_duration');
    where.push('('+durations[v].map(term=>"(coalesce(t.validity_label,'')||' '||t.title) ILIKE "+bind(literal(term))).join(' OR ')+')');
   }else if(key==='validity')where.push('t.validity_label='+bind(v));
   else{
    if(key==='is_active')assert(v==='true'||v==='false');
    where.push(col(key)+'='+bind(v));
   }
  }
  const term=params.get('q');if(term!==null)assert(term.length<=100);if(term?.trim()){
   assert(term.length<=100);
   const fields=product?['t.title','t.subtitle','t.description','t.amount_label','g.name']:
    table==='games'?['t.name','t.subtitle','t.description']:table==='telecom_providers'?['t.name','t.persian_name','t.code']:['t.title'];
   const p=bind(literal(term));where.push('('+fields.map(x=>x+' ILIKE '+p).join(' OR ')+')');
  }
  if(params.has('after_id')||params.has('after_at')){
   const id=params.get('after_id'),at=params.get('after_at');
   assert(id&&id.length<=200&&at!==null&&/^-?\d{1,10}$/.test(at)&&Number.isInteger(Number(at))&&Number(at)>=-2147483648&&Number(at)<=2147483647,400,'invalid_cursor');
   if(isSorted){const a=bind(at)+'::integer',i=bind(id);where.push('(t.'+rank+'>'+a+' OR(t.'+rank+'='+a+' AND t.id>'+i+'))');}
   else where.push('t.id>'+bind(id));
  }
  const join=product?' LEFT JOIN public.games g ON g.id=t.game_id LEFT JOIN public.telecom_providers p ON p.id=t.provider_id':
   table==='games'?' LEFT JOIN public.categories cat ON cat.id=t.category_id':'';
  const data=product?"to_jsonb(t)||jsonb_build_object('game',to_jsonb(g),'provider',to_jsonb(p))":
   table==='games'?"to_jsonb(t)||jsonb_build_object('category',to_jsonb(cat))":'to_jsonb(t)';
  const sql='SELECT '+data+' value FROM public.'+db.identifier(table)+' t'+join+(where.length?' WHERE '+where.join(' AND '):'')+
   ' ORDER BY '+(isSorted?'t.'+rank+' ASC,':'')+'t.id ASC LIMIT 51';
  const rows=(await withUser(c,q=>q.query(sql,values))).rows,visible=rows.slice(0,50).map(x=>x.value),last=visible.at(-1);
  return json(c,{rows:visible,next:rows.length>50?{at:String(last[rank]??0),id:last.id}:null});
 });
}
