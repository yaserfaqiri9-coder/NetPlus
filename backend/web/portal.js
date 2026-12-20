import {collectCatalogPages} from './identity-core.mjs';
import {prepareImage} from './upload-image.mjs';
import {PrivatePendingStore} from './private-pending.mjs';
const privatePending=new PrivatePendingStore();
import {ascii,units,money,minor,priceKey,query,contactLink,hawalaStatuses,allowedHawala,hawalaPayload,safeArtwork,afghanPhone,operatorCode} from './core.mjs';

const content=byId('page-content'), nav=byId('portal-nav'), dialog=byId('app-dialog');
let current={page:'home',args:{}}, history=[], generation=0, guest=false, catalogState, catalogAt=0, lastRefresh=0, previewURL;
const pendingReads=new Map(), catalogCache=new Map();
let catalogPending=null,catalogEpoch=0;
const labels={home:'خانه',services:'خدمات',wallet:'کیف پول',deposit:'افزایش موجودی',ledger:'تراکنش‌ها',orders:'سفارش‌ها',notifications:'اعلان‌ها',profile:'حساب کاربری',support:'پشتیبانی',menu:'منو',finance:'گزارش مالی',network:'شبکه',hawala:'حواله',hawalaList:'حواله‌های من',dashboard:'داشبورد مدیریت',customers:'مشتریان',registrations:'درخواست‌های ثبت‌نام',adminOrders:'سفارش‌ها',adminDeposits:'درخواست‌های شارژ',catalog:'کاتالوگ',reports:'گزارش‌ها و تاریخچه',treasury:'صندوق اصلی',paymentMethods:'روش‌های پرداخت',settings:'تنظیمات و اعلان',adminHawala:'حواله‌ها',hawalaSettings:'تنظیمات حواله',assistance:'کمک به حساب',password:'تغییر رمز مدیر',product:'جزئیات بسته',order:'جزئیات سفارش',customerCredits:'ویرایش یا برگشت اعتبار',customer:'جزئیات مشتری'};
const statuses={...hawalaStatuses,pending:'در انتظار',processing:'در حال پردازش',cancelled:'لغو شده'};
const isAdmin=()=>profile?.role==='admin'&&verifiedManagerSession(session);
const node=(tag,text,className)=>{const n=document.createElement(tag);if(text!==undefined&&text!==null)n.textContent=ascii(text);if(className)n.className=className;return n;};
function add(parent,...children){children.flat().filter(Boolean).forEach(c=>parent.append(c));return parent;}
function button(text,run,kind='quiet'){const b=node('button',text,kind);b.type='button';b.onclick=()=>action(run);return b;}
function text(value,cls=''){return node('p',value,cls);}
function heading(value){return node('h2',value);}
function panel(title,...children){const p=node('section',null,'panel');if(title)p.append(heading(title));return add(p,...children);}
function row(label,value){return add(node('div',null,'data-row'),node('span',label,'muted'),node('bdi',value));}
function status(value,hawala=false){return node('span',(hawala?hawalaStatuses:statuses)[value]||value,'status status-'+value);}
function date(value){if(!value)return '—';try{return new Intl.DateTimeFormat('fa-AF-u-nu-latn',{dateStyle:'medium',timeStyle:'short'}).format(new Date(value));}catch{return '—';}}
function empty(message='موردی یافت نشد',image='af_empty_history.png'){return add(node('div',null,'empty-state'),Object.assign(node('img'),{src:'/assets/'+image,alt:'',width:160,height:130}),text(message));}
function field(name,label,value='',options={}){
 const labelEl=node('label',label), input=node(options.multiline?'textarea':options.options?'select':'input');input.name=name;
 if(options.options){for(const [v,t]of options.options){const o=node('option',t);o.value=v;input.append(o);}}
 else if(!options.multiline) input.type=options.type||'text';
 input.value=value??'';if(options.required)input.required=true;if(options.max)input.maxLength=options.max;if(options.min)input.minLength=options.min;if(options.dir)input.dir=options.dir;if(options.placeholder)input.placeholder=options.placeholder;
 if(options.type==='checkbox'){input.checked=!!value;labelEl.className='check';}
 if(options.inputMode)input.inputMode=options.inputMode;
 labelEl.append(input);return labelEl;
}
function form(fields,submitLabel,onSubmit){const f=node('form');add(f,...fields);const b=node('button',submitLabel,'primary');b.type='submit';f.append(b);f.onsubmit=e=>{e.preventDefault();action(()=>onSubmit(Object.fromEntries(new FormData(f)),f));};return f;}
function controls(...buttons){return add(node('div',null,'actions'),...buttons);}
function openDialog(title,...children){byId('dialog-title').textContent=title;byId('dialog-content').replaceChildren(...children.filter(Boolean));if(!dialog.open)dialog.showModal();}
function closeDialog(){window.clearRegistrationReviews?.();dialog.close();byId('dialog-content').replaceChildren();revokePreview();}
byId('dialog-close').onclick=closeDialog;
dialog.addEventListener('close',()=>{window.clearRegistrationReviews?.();byId('dialog-content').replaceChildren();revokePreview();});
function confirmAction(title,message,run){
 openDialog(title,text(message),controls(button('انصراف',closeDialog),button('تأیید',async()=>{closeDialog();await run();},'primary')));
}
async function read(path,{cache=false}={}){
 const owner=guest?'guest':session?.user.id,cacheKey=owner+':'+path;
 if(cache&&catalogCache.has(cacheKey)&&Date.now()-catalogCache.get(cacheKey).at<30000)return catalogCache.get(cacheKey).data;
 if(pendingReads.has(cacheKey))return pendingReads.get(cacheKey);
 const p=(guest?request(path):auth(path)).then(data=>{if(cache&&owner===(guest?'guest':session?.user.id)){catalogCache.set(cacheKey,{data,at:Date.now()});if(catalogCache.size>40)catalogCache.delete(catalogCache.keys().next().value);}return data;}).finally(()=>{if(pendingReads.get(cacheKey)===p)pendingReads.delete(cacheKey);});
 pendingReads.set(cacheKey,p);return p;
}
async function mutate(path,payload,method='POST'){const out=await auth(path,payload,{method});catalogCache.clear();catalogState=null;catalogEpoch++;catalogPending=null;return out;}
async function rpc(name,payload={}){return mutate('rpc/'+name,payload);}
async function rows(table,filters={},order='created_at.desc,id.asc',offset=0,limit=50){return read(query(table,filters,order,offset,limit));}
async function catalogWindow(table,filters={},cursor=null){
 const p=new URLSearchParams(Object.entries(filters).filter(([,v])=>v!==undefined&&v!==null&&v!==''));
 if(cursor){p.set('after_at',cursor.at);p.set('after_id',cursor.id);}
 const owner=session?.user.id,epoch=catalogEpoch;
 const result=await read('catalog-pages/'+table+'?'+p,{cache:true});
 if(owner!==session?.user.id||epoch!==catalogEpoch)throw new DOMException('Session changed','AbortError');
 if(!Array.isArray(result.rows)||result.rows.length>50||result.next&&JSON.stringify(result.next)===JSON.stringify(cursor))throw Error('صفحه کاتالوگ معتبر نیست.');
 return result;
}
function catalogControls(page,args,next){
 const trail=args.trail||[];
 return controls(trail.length?button('قبلی',()=>navigate(page,{...args,cursor:trail.at(-1),trail:trail.slice(0,-1)},false)):null,
 next?button('بعدی',()=>navigate(page,{...args,cursor:next,trail:[...trail,args.cursor||null]},false)):null);
}
async function catalog(){
 if(catalogState&&Date.now()-catalogAt<30000)return catalogState;
 if(catalogPending)return catalogPending;
 const epoch=catalogEpoch;
 const operation=(async()=>{
  const [games,providers,banners,categories]=await Promise.all(['games','telecom_providers','banners','categories'].map(t=>catalogWindow(t)));
  if(epoch!==catalogEpoch)throw new DOMException('Session changed','AbortError');
  catalogAt=Date.now();return catalogState={categories:categories.rows,games:games.rows.filter(g=>!g.is_archived),products:[],providers:providers.rows,banners:banners.rows};
 })();catalogPending=operation;
 try{return await operation;}finally{if(catalogPending===operation)catalogPending=null;}
}
function pendingKey(kind){return 'jahannet-pending:'+session.user.id+':'+kind;}
function getPending(kind){return privatePending.owner===session?.user.id?privatePending.get(kind):null;}
async function savePending(kind,data){if(privatePending.owner!==session?.user.id)throw new Error('نشست تغییر کرده است.');await privatePending.save(kind,data);}
async function clearPending(kind){await privatePending.remove(kind);}
function uncertainNotice(){return text('پاسخ قطعی دریافت نشد. پیش از درخواست جدید، نتیجه را از تاریخچه بررسی کنید؛ تلاش دوباره با همین کلید انجام می‌شود.','muted');}
const operatorAssets={AWCC:'awcc.png',ATOMA:'atoma.webp',MTN:'atoma.webp',ROSHAN:'roshan.png',SALAAM:'salaam.png',ETISALAT:'etisalat.webp'};
function operatorLogo(key,code){
 const fallback=Object.hasOwn(operatorAssets,code)?'/assets/jn_operator_'+operatorAssets[code]:null;
 const media=key&&safeArtwork({image_key:key});
 const url=media?.startsWith('/storage/')?media:fallback;
 if(!url)return [];
 const img=node('img');img.alt='لوگوی شبکه';img.width=52;img.height=42;img.className='network-logo';
 img.onerror=()=>{if(fallback&&img.getAttribute('src')!==fallback)img.src=fallback;else img.remove();};
 img.src=url;return [img];
}
function providerMatch(op,code){return op?.code===code||code==='ATOMA'&&op?.code==='MTN';}
function networkBadge(){
 const el=node('div',null,'network-badge');el.setAttribute('role','status');
 function refresh(op,message=''){
  el.hidden=!op&&!message;
  el.replaceChildren(...(op?operatorLogo(op.logo_key,op.code):[]),node('strong',op?.persian_name||op?.name||message));
 }
 refresh();return {el,refresh};
}
function customerName(info){return info?.customer||'ثبت نشده';}
function purchaseReview(payload,details){
 const card=node('div',null,'checkout-review');
 const customer=payload.final_customer||profile.full_name;
 card.append(row('مشتری',customer||'—'));
 if(payload.final_customer)card.append(row('ثبت‌کننده',profile.full_name||'—'));
 if(details?.customerId)card.append(row('شناسه مشتری',details.customerId));
 if(details?.network)card.append(row('شبکه',details.network));
 if(details?.product)card.append(row('بسته',details.product));
 if(details?.amount)card.append(row('مقدار خدمت',details.amount));
 card.append(row('مقصد',payload.p_recipient_id),row('برداشت از کیف پول',money(payload.p_expected_price_minor,payload.p_expected_currency)));
 return card;
}
async function approvePurchase(path,payload,details){
 const configured=(await read('purchase-pin')).configured;
 function render(setup){
  const pin=field('pin','پین خرید چهاررقمی','',{required:true,type:'password',min:4,max:4,inputMode:'numeric'});
  openDialog(setup?'تعیین یا بازیابی پین':'تأیید خرید',...operatorLogo(details?.logo,details?.code),purchaseReview(payload,details),
   form([pin,...(setup?[field('confirmation','تکرار پین','',{type:'password',required:true,min:4,max:4}),field('password','رمز ورود خودتان','',{type:'password',required:true})]:[])],
    setup?'ذخیره پین':'تأیید و خرید',async d=>{
     if(setup){await mutate('purchase-pin',d);render(false);return;}
     const out=await pendingMutation('purchase',path,payload,ascii(d.pin),details);
     closeDialog();await clearPending('checkout');await navigate('order',{id:(Array.isArray(out)?out[0]:out).id});
    }),setup?null:button('تغییر یا بازیابی پین',()=>render(true)),button('لغو',closeDialog));
 }
 render(!configured);
}
async function pendingMutation(kind,path,payload,pin,details){
 const old=getPending(kind);if(old&&JSON.stringify(old.payload)!==JSON.stringify(payload))throw new Error('ابتدا نتیجهٔ درخواست قبلی را در تاریخچه بررسی کنید.');
 await savePending(kind,{path,payload,details});
 try{const result=await mutate(path,kind==='purchase'?{...payload,purchase_pin:pin}:payload);await clearPending(kind);return result;}
 catch(e){
  if(kind==='purchase'&&e.code==='ORDER_PRICE_CHANGED'){
   await clearPending(kind);catalogCache.clear();catalogEpoch++;catalogState=null;catalogPending=null;
   await savePending('checkout',{product:payload.p_product_id,recipient:payload.p_recipient_id,network:details?.code,
    behalf:Boolean(payload.final_customer),customer:payload.final_customer,custom:payload.p_custom_amount_minor,
    notes:payload.p_notes?.replace(/^شبکه: [^\n]+\n/,'')});
   closeDialog();await navigate('product',{id:payload.p_product_id,phone:payload.p_recipient_id},false);
   openDialog('قیمت تغییر کرد',text(e.message),button('بررسی قیمت تازه',closeDialog));return Promise.reject(e);
  }
  if(e.status&&e.status<500&&![408,409,429].includes(e.status)&&!(old&&kind==='purchase'&&e.code?.startsWith('pin_')))await clearPending(kind);
  throw e;
 }
}
async function rawFile(path,{method='GET',file}={}){
 const bearer=await accessToken();
 const controller=new AbortController(),timer=setTimeout(()=>controller.abort(),path==='android/update'?180000:30000);
 try{
 const response=await fetch('/api/'+path,{method,headers:{Authorization:'Bearer '+bearer,...(file?{'Content-Type':file.type}:{})},body:file,cache:'no-store',credentials:'omit',redirect:'error',signal:controller.signal});
 if(!response.ok){let code;try{code=(await response.json()).code;}catch{}const e=new Error(descriptions[code]||'دسترسی به رسید یا آپلود آن انجام نشد.');e.status=response.status;e.code=code;if(response.status===401)reset();throw e;}
 return method==='GET'?response.blob():response.json();
 }finally{clearTimeout(timer);}
}
function checkFile(file,pdf=true){if(!file||file.size<1||file.size>2*1024*1024||!['image/jpeg','image/png','image/webp',...(pdf?['application/pdf']:[])].includes(file.type))throw new Error('رسید باید تصویر معتبر'+(pdf?' یا PDF':'')+' و حداکثر 2 MB باشد.');}
function revokePreview(){if(previewURL){URL.revokeObjectURL(previewURL);previewURL=null;}}
function showPreview(file,parent){
 revokePreview();parent.replaceChildren();if(file.type.startsWith('image/')){previewURL=URL.createObjectURL(file);const img=node('img');img.src=previewURL;img.alt='پیش‌نمایش رسید بانکی';img.className='receipt-preview';parent.append(img);}
 else {previewURL=URL.createObjectURL(file);const frame=node('iframe');frame.title='پیش‌نمایش PDF رسید بانکی';frame.src=previewURL;frame.setAttribute('sandbox','');frame.referrerPolicy='no-referrer';frame.className='pdf-preview';const link=node('a','باز کردن PDF در مرورگر','contact');link.href=previewURL;link.target='_blank';link.rel='noopener noreferrer';parent.append(text('PDF · '+(file.name||'رسید بانکی')),frame,link);}
}
async function download(path,name){
 const blob=await rawFile(path),url=URL.createObjectURL(blob),a=node('a');a.href=url;a.download=name;a.rel='noopener';document.body.append(a);a.click();a.remove();setTimeout(()=>URL.revokeObjectURL(url),1000);
}
function picker(onFile,pdf=true,purpose='receipt'){
 const holder=node('div',null,'file-picker'),input=node('input');input.type='file';input.accept='image/jpeg,image/png,image/webp'+(pdf?',application/pdf':'');input.setAttribute('aria-label',purpose==='catalog'?'انتخاب تصویر':'انتخاب رسید بانکی');input.id='receipt-'+crypto.randomUUID();input.className='visually-hidden';const select=node('label',pdf?'انتخاب تصویر یا PDF رسید':'انتخاب تصویر','file-select');select.htmlFor=input.id;
 const preview=node('div'),remove=button(purpose==='catalog'?'لغو انتخاب تصویر':'حذف رسید',async()=>{await onFile(null);input.value='';preview.replaceChildren();revokePreview();});
 input.onchange=()=>action(async()=>{const source=input.files[0];if(!source)return;
 const file=source.type==='application/pdf'?source:await prepareImage(source,purpose);
 checkFile(file,pdf);await onFile(file);showPreview(file,preview);});
 add(holder,select,input,preview,remove);return holder;
}
function installNavigation(){
 document.body.dataset.role=guest?'guest':isAdmin()?'admin':'customer';document.body.dataset.page=current.page;
 nav.replaceChildren();const entries=guest?[['services','خدمات'],['orders','سفارش‌ها'],['wallet','کیف پول'],['login','ورود به حساب']]:isAdmin()?
 [['dashboard',labels.dashboard],['customers',labels.customers],['registrations',labels.registrations],['adminOrders',labels.adminOrders],['adminDeposits',labels.adminDeposits],['adminHawala',labels.adminHawala],['catalog',labels.catalog],['treasury',labels.treasury],['reports',labels.reports],['paymentMethods',labels.paymentMethods],['settings',labels.settings],['hawalaSettings',labels.hawalaSettings],['assistance',labels.assistance],['password',labels.password]]:
 [['home','خانه'],['services','دسته‌بندی‌ها'],['orders','سفارش‌ها'],['hawalaList','حواله‌های من'],['wallet','کیف پول'],['ledger','تراکنش‌ها'],['deposit','افزایش موجودی'],['network','شبکه'],['notifications','اعلان‌ها'],['profile','حساب کاربری'],['menu','منو']];
 for(const [page,label]of entries){const b=button(label,()=>navigate(page),'nav-item');b.dataset.route=page;b.setAttribute('aria-label',label);const art={home:'ref_icon_home.png',services:'ref_icon_grid.png',orders:'jn_orders.webp',wallet:'jn_wallet.webp',ledger:'jn_transactions.webp',network:'ref_icon_team.png',hawalaList:'jn_transfer.webp',reports:'jn_report.webp',menu:'ref_icon_menu.png',dashboard:'ref_icon_home.png',adminOrders:'jn_orders.webp',adminDeposits:'jn_receipt.webp',customers:'ref_icon_team.png',settings:'ref_icon_menu.png'}[page];if(art){const img=node('img');img.src='/assets/'+art;img.alt='';b.prepend(img);}if(isAdmin())b.dataset.mobileLabel=({dashboard:'خانه',adminOrders:'سفارش‌ها',adminDeposits:'پرداخت‌ها',customers:'مشتریان',settings:'بیشتر'}[page])||'';else if(!guest)b.dataset.mobileLabel=({home:'خانه',ledger:'تراکنش‌ها',deposit:'+',orders:'سفارش‌ها',network:'شبکه'}[page])||'';nav.append(b);}
}
window.startPortal=async()=>{
 const owner=session.user.id,startingGeneration=generation;
 const current=()=>session?.user.id===owner&&generation===startingGeneration;
 await privatePending.activate(owner);
 if(!current())throw new DOMException('Session changed','AbortError');
 // Encrypt existing retry drafts before deleting their previous plaintext representation.
 const prefix='jahannet-pending:'+owner+':';
 for(const key of Object.keys(sessionStorage))if(key.startsWith(prefix)){
  if(!current())throw new DOMException('Session changed','AbortError');
  const value=JSON.parse(sessionStorage.getItem(key));await privatePending.save(key.slice(prefix.length),value);
  if(!current())throw new DOMException('Session changed','AbortError');
  sessionStorage.removeItem(key);
 }
 guest=false;history=[];catalogState=null;catalogEpoch++;catalogPending=null;catalogCache.clear();pendingReads.clear();
 if(profile.currency_selection_pending){await navigate('currency');return;}
 installNavigation();await navigate(isAdmin()?'dashboard':'home');
};
window.clearPortal=()=>{
 generation++;catalogEpoch++;catalogPending=null;content.replaceChildren();nav.replaceChildren();catalogCache.clear();catalogState=null;pendingReads.clear();history=[];revokePreview();closeDialog();
 privatePending.deactivate();
};
window.startGuestPortal=async()=>{guest=true;history=[];installNavigation();await navigate('services');};
byId('guest-store').onclick=()=>action(window.startGuestPortal);
export async function recoverAccount(){return recover();}
byId('recover-account').onclick=()=>recover();
byId('portal-back').onclick=()=>action(async()=>{const last=history.pop();if(last){await navigate(last.page,last.args,false);}else if(guest){display('login');}else await navigate(isAdmin()?'dashboard':'home',{},false);});
byId('portal-refresh').onclick=()=>action(async()=>{catalogCache.clear();catalogState=null;await navigate(current.page,current.args,false);});
window.addEventListener('online',()=>tell('اتصال برقرار شد. برای دریافت آخرین اطلاعات، تازه‌سازی کنید.'));
window.addEventListener('offline',()=>tell('اتصال اینترنت قطع است. ثبت عملیات پس از اتصال امکان‌پذیر است.',true));
async function navigate(page,args={},push=true){
 if(page==='login'){guest=false;display('login');return;}
 if(guest&&!['services','orders','wallet'].includes(page))return;
 if(!guest&&!session){display('login');return;}
 if(push&&current.page!==page)history.push(current);
 current={page,args};const version=++generation;display('portal');installNavigation();byId('page-title').textContent=labels[page]||({service:'جزئیات خدمت',customerPassword:'تغییر رمز مشتری',preferences:'زبان و اعلان‌ها',identity:'هویت حساب',hawalaDetail:'جزئیات حواله'}[page])||'جهان‌نت';document.title=byId('page-title').textContent+' | جهان‌نت';
 nav.querySelectorAll('button').forEach(b=>b.setAttribute('aria-current',(b.dataset.route===page||isAdmin()&&b.dataset.route==='settings'&&!['dashboard','adminOrders','adminDeposits','customers'].includes(page))?'page':'false'));content.replaceChildren(text('در حال دریافت اطلاعات…','loading'));byId('page-content').setAttribute('aria-busy','true');
 try{const result=await render(page,args);if(version!==generation)return;content.replaceChildren(...pendingCards(),...(Array.isArray(result)?result:[result]));byId('page-title').focus();}
 catch(e){if(version===generation){content.replaceChildren(panel('دریافت اطلاعات انجام نشد',text(e.message),button('تلاش دوباره',()=>navigate(page,args,false))));throw e;}}
 finally{if(version===generation)content.setAttribute('aria-busy','false');lastRefresh=Date.now();}
}
function paging(page,args,offset,count){return controls(offset>0?button('قبلی',()=>navigate(page,{...args,offset:Math.max(0,offset-50)},false)):null,count===50?button('بعدی',()=>navigate(page,{...args,offset:offset+50},false)):null);}
function listPanel(title,items,renderRow){return panel(title,...(items.length?items.map(renderRow):[empty()]));}
function recordCard(title,subtitle,...children){return add(node('article',null,'record-card'),heading(title),subtitle?text(subtitle,'muted'):null,...children);}
function searchFilter(page,args,{hawala=false,customer=false}={}){
 const fields=[field('q','جستجو',args.q||'',{max:100})];
 if(!customer)fields.push(field('status','وضعیت',args.status||'',{options:[['','همه'],...Object.entries(hawala?hawalaStatuses:{pending:'در انتظار',processing:'در حال پردازش',completed:'تکمیل شده',cancelled:'لغو شده'})]}));
 if(hawala)fields.push(field('currency','ارز',args.currency||'',{options:[['','همه ارزها'],...Object.entries(units)]}));
 return form(fields,'اعمال فیلتر',data=>navigate(page,{...args,...data,offset:0},false));
}
async function render(page,args){
 if(guest&&page!=='services'){
  const wallet=page==='wallet';
  return panel(wallet?'کیف پول':'سفارش‌ها',
   text(wallet?'موجودی، شارژ و تاریخچهٔ تراکنش‌ها پس از فعال‌شدن حساب در دسترس است.':'پیگیری سفارش و دریافت رسید پس از ورود به حساب فعال در دسترس است.'),
   controls(button('مشاهدهٔ خدمات و قیمت‌ها',()=>navigate('services')),globalThis.hasApproval?.()?button('بررسی وضعیت تأیید',()=>globalThis.pollApproval()):button('ورود به حساب',()=>navigate('login'))));
 }
 if(page==='services')return guest?guestCatalog(args):services(args);
 if(page==='home')return home(args);
 if(page==='wallet')return walletPage();
 if(page==='finance')return financePage(args);
 if(page==='deposit')return depositPage();
 if(page==='product')return productPage(args);
 if(page==='service')return servicePage(args);
 if(page==='customerPassword')return customerPasswordPage();
 if(page==='preferences')return preferencesPage();
 if(page==='identity')return panel('مشخصات هویت',row('نام کامل',profile.full_name),row('شناسه ورود',session.user.phone||profile.email||'—'),row('شناسه حساب',profile.id));
 if(page==='orders'||page==='adminOrders')return ordersPage(args,page==='adminOrders');
 if(page==='order')return orderPage(args);
 if(page==='ledger')return ledgerPage(args);
 if(page==='notifications')return notificationsPage(args);
 if(page==='profile')return profilePage();
 if(page==='support')return supportPage();
 if(page==='menu')return menuPage();
 if(page==='network')return networksPage(args);
 if(page==='currency')return currencyPage();
 if(page==='hawala')return hawalaForm();
 if(page==='hawalaList'||page==='adminHawala')return hawalaList(args,page==='adminHawala');
 if(page==='hawalaDetail')return hawalaDetail(args);
 if(page==='hawalaSettings')return hawalaSettingsPage();
 if(!isAdmin())throw new Error('تأیید دستگاه مدیر لازم است.');
 if(page==='dashboard')return dashboard();
 if(page==='customers')return customersPage(args);
 if(page==='customerCredits'&&isAdmin())return customerCredits(args);
 if(page==='customer')return customerPage(args);
 if(page==='registrations')return registrationsPage();
 if(page==='adminDeposits')return adminDeposits(args);
 if(page==='catalog')return catalogPage(args);
 if(page==='treasury')return treasuryPage(args);
 if(page==='reports')return reportsPage(args);
 if(page==='paymentMethods')return paymentMethodsPage();
 if(page==='settings')return settingsPage();
 if(page==='assistance')return assistancePage();
 if(page==='password')return passwordPage();
 throw new Error('صفحه در دسترس نیست.');
}
function homeArt(item){
 const game=item.game||item;
 for(const x of [item,game]){
  const media=safeArtwork(x);
  if(media.startsWith('/storage/'))return media;
 }
 const source=[game.name,game.title,game.image_key,item.title,item.image_key,game.market_kind].filter(Boolean).join(' ').toLowerCase().replace(/[\s‌_-]/g,'');
 const key=[
  [/پابجی|pubg/,'pubg'],[/فریفایر|freefire/,'freefire'],[/کالآف|کالاف|callofduty|^cod$|npcod/,'cod'],
  [/لایکی|likee/,'likee'],[/تیکتاک|tiktok/,'tiktok'],[/پریمیوم|premium/,'premium'],[/استار|stars/,'stars'],
  [/ایمو|imo/,'imo'],[/سکههپی|happy/,'happy'],[/تماس(?:های)?رایگان|freecall/,'free_call'],[/تماس(?:های)?بینالمللی|internationalcall/,'global_call'],[/پیامک|sms/,'sms'],[/بینالمللی|international/,'international'],[/مکالمه|تماس|voice/,'voice'],
  [/وایفای|wifi/,'wifi'],[/گیفت|gift/,'gift'],[/ابزار|tools/,'tools'],[/اجتماعی|فیسبوک|تلگرام|social/,'social'],
  [/انترنت|اینترنت|internet/,'internet'],[/شارژ|کردیت|recharge/,'recharge']
 ].find(([test])=>test.test(source))?.[1]||({internet_package:'internet',mobile_recharge:'recharge',game_topup:'games'}[game.service_type]||'digital');
 return '/assets/jn_'+key+'.webp';
}
function canOrderProduct(p,unit,service=p.game){
 return Boolean(p.catalog_visible&&p.is_active&&service?.is_active&&service.category?.is_active!==false&&
  (!p.provider_id||p.provider?.is_active)&&(!service.market_kind||service.delivery_verified&&p.provider?.is_active)&&
  (service.market_kind!=='recharge'||/^[1-9][0-9]{0,11} [A-Z]{3}$/.test(p.amount_label))&&BigInt(p[priceKey(unit)]||0)>0n);
}
function homeRank(game){
 const name=game.name||'';
 if(game.service_type==='internet_package')return 0;
 if(game.market_kind==='voice'||/مکالمه/.test(name))return 1;
 if(/اجتماعی|تیک/.test(name))return 2;
 if(game.service_type==='mobile_recharge')return 3;
 return /ایمو/.test(name)?4:/پابجی/.test(name)?5:/بین‌المللی/.test(name)?6:/گیفت|ابزار/.test(name)?7:/پیامک/.test(name)?9:/فری/.test(name)?10:8;
}
function homePromotions(rows){
 const ads=rows.filter(x=>x.is_active).sort((a,b)=>a.sort_order-b.sort_order).slice(0,5);
 const slides=ads.length?ads:[['web','طراحی وب‌سایت'],['mobile','ساخت اپلیکیشن'],['business','نرم‌افزار مدیریتی']].map(([key,title])=>({title:'نواتیک • '+title,poster:'/assets/nova32_'+key+'.webp'}));
 const box=node('section',null,'home-promotions'),image=node('img'),title=node('strong'),caption=node('span');
 box.setAttribute('aria-label','تبلیغات و اطلاعیه‌ها');
 let index=0,paused=matchMedia('(prefers-reduced-motion: reduce)').matches,timer,start;
 const card=button('',()=>ads.length?navigate('service',{id:slides[index].target_game_id}):window.open('https://novatechsoft.com/','_blank','noopener,noreferrer'),'promotion-card');
 image.alt='';image.onerror=()=>{image.onerror=null;image.src='/assets/jahan_orbit.webp';};
 const art=add(node('span',null,'slide-art'),image);
 if(!ads.length)card.classList.add('nova-poster');
 card.append(art,add(node('div'),node('small','JAHAN NET'),title,caption));box.append(card);
 const dots=slides.map((slide,i)=>{const dot=button('',()=>show(i),'slide-dot');dot.setAttribute('aria-label','اسلاید '+(i+1));return dot;});
 const pause=button('',()=>{paused=!paused;show(index);},'slide-pause');
 function show(i){
  clearTimeout(timer);
  index=(i+slides.length)%slides.length;
  const ad=slides[index];
  image.src=ads.length?safeArtwork(ad):ad.poster;image.alt=ads.length?'':ad.title;title.textContent=ascii([ad.badge,ad.title].filter(Boolean).join(' · '));
  caption.textContent=ascii(ad.subtitle||'');caption.hidden=!caption.textContent;
  dots.forEach((dot,n)=>dot.setAttribute('aria-current',String(n===index)));
  pause.textContent=paused?'▶':'Ⅱ';pause.setAttribute('aria-label',paused?'پخش':'توقف');
  if(slides.length>1&&!paused)timer=setTimeout(()=>{
   if(box.isConnected)show(document.hidden||card.matches(':focus-visible')?index:index+1);
  },6000);
 }
 if(slides.length>1){
  box.append(add(node('div',null,'slide-controls'),dots,pause));
  card.ontouchstart=e=>{start=e.touches[0].clientX;};
  card.ontouchend=e=>{const dx=e.changedTouches[0].clientX-start;if(Math.abs(dx)>45){e.preventDefault();show(index+Math.sign(dx));}};
 }
 show(0);return box;
}
async function home(args={}){
 if(decisionOwner!==session.user.id){decisionOwner=session.user.id;decisionStart=Date.now();}
 const [wallets,featured,ads,notifications,hs]=await Promise.all([rows('wallets',{user_id:session.user.id},'id.asc'),catalogWindow('games',{is_active:'true'},args.cursor),catalogWindow('banners',{is_active:'true'}),rows('notifications',{user_id:session.user.id},'created_at.desc,id.asc',0,10),read('hawala/settings')]);
 const wallet=wallets[0],balance=referenceBalance(wallet,true);
 const games=featured.rows.filter(x=>!regionalService(x)&&x.is_active&&x.category?.is_active!==false)
  .sort((a,b)=>(a.home_order??1000)-(b.home_order??1000)||homeRank(a)-homeRank(b));
 const grid=node('div',null,'service-grid home-services');grid.setAttribute('aria-label','خدمات');
 for(const game of games){
  const tile=button(game.name,()=>navigate('service',{id:game.id}),'service-tile');
  const img=node('img');img.src=homeArt(game);img.alt='';
  img.onerror=()=>{img.onerror=null;img.src='/assets/jn_digital.webp';};tile.append(img);grid.append(tile);
 }
 const hawala=button('حواله',()=>navigate('hawala'),'service-tile');const img=node('img');img.src='/assets/jn_transfer.webp';img.alt='';hawala.append(img);grid.insertBefore(hawala,grid.children[10]||null);if(!hs.enabled)hawala.append(node('small','فعلاً غیرفعال','muted'));
 const banner=homePromotions(ads.rows);
 const domestic=games.find(x=>x.service_type==='mobile_recharge'&&x.id!=='svc_jn_intl'&&(!x.market_kind||x.market_kind==='recharge'&&x.dial_prefix==='+93'));
 const recharge=domestic?button('شارژ افغانستان',()=>navigate('service',{id:domestic.id,chosen:true}),'primary home-recharge'):null;
 balance.classList.add('home-wallet');
 const report=panel('',add(node('div',null,'home-report-title'),heading('گزارش مالی'),button('مشاهده همه',()=>navigate('finance'),'link')),balance);
 report.classList.add('home-report');
 const identity=button('',()=>navigate('identity'),'home-profile');identity.setAttribute('aria-label','مشاهده هویت حساب');
 identity.append(customerAvatar(),node('strong',profile.full_name||'حساب من'));
 function shortcut(label,route,icon){
  const b=button('',()=>navigate(route),'home-shortcut');b.setAttribute('aria-label',label);b.title=label;
  const img=node('img');img.src='/assets/'+icon;img.alt='';b.append(img);return b;
 }
 const alerts=shortcut('اعلان‌ها','notifications','ref_icon_bell.png');
 if(notifications.some(x=>!x.is_read)){alerts.append(node('span',null,'new-alert'));alerts.setAttribute('aria-label','اعلان‌های تازه');}
 const customerRow=add(node('div',null,'customer-identity'),identity,alerts,shortcut('افزایش موجودی','deposit','jn_wallet.webp'),shortcut('منو','menu','ref_icon_grid.png'));
 const credit=node('a','طراحی و توسعه توسط نواتیک ↗','contact');credit.href='https://novatechsoft.com/?utm_source=jahannet&utm_medium=web';credit.target='_blank';credit.rel='noopener noreferrer';
 return [customerRow,banner,report,recharge,grid,button('همهٔ خدمات',()=>navigate('services'),'link'),featured.next||args.cursor?catalogControls('home',args,featured.next):null,notifications.some(x=>!x.is_read)?button('اعلان‌های تازه',()=>navigate('notifications')):null,credit].filter(Boolean);
}
function regionalService(game){
 return ['internet','sms','voice'].includes(game.market_kind)||/^svc_jn_market_(ir|pk|tj|tr)_(internet|sms|voice)$/.test(game.id);
}
function operatorInCountry(provider,game){
 const prefix=/^prov_jn_country_(\d+)_/.exec(provider.id)?.[1];
 if(prefix)return '+'+prefix===game?.dial_prefix;
 return !game?.market_kind||game.dial_prefix==='+93'||!game.id.startsWith('svc_jn_market_');
}
async function services(args){
 const browsing=!args.q&&!args.service&&!args.provider&&!args.tab&&!args.products;
 const [baseCat,window]=await Promise.all([catalog(),browsing?catalogWindow('games',{is_active:'true',...(args.favorites?{ids:favorites().slice(0,100).join(',')||'no-favorites'}:{})},args.cursor):catalogWindow('catalog_products',{visible:'true',game_id:args.service,provider_id:args.provider,tab_group:args.tab,q:args.q,validity:args.validity},args.cursor)]);
 const cat={...baseCat},wrap=node('div'),all=browsing?[]:window.rows,games=(browsing?window.rows:cat.games).filter(g=>args.favorites||!regionalService(g));
 if(browsing)cat.categories=Array.from(new Map(games.filter(g=>g.category).map(g=>[g.category.id,g.category])).values());
 const filter=form([field('q','جستجوی بسته',args.q||'',{max:100}),field('service','خدمت',args.service||'',{options:[['','همه خدمات'],...games.map(g=>[g.id,g.name])]}),field('provider','اپراتور',args.provider||'',{options:[['','همه اپراتورها'],...cat.providers.filter(p=>p.is_active&&operatorInCountry(p)).map(p=>[p.id,p.persian_name])]}),field('tab','بخش',args.tab||'',{options:[['','همه'],['PACKAGES','بسته‌ها'],['VARIETY','گزینه‌های دیگر']]})],'نمایش',d=>navigate('services',d,false));wrap.append(panel('',filter));
 if(!args.q&&!args.service&&!args.provider&&!args.tab&&!args.products){for(const category of cat.categories.filter(x=>x.is_active)){const group=games.filter(g=>g.category_id===category.id);if(!group.length)continue;const tiles=node('div',null,'service-grid');for(const game of group){const tile=button(game.name,()=>navigate('service',{id:game.id}),'service-tile'),img=node('img');img.src=homeArt(game);img.alt='';tile.prepend(img);tiles.append(tile);}wrap.append(panel(category.title,tiles));}wrap.append(controls(button('همه بسته‌ها',()=>navigate('services',{products:'true'})),button('علاقه‌مندی‌ها',()=>navigate('services',{favorites:'true'})),button('حواله',()=>navigate('hawala'))));if(!games.length)wrap.append(empty());wrap.append(catalogControls('services',args,window.next));return wrap;}
 // The server searches parent service names and applies literal, case-insensitive filters before paging.
 const filtered=all;
 const grid=node('div',null,'catalog-grid');for(const p of filtered){const enabled=canOrderProduct(p,profile.currency);const card=recordCard(p.title,[p.subtitle,p.amount_label,p.validity_label].filter(Boolean).join(' · '));const img=node('img');img.src=homeArt(p);img.alt='';img.className='product-art';card.prepend(img);card.append(text(enabled?money(p[priceKey(profile.currency)],profile.currency):'قیمت و خرید فعلاً در دسترس نیست',enabled?'price':'muted'),button('جزئیات بسته',()=>navigate('product',{id:p.id})));grid.append(card);}
 add(wrap,filtered.length?grid:empty(),catalogControls('services',args,window.next),button('حواله',()=>navigate('hawala'),'link'));return wrap;
}
async function guestCatalog(args){
 const baseId=args.base||args.service||'',kind=({svc_jn_internet:'internet',svc_jn_sms:'sms',svc_jn_voice:'voice'})[baseId];
 const p=new URLSearchParams({kind:'product',q:args.q||'',service:args.country||args.service||''});
 if(!args.country&&!args.service)p.set('market','base');
 if(args.cursor){p.set('after_at',args.cursor.at);p.set('after_id',args.cursor.id);}
 const [window,services]=await Promise.all([read('storefront-page?'+p,{cache:true}),read('storefront-page?kind=service&market=base',{cache:true})]);
 const data=[...services.rows,...window.rows],wrap=node('div'),currency=args.currency||'AFN';
 if(globalThis.hasApproval?.())wrap.append(panel('در انتظار تأیید مدیر',text('تا تأیید حساب، فقط مشاهدهٔ خدمات و قیمت‌ها ممکن است.'),controls(button('بررسی وضعیت',()=>globalThis.pollApproval()),button('لغو ورود خودکار',()=>globalThis.stopApproval()))));
 else wrap.append(controls(button('ثبت نام',async()=>{await ensureIdentity();guest=false;display('register');})));
 const browse=form([field('q','جستجو',args.q||''),field('service','خدمت',baseId,{options:[['','همه خدمات'],...data.filter(x=>x.kind==='service').map(x=>[x.id,x.title])]}),field('currency','ارز نمایش',currency,{options:Object.entries(units).filter(([u])=>['AFN','USD','TOMAN'].includes(u))})],'نمایش',d=>navigate('services',{...d,country:d.service===baseId?args.country:''},false));
 wrap.append(browse);
 browse.elements.service.addEventListener('change',()=>browse.requestSubmit());
 if(kind){
  const menu=panel('انتخاب کشور'),countries=await read('storefront-page?kind=service&market='+kind,{cache:true});
  for(const g of countries.rows){
   const b=button(g.country_name||g.title,()=>navigate('services',{...args,cursor:null,country:g.id},false),args.country===g.id?'primary':'quiet');
   b.setAttribute('aria-pressed',String(args.country===g.id));menu.append(b);
  }
  wrap.append(menu);
  if(!args.country)return wrap;
 }
 const products=window.rows,grid=node('div',null,'catalog-grid');
 for(const p of products){const price=p[priceKey(currency)];const card=recordCard(p.title,p.description,text(price&&BigInt(price)>0n?money(price,currency):'قیمت تأییدشده در دسترس نیست','price'),globalThis.hasApproval?.()?text('خرید پس از تأیید حساب'):button('ورود برای خرید',()=>{display('login');guest=false;}));const img=node('img');img.src=homeArt(p);img.alt='';img.className='product-art';card.prepend(img);grid.append(card);}
 wrap.append(products.length?grid:empty(),catalogControls('services',args,window.next));return wrap;
}
async function productPage({id,phone:initialPhone,networkCode}){
 const [cat,wallets,page]=await Promise.all([catalog(),rows('wallets',{user_id:session.user.id},'id.asc'),catalogWindow('catalog_products',{id})]),p=page.rows.find(x=>x.id===id);if(!p)throw new Error('بسته در دسترس نیست.');
 const service=p.game,price=p[priceKey(profile.currency)],enabled=canOrderProduct(p,profile.currency);
 const sizeRow=p.amount_label?row('مقدار',p.amount_label):null;
 const priceRow=row('قیمت',enabled?money(price,profile.currency):'خرید بسته فعال نیست');
 const details=panel(p.title,p.subtitle?text(p.subtitle):null,p.description?text(p.description):null,
  sizeRow,p.validity_label?row('اعتبار',p.validity_label):null,priceRow);
 details.classList.add('checkout-sheet');
 const pending=getPending('purchase');
 if(pending){details.append(uncertainNotice(),button('بررسی سفارش‌ها',()=>navigate('orders')),button('پیگیری همان درخواست',async()=>{return approvePurchase(pending.path,pending.payload,pending.details);}));return details;}
 if(!enabled)return details;
 const draft=getPending('checkout')?.product===id?getPending('checkout'):null,generic=service.service_type==='mobile_recharge'&&!p.provider_id,telecom=['mobile_recharge','internet_package'].includes(service.service_type)||['svc_jn_sms','svc_jn_voice'].includes(service.id);
 const requireId=p.requires_player_id??service.requires_player_id;
 const foreign=Boolean(service.market_kind&&service.dial_prefix!=='+93');
 const recipientField=field('recipient',telecom?'شماره موبایل دریافت‌کننده'+(foreign?' ('+service.dial_prefix+')':''):requireId?'شناسه بازیکن یا مشتری':'شناسهٔ دریافت‌کننده',draft?.recipient||initialPhone||'',{required:true,min:5,max:128,dir:'ltr',type:telecom?'tel':'text'});
 const behalf=field('behalf','خرید برای شخص دیگر',Boolean(draft?.behalf),{type:'checkbox'});
 const customer=field('customer','نام مشتری نهایی',draft?.customer||'',{max:100,min:2});
 const nameInput=customer.querySelector('input');
 function updateCustomer(){
  const other=behalf.querySelector('input').checked;
  customer.hidden=!other;nameInput.disabled=!other;nameInput.required=other;
 }
 behalf.onchange=updateCustomer;updateCustomer();
 const fields=[row('نام حساب',profile.full_name||'—'),behalf,customer,recipientField];
 if(telecom&&requireId)fields.push(field('customerId','شناسه مشتری',draft?.customerId||'',{required:true,max:128,dir:'ltr'}));
 const active=cat.providers.filter(x=>x.is_active&&operatorInCountry(x,service));
 const badge=networkBadge(),phone=recipientField.querySelector('input');
 const network=field('network','شبکه دریافت‌کننده','',{options:[['','انتخاب شبکه'],...active.map(x=>[x.code,x.persian_name])]});
 const select=network.querySelector('select');
 const packageProvider=p.provider||cat.providers.find(x=>x.id===p.provider_id);
 if(telecom){
  fields.push(badge.el);if(generic)fields.push(network);
  const previous=draft?.network||networkCode;
  function detect(initial=false){
   const code=foreign?null:operatorCode(phone.value);
   if(generic){
    const op=active.find(x=>providerMatch(x,code||initial&&previous));
    select.value=op?.code||'';network.hidden=Boolean(code);
    badge.refresh(op,code?'این شبکه فعال نیست':'');
   }else{
    const wrong=code&&packageProvider&&!providerMatch(packageProvider,code);
    badge.refresh(wrong?null:packageProvider,wrong?'شماره با شبکهٔ این بسته همخوانی ندارد':'');
   }
  }
  phone.addEventListener('input',()=>detect());
  select.addEventListener('change',()=>badge.refresh(active.find(x=>x.code===select.value)));
  detect(true);
 }
 // Custom-amount credit uses the same server quote contract; all other products use their published price.
 if(service.service_type==='mobile_recharge'&&service.id!=='svc_jn_intl'&&(!service.market_kind||service.dial_prefix==='+93')){
  const customField=field('custom','شارژ دلخواه به افغانی (اختیاری)',draft?.custom||'',{inputMode:'decimal',dir:'ltr'});
  const amount=customField.querySelector('input');
  function showBasis(){
   const custom=Boolean(amount.value.trim());
   priceRow.querySelector('span').textContent=custom?'مبنای نرخ':'قیمت';
   if(sizeRow)sizeRow.querySelector('span').textContent=custom?'مقدار پایه':'مقدار';
  }
  amount.addEventListener('input',showBasis);showBasis();fields.push(customField);
 }
 fields.push(field('notes','توضیحات (اختیاری)',draft?.notes||'',{multiline:true,max:500}));
 const f=form(fields,'مرور سفارش',async data=>{
 const customerId=telecom&&requireId?data.customerId?.trim():'';
 if(telecom&&requireId&&(!customerId||[...customerId].length>128||/[\p{Cc}\u2028-\u202e\u2066-\u2069]/u.test(data.customerId)))throw new Error('شناسه مشتری را در یک سطر وارد کنید.');
 if(telecom&&/^\s*شناسه مشتری:/mu.test(data.notes))throw new Error('شناسه مشتری را در توضیحات ننویسید.');
 const finalCustomer=data.behalf?data.customer?.trim():'';
 if(data.behalf&&(!finalCustomer||[...finalCustomer].length<2||[...finalCustomer].length>100||!/\p{L}/u.test(finalCustomer)||/[\p{Cc}\u2028-\u202e\u2066-\u2069]/u.test(finalCustomer)))throw new Error('نام مشتری نهایی را درست وارد کنید.');
 const custom=data.custom?.trim()?minor(data.custom,'AFN'):null;
 let quoted=custom||String(price);
 if(custom&&profile.currency!=='AFN'){
  const rate=await rpc('afghan_recharge_rate',{p_product_id:p.id,p_currency:profile.currency});
  const base=BigInt(rate.base),debit=(BigInt(custom)*BigInt(rate.quote)*2n+base)/(base*2n);
  if(debit<=0n)throw new Error('مبلغ شارژ برای تبدیل کافی نیست.');
  quoted=String(debit);
 }

 let raw=ascii(data.recipient).replace(/[\s()-]/g,'');
 if(foreign){
  if(raw.startsWith('00'))raw='+'+raw.slice(2);
  if(!raw.startsWith('+'))raw=service.dial_prefix+(raw.length===service.national_length?raw:raw.replace(/^0/,''));
  if(!raw.startsWith(service.dial_prefix)||!/^\+[1-9]\d+$/.test(raw)||raw.length!==service.dial_prefix.length+service.national_length)throw new Error('شماره را مطابق پیش‌شماره کشور وارد کنید.');
 }
 const recipient=foreign?raw:telecom?afghanPhone(data.recipient):ascii(data.recipient).trim(),inferred=telecom&&!foreign?operatorCode(recipient):null,provider=generic?active.find(x=>x.code===data.network):packageProvider,selectedNetwork=provider?.code;
 if(generic&&!provider?.is_active)throw new Error('شبکه دریافت‌کننده را انتخاب کنید.');
 if(inferred&&selectedNetwork&&!providerMatch(provider,inferred))throw new Error('شماره با شبکه بسته مطابقت ندارد.');
 if(!telecom&&(recipient.length<5||recipient.length>128||/[\u0000-\u001f]/.test(recipient)))throw new Error('شناسهٔ دریافت‌کننده معتبر نیست.');
 if(!wallets[0]||BigInt(wallets[0].balance_minor)<BigInt(quoted)){await savePending('checkout',{product:id,...data});openDialog('موجودی کافی نیست',text('برای ادامه خرید، کیف پول را شارژ کنید.'),button('شارژ و بازگشت به خرید',()=>{closeDialog();return navigate('deposit');}));return;}
 const notes=[generic?'شبکه: '+selectedNetwork:'',data.notes.trim(),customerId?'شناسه مشتری: '+customerId:''].filter(Boolean).join('\n');
 if([...notes].length>2000)throw new Error('توضیحات را کوتاه‌تر کنید.');
 const payload={...(finalCustomer?{final_customer:finalCustomer}:{}),p_product_id:p.id,p_recipient_id:recipient,p_notes:notes,p_idempotency_key:(custom?'afn3:':'')+crypto.randomUUID(),p_expected_currency:profile.currency,p_expected_price_minor:quoted,p_custom_amount_minor:custom};
 await approvePurchase(custom&&profile.currency!=='AFN'?'rpc/place_afghan_recharge_v3':'rpc/place_order_quoted_v2',payload,
 {customerId,network:provider?.persian_name||selectedNetwork,code:selectedNetwork,logo:provider?.logo_key,product:[p.title,p.validity_label].filter(Boolean).join(' · '),amount:custom?money(custom,'AFN'):p.amount_label});
 });details.append(f);return details;
}
async function walletPage(){
 const [wallets,deposits,ledger]=await Promise.all([rows('wallets',{user_id:session.user.id},'id.asc'),rows('deposit_requests',{user_id:session.user.id}),rows('ledger_transactions',{user_id:session.user.id},'created_at.desc,id.asc',0,10)]);
 const w=wallets[0],balance=referenceBalance(w,false);
 return [balance,...(getPending('checkout')?[button('بازگشت به خرید ذخیره‌شده',()=>navigate('product',{id:getPending('checkout').product}))]:[]),listPanel('درخواست‌های افزایش موجودی',deposits,d=>recordCard(money(d.amount_minor,d.currency),d.payment_reference,status(d.status),row('مشتری',d.user_name||'ثبت نشده'),text(d.admin_note),text(date(d.created_at),'muted'),receiptButton('رسید درخواست شارژ',[['نوع خدمات','افزایش موجودی'],['شناسه',d.id],['مشتری',d.user_name||'ثبت نشده'],['مرجع',d.payment_reference],['مبلغ',money(d.amount_minor,d.currency)],['وضعیت',statuses[d.status]||d.status],['تاریخ',date(d.created_at)]]))),listPanel('آخرین تراکنش‌ها',ledger,ledgerCard)];
}
function receiptButton(title,fields){
 const download=button('دانلود عکس رسید',async()=>{
  const owner=session?.user.id,epoch=generation;
  const {makeReceipt,receiptPdf}=await import('./receipt.mjs');
  const {canvas,id}=await makeReceipt(title,fields);
  if(owner!==session?.user.id||epoch!==generation)return;
  canvas.className='receipt-paper';canvas.setAttribute('role','img');
  canvas.setAttribute('aria-label',[title,...fields.map(([k,v])=>k+' '+(v??''))].join('، '));
  const name='JahanNet-'+(id.replace(/[^a-zA-Z0-9_-]/g,'').slice(0,64)||Date.now());
  const png=await new Promise(resolve=>canvas.toBlob(resolve,'image/png'));
  if(!png)throw Error('آماده‌سازی تصویر رسید انجام نشد.');
  if(owner!==session?.user.id||epoch!==generation)return;
  const file=new File([png],name+'.png',{type:'image/png'});
  const notice=text('','muted');
  function save(blob){
   const link=document.createElement('a'),url=URL.createObjectURL(blob);
   link.href=url;link.download=blob.name;document.body.append(link);link.click();link.remove();
   setTimeout(()=>URL.revokeObjectURL(url),60000);
  }
  save(file);
  const downloadPdf=()=>save(new File([receiptPdf(canvas)],name+'.pdf',{type:'application/pdf'}));
  const share=button('اشتراک‌گذاری',async()=>{
   if(!navigator.canShare?.({files:[file]})){notice.textContent='اشتراک فایل در این مرورگر پشتیبانی نمی‌شود. عکس رسید را دانلود و ارسال کنید.';return;}
   try{await navigator.share({title,files:[file]});}catch(e){if(e.name!=='AbortError')notice.textContent='اشتراک فایل انجام نشد.';}
  });
  const copy=id?button('کپی شناسه',async()=>{try{await navigator.clipboard.writeText(id);notice.textContent='شناسه کپی شد.';}catch{notice.textContent=id;}}):null;
  openDialog('رسید جهان نت',canvas,controls(button('ذخیرهٔ دوبارهٔ عکس',()=>save(file),'primary'),share,button('دانلود PDF',downloadPdf),copy),notice);
 },'primary receipt-download');
 const icon=node('span',null,'receipt-arrow');icon.setAttribute('aria-hidden','true');download.prepend(icon);
 return download;
}
function copyRecipient(value){
 return button('کپی شماره یا شناسه',async()=>{
  try{await navigator.clipboard.writeText(value);openDialog('کپی شد',text('شماره یا شناسهٔ دریافت‌کننده کپی شد.'));}
  catch{openDialog('کپی دستی',text(value));}
 });
}
function correctOrder(x,operation){
 const editing=operation==='edit',title=editing?'ویرایش سفارش':'لغو و استرداد وجه';
 const fields=editing?[field('recipient','شماره یا شناسه',x.recipient_id,{required:true,max:128,dir:'ltr'}),
  field('price','مبلغ به '+units[x.currency],money(x.price_minor,x.currency).split(' ')[0],{required:true,inputMode:'decimal'}),
  field('notes','توضیحات',x.notes||'',{multiline:true,max:2000})]:[];
 fields.push(field('reason','دلیل تغییر','',{required:true,max:500}));
 openDialog(title,form(fields,'بررسی تغییر',d=>{
  const price=editing?minor(d.price,x.currency):null;
  const recipient=editing?(d.recipient.trim()===x.recipient_id?x.recipient_id:['internet_package','mobile_recharge'].includes(x.service_type)?afghanPhone(d.recipient):d.recipient.trim()):null;
  const args={p_order_id:x.id,p_operation:operation,p_expected_updated:x.updated_at,p_price_minor:price,p_recipient:recipient,
   p_notes:editing?d.notes:null,p_reason:d.reason.trim(),p_key:crypto.randomUUID()};
  confirmAction(title,x.order_number+' · '+(recipient||x.recipient_id)+' · تغییر کیف پول '+money(BigInt(x.price_minor)-BigInt(price||0),x.currency)+' · '+d.reason,async()=>{
   await pendingMutation('change-'+x.id,x.status==='completed'?'rpc/jahan_completed_order_change':'rpc/jahan_open_order_change',args);
   await navigate('order',{id:x.id},false);
  });
 }));
}
function saleRates(){
 const opts={options:['AFN','USD','TOMAN'].map(k=>[k,units[k]])};
 openDialog('نرخ فروش ارزها',form([field('src','ارز اصلی','TOMAN',opts),field('dst','ارز مشتری','AFN',opts),
 field('adopt','قیمت دستی افغانی بسته‌های دارای مبنای مستقل تومان را هم جایگزین کن',false,{type:'checkbox'}),
 field('base','مبلغ مبنا','',{required:true}),field('quote','معادل به ارز مشتری','',{required:true})],'بررسی قیمت‌ها',async d=>{
  if(d.src===d.dst)throw new Error('دو ارز متفاوت انتخاب کنید.');
  const p={p_source:d.src,p_target:d.dst,p_base:minor(d.base,d.src),p_quote:minor(d.quote,d.dst),p_preview:''};
  if(Object.hasOwn(d,'adopt')&&(d.src!=='TOMAN'||d.dst!=='AFN'))throw new Error('جایگزینی قیمت دستی فقط از تومان به افغانی مجاز است.');
  const operation=Object.hasOwn(d,'adopt')?'admin_toman_sale_rate':'admin_catalog_sale_rate';
  const preview=await rpc(operation,p);
  if(!preview?.preview||!Array.isArray(preview.items))throw new Error('پیش‌نمایش معتبر نیست.');
  openDialog('بازبینی نرخ فروش',preview.previous?text('نرخ قبلی '+money(preview.previous[0],d.src)+' = '+money(preview.previous[1],d.dst)):text('نرخ قبلی ثبت نشده است'),text(money(p.p_base,d.src)+' = '+money(p.p_quote,d.dst)),
   text('نرخ برای '+preview.items.length+' بسته و بسته‌های فعال تک‌قیمتی جدید اعمال می‌شود. '+(Object.hasOwn(d,'adopt')?'قیمت دستی افغانی ردیف‌های زیر جایگزین می‌شود.':'قیمت‌های دستی حفظ می‌شوند.')),
   ...preview.items.map(x=>row(x.title+' · قبلی '+money(x.old,d.dst),money(x.from,d.src)+' = '+money(x.to,d.dst))),
   button('تأیید و اعمال نرخ',async()=>{
    const applied=await rpc(operation,{...p,p_preview:preview.preview});
    if(applied?.applied!==preview.preview)throw new Error('نتیجه تأیید نشد. قیمت‌ها را دوباره بررسی کنید.');
    closeDialog();await navigate('catalog',{table:'products'},false);
   },'primary'));
 }));
}
function ledgerCard(x){
 const credit=x.direction==='credit',direction=credit?'واریز':'برداشت';
 const signed=(credit?'+':'−')+money(x.amount_minor,x.currency);
 return recordCard(signed,x.description,node('span',direction,'status '+(credit?'ledger-credit':'ledger-debit')),row('مانده پس از عملیات',money(x.balance_after_minor,x.currency)),row('مرجع',x.reference_id),text(date(x.created_at),'muted'),receiptButton('رسید تراکنش',[['شناسه',x.id],['مرجع',x.reference_id],[x.direction==='credit'?'واریز':'برداشت',money(x.amount_minor,x.currency)],['مانده بعد',money(x.balance_after_minor,x.currency)],['تاریخ',date(x.created_at)]]));}
function kabulDay(time){return new Date(time+270*60000).toISOString().slice(0,10);}
function reportWindow(from,until){
 const start=Date.parse(from+'T00:00:00+04:30'),end=Date.parse(until+'T00:00:00+04:30');
 if(!Number.isFinite(start)||!Number.isFinite(end)||start>end||kabulDay(start)!==from||kabulDay(end)!==until)throw Error('بازهٔ تاریخ درست نیست.');
 return new URLSearchParams({from:new Date(start).toISOString(),until:new Date(end+86400000).toISOString()});
}
async function financePage(args){
 const now=Date.now(),offset=Number(args.offset)||0;
 const from=args.from||kabulDay(now-29*86400000),until=args.until||kabulDay(now);
 const period=reportWindow(from,until);
 const [summary,entries]=await Promise.all([
  read('ledger-summary?'+period),
  read(query('ledger_transactions',{user_id:session.user.id},'created_at.desc,id.asc',offset)+'&'+period)
 ]);
 const selected={from,until};
 const inputs=form([field('from','از تاریخ',from,{type:'date',required:true}),field('until','تا پایان تاریخ',until,{type:'date',required:true})],'نمایش گزارش',d=>{
  reportWindow(d.from,d.until);return navigate('finance',d,false);
 });
 inputs.classList.add('report-dates');
 const filters=panel('بازهٔ گزارش به وقت کابل',inputs);
 const grid=node('div',null,'report-totals');
 for(const item of summary){
  const card=panel(units[item.currency]||item.currency,row('جمع واریز',money(item.credit,item.currency)),row('جمع برداشت',money(item.debit,item.currency)),row('تعداد تراکنش',item.count));
  grid.append(card);
 }
 return [filters,grid,listPanel('تراکنش‌های همین بازه',entries,ledgerCard),paging('finance',selected,offset,entries.length)];
}
async function ledgerPage(args){
 const offset=Number(args.offset)||0,p=new URLSearchParams();
 if(args.q)p.set('q',ascii(args.q).trim());if(args.recipient)p.set('recipient',ascii(args.recipient).trim());
 if(args.from)p.set('from',new Date(args.from+'T00:00:00+04:30').toISOString());
 if(args.until)p.set('until',new Date(new Date(args.until+'T00:00:00+04:30').getTime()+86400000).toISOString());
 const data=await read(query('ledger_transactions',{user_id:session.user.id},'created_at.desc,id.asc',offset)+'&'+p);
 return [panel('فیلتر تاریخچه',form([field('from','از تاریخ',args.from||'',{type:'date'}),field('until','تا پایان تاریخ',args.until||'',{type:'date'}),field('recipient','شماره دریافت‌کننده',args.recipient||'',{type:'tel',dir:'ltr'}),field('q','مرجع، توضیحات یا مبلغ',args.q||'',{max:100})],'جستجو',d=>navigate('ledger',{...d,offset:0},false))),listPanel('تراکنش‌های حساب',data,ledgerCard),paging('ledger',args,offset,data.length)];
}
async function depositPage(){
 const [methods,settings]=await Promise.all([rows('payment_methods',{currency:profile.currency,is_active:'true'},'sort_order.asc,id.asc'),rows('app_settings',{id:'global'},'id.asc')]),s=settings[0]||{};
 if(!methods.length)return panel('افزایش موجودی',text('روش پرداخت فعال برای ارز حساب شما وجود ندارد.'),text(s.payment_instructions,'muted'));
 const wrap=panel('درخواست افزایش موجودی',row('نام مشتری',profile.full_name),text('رسید بانکی پس از بررسی مدیر تأیید می‌شود.','muted')),selection=field('method','روش پرداخت',methods[0].id,{options:methods.map(m=>[m.id,m.name])}),methodInfo=node('div'),receipt={file:null,path:null};
 async function showMethod(){const m=methods.find(x=>x.id===selection.querySelector('select').value);methodInfo.replaceChildren(row('صاحب حساب',m.account_holder),row('شماره حساب',m.account_number),text(m.instructions));if(m.image_path)methodInfo.append(button('مشاهده تصویر روش پرداخت',()=>download('files/netplus-payment-media/'+m.image_path,'payment-method')));}
 selection.querySelector('select').onchange=()=>action(showMethod);await showMethod();
 const pending=getPending('deposit');
 if(pending){wrap.append(uncertainNotice(),button('پیگیری همان درخواست',async()=>{await pendingMutation('deposit',pending.path,pending.payload);await navigate('wallet');}),button('مشاهده درخواست‌ها',()=>navigate('wallet')));return wrap;}
 const fields=[selection,methodInfo,field('amount','مبلغ — '+units[profile.currency],'',{required:true,dir:'ltr',inputMode:'decimal'}),field('reference','شماره یا مرجع پرداخت','',{required:true,max:120}),field('notes','توضیحات','',{multiline:true,max:500})];
 if(s.receipt_upload_enabled)fields.push(picker(async file=>{receipt.file=file;receipt.path=null;},false));
 const f=form(fields,'مرور درخواست',async d=>{
 const m=methods.find(x=>x.id===d.method),amount=minor(d.amount,profile.currency),id=crypto.randomUUID();
 await confirmAction('ثبت درخواست شارژ',money(amount,profile.currency)+' · '+m.name+' · '+d.reference,async()=>{
 if(receipt.file&&!receipt.path){const ext={'image/jpeg':'jpg','image/png':'png','image/webp':'webp'}[receipt.file.type];receipt.path=session.user.id+'/'+id+'.'+ext;await rawFile('files/receipts/'+receipt.path,{method:'POST',file:receipt.file});}
 const payload={p_id:id,p_payment_method_id:m.id,p_expected_method_revision:m.revision,p_amount_minor:amount,p_payment_reference:d.reference.trim(),p_notes:d.notes.trim(),p_receipt_path:receipt.path};
 await pendingMutation('deposit','rpc/submit_deposit_request_v2',payload);await navigate('wallet');tell('درخواست شارژ ثبت شد و در انتظار بررسی مدیر است.');
 });
 });wrap.append(f);return wrap;
}
async function ordersPage(args,admin=false){
 const offset=Number(args.offset)||0,filter=admin?{}:{user_id:session.user.id};if(args.status)filter.status=args.status;
 const data=await read(query('orders',filter,'created_at.desc,id.asc',offset)+(args.q?'&q='+encodeURIComponent(args.q):'')),visible=data;
 return [panel('',admin?controls(button('در انتظار اجرا',()=>navigate('adminOrders',{status:'pending'},false)),button('در حال اجرا',()=>navigate('adminOrders',{status:'processing'},false)),button('همهٔ سفارش‌ها',()=>navigate('adminOrders',{},false))):null,searchFilter(admin?'adminOrders':'orders',args)),listPanel('سفارش‌ها',visible,x=>recordCard(x.product_title,x.order_number,status(x.status),row('مشتری',customerName(x.receipt)),x.receipt?.sender?row('ثبت‌کننده',x.receipt.sender):null,x.receipt?.network?row('شبکه',x.receipt.network):null,row('مبلغ',money(x.price_minor,x.currency)),row('دریافت‌کننده',x.recipient_id),admin?copyRecipient(x.recipient_id):null,text(date(x.created_at),'muted'),button('جزئیات',()=>navigate('order',{id:x.id})))),paging(admin?'adminOrders':'orders',args,offset,data.length)];
}
async function orderPage({id}){
 const data=await rows('orders',{id}),x=data[0];if(!x)throw new Error('سفارش یافت نشد.');const [hist,execution]=await Promise.all([rows('order_status_history',{order_id:id},'created_at.asc,id.asc'),isAdmin()?rpc('jahan_order_execution',{p_order_id:id,p_action:'read',p_note:''}):null]);
 const p=panel(x.product_title,status(x.status),row('شماره سفارش',x.order_number),row('دریافت‌کننده',x.recipient_id),row('مبلغ',money(x.price_minor,x.currency)),x.notes&&text(x.notes),x.rejection_reason&&text(x.rejection_reason),text(date(x.created_at),'muted'));
 const info=await read('receipts/'+id),sim=x.service_type==='mobile_recharge';
 const face=info.face?(info.unit==='AFN'?money(info.face,info.unit):info.face+' '+info.unit):'مبلغ واقعی نامعلوم';
 p.append(row('مشتری',customerName(info)),row('ثبت‌کننده',info.sender||'ثبت نشده'));
 if(info.network)p.append(row('شبکه',info.network));
 if(sim&&face!==money(x.price_minor,x.currency))p.append(row('مبلغ شارژ',face));
 if(info.rate)p.append(row('نرخ ثبت‌شده',money(info.rate.base,info.rate.source||'AFN')+' = '+money(info.rate.quote,x.currency)));
 p.append(receiptButton('رسید سفارش',[['شماره',x.order_number],['نوع خدمات',({mobile_recharge:'شارژ موبایل',game_topup:'شارژ بازی',internet_package:'بسته مخابراتی',other_service:'سایر خدمات'})[x.service_type]||x.product_title],['مشتری',customerName(info)],['ثبت‌کننده',info.sender||'ثبت نشده'],['شبکه',info.network||'—'],...(!sim&&info.rate?[['نرخ تبادله',money(info.rate.base,info.rate.source||'AFN')+' = '+money(info.rate.quote,x.currency)]]:[]),['محصول',sim?x.product_title:x.package_label],['دریافت‌کننده',x.recipient_id],...(sim?[['مبلغ شارژ',face]]:[['مبلغ سفارش',money(x.price_minor,x.currency)]]),['وضعیت',statuses[x.status]||x.status],['تاریخ',date(x.created_at)]],info.logo,info.code));
 if(isAdmin()){
  p.append(copyRecipient(x.recipient_id));
  const pending=getPending('change-'+id);
  if(pending)p.append(button('پیگیری اصلاح قبلی',async()=>{await pendingMutation('change-'+id,pending.path,pending.payload);await navigate('order',{id},false);}));
  else if(x.status==='completed'||(['pending','processing'].includes(x.status)&&execution?.mine&&!execution?.uncertain)){
   p.append(button('ویرایش سفارش',()=>correctOrder(x,'edit')));
   if(x.status==='completed')p.append(button('لغو و برگشت وجه',()=>correctOrder(x,'cancel')));
  }
 }
 if(isAdmin()&&!['completed','cancelled'].includes(x.status)){
 const note=field('note','مرجع انجام خدمت یا دلیل لغو','',{required:true,max:500,multiline:true}),mine=execution?.manager===session.user.id,uncertain=execution?.uncertain===true||execution?.state==='uncertain';
 const submitExecution=async actionName=>{await rpc('jahan_order_execution',{p_order_id:id,p_action:actionName,p_note:note.querySelector('textarea').value.trim()});await navigate('order',{id},false);};
 if(!execution?.manager){
  p.append(button('شروع انجام سفارش',()=>submitExecution('claim'),'primary'),text('برای ویرایش یا برگشت وجه، ابتدا انجام سفارش را شروع کنید.','muted'));
 }else if(!mine){
  p.append(text('این سفارش در دست بررسی مدیر دیگری است.'));
 }else if(uncertain){
  p.append(text('نتیجهٔ تحویل نامعلوم است. دوباره ارسال نکنید.'),note,button('ثبت نتیجهٔ بررسی',()=>submitExecution('resolved')));
 }else{
  const finish=cancel=>{
   const value=note.querySelector('textarea').value.trim();
   if(!value)throw new Error(cancel?'دلیل لغو را بنویسید.':'مرجع انجام خدمت را بنویسید.');
   return confirmAction(cancel?'لغو و برگشت وجه':'تأیید تحویل',x.order_number+' · '+x.recipient_id+' · '+money(x.price_minor,x.currency)+' · '+value,async()=>{
    await rpc('admin_update_order_status',{p_order_id:id,p_new_status:cancel?'cancelled':'completed',p_note:value});
    await navigate('order',{id},false);
   });
  };
  p.append(note,controls(button('تکمیل سفارش',()=>finish(false),'primary'),button('لغو و برگشت وجه',()=>finish(true),'danger')),
   button('نتیجهٔ تحویل نامعلوم است',()=>submitExecution('uncertain')));
 }
 }
 if(isAdmin()&&x.status==='completed'){
  const extra=node('details');extra.append(node('summary','گزینه‌های مالی'));
  let loading=false;
  extra.ontoggle=async()=>{if(!extra.open||loading||extra.children.length>1)return;
   loading=true;try{const editors=await Promise.all([fulfillmentCostEditor(x),costEditor({order:id,currency:x.currency})]);
   if(extra.isConnected&&isAdmin())add(extra,...editors);}catch{tell('اطلاعات مالی دریافت نشد. دوباره تلاش کنید.',true);}finally{loading=false;}};
  p.append(extra);
 }
 const timeline=node('details');timeline.append(node('summary','تاریخچه سفارش'),listPanel('',hist,h=>recordCard(statuses[h.to_status]||h.to_status,h.note,text(date(h.created_at),'muted'))));p.append(timeline);return p;
}
async function notificationsPage(args){
 const data=await rows('notifications',{user_id:session.user.id},'created_at.desc,id.asc',Number(args.offset)||0),wrap=node('div');
 wrap.append(button('علامت‌گذاری همه به‌عنوان خوانده‌شده',async()=>{await mutate('data/notifications?user_id='+encodeURIComponent(session.user.id),{is_read:true},'PATCH');await navigate('notifications',{},false);}),listPanel('اعلان‌ها',data,x=>recordCard(x.title,x.body,text(date(x.created_at),'muted'),!x.is_read?button('خوانده شد',async()=>{await mutate('data/notifications?id='+encodeURIComponent(x.id),{is_read:true},'PATCH');await navigate('notifications',args,false);}):null)),paging('notifications',args,Number(args.offset)||0,data.length));return wrap;
}
function profilePage(){
 const link=node('a','طراحی و توسعه توسط نواتیک · درخواست مشاوره');link.href='https://novatechsoft.com/contact?utm_source=jahannet&utm_medium=web';link.target='_blank';link.rel='noopener noreferrer';
 return panel('حساب کاربری',link,button('دریافت نسخهٔ اندروید ۲٫۵٫۱۳',()=>download('android/update','JahanNet-2.5.13-v38-release.apk')),row('شناسه',profile.id),row('ارز حساب',units[profile.currency]),row('ایمیل',profile.email||'—'),text('شماره تماس اختیاری برای پیگیری سفارش است و شماره ورود حساب را تغییر نمی‌دهد.','muted'),controls(button('هویت حساب',()=>navigate('identity')),button('تغییر رمز عبور',()=>navigate('customerPassword')),button('زبان و اعلان‌ها',()=>navigate('preferences'))),form([field('full_name','نام کامل',profile.full_name,{required:true,min:2,max:100}),field('phone','شماره تماس',profile.phone,{type:'tel',max:20,dir:'ltr'})],'ذخیره مشخصات',async d=>{const saved=await mutate('data/profiles?id='+encodeURIComponent(profile.id),{full_name:d.full_name.trim(),phone:d.phone.trim()?afghanPhone(d.phone):''},'PATCH');profile=Array.isArray(saved)?saved[0]:saved;await navigate('profile',{},false);tell('مشخصات ذخیره شد.');}));
}
async function supportPage(){const data=await rows('app_settings',{id:'global'},'id.asc'),s=data[0]||{};return panel('پشتیبانی',row('شماره تماس',s.support_phone||'—'),row('تلگرام',s.support_telegram||'—'),row('ایمیل',s.support_email||'—'),text(s.payment_instructions||''));}
function menuPage(){const p=panel('منو');for(const key of ['home','profile','wallet','finance','ledger','orders','hawala','hawalaList','notifications','services','support','network'])p.append(button(labels[key],()=>navigate(key),'menu-link'));p.append(button('خروج از حساب',signedOut,'danger'));return p;}
function currencyPage(){return panel('انتخاب ارز حساب',text('انتخاب ارز حساب پس از تأیید سرور ثبت می‌شود.'),form([field('currency','ارز','AFN',{options:Object.entries(units).filter(([u])=>['AFN','USD','TOMAN'].includes(u))})],'تأیید ارز',async d=>{await rpc('select_initial_currency',{p_currency:d.currency});profile=(await rows('profiles',{id:session.user.id},'id.asc'))[0];await window.startPortal();}));}
function recover(){openDialog('کمک به حساب',text('کد تأییدشده را از مسئول پشتیبانی دریافت کنید.'),form([field('code','کد دعوت یا بازیابی','',{required:true,min:64,max:64,dir:'ltr'}),field('password','رمز شخصی جدید','',{type:'password',required:true,min:12}),field('confirmation','تکرار رمز','',{type:'password',required:true,min:12})],'تأیید',async d=>{if(d.password!==d.confirmation)throw new Error('رمز و تکرار آن یکسان نیستند.');await request('assistance',{action:'redeem',code:d.code.trim(),password:d.password});closeDialog();display('login');tell('حساب آماده ورود است.');}));}
async function hawalaForm(){
 const settings=await read('hawala/settings'),wrap=panel('درخواست حواله',text('رسید توسط مدیر بررسی می‌شود؛ ثبت درخواست یا رسید، تأیید پرداخت نیست.','muted')),contacts=controls();
 if(settings.whatsapp){const a=node('a','WhatsApp','contact whatsapp');a.href=contactLink('whatsapp',settings.whatsapp);a.target='_blank';a.rel='noopener noreferrer';const svg=document.createElementNS('http://www.w3.org/2000/svg','svg');svg.setAttribute('viewBox','0 0 24 24');svg.setAttribute('aria-hidden','true');const path=document.createElementNS('http://www.w3.org/2000/svg','path');path.setAttribute('fill','currentColor');path.setAttribute('d','M20.5 3.5A11.9 11.9 0 0 0 12 0C5.4 0 0 5.4 0 12c0 2.1.6 4.2 1.6 6L0 24l6.2-1.6c1.8 1 3.8 1.5 5.8 1.5 6.6 0 12-5.4 12-12 0-3.2-1.2-6.2-3.5-8.4ZM12 21.9c-1.8 0-3.5-.5-5-1.3l-.4-.2-3.7 1 1-3.6-.3-.4A9.9 9.9 0 1 1 12 21.9Zm5.4-7.4c-.3-.2-1.8-.9-2.1-1-.3-.1-.5-.2-.7.2-.2.3-.8 1-.9 1.2-.2.2-.3.2-.6.1-.3-.2-1.3-.5-2.4-1.5-.9-.8-1.5-1.8-1.7-2.1-.2-.3 0-.5.1-.6l.5-.6.3-.5c.1-.2 0-.4 0-.6L9 6.9c-.2-.5-.5-.5-.7-.5h-.6c-.2 0-.6.1-.9.4-.3.3-1.1 1.1-1.1 2.6s1.1 3 1.3 3.2c.2.2 2.2 3.4 5.3 4.8.7.3 1.3.5 1.8.6.7.2 1.4.2 1.9.1.6-.1 1.8-.7 2-1.4.3-.7.3-1.3.2-1.4-.1-.2-.3-.3-.6-.4Z');svg.append(path);a.prepend(svg);contacts.append(a);}
 if(settings.imo){const imo=button('IMO',()=>openDialog('ارتباط با مسئول حواله',text('در برنامه IMO شماره زیر را جستجو کنید. اگر برنامه نصب نیست، از تماس تلفنی استفاده کنید.'),row('شماره IMO',settings.imo),button('کاپی شماره',async()=>{await navigator.clipboard.writeText(settings.imo);tell('شماره کاپی شد.');}),Object.assign(node('a','تماس تلفنی','contact'),{href:contactLink('imo',settings.imo)})));const img=node('img');img.src='/assets/af_imo.png';img.alt='IMO';imo.prepend(img);contacts.append(imo);}
 wrap.append(contacts);if(!settings.enabled){wrap.append(text('خدمت حواله فعلاً غیرفعال است.'),button('درخواست‌های من',()=>navigate('hawalaList')));return wrap;}
 const pending=getPending('hawala');if(pending){wrap.append(uncertainNotice(),button('پیگیری همان درخواست',async()=>{const out=await pendingMutation('hawala',pending.path,pending.payload);await navigate('hawalaDetail',{id:out.id});}),button('بررسی حواله‌های من',()=>navigate('hawalaList')));return wrap;}
 let receipt=null,file=null;
 const fields=[field('sender_name','نام فرستنده',profile.full_name,{required:true,max:100}),field('sender_phone','شماره تماس فرستنده',profile.phone,{required:true,max:20,type:'tel',dir:'ltr'}),field('recipient_name','نام گیرنده','',{required:true,max:100}),field('recipient_phone','شماره تماس گیرنده','',{required:true,max:20,type:'tel',dir:'ltr'}),field('destination_country','کشور مقصد','',{required:true,max:80}),field('destination_city','شهر مقصد','',{required:true,max:80}),field('amount','مبلغ حواله','',{required:true,inputMode:'decimal',dir:'ltr'}),field('currency','نوع ارز',profile.currency||'AFN',{options:Object.entries(units)}),field('description','توضیحات','',{multiline:true,max:2000})];
 fields.push(picker(async next=>{if(receipt){await rawFile('hawala/receipts/'+receipt.id,{method:'DELETE'});receipt=null;}file=next;}));
 const f=form(fields,'مرور و ارسال درخواست حواله',async d=>{
 if(!file)throw new Error('رسید بانکی را انتخاب کنید.');
 await confirmAction('ارسال درخواست حواله',ascii(d.amount)+' '+units[d.currency]+' · '+d.sender_name+' ← '+d.recipient_name+' · '+d.destination_city,async()=>{
 if(!receipt)receipt=await rawFile('hawala/receipts',{method:'POST',file});
 const payload={key:crypto.randomUUID(),payload:hawalaPayload(d,receipt.id)};const out=await pendingMutation('hawala','hawala',payload);file=null;receipt=null;await navigate('hawalaDetail',{id:out.id});tell('درخواست حواله ثبت شد و در انتظار بررسی است.');
 });
 });wrap.append(f,button('درخواست‌های من',()=>navigate('hawalaList'),'link'));return wrap;
}
async function hawalaList(args,admin=false){
 const params=new URLSearchParams({offset:String(Number(args.offset)||0)});for(const k of ['status','currency','q'])if(args[k])params.set(k,args[k]);
 const data=await read('hawala?'+params),wrap=node('div');wrap.append(controls(!admin?button('درخواست حواله',()=>navigate('hawala'),'primary'):button('تنظیمات حواله',()=>navigate('hawalaSettings'))),panel('',searchFilter(admin?'adminHawala':'hawalaList',args,{hawala:true})),listPanel(admin?'درخواست‌های حواله':'حواله‌های من',data,x=>recordCard(x.recipient_name,x.destination_country+' · '+x.destination_city,status(x.status,true),row('مبلغ',x.amount+' '+units[x.currency]),row('فرستنده',x.sender_name),text(date(x.created_at),'muted'),button('جزئیات و تاریخچه',()=>navigate('hawalaDetail',{id:x.id})))),paging(admin?'adminHawala':'hawalaList',args,Number(args.offset)||0,data.length));
 if(admin){const report=await read('manager/hawala/report?'+new URLSearchParams({status:args.status||'',currency:args.currency||''}));wrap.append(listPanel('گزارش براساس وضعیت و ارز',report,r=>row((hawalaStatuses[r.status]||r.status)+' · '+r.count,r.amount+' '+units[r.currency])));}return wrap;
}
async function hawalaDetail({id}){
 const data=await read('hawala/'+encodeURIComponent(id)),x=data.request,p=panel('جزئیات حواله',status(x.status,true),row('فرستنده',x.sender_name),row('تماس فرستنده',x.sender_phone),row('گیرنده',x.recipient_name),row('تماس گیرنده',x.recipient_phone),row('مقصد',x.destination_country+' · '+x.destination_city),row('مبلغ',x.amount+' '+units[x.currency]),text(x.description),text(x.admin_note),text(x.rejection_reason),text(date(x.created_at),'muted'),button('مشاهده و دانلود امن رسید',()=>previewPrivateReceipt('hawala/receipts/'+x.receipt_id,'hawala-receipt')));
 p.append(receiptButton('رسید درخواست حواله',[['شناسه',x.id],['فرستنده',x.sender_name],['گیرنده',x.recipient_name],['مبلغ',x.amount+' '+units[x.currency]],['وضعیت',hawalaStatuses[x.status]],['تاریخ',date(x.created_at)]]));
 if(isAdmin()&&allowedHawala[x.status]?.length){const f=form([field('status','وضعیت جدید',allowedHawala[x.status][0],{options:allowedHawala[x.status].map(s=>[s,hawalaStatuses[s]])}),field('note','توضیحات مدیر',x.admin_note||'',{multiline:true,max:2000}),field('reason','دلیل رد (برای رد الزامی)','',{multiline:true,max:500})],'مرور تغییر وضعیت',d=>{if(d.status==='rejected'&&!d.reason.trim())throw new Error('دلیل رد را برای مشتری بنویسید.');return confirmAction('تغییر وضعیت حواله',hawalaStatuses[d.status]+' · '+(d.status==='rejected'?d.reason:d.note),async()=>{try{await mutate('manager/hawala/'+id,{status:d.status,revision:x.revision,note:d.note.trim(),reason:d.status==='rejected'?d.reason.trim():''});await navigate('hawalaDetail',{id},false);}catch(e){if(e.status===409){await navigate('hawalaDetail',{id},false);throw new Error('درخواست توسط مدیر دیگری تغییر کرد. نسخه تازه را بررسی کنید.');}throw e;}});});f.append(button('ذخیره یادداشت بدون تغییر وضعیت',async()=>{const note=f.querySelector('[name=note]').value.trim();try{await mutate('manager/hawala/'+id,{status:x.status,revision:x.revision,note,reason:''});await navigate('hawalaDetail',{id},false);tell('یادداشت مدیر ذخیره شد.');}catch(e){if(e.status===409){await navigate('hawalaDetail',{id},false);throw new Error('نسخه تازه درخواست را بررسی کنید.');}throw e;}}));p.append(f);}
 p.append(listPanel('تاریخچه حواله',data.history,h=>recordCard(hawalaStatuses[h.status]||h.status,h.note,h.reason?text(h.reason):null,text(date(h.created_at),'muted'))));return p;
}
async function hawalaSettingsPage(){
 if(!isAdmin())throw new Error('دسترسی مدیر لازم است.');const s=await read('hawala/settings');
 return panel('تنظیمات حواله',form([field('enabled','خدمت حواله فعال باشد',s.enabled,{type:'checkbox'}),field('whatsapp','شماره WhatsApp',s.whatsapp||'',{type:'tel',dir:'ltr',max:16,placeholder:'+93…'}),field('imo','شماره IMO',s.imo||'',{type:'tel',dir:'ltr',max:16,placeholder:'+93…'})],'مرور تنظیمات',d=>confirmAction('ذخیره تنظیمات حواله',d.enabled?'فعال‌سازی خدمت حواله برای مشتریان':'غیرفعال کردن ثبت حواله جدید',async()=>{await mutate('manager/hawala/settings',{enabled:!!d.enabled,whatsapp:ascii(d.whatsapp).trim(),imo:ascii(d.imo).trim(),revision:s.revision});await navigate('hawalaSettings',{},false);tell('تنظیمات حواله ذخیره شد.');})));
}
async function dashboard(){
 const [count,summary]=await Promise.all([rpc('admin_dashboard_counts'),rpc('admin_financial_summary')]),x=Array.isArray(count)?count[0]:count,stats=node('div',null,'stats-grid');
 for(const [key,label,page]of [['open_orders','سفارش‌های باز','adminOrders'],['pending_deposits','درخواست‌های شارژ','adminDeposits'],['customers','مشتریان','customers'],['completed_orders','سفارش‌های تکمیل','adminOrders']]){const b=button(label,()=>navigate(page),'stat');b.prepend(node('strong',x[key]??'—'));stats.append(b);}
 const p=panel('مدیریت جهان‌نت',stats);for(const s of summary)p.append(recordCard(units[s.currency],null,row('فروش تکمیل‌شده',money(s.completed_sales_minor,s.currency)),row('مفاد مستند',s.gross_profit_minor===null?'بهای برخی سفارش‌ها ثبت نشده':money(s.gross_profit_minor,s.currency))));
 p.append(controls(button('حواله‌ها',()=>navigate('adminHawala')),button('درخواست‌های ثبت‌نام',()=>navigate('registrations'))));return p;
}
async function registrationsPage(){
 const data=await read('manager/registrations');
 return listPanel('درخواست‌های ثبت‌نام',data,x=>recordCard(x.name,x.phone+' · '+x.province,text(date(x.created_at),'muted'),button('بررسی',async()=>{
 const detail=await mutate('manager/registrations/'+x.id,{action:'inspect'});
 await ensureIdentity();
 if(!window.registrationEvidence)throw new Error('آماده‌سازی بررسی تصاویر کامل نشده است. دوباره تلاش کنید.');
 const evidence=await window.registrationEvidence(x.id,detail);
 openDialog('بررسی ثبت‌نام',row('نام',x.name),row('شماره',x.phone),evidence.element,form([field('identity','هویت متقاضی و مدرک او را بررسی کردم',false,{type:'checkbox',required:true}),field('phoneVerified','مالکیت شماره را تأیید کردم',false,{type:'checkbox',required:true})],'تأیید ثبت‌نام',async d=>{await mutate('manager/registrations/'+x.id,{action:'approve',identityVerified:!!d.identity,phoneVerified:!!d.phoneVerified,verifiedPhone:x.phone,...evidence.approvalFields()});closeDialog();await navigate('registrations',{},false);}),form([field('reason','دلیل رد برای مشتری','',{required:true,max:300,multiline:true})],'رد با دلیل',async d=>{await mutate('manager/registrations/'+x.id,{action:'reject',reason:d.reason.trim()});closeDialog();await navigate('registrations',{},false);}));
 })));
}
async function customersPage(args){
 const offset=Number(args.offset)||0,data=await read(query('profiles',{role:'customer'},'created_at.desc,id.asc',offset)+(args.q?'&q='+encodeURIComponent(args.q):'')),visible=data;
 return [panel('',searchFilter('customers',args,{customer:true}),button('ثبت مشتری تأییدشده',()=>createCustomerDialog())),listPanel('مشتریان',visible,x=>recordCard(x.full_name,x.phone,status(x.is_active?'approved':'rejected'),row('ارز',units[x.currency]),button('مشاهده حساب',()=>navigate('customer',{id:x.id})))),paging('customers',args,offset,data.length)];
}
function createCustomerDialog(){
 let documentPhoto,facePhoto;
 openDialog('ثبت مشتری تأییدشده',form([panel('تصویر تذکره',picker(file=>{documentPhoto=file;},false,'document')),panel('عکس شخص',picker(file=>{facePhoto=file;},false,'selfie')),field('name','نام کامل','',{required:true,min:3,max:100}),field('phone','شماره با پیش‌شمارهٔ کشور','',{type:'tel',required:true,dir:'ltr'}),field('nationalId','شماره تذکره','',{required:true,min:5,max:32,dir:'ltr'}),field('currency','ارز حساب','AFN',{options:[['AFN','افغانی'],['USD','دالر'],['TOMAN','تومان']]}),field('password','رمز عبور مشتری (حداقل ۱۲ نویسه)','',{type:'password',required:true,min:12,dir:'ltr'}),field('confirmation','تکرار رمز عبور','',{type:'password',required:true,min:12,dir:'ltr'}),field('identity','هویت و تذکره را بررسی کردم',false,{type:'checkbox',required:true}),field('phoneVerified','مالکیت شماره را بررسی کردم',false,{type:'checkbox',required:true})],'ثبت مشتری',async (d,f)=>{
 if(d.password!==d.confirmation)throw new Error('رمز و تکرار آن یکسان نیستند.');
 if(new TextEncoder().encode(d.password).length>72)throw new Error('رمز طولانی است. آن را کوتاه‌تر کنید.');
 if(!documentPhoto||!facePhoto)throw new Error('عکس شخص و تذکره را کامل کنید.');
 const number=phone(d.phone),grant=await request('auth/registration-intake',{phone:number});
 async function send(kind,file){
  const res=await fetch('/api/auth/registration-intake/'+encodeURIComponent(grant.id)+'/'+kind,{method:'POST',headers:{Authorization:'Bearer '+grant.token,'Content-Type':file.type},body:file,redirect:'error',cache:'no-store'});
  if(!res.ok)throw new Error('بارگذاری تصویر کامل نشد. دوباره تلاش کنید.');
  return (await res.json()).id;
 }
 const out=await mutate('manager/customers/create',{password:d.password,confirmation:d.confirmation,intake_id:grant.id,intake_token:grant.token,document_id:await send('document',documentPhoto),selfie_id:await send('selfie',facePhoto),name:d.name.trim(),phone:number,nationalId:ascii(d.nationalId),currency:d.currency,identityVerified:!!d.identity,phoneVerified:!!d.phoneVerified});
 if(!out.created)throw new Error('ساخت حساب تأیید نشد.');
 f.reset();closeDialog();tell('حساب ایجاد شد. مشتری با شماره و رمز تعیین‌شده وارد شود.');
 await navigate('customers',{},false);
 }));
 for(const input of byId('dialog-content').querySelectorAll('input[type=password]'))input.autocomplete='new-password';
}
function showCode(out){openDialog('تحویل کد به مشتری تأییدشده',text('کد فقط در این پنجره نمایش داده می‌شود و پس از پایان مهلت معتبر نیست.'),row('کد',out.code),row('مهلت (ثانیه)',out.expiresInSeconds));}
async function customerCredits({id,offset=0}){
 const [users,wallets]=await Promise.all([rows('profiles',{id},'id.asc'),rows('wallets',{user_id:id},'id.asc')]);
 const user=users[0],wallet=wallets[0];
 if(!wallet||!user||user.role!=='customer'||wallet.user_id!==id)throw Error('حساب مشتری پیدا نشد.');
 const currency=wallet.currency,key='correction-'+id,repeat=getPending(key);
 const refresh=async payload=>{await pendingMutation(key,payload.path,payload.payload);await navigate('customerCredits',{id},false);};
 const wrap=panel(user.full_name,row('ماندهٔ کیف پول',money(wallet.balance_minor,currency)),button('بازگشت به مشتری',()=>navigate('customer',{id},false)));
 if(repeat){wrap.append(uncertainNotice(),button('پیگیری اصلاح قبلی',()=>refresh(repeat)));return wrap;}
 const report=await rpc('jahan_treasury_report',{p_currency:currency,p_customer:id,p_kind:'allocation',p_offset:Number(offset),p_from:null,p_to:null,p_amount:null,p_manager:null});
 const entries=report.entries||[];
 function change(entry,edit){
  const title=edit?'ویرایش مبلغ شارژ':'برگشت اعتبار',original=-BigInt(entry.delta);
  openDialog(title,row('مشتری',user.full_name),row('مبلغ سند',money(original,currency)),form([
   edit?field('amount','مبلغ صحیح به '+units[currency],'',{required:true,inputMode:'decimal'}):null,
   field('reason','دلیل تغییر','',{required:true,max:500,multiline:true})],'مرور تغییر',d=>{
    const amount=edit?minor(d.amount,currency):'0',reason=d.reason.trim();
    if(!reason||original===BigInt(amount))throw Error('دلیل و مبلغ تغییر را بررسی کنید.');
    const payload={p_entry:entry.id,p_key:crypto.randomUUID(),p_reason:reason,...(edit?{p_amount:amount}:{})};
    return confirmAction(title,user.full_name+' · '+entry.reference+' · تغییر موجودی '+money(BigInt(amount)-original,currency)+' · '+reason,
     ()=>refresh({path:edit?'rpc/jahan_allocation_replace':'rpc/jahan_treasury_reverse',payload}));
  }));
 }
 wrap.append(listPanel('اسناد شارژ',entries,x=>recordCard(money(-BigInt(x.delta),currency),x.reference,text(date(x.created_at),'muted'),
  x.reversed?text('برگشت داده شده'):controls(button('ویرایش مبلغ',()=>change(x,true)),button('برگشت اعتبار',()=>change(x,false),'danger')))),
  paging('customerCredits',{id},Number(offset),entries.length));
 return wrap;
}
async function customerPage({id}){
 const [users,wallets,ledger,deposits]=await Promise.all([rows('profiles',{id},'id.asc'),rows('wallets',{user_id:id},'id.asc'),rows('ledger_transactions',{user_id:id}),rows('deposit_requests',{user_id:id})]),u=users[0],w=wallets[0];if(!u)throw new Error('مشتری یافت نشد.');
 const wrap=panel(u.full_name,row('تماس',u.phone),row('مانده',w?money(w.balance_minor,w.currency):'—'),status(u.is_active?'approved':'rejected'),button(u.is_active?'غیرفعال‌کردن مشتری':'فعال‌کردن مشتری',()=>confirmAction('تغییر دسترسی مشتری',u.full_name,async()=>{await rpc('admin_set_customer_active',{p_customer_id:id,p_is_active:!u.is_active,p_request_id:crypto.randomUUID()});await navigate('customer',{id},false);})));
 wrap.append(button('عکس و تذکره مشتری',async()=>{
  await ensureIdentity();const e=await read('manager/customer-evidence/'+id);
  if(!e.registration)throw new Error('عکس تأییدشده موجود نیست.');
  const evidence=await window.registrationEvidence(e.registration,{identityMethod:'photos',readOnly:true});
  openDialog(u.full_name,row('شماره ورود',u.phone),row('شماره تذکره',e.nationalId||'—'),evidence.element);
 }));
 if(w&&BigInt(w.balance_minor)===0n&&w.currency===u.currency)wrap.append(button('تغییر ارز حساب',()=>openDialog('تغییر ارز پس از تسویه',form([field('currency','ارز جدید','',{options:['AFN','USD','TOMAN'].filter(c=>c!==w.currency).map(c=>[c,units[c]])})],'بررسی',d=>confirmAction('تغییر ارز',u.full_name+' · '+units[w.currency]+' ← '+units[d.currency],async()=>{
  await rpc('admin_change_customer_currency',{p_customer:id,p_expected_currency:w.currency,p_currency:d.currency,p_request_id:crypto.randomUUID()});
  await navigate('customer',{id},false);
 })))));
 wrap.append(button('ویرایش یا برگشت اعتبار',()=>navigate('customerCredits',{id})));
 wrap.append(button('بازیابی همین حساب تأییدشده',()=>recoverLegacyCustomer(u)));
 const pending=getPending('adjust-'+id);
 if(pending)wrap.append(uncertainNotice(),button('پیگیری عملیات مالی قبلی',async()=>{await pendingMutation('adjust-'+id,pending.path,pending.payload);await navigate('customer',{id},false);}));
 else wrap.append(form([field('amount','مبلغ تخصیص — '+units[u.currency],'',{required:true,inputMode:'decimal',dir:'ltr'}),field('reference','مرجع سند','',{required:true,max:200}),field('notes','دلیل تخصیص','',{required:true,max:500,multiline:true})],'مرور تخصیص از صندوق',async d=>{const amount=minor(d.amount,u.currency),payload={p_target_user_id:id,p_amount_minor:amount,p_is_credit:true,p_payment_reference:d.reference.trim(),p_notes:d.notes.trim(),p_idempotency_key:crypto.randomUUID(),p_expected_currency:u.currency};await confirmAction('تخصیص اعتبار',money(amount,u.currency)+' · '+u.full_name,async()=>{await pendingMutation('adjust-'+id,'rpc/admin_adjust_wallet_balance_v2',payload);await navigate('customer',{id},false);});}));
 wrap.append(listPanel('تراکنش‌های مشتری',ledger,ledgerCard),listPanel('درخواست‌های شارژ',deposits,x=>recordCard(money(x.amount_minor,x.currency),x.payment_reference,status(x.status))));return wrap;
}
async function adminDeposits(args){
 const offset=Number(args.offset)||0,data=await rows('deposit_requests',args.status?{status:args.status}:{},'created_at.desc,id.asc',offset),wrap=node('div');
 wrap.append(panel('',form([field('status','وضعیت',args.status||'',{options:[['','همه'],['pending','در انتظار'],['approved','تأیید شده'],['rejected','رد شده']]})],'نمایش',d=>navigate('adminDeposits',d,false))));
 wrap.append(listPanel('درخواست‌های شارژ',data,x=>{
 const p=recordCard(x.user_name,money(x.amount_minor,x.currency),status(x.status),row('مرجع پرداخت',x.payment_reference),text(x.notes),text(x.admin_note),text(date(x.created_at),'muted'));
 if(x.payment_method_snapshot)p.append(row('روش پرداخت ثبت‌شده',x.payment_method_snapshot.name),row('حساب ثبت‌شده',x.payment_method_snapshot.account_number));
 p.append(receiptButton('رسید درخواست شارژ',[['نوع خدمات','افزایش موجودی'],['مشتری',x.user_name],['مرجع',x.payment_reference],['مبلغ',money(x.amount_minor,x.currency)],['وضعیت',statuses[x.status]||x.status],['تاریخ',date(x.created_at)],['شناسه',x.id]]));
 if(x.receipt_url&&!x.receipt_url.includes('://'))p.append(button('رسید خصوصی',()=>download('files/receipts/'+x.receipt_url,'deposit-receipt')));
 if(x.status==='pending'){const note=field('note','توضیحات مدیر','',{multiline:true,max:500}),n=()=>note.querySelector('textarea').value.trim();p.append(note,controls(button('تأیید و افزایش موجودی',()=>confirmAction('تأیید پرداخت','پرداخت بانکی '+money(x.amount_minor,x.currency)+' با سند تطبیق داده شد.',async()=>{try{await rpc('admin_review_deposit_request',{p_deposit_id:x.id,p_approve:true,p_admin_note:n()});}
 catch(e){if(e.code!=='DEPOSIT_DUPLICATE_CREDIT')throw e;openDialog('مرجع پرداخت تکراری است',text(e.message),text('اعتبار جدیدی اضافه نشد.'),button('بستن',closeDialog));return;}await navigate('adminDeposits',args,false);}),'primary'),button('رد درخواست',()=>{if(!n())throw new Error('دلیل رد لازم است.');return confirmAction('رد درخواست شارژ',n(),async()=>{await rpc('admin_review_deposit_request',{p_deposit_id:x.id,p_approve:false,p_admin_note:n()});await navigate('adminDeposits',args,false);});},'danger')));}
 return p;}),paging('adminDeposits',args,offset,data.length));return wrap;
}
async function reportsPage(args){
 const type=args.type||'summary',wrap=node('div');wrap.append(controls(...[['summary','خلاصه مالی'],['ledger','دفتر مالی'],['audit','تاریخچه فعالیت‌ها']].map(([key,label])=>button(label,()=>navigate('reports',{type:key},false)))));
 if(type==='summary'){const data=await rpc('admin_financial_summary');wrap.append(...data.map(x=>panel(units[x.currency],row('سفارش تکمیل‌شده',x.completed_count),row('فروش',money(x.completed_sales_minor,x.currency)),row('شارژ حساب',money(x.wallet_credits_minor,x.currency)),row('برگشت',money(x.refunds_minor,x.currency)),row('بهای مستند',money(x.recorded_costs_minor,x.currency)),row('مفاد',x.gross_profit_minor===null?'بهای همه سفارش‌ها ثبت نشده':money(x.gross_profit_minor,x.currency)),text(date(x.as_of),'muted'))));}
 else{const payload=args.before?{p_before_at:args.before,p_before_id:args.beforeId}:{},data=await rpc(type==='ledger'?'admin_report_ledger':'admin_report_audit',payload),page=data.slice(0,50);wrap.append(listPanel(type==='ledger'?'دفتر مالی':'تاریخچه فعالیت‌ها',page,type==='ledger'?ledgerCard:x=>recordCard(x.action,x.actor_name,text(x.details),text(date(x.created_at),'muted'))));if(data.length>50){const last=page.at(-1);wrap.append(button('قدیمی‌تر',()=>navigate('reports',{type,before:last.created_at,beforeId:last.id},false,'catalog')));}}return wrap;
}
async function treasuryPage(args){
 const currency=args.currency||'AFN',offset=Number(args.offset)||0,payload={p_currency:currency,p_offset:offset,p_from:args.from?new Date(args.from+'T00:00:00+04:30').toISOString():null,p_to:args.to?new Date(args.to+'T23:59:59+04:30').toISOString():null,p_customer:args.customer||null,p_manager:args.manager||null,p_kind:args.kind||null,p_amount:args.amount?minor(args.amount,currency,true):null},report=await rpc('jahan_treasury_report',payload),wrap=node('div');
 wrap.append(panel('',form([field('currency','ارز',currency,{options:[['AFN','افغانی'],['USD','دالر'],['TOMAN','تومان']]}),field('from','از تاریخ',args.from||'',{type:'date'}),field('to','تا تاریخ',args.to||'',{type:'date'}),field('customer','شناسه مشتری',args.customer||'',{dir:'ltr'}),field('manager','شناسه مدیر',args.manager||'',{dir:'ltr'}),field('kind','نوع سند',args.kind||'',{options:[['','همه'],['opening','افتتاحیه'],['funding','تأمین'],['allocation','تخصیص'],['return','برگشت'],['correction','اصلاح']]}),field('amount','مبلغ دقیق',args.amount||'',{inputMode:'decimal'})],'اعمال فیلتر',d=>navigate('treasury',d,false))));
 wrap.append(panel('صندوق '+units[currency],row('موجودی قابل تخصیص',money(report.balance,currency)),row('مجموع کیف‌ها',money(report.wallet_total,currency)),row('فروش تکمیل',money(report.sales,currency)),row('مفاد مستند',report.profit===null?'هزینه همه سفارش‌ها مشخص نیست':money(report.profit,currency)),row('درخواست پرداخت در انتظار',report.pending_payments??'—'),...Object.entries(report.totals||{}).map(([k,v])=>row(k,money(v,currency)))));
 const kind=report.opened?'funding':'opening',pending=getPending('treasury-'+currency);
 if(pending)wrap.append(panel('عملیات در انتظار پیگیری',uncertainNotice(),button('پیگیری همان سند',async()=>{await pendingMutation('treasury-'+currency,pending.path,pending.payload);await navigate('treasury',args,false);})));
 else wrap.append(panel(report.opened?'تأمین اعتبار':'افتتاحیه مستند',form([field('amount','مبلغ — '+units[currency],'',{required:true,inputMode:'decimal',dir:'ltr'}),field('reference','مرجع سند','',{required:true,max:200}),field('reason','دلیل','',{required:true,max:500,multiline:true})],'مرور سند',d=>{const amount=minor(d.amount,currency,!report.opened),p={p_currency:currency,p_kind:kind,p_amount:amount,p_document:d.reference.trim(),p_reason:d.reason.trim(),p_key:crypto.randomUUID()};return confirmAction('ثبت سند صندوق',money(amount,currency)+' · '+d.reference,async()=>{await pendingMutation('treasury-'+currency,'rpc/jahan_treasury_fund',p);await navigate('treasury',args,false);});})));
 wrap.append(listPanel('اسناد صندوق',report.entries||[],x=>recordCard(x.reference,x.reason,row('تغییر',money(x.delta,currency)),row('مانده قبل',money(x.before_minor,currency)),row('مانده بعد',money(x.after_minor,currency)),text(date(x.created_at),'muted'),x.reversed?text('برگشت داده شده'):x.kind==='allocation'?button('اصلاح مبلغ',()=>openDialog('اصلاح شارژ مشتری',form([field('amount','مبلغ صحیح به '+units[currency],'',{required:true}),field('reason','دلیل','',{required:true,max:500})],'بررسی',d=>{
 const p={p_entry:x.id,p_amount:minor(d.amount,currency),p_reason:d.reason.trim(),p_key:crypto.randomUUID()};
 confirmAction('جایگزینی شارژ',x.reference+' · '+money(p.p_amount,currency),async()=>{await pendingMutation('treasury-'+currency,'rpc/jahan_allocation_replace',p);await navigate('treasury',args,false);});
 }))):null,!x.reversed&&['opening','funding','allocation'].includes(x.kind)?button('ثبت سند معکوس',()=>openDialog('برگشت سند صندوق',form([field('reason','دلیل برگشت','',{required:true,min:2,max:500,multiline:true})],'مرور برگشت',d=>confirmAction('برگشت سند',x.reference+' · '+d.reason,async()=>{const p={p_entry:x.id,p_reason:d.reason.trim(),p_key:crypto.randomUUID()};await pendingMutation('treasury-'+currency,'rpc/jahan_treasury_reverse',p);await navigate('treasury',args,false);})))):null)),paging('treasury',args,offset,(report.entries||[]).length));return wrap;
}
async function costEditor({product=null,order=null,currency='AFN'}){
 const key=crypto.randomUUID(),request={p_product:product,p_order:order,p_currency:currency,p_amount:null,p_key:key,p_document:'',p_previous:null},old=await rpc('jahan_cost',request);
 return panel(product?'قیمت خرید داخلی':'مصارف مرتبط سفارش',product?controls(...['AFN','USD','TOMAN'].map(unit=>button(unit,async()=>openDialog('سند قیمت خرید',await costEditor({product,currency:unit}))))):null,row('مبلغ فعلی',old?.amount_minor!==undefined?money(old.amount_minor,currency):'ثبت نشده'),form([field('amount','مبلغ — '+units[currency],'',{required:true,inputMode:'decimal'}),field('document','مرجع سند','',{required:true,min:2,max:200})],'ثبت سند هزینه',d=>confirmAction('ثبت هزینه مستند',d.amount+' '+units[currency],async()=>{await rpc('jahan_cost',{...request,p_amount:minor(d.amount,currency,true),p_document:d.document.trim(),p_previous:old?.id||null});closeDialog();tell('سند هزینه ذخیره شد.');})));
}

const catalogFields={
 products:[['title','نام بسته','text'],['game_id','خدمت','game'],['provider_id','اپراتور','provider'],['requires_player_id','شناسه بازیکن یا مشتری','identity'],['subtitle','زیرعنوان','text'],['amount_label','مقدار یا حجم','text'],['validity_label','اعتبار','text'],['description','توضیحات','textarea'],['tab_group','بخش نمایش','tab'],['price_afn','قیمت افغانی','moneyAFN'],['price_usd_minor','قیمت دالر','moneyUSD'],['price_toman','قیمت تومان','moneyTOMAN'],['image_key','تصویر','image'],['sort_order','ترتیب','integer'],['catalog_visible','نمایش در کاتالوگ','boolean'],['is_active','فروش فعال','boolean']],
 games:[['name','نام خدمت','text'],['category_id','دسته‌بندی','category'],['subtitle','زیرعنوان','text'],['description','توضیحات','textarea'],['badge_text','نشان کارت','text'],['service_type','نوع خدمت','service'],['requires_player_id','دریافت شناسه بازیکن یا مشتری','boolean'],['image_key','تصویر','image'],['is_popular','علامت‌گذاری به‌عنوان پرکاربرد','boolean'],['home_order','ترتیب در خانه و کشورها','integer'],['market_kind','مسیر کشور','market'],['country_name','پرچم و نام کشور','text'],['dial_prefix','پیش‌شماره با +','text'],['national_length','تعداد ارقام ملی','integer'],['delivery_verified','مسیر تحویل بررسی شده','boolean'],['is_active','خدمت فعال','boolean']],
 telecom_providers:[['logo_key','لوگوی شبکه','image'],['name','نام انگلیسی','text'],['persian_name','نام نمایشی','text'],['code','کد یکتا','text'],['brand_color_hex','رنگ ARGB (عدد)','integer'],['is_active','اپراتور فعال','boolean']],
 categories:[['title','نام دسته‌بندی','text'],['slug','شناسه متنی','text'],['type','نوع دسته','categoryType'],['sort_order','ترتیب','integer'],['is_active','دسته‌بندی فعال','boolean']],
 banners:[['title','عنوان','text'],['subtitle','زیرعنوان','text'],['badge','نشان','text'],['target_game_id','خدمت مقصد','game'],['image_key','تصویر','image'],['sort_order','ترتیب','integer'],['is_active','بنر فعال','boolean']]
};
async function productBasis(item){
 const check=(p_source='',p_target='',p_preview='')=>rpc('admin_product_price_basis',{p_product:item.id,p_source,p_target,p_preview});
 const current=await check(),currencies=['AFN','TOMAN','USD'],opts={options:currencies.map(k=>[k,units[k]])};
 openDialog('مبنای قیمت • '+item.title,...currencies.map(k=>row(money(current.prices[k],k),
 current.basis[k]?'وابسته به '+units[current.basis[k]]:'دستی یا نامشخص')),
 text('فقط پس از بررسی سند قیمت، مبنای مستقل و نرخ ثبت‌شده را انتخاب کنید. قیمت خرید داخلی تغییر نمی‌کند.'),
 form([field('source','مبنای مستقل','AFN',opts),field('target','قیمت وابسته','TOMAN',opts)],'بررسی همین بسته',async d=>{
  if(d.source===d.target||current.basis[d.source]||current.basis[d.target]||Number(current.prices[d.source])<=0)
   throw Error('دو ارز مستقل و یک مبلغ مبنای مثبت انتخاب کنید.');
  const p=await check(d.source,d.target);
  if(!p?.preview)throw Error('نرخ معتبر برای این مسیر موجود نیست.');
  openDialog('بازبینی مبنا • '+p.title,row('نرخ',money(p.base,d.source)+' = '+money(p.quote,d.target)),
   row('مبلغ مبنا',money(p.prices[d.source],d.source)),row('قیمت قبلی',money(p.prices[d.target],d.target)),row('قیمت تازه',money(p.amount,d.target)),
   button('تأیید مبنای همین بسته',async()=>{
    if((await check(d.source,d.target,p.preview)).applied!==p.preview)throw Error('دوباره قیمت را بررسی کنید.');
    closeDialog();await navigate('catalog',{table:'products'},false);
   },'primary'));
 }));
}
// Templates prepare empty, disabled records. Only the normal review and save path can publish.
const serviceDrafts=[
 ['بسته‌های انترنت','internet_package','internet'],['بسته‌های مکالمه','internet_package','voice'],
 ['بسته‌های پیامک','internet_package','sms'],['شارژ موبایل','mobile_recharge','recharge'],
 ['شبکه‌های اجتماعی'],['تماس بین‌المللی'],['سکه‌های بازی','game_topup'],['UC پابجی','game_topup'],
 ['جم فری‌فایر','game_topup'],['CP کالاف دیوتی','game_topup'],['الماس ایمو'],['سکه لایکی'],
 ['سکه تیک‌تاک'],['استار تلگرام'],['تلگرام پریمیوم'],['ابزارهای آنلاین'],['کارت وای‌فای']
];
const countryDrafts=[['افغانستان','+93'],['ایران','+98'],['ترکیه','+90'],['عراق','+964'],['ترکمنستان','+993'],['تاجیکستان','+992'],['پاکستان','+92']];
function newServiceDraft(cat){
 const choice=field('template','خدمت','',{options:[['','انتخاب خدمت'],...serviceDrafts.map(([name],i)=>[String(i),name])],required:true});
 const country=field('country','کشور','',{options:[['','انتخاب کشور'],...countryDrafts.map(([name,code],i)=>[String(i),name+' '+code])]});
 const select=choice.querySelector('select'),region=country.querySelector('select');
 function sync(){const market=serviceDrafts[select.value]?.[2];country.hidden=!market;region.disabled=!market;region.required=!!market;}
 select.onchange=sync;sync();
 openDialog('آماده‌سازی خدمت',text('پیش‌نویس بدون قیمت و غیرفعال است. پس از بررسی مسیر تحویل، دسته و مشخصات را انتخاب کنید.'),
  form([choice,country],'باز کردن پیش‌نویس',({template,country})=>{
   const [title,service_type='other_service',market_kind='']=serviceDrafts[template];
   const [country_name='',dial_prefix='+93']=market_kind?countryDrafts[country]:[];
   const name=country_name?title+' '+country_name:title;
   const exists=cat.games.find(x=>x.name===name||market_kind&&x.market_kind===market_kind&&x.dial_prefix===dial_prefix);
   if(exists)return openDialog('خدمت از قبل ثبت شده است',text(exists.name),
    controls(button('ویرایش همین خدمت',()=>catalogEditor('games',exists,cat)),
     button('افزودن بستهٔ غیرفعال',()=>catalogEditor('products',null,cat,{game_id:exists.id}))));
   return catalogEditor('games',null,cat,{name,service_type,market_kind,country_name,dial_prefix,
    category_id:cat.categories.find(c=>c.title===title&&c.is_active)?.id||'',requires_player_id:service_type==='game_topup',
    national_length:({'+93':9,'+992':9,'+98':10,'+90':10,'+92':10})[dial_prefix]??'',delivery_verified:false,is_active:false});
  }));
}
const editorTitles={products:'بسته',games:'خدمت',telecom_providers:'اپراتور',categories:'دسته‌بندی',banners:'بنر'};
async function catalogPage(args){
 const table=args.table||'products',titles={products:'بسته‌ها',games:'خدمات',telecom_providers:'اپراتورها',categories:'دسته‌بندی‌ها',banners:'بنرهای صفحه اصلی'},canRemove=['products','games'].includes(table),archived=canRemove&&args.archived===true,
 data=await rows(table,canRemove?{is_archived:String(archived)}:{},'id.asc',Number(args.offset)||0),cat=await catalog(),wrap=node('div');
 const changeArchive=x=>{
  const label=archived?'بازیابی':'حذف',title=x.name||x.title;
  const message=archived?'پس از بازیابی، وضعیت غیرفعال می‌ماند.':(table==='games'?'بسته‌ها و بنرهای وابسته هم غیرفعال می‌شوند. ':'')+'سفارش‌های قبلی حفظ می‌شوند و امکان بازیابی وجود دارد.';
  confirmAction(label+' '+title,message,async()=>{
   await mutate('data/'+table,{id:x.id,is_archived:!archived});
   await navigate('catalog',{table,archived},false);
  });
 };
 wrap.append(controls(...Object.entries(titles).map(([key,title])=>button(title,()=>navigate('catalog',{table:key},false)))),controls(...(archived?[]:[button('افزودن '+editorTitles[table],()=>catalogEditor(table,null,cat),'primary')]),
  ...(canRemove?[button(archived?'بازگشت به فهرست':'حذف‌شده‌ها',()=>navigate('catalog',{table,archived:!archived},false))]:[])),
 listPanel(titles[table]+(archived?' · حذف‌شده‌ها':''),data,x=>archived?recordCard(x.name||x.title,x.subtitle,button('بازیابی',()=>changeArchive(x))):recordCard(x.title||x.persian_name||x.name,x.subtitle||x.id,status(x.is_active?'approved':'rejected'),table==='banners'?row('ترتیب نمایش',String(x.sort_order)):table==='games'?row('صفحه اصلی',!x.is_active?'پنهان':cat.categories.find(c=>c.id===x.category_id)?.is_active===false?'دسته غیرفعال':'همراه دستهٔ فعال'):table==='products'?row('نمایش کاتالوگ',x.catalog_visible?'قابل نمایش':'پنهان'):null,button('ویرایش',()=>catalogEditor(table,x,cat)),canRemove?button('حذف',()=>changeArchive(x),'danger'):null,table==='games'?button('افزودن بستهٔ همین خدمت',()=>catalogEditor('products',null,cat,{game_id:x.id})):null,table==='products'?button('مبنای قیمت',()=>productBasis(x)):null,table==='products'?button('قیمت خرید داخلی',async()=>openDialog('سند قیمت خرید',await costEditor({product:x.id,currency:args.costCurrency||'AFN'}))):null,table==='banners'?button('بایگانی',()=>confirmAction('بایگانی بنر',x.title,async()=>{await mutate('data/banners',{...x,is_active:false});await navigate('catalog',args,false);})) :null)),paging('catalog',{table,archived},Number(args.offset)||0,data.length));if(!archived&&table==='products')wrap.prepend(button('نرخ تومان و سایر ارزها',saleRates));
 if(!archived&&table==='games')wrap.prepend(controls(button('الگوهای خدمات و کشورها',()=>newServiceDraft(cat)),button('صف اجرای دستی',()=>navigate('adminOrders',{status:'pending'}))));
 return wrap;
}
async function catalogEditor(table,old,baseCat,draft={}){
 const cat={...baseCat,games:baseCat.games.filter(x=>!x.is_archived)};
 for(const [key,type,list]of [['game_id','games','games'],['target_game_id','games','games'],['provider_id','telecom_providers','providers'],['category_id','categories','categories']]){
  const selectedId=(old||draft)[key];if(selectedId&&!cat[list].some(x=>x.id===selectedId)){const p=await catalogWindow(type,{id:selectedId});cat[list]=[...cat[list],...p.rows];}
 }
 const defaults=table==='products'?{game_id:cat.games[0]?.id||'',provider_id:null,title:'',subtitle:'',tab_group:'PACKAGES',amount_label:'',validity_label:null,description:'',price_afn:'0',price_usd_minor:'0',price_toman:'0',is_active:false,catalog_visible:false,sort_order:0,image_key:''}:
 table==='games'?{category_id:cat.categories[0]?.id||'',name:'',subtitle:'',description:'',image_key:'np_digital',badge_text:'',service_type:'game_topup',requires_player_id:true,is_popular:false,home_order:1000,market_kind:'',country_name:'',dial_prefix:'+93',national_length:9,delivery_verified:false,is_active:false}:
 table==='categories'?{title:'',slug:'category_'+crypto.randomUUID().replace(/-/g,''),type:'other',sort_order:0,is_active:false}:
 table==='banners'?{title:'',subtitle:'',badge:'',image_key:'np_pubg',target_game_id:cat.games[0]?.id||'',sort_order:0,is_active:false}:
 {name:'',persian_name:'',code:'',brand_color_hex:4278220255,is_active:false};
 const market=[['','بدون انتخاب کشور'],['internet','اینترنت'],['recharge','شارژ'],['voice','مکالمه'],['sms','پیامک']];
 const original=old||{id:crypto.randomUUID(),...defaults,...draft},inputs=[],choices={market,identity:[['','مطابق تنظیم خدمت'],['true','الزامی'],['false','بدون درخواست شناسه']],
 game:cat.games.map(x=>[x.id,x.name]),provider:[['','بدون اپراتور'],...cat.providers.map(x=>[x.id,x.persian_name])],category:[['','انتخاب دسته‌بندی'],...cat.categories.map(x=>[x.id,x.title])],
 tab:[['PACKAGES','بسته‌ها'],['VARIETY','گزینه‌های دیگر']],service:[['game_topup','شارژ بازی'],['mobile_recharge','کردیت موبایل'],['internet_package','بسته اینترنت'],['other_service','خدمات دیجیتال']],categoryType:[['games','بازی‌ها'],['internet','اینترنت'],['recharge','کردیت موبایل'],['other','خدمات دیگر']]
 };
 for(const [key,label,type]of catalogFields[table]){
 let value=original[key],opts={required:!['subtitle','description','badge','badge_text','validity_label','image_key','logo_key','market_kind','country_name','provider_id'].includes(key),max:type==='textarea'?2000:300};
 if(type==='boolean'){opts={type:'checkbox'};}else if(choices[type])opts={options:choices[type]};
 else if(type==='textarea')opts.multiline=true;
 else if(type==='integer'){opts.inputMode='numeric';opts.dir='ltr';}
 else if(type.startsWith('money')){const unit=type.slice(5);value=unit==='USD'?(BigInt(value||0)/100n).toString()+'.'+String(BigInt(value||0)%100n).padStart(2,'0'):String(value||0);opts.inputMode='decimal';opts.dir='ltr';}
 let input=field(key,label,value,opts);
 const reference={game:['games','games','name'],provider:['telecom_providers','providers','persian_name'],category:['categories','categories','title']}[type];
 if(reference){
  const select=input.querySelector('select'),search=node('input');search.type='search';search.placeholder='جستجو در '+label;search.maxLength=100;search.setAttribute('aria-label','جستجو در '+label);
  let cursor=null,epoch=0;
  const load=async next=>{
   const own=++epoch,owner=session?.user.id,page=await catalogWindow(reference[0],{q:search.value.trim()},next?cursor:null);
   if(own!==epoch||owner!==session?.user.id||!input.isConnected)return;
   const selected=cat[reference[1]].find(x=>x.id===select.value),kept=selected?[selected]:[];
   cat[reference[1]]=Array.from(new Map([...kept,...page.rows.filter(x=>!x.is_archived)].map(x=>[x.id,x])).values());
   const prior=select.value;select.replaceChildren();
   for(const [id,title]of [...(type==='provider'?[['','بدون اپراتور']]:[]),...cat[reference[1]].map(x=>[x.id,x[reference[2]]])]){
    const o=node('option',title);o.value=id;select.append(o);
   }
   if([...select.options].some(o=>o.value===prior))select.value=prior;cursor=page.next;more.disabled=!cursor;
   if(type==='provider')select.dispatchEvent(new Event('change'));
  };
  const more=button('صفحه بعد گزینه‌ها',()=>load(true));more.disabled=true;
  const find=button('جستجو',()=>load(false));
  search.onkeydown=e=>{if(e.key==='Enter'){e.preventDefault();find.click();}};
  input=add(node('div',null,'catalog-reference'),input,add(node('details'),node('summary','جستجوی '+label),search,controls(find,more)));
 }
 if(old&&((table==='games'&&key==='service_type')||(table==='categories'&&['slug','type'].includes(key))||(table==='telecom_providers'&&key==='code')))input.querySelector('input,select').disabled=true;
 inputs.push(input);
 }
 if(table==='banners')inputs.unshift(text('پنج بنر فعال با کمترین شماره، بالای کیف پول نمایش داده می‌شوند. بدون بنر فعال، پوسترهای نواتیک نمایش داده می‌شوند.'));
 const imageName=table==='telecom_providers'?'logo_key':'image_key';
 let imagePath=original[imageName];
 if(catalogFields[table].some(x=>x[2]==='image'))inputs.push(panel('تصویر کاتالوگ',picker(async file=>{
 const imageField=inputs.find(el=>el.querySelector('[name="'+imageName+'"]'))?.querySelector('input');
 if(!file){if(imageField)imageField.value=original[imageName]||'';return;}
 const normalized=file;imagePath='np_media_'+crypto.randomUUID().replace(/-/g,'')+'.jpg';await rawFile('files/catalog-media/'+imagePath,{method:'POST',file:normalized});if(imageField)imageField.value=imagePath.slice(0,-4);
 },false,'catalog')));
 // Reuse the same controls on edit so closed sections keep all submitted values.
 const fields=new Map(inputs.map(el=>[el.querySelector('[name]')?.name,el]));
 const pair=(...keys)=>add(node('div',null,'catalog-pair'),...keys.map(k=>fields.get(k)));
 const fold=(label,...children)=>add(node('details',null,'catalog-more'),node('summary',label),add(node('div',null,'catalog-group'),...children));
 const art=inputs.at(-1),image=fields.get(imageName),active=fields.get('is_active');
 const layouts={
  products:()=>[fields.get('game_id'),fields.get('provider_id'),fields.get('requires_player_id'),fields.get('title'),pair('amount_label','validity_label'),
    add(node('div',null,'catalog-prices'),...['price_afn','price_usd_minor','price_toman'].map(k=>fields.get(k))),
    pair('catalog_visible','is_active'),fold('تصویر، توضیحات و ترتیب نمایش',fields.get('subtitle'),fields.get('description'),pair('tab_group','sort_order'),art,image)],
  games:()=>[fields.get('name'),fields.get('category_id'),fields.get('service_type'),fields.get('requires_player_id'),
    fields.get('market_kind'),add(node('div',null,'catalog-group catalog-country'),fields.get('country_name'),pair('dial_prefix','national_length'),fields.get('delivery_verified')),active,
    fold('تصویر، توضیحات و صفحهٔ خانه',fields.get('subtitle'),fields.get('description'),fields.get('badge_text'),fields.get('is_popular'),fields.get('home_order'),art,image)],
  telecom_providers:()=>[fields.get('persian_name'),pair('name','code'),active,fold('لوگو و رنگ',art,image,fields.get('brand_color_hex'))],
  categories:()=>[fields.get('title'),fields.get('type'),active,fold('شناسه و ترتیب نمایش',fields.get('slug'),fields.get('sort_order'))],
  banners:()=>[fields.get('title'),fields.get('target_game_id'),art,pair('sort_order','is_active'),fold('متن و تصویر بنر',inputs[0],fields.get('subtitle'),fields.get('badge'),image)]
 };
 const fieldsPane=add(node('div',null,'catalog-fields'),...layouts[table]());
 const f=form([fieldsPane],'مرور و ذخیره',async d=>{
 const payload={};for(const [key,,type]of catalogFields[table]){
 if(type==='identity')payload[key]=d[key]===''?null:d[key]==='true';
 else if(type==='boolean')payload[key]=Object.hasOwn(d,key);
 else if(type.startsWith('money'))payload[key]=minor(d[key],type.slice(5),true);
 else if(type==='integer'){const raw=ascii(d[key]);if(!/^\d+$/.test(raw)||!Number.isSafeInteger(Number(raw)))throw new Error('عدد ترتیب یا رنگ معتبر نیست.');payload[key]=Number(raw);}
 else payload[key]=Object.hasOwn(d,key)?d[key].trim():original[key];
 if(['provider_id','validity_label'].includes(key)&&payload[key]==='')payload[key]=null;
 }
 if(table==='products'&&payload.is_active){
  const game=cat.games.find(g=>g.id===payload.game_id);
  const packageService=game?.service_type==='internet_package'||(game?.service_type==='other_service'&&['svc_jn_sms','svc_jn_voice'].includes(game.id));
  if(packageService&&!payload.provider_id)throw new Error('اپراتور بسته را انتخاب کنید.');
  if(packageService&&!payload.validity_label)throw new Error('مدت اعتبار بسته را وارد کنید.');
  if(game?.market_kind&&(!game.delivery_verified||!payload.provider_id))throw new Error('پیش از فروش، مسیر تحویل کشور و اپراتور فعال را بررسی کنید.');
  if(!payload.catalog_visible||!cat.games.some(g=>g.id===payload.game_id&&g.is_active)||payload.provider_id&&!cat.providers.some(p=>p.id===payload.provider_id&&p.is_active)||!['price_afn','price_usd_minor','price_toman'].some(k=>BigInt(payload[k])>0n))throw new Error('برای فروش، مشخصات، خدمت فعال و قیمت مثبت تأییدشده لازم است.');}
 if(table==='banners'&&payload.is_active&&(!payload.image_key||!cat.games.some(g=>g.id===payload.target_game_id&&g.is_active)))throw new Error('تصویر و خدمت مقصد فعال لازم است.');
 if(table==='products'&&payload.is_active&&cat.games.find(g=>g.id===payload.game_id)?.market_kind==='recharge'&&!/^[1-9][0-9]{0,11} [A-Z]{3}$/.test(payload.amount_label))throw new Error('مبلغ شارژ را با ارقام لاتین، یک فاصله و کد سه‌حرفی ارز با حروف بزرگ وارد کنید.');
 if(table==='games'&&!payload.category_id)throw new Error('دسته‌بندی خدمت را انتخاب کنید.');
 if(table==='games'&&payload.market_kind){
  const valid=payload.market_kind==='recharge'?payload.service_type==='mobile_recharge':payload.service_type==='internet_package';
  if(!valid||payload.national_length<5||payload.national_length>14||payload.national_length+payload.dial_prefix.length>16||payload.dial_prefix==='+93'&&payload.national_length!==9||!payload.country_name||!/^\+[1-9][0-9]{0,2}$/.test(payload.dial_prefix))throw new Error('نام کشور، پیش‌شماره، تعداد ارقام ملی و نوع متناسب خدمت را وارد کنید.');
 }
 if(table==='games'&&payload.is_active&&!cat.categories.some(c=>c.id===payload.category_id&&c.is_active))throw new Error('دسته‌بندی فعال لازم است.');
 if(table==='telecom_providers')payload.code=payload.code.toUpperCase();
 payload.id=original.id;
 confirmAction('ذخیره کاتالوگ',(payload.title||payload.name||payload.persian_name)+' · '+(payload.is_active?'فعال':'غیرفعال'),async()=>{await mutate('data/'+table,payload);closeDialog();await navigate('catalog',{table},false);});
 });
 f.classList.add('catalog-editor');
 if(table==='products'){
  const service=f.elements.namedItem('game_id'),provider=f.elements.namedItem('provider_id');
  const inherit=f.elements.namedItem('requires_player_id').options[0];
  const syncId=()=>{
   const base=cat.games.find(x=>x.id===service.value);
   for(const option of provider.options){
    const outside=option.value&&!operatorInCountry({id:option.value},base);
    option.hidden=option.disabled=Boolean(outside&&option.value!==provider.value);
   }
   inherit.textContent='مطابق خدمت'+(base?(base.requires_player_id?' (الزامی)':' (بدون شناسه)'):'');
  };
  provider.addEventListener('change',syncId);service.addEventListener('change',()=>{provider.value='';syncId();});syncId();
 }
 if(table==='games'){
  const market=f.elements.namedItem('market_kind'),country=f.querySelector('.catalog-country');
  const syncCountry=()=>{country.hidden=!market.value;};
  market.addEventListener('change',syncCountry);syncCountry();
 }
 f.addEventListener('invalid',e=>{
  const section=e.target.closest('details');if(section)section.open=true;
  const country=e.target.closest('.catalog-country');if(country)country.hidden=false;
 },true);
 openDialog((old?'ویرایش ':'افزودن ')+editorTitles[table],f);
 dialog.scrollTop=0;
}
async function paymentMethodsPage(){
 const methods=await rows('payment_methods',{},'sort_order.asc,id.asc');
 return [panel('روش‌های پرداخت',button('افزودن روش پرداخت',()=>paymentEditor(null),'primary')),listPanel('روش‌های ثبت‌شده',methods,x=>recordCard(x.name,x.account_number,row('صاحب حساب',x.account_holder),row('ارز',units[x.currency]),status(x.is_active?'approved':'rejected'),text(x.instructions),x.image_path?button('تصویر خصوصی',()=>download('files/netplus-payment-media/'+x.image_path,'payment-method')):null,button('ویرایش',()=>paymentEditor(x)),!x.archived_at?button('بایگانی',()=>confirmAction('بایگانی روش پرداخت',x.name,async()=>{await rpc('admin_archive_payment_method',{p_id:x.id,p_expected_revision:x.revision});await navigate('paymentMethods',{},false);}),'danger'):null))];
}
function paymentEditor(old){
 let image=old?.image_path||null;
 const fields=[field('name','نام روش',old?.name||'',{required:true,max:100}),field('account_number','شماره حساب',old?.account_number||'',{required:true,max:120,dir:'ltr'}),field('account_holder','صاحب حساب',old?.account_holder||'',{required:true,max:120}),field('instructions','دستورالعمل',old?.instructions||'',{multiline:true,max:1500}),field('currency','ارز',old?.currency||'AFN',{options:[['AFN','افغانی'],['USD','دالر'],['TOMAN','تومان']]}),field('sort_order','ترتیب',old?.sort_order||0,{required:true,inputMode:'numeric'}),field('is_active','روش پرداخت فعال باشد',old?.is_active||false,{type:'checkbox'}),picker(async file=>{if(!file){image=null;return;}const normalized=file;image='payment/'+crypto.randomUUID()+'.jpg';await rawFile('files/netplus-payment-media/'+image,{method:'POST',file:normalized});},false)];
 openDialog(old?'ویرایش روش پرداخت':'روش پرداخت جدید',form(fields,'مرور تنظیمات',d=>{const order=Number(ascii(d.sort_order));if(!Number.isInteger(order)||order<0||order>10000)throw new Error('ترتیب معتبر نیست.');
 confirmAction('ذخیره روش پرداخت',d.name+' · '+(d.is_active?'فعال‌سازی برای مشتری':'غیرفعال'),async()=>{await rpc('admin_save_payment_method',{p_id:old?.id||null,p_name:d.name.trim(),p_account_number:ascii(d.account_number).trim(),p_account_holder:d.account_holder.trim(),p_instructions:d.instructions.trim(),p_image_path:image,p_currency:d.currency,p_is_active:!!d.is_active,p_sort_order:order,p_expected_revision:old?.revision??null});await navigate('paymentMethods',{},false);});}));
}
async function settingsPage(){
 const more=panel('بخش‌های مدیریت',controls(...['adminHawala','hawalaSettings','treasury','reports','catalog','paymentMethods','registrations','assistance','password'].map(key=>button(labels[key],()=>navigate(key)))));
 const settings=(await rows('app_settings',{id:'global'},'id.asc'))[0]||{};
 return [more,panel('ارسال اعلان',form([field('title','عنوان','',{required:true,max:200}),field('body','متن اعلان','',{required:true,max:2000,multiline:true}),field('user_id','شناسه مشتری (خالی = همه مشتریان فعال)','',{dir:'ltr'})],'مرور اعلان',d=>confirmAction('ارسال اعلان',d.title+' · '+(d.user_id||'همه مشتریان فعال'),async()=>{await mutate('notifications/broadcast',{title:d.title.trim(),body:d.body.trim(),user_id:d.user_id.trim()||null});tell('اعلان ارسال شد.');}))),
 panel('تنظیمات عمومی',form([field('support_phone','شماره پشتیبانی',settings.support_phone||'',{type:'tel',dir:'ltr'}),field('support_telegram','تلگرام پشتیبانی',settings.support_telegram||'',{dir:'ltr'}),field('support_email','ایمیل پشتیبانی',settings.support_email||'',{type:'email',dir:'ltr'}),field('payment_instructions','دستورالعمل شارژ',settings.payment_instructions||'',{multiline:true,max:2000}),field('receipt_upload_enabled','آپلود رسید بانکی فعال باشد',settings.receipt_upload_enabled,{type:'checkbox'})],'ذخیره تنظیمات',async d=>{await mutate('data/app_settings',{id:'global',support_phone:ascii(d.support_phone).trim(),support_telegram:d.support_telegram.trim(),support_email:d.support_email.trim(),payment_instructions:d.payment_instructions.trim(),receipt_upload_enabled:!!d.receipt_upload_enabled});await navigate('settings',{},false);tell('تنظیمات ذخیره شد.');}))];
}
async function assistancePage(){
 const out=await mutate('assistance',{action:'list'}),wrap=panel('کمک به حساب',text('تحویل کد فقط پس از تطبیق هویت و مالکیت شماره انجام شود.','muted'));
 const fields=[field('action','نوع درخواست','invite_verified',{options:[['invite_verified','دعوت مشتری تأییدشده'],...(out.managerRecoveryEnabled?[['initiate_verified_recovery','بازیابی حساب تأییدشده']]:[])]}),field('name','نام کامل','',{max:100}),field('phone','شماره افغانستان','',{type:'tel',dir:'ltr',required:true}),field('currency','ارز','AFN',{options:[['AFN','افغانی'],['USD','دالر'],['TOMAN','تومان']]}),field('identityVerified','هویت و مالکیت شماره را بررسی کردم',false,{type:'checkbox',required:true})];
 wrap.append(form(fields,'صدور کد تأییدشده',async d=>{const reply=await mutate('assistance',{action:d.action,phone:phone(d.phone),name:d.name.trim(),currency:d.currency,identityVerified:!!d.identityVerified});showCode(reply);}));
 wrap.append(listPanel('درخواست‌های کمک حساب',out.requests||[],x=>recordCard(x.full_name||x.name,x.phone_e164||x.phone,text(x.request_type||x.kind),controls(button('تأیید پس از بررسی هویت',()=>confirmAction('تأیید هویت متقاضی',x.full_name||x.name||'',async()=>{const reply=await mutate('assistance',{action:'review',id:x.id,approve:true,identityVerified:true});showCode(reply);})),button('رد درخواست',()=>confirmAction('رد درخواست کمک حساب',x.full_name||x.name||'',async()=>{await mutate('assistance',{action:'review',id:x.id,approve:false});await navigate('assistance',{},false);}), 'danger')))));return wrap;
}
function passwordPage(){
 const existing=()=>[field('current_password','رمز اصلی فعلی','',{type:'password',required:true}),field('current_second_password','رمز امنیتی دوم فعلی','',{type:'password',required:true,min:12})];
 const confirm=d=>{if(d.password!==d.confirmation||d.password===d.current_password||d.password===d.current_second_password)throw Error('رمز جدید باید مستقل، متفاوت و با تکرار آن یکسان باشد.');};
 return [
 panel('تغییر رمز اصلی',form([...existing(),field('password','رمز اصلی جدید','',{type:'password',required:true,min:12}),field('confirmation','تکرار رمز جدید','',{type:'password',required:true,min:12})],'تأیید تغییر رمز اصلی',async(d,f)=>{
  confirm(d);try{await mutate('auth/password/change',{current_password:d.current_password,second_password:d.current_second_password,password:d.password});tell('رمز اصلی تغییر کرد؛ نشست‌های دیگر باطل شدند.');}finally{f.reset();}
 })),
 panel('تغییر رمز امنیتی دوم',form([...existing(),field('password','رمز امنیتی دوم جدید','',{type:'password',required:true,min:12}),field('confirmation','تکرار رمز جدید','',{type:'password',required:true,min:12})],'تأیید تغییر رمز امنیتی دوم',async(d,f)=>{
  confirm(d);try{remember(await mutate('auth/manager-secret/change',{current_password:d.current_password,current_second_password:d.current_second_password,second_password:d.password}));tell('رمز امنیتی دوم تغییر کرد؛ نشست‌های دیگر باطل شدند.');}finally{f.reset();}
 }),controls(button('بازیابی رمز امنیتی دوم',()=>showManagerCode(true))))
 ];
}

function pendingCards(){
 if(guest||!session)return [];
 const out=[];
 for(const kind of ['purchase','deposit','hawala']){
 const draft=getPending(kind);if(!draft)continue;
 out.push(panel('درخواست در انتظار پیگیری',uncertainNotice(),kind==='purchase'?purchaseReview(draft.payload,draft.details):null,button('پیگیری همان درخواست '+({purchase:'خرید',deposit:'شارژ',hawala:'حواله'}[kind]),async()=>{
 if(kind==='purchase')return approvePurchase(draft.path,draft.payload,draft.details);
 const result=await pendingMutation(kind,draft.path,draft.payload),row=Array.isArray(result)?result[0]:result;
 if(kind==='purchase'&&row?.id)await navigate('order',{id:row.id});
 else if(kind==='hawala'&&row?.id)await navigate('hawalaDetail',{id:row.id});
 else await navigate('wallet');
 })));
 }
 return out;
}

function favorites(){
 try{return JSON.parse(localStorage.getItem('jahannet-favorites:'+session.user.id)||'[]').filter(x=>typeof x==='string');}catch{return [];}
}
async function networksPage(args){
 const list=await catalogWindow('telecom_providers',{is_active:'true'},args.cursor);
 const wrap=panel('شبکه‌های فعال');
 for(const op of list.rows.filter(p=>operatorInCountry(p))){
  const item=button(op.persian_name||op.name,()=>navigate('services',{provider:op.id}),'network-option');
  item.prepend(...operatorLogo(op.logo_key,op.code));wrap.append(item);
 }
 if(!list.rows.length)wrap.append(empty('شبکهٔ فعالی یافت نشد.'));
 wrap.append(catalogControls('network',args,list.next));return wrap;
}
async function servicePage(args){
 const {id,tab='packages'}=args;
 const [cat,service]=await Promise.all([catalog(),catalogWindow('games',{id})]),game=service.rows[0];if(!game)throw new Error('خدمت در دسترس نیست.');
 const kind=game.market_kind||(/پیامک|پیامپ|sms/i.test(game.name)?'sms':/تماس|مکالمه/.test(game.name)?'voice':'')||({svc_jn_sms:'sms',svc_jn_voice:'voice',svc_jn_intl:'recharge'})[game.id]||({internet_package:'internet',mobile_recharge:'recharge'})[game.service_type];
 const domestic=!game.market_kind||game.dial_prefix==='+93';
 const generic=kind==='recharge'&&!game.market_kind&&id!=='svc_jn_intl';
 if(kind&&!args.chosen){
  const countries=await catalogWindow('games',{market:kind},args.cursor),menu=panel('انتخاب کشور');
  const direct=kind==='voice'||kind==='sms';
  if(!game.market_kind&&id!=='svc_jn_intl'&&!countries.rows.some(c=>c.dial_prefix==='+93'))menu.append(button('افغانستان +93',()=>navigate('service',{id,chosen:true,networkSelected:direct})));
  if(id==='svc_jn_intl'&&!game.market_kind)menu.append(button('مشاهدهٔ بسته‌های ثبت‌شده',()=>navigate('service',{id,chosen:true,networkSelected:true})));
  for(const country of countries.rows)menu.append(button(country.country_name+' '+country.dial_prefix,()=>navigate('service',{id:country.id,chosen:true,networkSelected:direct})));
  if(!countries.rows.length&&game.market_kind)menu.append(text('کشوری برای این خدمت فعال نیست.'));
  menu.append(catalogControls('service',args,countries.next));return menu;
 }
 if(kind&&!args.networkSelected){
  const networks=await catalogWindow('telecom_providers',generic?{is_active:'true'}:{for_game:id},args.cursor);
  const localNetworks=networks.rows.filter(op=>operatorInCountry(op,game));
  const menu=panel(game.name,text(game.country_name||'افغانستان'));
  const tel=field('mobile','شمارهٔ دریافت‌کننده (اختیاری)',args.phone||'',{type:'tel',dir:'ltr',max:24});
  const input=tel.querySelector('input'),badge=networkBadge(),choices=node('div',null,'network-options');
  menu.append(tel,badge.el,choices);
  const select=op=>{
   const code=domestic?operatorCode(input.value):null;
   if(op&&code&&!providerMatch(op,code))throw Error('شماره با شبکهٔ انتخاب‌شده همخوانی ندارد.');
   return navigate('service',{id,chosen:true,networkSelected:true,provider:op?.id,networkCode:op?.code,phone:input.value});
  };
  function update(){
   const code=domestic?operatorCode(input.value):null;
   const detected=localNetworks.find(op=>providerMatch(op,code));
   badge.refresh(detected,code?'بسته‌ای برای این شبکه در این صفحه موجود نیست.':'');
   choices.replaceChildren();
   if(!code)choices.append(button('همهٔ شبکه‌ها',()=>select(null)));
   for(const op of localNetworks){
    if(!op.is_active||code&&!providerMatch(op,code))continue;
    const item=button(detected?'نمایش بسته‌ها و مبالغ':op.persian_name,()=>select(op),detected?'primary':'network-option');
    if(!detected)item.prepend(...operatorLogo(op.logo_key,op.code));
    choices.append(item);
   }
  }
  input.addEventListener('input',update);update();
  menu.append(catalogControls('service',args,networks.next));return menu;
 }
 const products=await catalogWindow('catalog_products',{game_id:id,visible:'true',...(generic?{provider_or_generic:args.provider}:{provider_id:args.provider}),q:args.q,validity:args.validity,tab_group:args.group},args.cursor);
 const favorite=favorites().includes(id),wrap=panel(game.name,text(game.subtitle),controls(button(favorite?'حذف از علاقه‌مندی‌ها':'افزودن به علاقه‌مندی‌ها',async()=>{const next=favorites().filter(x=>x!==id);if(!favorite)next.push(id);localStorage.setItem('jahannet-favorites:'+session.user.id,JSON.stringify(next));await navigate('service',{...args,id,tab},false);}),button('بسته‌ها',()=>navigate('service',{...args,id,tab:'packages'},false)),button('راهنما',()=>navigate('service',{...args,id,tab:'guide'},false))));
 if(tab==='guide'){wrap.append(text(game.description||'راهنمای دیگری ثبت نشده است.'));return wrap;}
 const all=products.rows.filter(p=>p.game_id===id&&(!p.provider_id||operatorInCountry({id:p.provider_id},game)));
 const validities=[...new Set([args.validity,...all.map(x=>x.validity_label)].filter(Boolean))];
 const filter=form([field('q','جستجوی بسته',args.q||'',{max:100}),validities.length?field('validity','مدت اعتبار',args.validity||'',{options:[['','همه'],...validities.map(x=>[x,x])]}):null,field('group','بخش نمایش',args.group||'',{options:[['','همه'],['PACKAGES','بسته‌ها'],['VARIETY','گزینه‌های دیگر']]})],'نمایش بسته‌ها',d=>navigate('service',{...args,...d,cursor:null,trail:[]},false));
 wrap.append(filter);
 if(!all.length){
  const filtered=Boolean(args.q||args.validity||args.group||args.provider);
  wrap.append(empty(filtered?'بسته‌ای با این فیلترها پیدا نشد.':'برای این خدمت هنوز بستهٔ تأییدشده منتشر نشده است.'),
   controls(filtered?button('پاک کردن فیلترها',()=>navigate('service',{id,chosen:true,networkSelected:true},false)):button('پرسش از پشتیبانی',()=>navigate('support')),
    button('همهٔ خدمات',()=>navigate('services'))));
  return wrap;
 }
 for(const p of all){const price=p[priceKey(profile.currency)],active=canOrderProduct(p,profile.currency,game);wrap.append(recordCard(p.title,[p.amount_label,p.validity_label].filter(Boolean).join(' · '),...operatorLogo(p.provider?.logo_key,p.provider?.code||args.networkCode),p.provider?.persian_name?text(p.provider.persian_name):null,p.description?text(p.description,'muted'):null,text(active?money(price,profile.currency):'خرید فعلاً فعال نیست','price'),button('جزئیات و سفارش',()=>navigate('product',{id:p.id,phone:args.phone,networkCode:args.networkCode}))));}
 wrap.append(catalogControls('service',args,products.next));return wrap;
}
function customerPasswordPage(){
 return panel('تغییر رمز عبور',form([field('current','رمز فعلی','',{type:'password',required:true}),field('password','رمز جدید','',{type:'password',required:true,min:12}),field('confirmation','تکرار رمز جدید','',{type:'password',required:true,min:12})],'تغییر رمز',async(d,f)=>{
 if(d.password!==d.confirmation||d.password===d.current)throw new Error('رمز جدید باید متفاوت و با تکرار آن یکسان باشد.');
 const fresh=await request('auth/password',{login:session.user.phone||profile.email,password:d.current});
 if(fresh.user?.id!==session.user.id)throw new Error('رمز فعلی تأیید نشد.');
 remember(fresh);await mutate('auth/password/change',{password:d.password});f.reset();tell('رمز عبور تغییر کرد.');
 }));
}
function preferencesPage(){
 let prefs={language:'dari',notifications:true};try{prefs={...prefs,...JSON.parse(localStorage.getItem('jahannet-preferences:'+session.user.id)||'{}')};}catch{}
 return panel('زبان و اعلان‌ها',text('انتخاب زبان یک ترجیح محلی است؛ ترجمه کامل پشتو و انگلیسی هنوز آماده نیست.','muted'),form([field('language','زبان',prefs.language,{options:[['dari','دری (اصلی)'],['ps','پشتو (آماده‌سازی)'],['en','English (آماده‌سازی)']]}),field('notifications','دریافت اعلان‌های سفارش روی این دستگاه',prefs.notifications,{type:'checkbox'})],'ذخیره ترجیح دستگاه',d=>{localStorage.setItem('jahannet-preferences:'+session.user.id,JSON.stringify({language:d.language,notifications:!!d.notifications}));tell('ترجیح این دستگاه ذخیره شد.');}));
}

let decisionOwner=null,decisionStart=0,decisionBusy=false,soundContext;
document.addEventListener('pointerdown',()=>{
 if(!window.AudioContext)return;
 try{soundContext??=new AudioContext();if(soundContext.state==='suspended')soundContext.resume().catch(()=>{});}catch{}
},{passive:true});
async function checkDecisions(){
 if(guest||!session?.user?.id||!profile||isAdmin()||document.hidden||!navigator.onLine||busy||dialog.open||decisionBusy)return;
 const owner=session.user.id;
 if(decisionOwner!==owner){decisionOwner=owner;decisionStart=Date.now();return;}
 decisionBusy=true;
 try{
  const prefs=JSON.parse(localStorage.getItem('jahannet-preferences:'+owner)||'{}');
  if(prefs.notifications===false){decisionStart=Date.now();return;}
  const alerts=await rows('notifications',{user_id:owner},'created_at.desc,id.asc',0,20);
  if(session?.user?.id!==owner||dialog.open||document.hidden||busy)return;
  const seen=new Set(JSON.parse(sessionStorage.getItem('decision:'+owner)||'[]'));
  const found=alerts.filter(n=>!seen.has(n.id)&&!n.is_read&&Date.parse(n.created_at)>=decisionStart&&
   ['wallet','order','hawala_status','deposit_approved','deposit_rejected'].includes(n.type)&&
   /ت[أا]یید شد|رد شد|تکمیل شد|لغو و وجه|استرداد وجه/.test(n.type==='hawala_status'?n.body:n.title));
  if(!found.length)return;
  sessionStorage.setItem('decision:'+owner,JSON.stringify([...found.map(n=>n.id),...seen].slice(0,100)));
  openDialog(found[0].title,text(found[0].body),button('دیدن اعلان‌ها',()=>{closeDialog();return navigate('notifications');}));
  if(soundContext?.state==='running'){
   const osc=soundContext.createOscillator(),gain=soundContext.createGain(),now=soundContext.currentTime;
   osc.frequency.value=740;gain.gain.setValueAtTime(.055,now);gain.gain.exponentialRampToValueAtTime(.001,now+.35);
   osc.connect(gain);gain.connect(soundContext.destination);osc.start();osc.stop(now+.36);
  }
 }catch{}finally{decisionBusy=false;}
}
function refreshVisibleData(){
 checkDecisions();

 const safe=['home','wallet','finance','orders','adminOrders','notifications','hawalaList','adminHawala','dashboard','customers','adminDeposits','registrations'];
 if(!guest&&session&&!document.hidden&&navigator.onLine&&!busy&&!dialog.open&&!content.querySelector('form:focus-within')&&Date.now()-lastRefresh>30000&&
 (safe.includes(current.page)||current.page==='hawalaDetail'&&!isAdmin())){
  action(()=>navigate(current.page,current.args,false));
 }
}
document.addEventListener('visibilitychange',refreshVisibleData);
setInterval(refreshVisibleData,30000);

function referenceBalance(wallet,home=false){
 const currency=wallet?.currency||profile.currency,balance=panel(''),label=add(node('div',null,'balance-caption'),text('موجودی'),text(units[currency]||currency,'currency-pill')),amount=text(wallet?money(wallet.balance_minor,currency):'—','balance-amount');
 balance.classList.add('balance-panel');balance.append(label,amount);
 if(home){let hidden=false;const eye=button('پنهان کردن موجودی',()=>{hidden=!hidden;amount.textContent=hidden?'••••':wallet?money(wallet.balance_minor,currency):'—';eye.setAttribute('aria-pressed',String(hidden));eye.setAttribute('aria-label',hidden?'نمایش موجودی':'پنهان کردن موجودی');},'balance-eye');eye.textContent='';eye.setAttribute('aria-label','پنهان کردن موجودی');const img=node('img');img.src='/assets/af_eye_white.png';img.alt='';eye.append(img);balance.append(eye);}
 const action=button(home?'کیف پول':'شارژ حساب',()=>navigate(home?'wallet':'deposit'),'wallet-shortcut'),icon=node('img');icon.src='/assets/jn_wallet.webp';icon.alt='';action.prepend(icon);balance.append(action);
 if(!home)balance.append(controls(button('تراکنش‌ها',()=>navigate('ledger'),'link'),button('گزارش مالی',()=>navigate('finance'),'link')));
 return balance;
}

async function previewPrivateReceipt(path,name){
 const blob=await rawFile(path);const body=node('div');showPreview(Object.assign(blob,{name}),body);
 const url=URL.createObjectURL(blob),link=node('a','دانلود رسید بانکی','primary receipt-download');link.href=url;link.download=name;link.rel='noopener';body.append(link);
 // The bounded blob is released when the dialog closes.
 dialog.addEventListener('close',()=>URL.revokeObjectURL(url),{once:true});
 openDialog('رسید بانکی',body);
}

async function fulfillmentCostEditor(order){
 const current=await rpc('admin_fulfillment_cost',{p_order_id:order.id}),previous=current[0]?.cost_minor??null;
 return panel('بهای مستند تحویل',row('بهای فعلی',previous===null?'ثبت نشده':money(previous,order.currency)),form([field('amount','بهای تحویل — '+units[order.currency],'',{required:true,inputMode:'decimal',dir:'ltr'})],'مرور بهای تحویل',d=>{const amount=minor(d.amount,order.currency,true);return confirmAction('ثبت بهای تحویل',money(amount,order.currency),async()=>{await rpc('admin_set_fulfillment_cost',{p_order_id:order.id,p_cost_minor:amount,p_previous_minor:previous});await navigate('order',{id:order.id},false);});}));
}
async function recoverLegacyCustomer(user){
 const flags=await mutate('assistance',{action:'list'});if(!flags.managerRecoveryEnabled)throw new Error('بازیابی حساب در سرور فعلاً فعال نیست.');
 openDialog('بازیابی همین حساب',row('مشتری',user.full_name),form([field('phone','شماره مالک حساب',user.phone,{type:'tel',required:true,dir:'ltr'}),field('identity','هویت و تذکره را تطبیق دادم',false,{type:'checkbox',required:true}),field('ownership','مالکیت شماره را بررسی کردم',false,{type:'checkbox',required:true})],'صدور کد خصوصی بازیابی',async d=>{const out=await mutate('assistance',{action:'recover_legacy_customer',targetUserId:user.id,phone:phone(d.phone),identityVerified:!!d.identity,phoneOwnershipVerified:!!d.ownership});showCode(out);}));
}

function customerAvatar(){
 const img=node('img');img.width=40;img.height=40;img.alt='';img.src='/assets/jahan_orbit.webp';
 try{const url=new URL(profile.avatar_url||'',location.origin);if(profile.avatar_url&&url.origin===location.origin&&!url.username&&!url.password&&!url.search&&!url.hash){img.src=url.href;img.className='user-avatar';}}catch{}
 img.onerror=()=>{img.onerror=null;img.className='';img.src='/assets/jahan_orbit.webp';};return img;
}
