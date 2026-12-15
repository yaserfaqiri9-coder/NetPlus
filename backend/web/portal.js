import {collectCatalogPages} from './identity-core.mjs';
import {prepareImage} from './upload-image.mjs';
import {PrivatePendingStore} from './private-pending.mjs';
const privatePending=new PrivatePendingStore();
import {ascii,units,money,minor,priceKey,query,contactLink,hawalaStatuses,allowedHawala,hawalaPayload,safeArtwork,afghanPhone,operatorCode} from './core.mjs';

const content=byId('page-content'), nav=byId('portal-nav'), dialog=byId('app-dialog');
let current={page:'home',args:{}}, history=[], generation=0, guest=false, catalogState, catalogAt=0, lastRefresh=0, previewURL;
const pendingReads=new Map(), catalogCache=new Map();
let catalogPending=null,catalogEpoch=0;
const labels={home:'خانه',services:'خدمات',wallet:'کیف پول',deposit:'افزایش موجودی',ledger:'تراکنش‌ها',orders:'سفارش‌ها',notifications:'اعلان‌ها',profile:'حساب کاربری',support:'پشتیبانی',menu:'منو',finance:'گزارش مالی',network:'شبکه',hawala:'حواله',hawalaList:'حواله‌های من',dashboard:'داشبورد مدیریت',customers:'مشتریان',registrations:'درخواست‌های ثبت‌نام',adminOrders:'سفارش‌ها',adminDeposits:'درخواست‌های شارژ',catalog:'کاتالوگ',reports:'گزارش‌ها و تاریخچه',treasury:'صندوق اصلی',paymentMethods:'روش‌های پرداخت',settings:'تنظیمات و اعلان',adminHawala:'حواله‌ها',hawalaSettings:'تنظیمات حواله',assistance:'کمک به حساب',password:'تغییر رمز مدیر',product:'جزئیات بسته',order:'جزئیات سفارش',customer:'جزئیات مشتری'};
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
function openDialog(title,...children){byId('dialog-title').textContent=title;byId('dialog-content').replaceChildren(...children);if(!dialog.open)dialog.showModal();}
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
  catalogAt=Date.now();return catalogState={categories:categories.rows,games:games.rows,products:[],providers:providers.rows,banners:banners.rows};
 })();catalogPending=operation;
 try{return await operation;}finally{if(catalogPending===operation)catalogPending=null;}
}
function pendingKey(kind){return 'jahannet-pending:'+session.user.id+':'+kind;}
function getPending(kind){return privatePending.owner===session?.user.id?privatePending.get(kind):null;}
async function savePending(kind,data){if(privatePending.owner!==session?.user.id)throw new Error('نشست تغییر کرده است.');await privatePending.save(kind,data);}
async function clearPending(kind){await privatePending.remove(kind);}
function uncertainNotice(){return text('پاسخ قطعی دریافت نشد. پیش از درخواست جدید، نتیجه را از تاریخچه بررسی کنید؛ تلاش دوباره با همین کلید انجام می‌شود.','muted');}
async function pendingMutation(kind,path,payload){
 const old=getPending(kind);if(old&&JSON.stringify(old.payload)!==JSON.stringify(payload))throw new Error('ابتدا نتیجهٔ درخواست قبلی را در تاریخچه بررسی کنید.');
 await savePending(kind,{path,payload});
 try{const result=await mutate(path,payload);await clearPending(kind);return result;}
 catch(e){if(e.status&&e.status<500&&![408,409,429].includes(e.status))await clearPending(kind);throw e;}
}
async function rawFile(path,{method='GET',file}={}){
 const bearer=await accessToken();
 const controller=new AbortController(),timer=setTimeout(()=>controller.abort(),30000);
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
 const holder=node('div',null,'file-picker'),input=node('input');input.type='file';input.accept='image/jpeg,image/png,image/webp'+(pdf?',application/pdf':'');input.setAttribute('aria-label','انتخاب رسید بانکی');input.id='receipt-'+crypto.randomUUID();input.className='visually-hidden';const select=node('label',pdf?'انتخاب تصویر یا PDF رسید':'انتخاب تصویر','file-select');select.htmlFor=input.id;
 const preview=node('div'),remove=button('حذف رسید',async()=>{await onFile(null);input.value='';preview.replaceChildren();revokePreview();});
 input.onchange=()=>action(async()=>{const source=input.files[0];if(!source)return;
 const file=source.type==='application/pdf'?source:await prepareImage(source,purpose);
 checkFile(file,pdf);await onFile(file);showPreview(file,preview);});
 add(holder,select,input,preview,remove);return holder;
}
function installNavigation(){
 document.body.dataset.role=guest?'guest':isAdmin()?'admin':'customer';document.body.dataset.page=current.page;
 nav.replaceChildren();const entries=guest?[['services','خدمات'],['login','ورود به حساب']]:isAdmin()?
 [['dashboard',labels.dashboard],['customers',labels.customers],['registrations',labels.registrations],['adminOrders',labels.adminOrders],['adminDeposits',labels.adminDeposits],['adminHawala',labels.adminHawala],['catalog',labels.catalog],['treasury',labels.treasury],['reports',labels.reports],['paymentMethods',labels.paymentMethods],['settings',labels.settings],['hawalaSettings',labels.hawalaSettings],['assistance',labels.assistance],['password',labels.password]]:
 [['home','خانه'],['services','دسته‌بندی‌ها'],['orders','سفارش‌ها'],['hawalaList','حواله‌های من'],['wallet','کیف پول'],['ledger','تراکنش‌ها'],['notifications','اعلان‌ها'],['profile','حساب کاربری'],['menu','منو']];
 for(const [page,label]of entries){const b=button(label,()=>navigate(page),'nav-item');b.dataset.route=page;b.setAttribute('aria-label',label);const art={home:'ref_icon_home.png',services:'ref_icon_grid.png',orders:'ref_icon_docs.png',wallet:'ref_wallet.png',menu:'ref_icon_menu.png',dashboard:'ref_icon_home.png',adminOrders:'ref_icon_docs.png',adminDeposits:'ref_wallet.png',customers:'ref_icon_team.png',settings:'ref_icon_menu.png'}[page];if(art){const img=node('img');img.src='/assets/'+art;img.alt='';b.prepend(img);}if(isAdmin())b.dataset.mobileLabel=({dashboard:'خانه',adminOrders:'سفارش‌ها',adminDeposits:'پرداخت‌ها',customers:'مشتریان',settings:'بیشتر'}[page])||'';else if(!guest)b.dataset.mobileLabel=({home:'خانه',services:'خدمات',orders:'سفارش‌های من',wallet:'کیف پول',menu:'حساب من'}[page])||'';nav.append(b);}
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
 if(page==='services')return guest?guestCatalog(args):services(args);
 if(page==='home')return home();
 if(page==='wallet'||page==='finance')return walletPage();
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
 if(page==='network')return empty('موردی برای نمایش نیست');
 if(page==='currency')return currencyPage();
 if(page==='hawala')return hawalaForm();
 if(page==='hawalaList'||page==='adminHawala')return hawalaList(args,page==='adminHawala');
 if(page==='hawalaDetail')return hawalaDetail(args);
 if(page==='hawalaSettings')return hawalaSettingsPage();
 if(!isAdmin())throw new Error('تأیید دستگاه مدیر لازم است.');
 if(page==='dashboard')return dashboard();
 if(page==='customers')return customersPage(args);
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
async function home(){
 const [wallets,cat,notifications,hs]=await Promise.all([rows('wallets',{user_id:session.user.id},'id.asc'),catalog(),rows('notifications',{user_id:session.user.id},'created_at.desc,id.asc',0,10),read('hawala/settings')]);
 const wallet=wallets[0],balance=referenceBalance(wallet,true);
 const grid=node('div',null,'service-grid');for(const game of cat.games.filter(x=>x.is_active).slice(0,6)){const tile=button(game.name,()=>navigate('service',{id:game.id}),'service-tile');const img=node('img');img.src=safeArtwork(game);img.alt='';tile.prepend(img);grid.append(tile);}
 const hawala=button('حواله',()=>navigate('hawala'),'service-tile');const img=node('img');img.src='/assets/ref_transfer.png';img.alt='';hawala.prepend(img);grid.append(hawala);if(!hs.enabled)hawala.append(node('small','فعلاً غیرفعال','muted'));
 const banner=node('div',null,'banners');cat.banners.filter(x=>x.is_active).forEach(b=>banner.append(button(b.title,()=>navigate('services',{service:b.target_game_id}))));
 const customerRow=add(node('div',null,'customer-identity'),customerAvatar(),add(node('div'),heading(profile.full_name),text(profile.role==='admin'?'مدیر':'مشتری','muted')));customerRow.tabIndex=0;customerRow.role='button';customerRow.setAttribute('aria-label','مشاهده هویت حساب');customerRow.onclick=()=>action(()=>navigate('identity'));customerRow.onkeydown=e=>{if(e.key==='Enter'||e.key===' '){e.preventDefault();customerRow.click();}};
 return [customerRow,balance,panel('محصولات',grid,button('همهٔ خدمات',()=>navigate('services'),'link')),banner,notifications.some(x=>!x.is_read)?button('اعلان‌های تازه',()=>navigate('notifications')):null].filter(Boolean);
}
async function services(args){
 const browsing=!args.q&&!args.service&&!args.provider&&!args.tab&&!args.products;
 const [baseCat,window]=await Promise.all([catalog(),browsing?catalogWindow('games',{is_active:'true',...(args.favorites?{ids:favorites().slice(0,100).join(',')||'no-favorites'}:{})},args.cursor):catalogWindow('catalog_products',{visible:'true',game_id:args.service,provider_id:args.provider,tab_group:args.tab,q:args.q,validity:args.validity},args.cursor)]);
 const cat={...baseCat},wrap=node('div'),all=browsing?[]:window.rows,games=browsing?window.rows:cat.games;
 if(browsing)cat.categories=Array.from(new Map(games.filter(g=>g.category).map(g=>[g.category.id,g.category])).values());
 const filter=form([field('q','جستجوی بسته',args.q||'',{max:100}),field('service','خدمت',args.service||'',{options:[['','همه خدمات'],...games.map(g=>[g.id,g.name])]}),field('provider','اپراتور',args.provider||'',{options:[['','همه اپراتورها'],...cat.providers.filter(p=>p.is_active).map(p=>[p.id,p.persian_name])]}),field('tab','بخش',args.tab||'',{options:[['','همه'],['PACKAGES','بسته‌ها'],['VARIETY','گزینه‌های دیگر']]})],'نمایش',d=>navigate('services',d,false));wrap.append(panel('',filter));
 if(!args.q&&!args.service&&!args.provider&&!args.tab&&!args.products){for(const category of cat.categories.filter(x=>x.is_active)){const group=games.filter(g=>g.category_id===category.id);if(!group.length)continue;const tiles=node('div',null,'service-grid');for(const game of group){const tile=button(game.name,()=>navigate('service',{id:game.id}),'service-tile'),img=node('img');img.src=safeArtwork(game);img.alt='';tile.prepend(img);tiles.append(tile);}wrap.append(panel(category.title,tiles));}wrap.append(controls(button('همه بسته‌ها',()=>navigate('services',{products:'true'})),button('علاقه‌مندی‌ها',()=>navigate('services',{favorites:'true'})),button('حواله',()=>navigate('hawala'))));if(!games.length)wrap.append(empty());wrap.append(catalogControls('services',args,window.next));return wrap;}
 // The server searches parent service names and applies literal, case-insensitive filters before paging.
 const filtered=all;
 const grid=node('div',null,'catalog-grid');for(const p of filtered){const enabled=p.is_active&&BigInt(p[priceKey(profile.currency)]||0)>0n;const card=recordCard(p.title,[p.subtitle,p.amount_label,p.validity_label].filter(Boolean).join(' · '));const img=node('img');img.src=safeArtwork(p);img.alt='';img.className='product-art';card.prepend(img);card.append(text(enabled?money(p[priceKey(profile.currency)],profile.currency):'قیمت و خرید فعلاً در دسترس نیست',enabled?'price':'muted'),button('جزئیات بسته',()=>navigate('product',{id:p.id})));grid.append(card);}
 add(wrap,filtered.length?grid:empty(),catalogControls('services',args,window.next),button('حواله',()=>navigate('hawala'),'link'));return wrap;
}
async function guestCatalog(args){
 const p=new URLSearchParams({kind:'product',q:args.q||'',service:args.service||''});if(args.cursor){p.set('after_at',args.cursor.at);p.set('after_id',args.cursor.id);}
 const [window,services]=await Promise.all([read('storefront-page?'+p,{cache:true}),read('storefront-page?kind=service',{cache:true})]);
 const data=[...services.rows,...window.rows],wrap=node('div'),currency=args.currency||'AFN';
 wrap.append(form([field('q','جستجو',args.q||''),field('service','خدمت',args.service||'',{options:[['','همه خدمات'],...data.filter(x=>x.kind==='service').map(x=>[x.id,x.title])]}),field('currency','ارز نمایش',currency,{options:Object.entries(units).filter(([u])=>['AFN','USD','TOMAN'].includes(u))})],'نمایش',d=>navigate('services',d,false)));
 const products=window.rows,grid=node('div',null,'catalog-grid');
 for(const p of products){const price=p[priceKey(currency)];const card=recordCard(p.title,p.description,text(price&&BigInt(price)>0n?money(price,currency):'قیمت تأییدشده در دسترس نیست','price'),button('ورود برای خرید',()=>{display('login');guest=false;}));const img=node('img');img.src=safeArtwork(p);img.alt='';img.className='product-art';card.prepend(img);grid.append(card);}
 wrap.append(products.length?grid:empty(),catalogControls('services',args,window.next));return wrap;
}
async function productPage({id}){
 const [cat,wallets,page]=await Promise.all([catalog(),rows('wallets',{user_id:session.user.id},'id.asc'),catalogWindow('catalog_products',{id})]),p=page.rows.find(x=>x.id===id);if(!p)throw new Error('بسته در دسترس نیست.');
 const service=p.game,price=p[priceKey(profile.currency)],enabled=p.catalog_visible&&p.is_active&&service?.is_active&&BigInt(price||0)>0n;
 const details=panel(p.title,text(p.subtitle),text(p.description),row('مقدار',p.amount_label),row('اعتبار',p.validity_label||'—'),row('قیمت',enabled?money(price,profile.currency):'خرید بسته فعال نیست'));
 const pending=getPending('purchase');
 if(pending){details.append(uncertainNotice(),button('بررسی سفارش‌ها',()=>navigate('orders')),button('پیگیری همان درخواست',async()=>{const result=await pendingMutation('purchase',pending.path,pending.payload);await navigate('order',{id:(Array.isArray(result)?result[0]:result).id});}));return details;}
 if(!enabled)return details;
 const draft=getPending('checkout')?.product===id?getPending('checkout'):null,generic=service.service_type==='mobile_recharge'&&!p.provider_id,telecom=['mobile_recharge','internet_package'].includes(service.service_type);
 const fields=[field('recipient',telecom?'شماره موبایل دریافت‌کننده':'شناسه بازیکن (Player ID)',draft?.recipient||'',{required:true,min:5,max:128,dir:'ltr'}),field('notes','توضیحات',draft?.notes||'',{multiline:true,max:500})];
 const network=field('network','شبکه دریافت‌کننده',draft?.network||'',{options:[['','انتخاب شبکه'],...cat.providers.filter(x=>x.is_active).map(x=>[x.code,x.persian_name])]});
 if(generic){fields.push(network);fields[0].querySelector('input').addEventListener('input',event=>{const code=operatorCode(event.target.value),provider=cat.providers.find(x=>x.is_active&&(x.code===code||code==='ATOMA'&&x.code==='MTN'));if(provider)network.querySelector('select').value=provider.code;});}
 // Custom-amount credit uses the same server quote contract; all other products use their published price.
 if(service.service_type==='mobile_recharge')fields.push(field('custom','مبلغ دلخواه (اختیاری) — '+units[profile.currency],draft?.custom||'',{inputMode:'decimal',dir:'ltr'}));
 const f=form(fields,'مرور سفارش',async data=>{
 const custom=data.custom?.trim()?minor(data.custom,profile.currency):null,quoted=custom||String(price),recipient=telecom?afghanPhone(data.recipient):ascii(data.recipient).trim(),inferred=telecom?operatorCode(recipient):null,provider=cat.providers.find(x=>x.id===p.provider_id),selectedNetwork=generic?data.network:provider?.code;
 if(generic&&!selectedNetwork)throw new Error('شبکه دریافت‌کننده را انتخاب کنید.');
 if(inferred&&selectedNetwork&&selectedNetwork!==inferred&&!(inferred==='ATOMA'&&selectedNetwork==='MTN'))throw new Error('شماره با شبکه بسته مطابقت ندارد.');
 if(!telecom&&(recipient.length<5||recipient.length>128||/[\u0000-\u001f]/.test(recipient)))throw new Error('شناسه بازیکن معتبر نیست.');
 if(!wallets[0]||BigInt(wallets[0].balance_minor)<BigInt(quoted)){await savePending('checkout',{product:id,...data});openDialog('موجودی کافی نیست',text('برای ادامه خرید، کیف پول را شارژ کنید.'),button('شارژ و بازگشت به خرید',()=>{closeDialog();return navigate('deposit');}));return;}
 const notes=generic?'شبکه: '+selectedNetwork+'\n'+data.notes.trim():data.notes.trim();
 const payload={p_product_id:p.id,p_recipient_id:recipient,p_notes:notes,p_idempotency_key:crypto.randomUUID(),p_expected_currency:profile.currency,p_expected_price_minor:quoted,p_custom_amount_minor:custom};
 await confirmAction('تأیید سفارش',p.title+' · '+money(quoted,profile.currency)+' · '+payload.p_recipient_id,async()=>{const out=await pendingMutation('purchase','rpc/place_order_quoted_v2',payload);await clearPending('checkout');await navigate('order',{id:(Array.isArray(out)?out[0]:out).id});});
 });details.append(f);return details;
}
async function walletPage(){
 const [wallets,deposits,ledger]=await Promise.all([rows('wallets',{user_id:session.user.id},'id.asc'),rows('deposit_requests',{user_id:session.user.id}),rows('ledger_transactions',{user_id:session.user.id},'created_at.desc,id.asc',0,10)]);
 const w=wallets[0],balance=referenceBalance(w,false);
 return [balance,...(getPending('checkout')?[button('بازگشت به خرید ذخیره‌شده',()=>navigate('product',{id:getPending('checkout').product}))]:[]),listPanel('درخواست‌های افزایش موجودی',deposits,d=>recordCard(money(d.amount_minor,d.currency),d.payment_reference,status(d.status),text(d.admin_note),text(date(d.created_at),'muted'))),listPanel('آخرین تراکنش‌ها',ledger,ledgerCard)];
}
function ledgerCard(x){return recordCard(money(x.amount_minor,x.currency),x.description,status(x.direction==='credit'?'approved':'processing'),row('مانده پس از عملیات',money(x.balance_after_minor,x.currency)),row('مرجع',x.reference_id),text(date(x.created_at),'muted'));}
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
 const wrap=panel('درخواست افزایش موجودی',text('رسید بانکی پس از بررسی مدیر تأیید می‌شود.','muted')),selection=field('method','روش پرداخت',methods[0].id,{options:methods.map(m=>[m.id,m.name])}),methodInfo=node('div'),receipt={file:null,path:null};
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
 return [panel('',searchFilter(admin?'adminOrders':'orders',args)),listPanel('سفارش‌ها',visible,x=>recordCard(x.product_title,x.order_number,status(x.status),row('مبلغ',money(x.price_minor,x.currency)),row('دریافت‌کننده',x.recipient_id),text(date(x.created_at),'muted'),button('جزئیات',()=>navigate('order',{id:x.id})))),paging(admin?'adminOrders':'orders',args,offset,data.length)];
}
async function orderPage({id}){
 const data=await rows('orders',{id}),x=data[0];if(!x)throw new Error('سفارش یافت نشد.');const [hist,execution]=await Promise.all([rows('order_status_history',{order_id:id},'created_at.asc,id.asc'),isAdmin()?rpc('jahan_order_execution',{p_order_id:id,p_action:'read',p_note:''}):null]);
 const p=panel(x.product_title,status(x.status),row('شماره سفارش',x.order_number),row('دریافت‌کننده',x.recipient_id),row('مبلغ',money(x.price_minor,x.currency)),text(x.notes),text(x.rejection_reason),text(date(x.created_at),'muted'));
 if(isAdmin()&&!['completed','cancelled'].includes(x.status)){
 const note=field('note','مرجع انجام خدمت یا دلیل لغو','',{required:true,max:500,multiline:true}),mine=execution?.manager===session.user.id,uncertain=execution?.uncertain===true||execution?.state==='uncertain';
 const submitExecution=async actionName=>{await rpc('jahan_order_execution',{p_order_id:id,p_action:actionName,p_note:note.querySelector('textarea').value.trim()});await navigate('order',{id},false);};
 p.append(panel('عملیات اجرایی مدیر',text(execution?.manager?(mine?'مسئول اجرا: شما':'مسئول اجرا: مدیر دیگر'):'بدون مسئول'),note,controls(!execution?.manager?button('گرفتن مسئولیت',()=>submitExecution('claim')):null,mine?button(uncertain?'ثبت رفع ابهام':'ثبت نتیجه نامعلوم',()=>submitExecution(uncertain?'resolved':'uncertain')):null,mine&&!uncertain?button('تکمیل سفارش',()=>confirmAction('تکمیل سفارش','مرجع انجام خدمت بررسی شد.',async()=>{const value=note.querySelector('textarea').value.trim();if(!value)throw new Error('مرجع انجام خدمت لازم است.');await rpc('admin_update_order_status',{p_order_id:id,p_new_status:'completed',p_note:value});await navigate('order',{id},false);})):null,mine&&!uncertain?button('لغو و برگشت وجه',()=>confirmAction('لغو سفارش و برگشت وجه',money(x.price_minor,x.currency)+' به کیف مشتری برمی‌گردد.',async()=>{const value=note.querySelector('textarea').value.trim();if(!value)throw new Error('دلیل لغو لازم است.');await rpc('admin_update_order_status',{p_order_id:id,p_new_status:'cancelled',p_note:value});await navigate('order',{id},false);}), 'danger'):null)));
 }
 if(isAdmin()&&x.status==='completed')p.append(await fulfillmentCostEditor(x),await costEditor({order:id,currency:x.currency}));
 p.append(listPanel('تاریخچه سفارش',hist,h=>recordCard(statuses[h.to_status]||h.to_status,h.note,text(date(h.created_at),'muted'))));return p;
}
async function notificationsPage(args){
 const data=await rows('notifications',{user_id:session.user.id},'created_at.desc,id.asc',Number(args.offset)||0),wrap=node('div');
 wrap.append(button('علامت‌گذاری همه به‌عنوان خوانده‌شده',async()=>{await mutate('data/notifications?user_id='+encodeURIComponent(session.user.id),{is_read:true},'PATCH');await navigate('notifications',{},false);}),listPanel('اعلان‌ها',data,x=>recordCard(x.title,x.body,text(date(x.created_at),'muted'),!x.is_read?button('خوانده شد',async()=>{await mutate('data/notifications?id='+encodeURIComponent(x.id),{is_read:true},'PATCH');await navigate('notifications',args,false);}):null)),paging('notifications',args,Number(args.offset)||0,data.length));return wrap;
}
function profilePage(){
 return panel('حساب کاربری',row('شناسه',profile.id),row('ارز حساب',units[profile.currency]),row('ایمیل',profile.email||'—'),text('شماره تماس اختیاری برای پیگیری سفارش است و شماره ورود حساب را تغییر نمی‌دهد.','muted'),controls(button('هویت حساب',()=>navigate('identity')),button('تغییر رمز عبور',()=>navigate('customerPassword')),button('زبان و اعلان‌ها',()=>navigate('preferences'))),form([field('full_name','نام کامل',profile.full_name,{required:true,min:2,max:100}),field('phone','شماره تماس',profile.phone,{type:'tel',max:20,dir:'ltr'})],'ذخیره مشخصات',async d=>{const saved=await mutate('data/profiles?id='+encodeURIComponent(profile.id),{full_name:d.full_name.trim(),phone:d.phone.trim()?afghanPhone(d.phone):''},'PATCH');profile=Array.isArray(saved)?saved[0]:saved;await navigate('profile',{},false);tell('مشخصات ذخیره شد.');}));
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
 await confirmAction('ارسال درخواست حواله',ascii(d.amount)+' '+units[d.currency]+' · '+d.recipient_name+' · '+d.destination_city,async()=>{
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
 openDialog('ثبت مشتری تأییدشده',form([field('name','نام کامل','',{required:true,min:3,max:100}),field('phone','شماره افغانستان','',{type:'tel',required:true,dir:'ltr'}),field('nationalId','شماره تذکره','',{required:true,min:5,max:32,dir:'ltr'}),field('currency','ارز حساب','AFN',{options:[['AFN','افغانی'],['USD','دالر'],['TOMAN','تومان']]}),field('identity','هویت و تذکره را بررسی کردم',false,{type:'checkbox',required:true}),field('phoneVerified','مالکیت شماره را بررسی کردم',false,{type:'checkbox',required:true})],'ثبت مشتری',async d=>{const out=await mutate('manager/customers/create',{name:d.name.trim(),phone:phone(d.phone),nationalId:ascii(d.nationalId),currency:d.currency,identityVerified:!!d.identity,phoneVerified:!!d.phoneVerified});showCode(out);}));
}
function showCode(out){openDialog('تحویل کد به مشتری تأییدشده',text('کد فقط در این پنجره نمایش داده می‌شود و پس از پایان مهلت معتبر نیست.'),row('کد',out.code),row('مهلت (ثانیه)',out.expiresInSeconds));}
async function customerPage({id}){
 const [users,wallets,ledger,deposits]=await Promise.all([rows('profiles',{id},'id.asc'),rows('wallets',{user_id:id},'id.asc'),rows('ledger_transactions',{user_id:id}),rows('deposit_requests',{user_id:id})]),u=users[0],w=wallets[0];if(!u)throw new Error('مشتری یافت نشد.');
 const wrap=panel(u.full_name,row('تماس',u.phone),row('مانده',w?money(w.balance_minor,w.currency):'—'),status(u.is_active?'approved':'rejected'),button(u.is_active?'غیرفعال‌کردن مشتری':'فعال‌کردن مشتری',()=>confirmAction('تغییر دسترسی مشتری',u.full_name,async()=>{await rpc('admin_set_customer_active',{p_customer_id:id,p_is_active:!u.is_active,p_request_id:crypto.randomUUID()});await navigate('customer',{id},false);})));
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
 if(x.receipt_url&&!x.receipt_url.includes('://'))p.append(button('رسید خصوصی',()=>download('files/receipts/'+x.receipt_url,'deposit-receipt')));
 if(x.status==='pending'){const note=field('note','توضیحات مدیر','',{multiline:true,max:500}),n=()=>note.querySelector('textarea').value.trim();p.append(note,controls(button('تأیید و افزایش موجودی',()=>confirmAction('تأیید پرداخت','پرداخت بانکی '+money(x.amount_minor,x.currency)+' با سند تطبیق داده شد.',async()=>{await rpc('admin_review_deposit_request',{p_deposit_id:x.id,p_approve:true,p_admin_note:n()});await navigate('adminDeposits',args,false);}),'primary'),button('رد درخواست',()=>{if(!n())throw new Error('دلیل رد لازم است.');return confirmAction('رد درخواست شارژ',n(),async()=>{await rpc('admin_review_deposit_request',{p_deposit_id:x.id,p_approve:false,p_admin_note:n()});await navigate('adminDeposits',args,false);});},'danger')));}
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
 wrap.append(listPanel('اسناد صندوق',report.entries||[],x=>recordCard(x.reference,x.reason,row('تغییر',money(x.delta,currency)),row('مانده قبل',money(x.before_minor,currency)),row('مانده بعد',money(x.after_minor,currency)),text(date(x.created_at),'muted'),['opening','funding','allocation'].includes(x.kind)?button('ثبت سند معکوس',()=>openDialog('برگشت سند صندوق',form([field('reason','دلیل برگشت','',{required:true,min:2,max:500,multiline:true})],'مرور برگشت',d=>confirmAction('برگشت سند',x.reference+' · '+d.reason,async()=>{const p={p_entry:x.id,p_reason:d.reason.trim(),p_key:crypto.randomUUID()};await pendingMutation('treasury-'+currency,'rpc/jahan_treasury_reverse',p);await navigate('treasury',args,false);})))):null)),paging('treasury',args,offset,(report.entries||[]).length));return wrap;
}
async function costEditor({product=null,order=null,currency='AFN'}){
 const key=crypto.randomUUID(),request={p_product:product,p_order:order,p_currency:currency,p_amount:null,p_key:key,p_document:'',p_previous:null},old=await rpc('jahan_cost',request);
 return panel(product?'قیمت خرید داخلی':'مصارف مرتبط سفارش',product?controls(...['AFN','USD','TOMAN'].map(unit=>button(unit,async()=>openDialog('سند قیمت خرید',await costEditor({product,currency:unit}))))):null,row('مبلغ فعلی',old?.amount_minor!==undefined?money(old.amount_minor,currency):'ثبت نشده'),form([field('amount','مبلغ — '+units[currency],'',{required:true,inputMode:'decimal'}),field('document','مرجع سند','',{required:true,min:2,max:200})],'ثبت سند هزینه',d=>confirmAction('ثبت هزینه مستند',d.amount+' '+units[currency],async()=>{await rpc('jahan_cost',{...request,p_amount:minor(d.amount,currency,true),p_document:d.document.trim(),p_previous:old?.id||null});closeDialog();tell('سند هزینه ذخیره شد.');})));
}

const catalogFields={
 products:[['title','نام بسته','text'],['game_id','خدمت','game'],['provider_id','اپراتور','provider'],['subtitle','زیرعنوان','text'],['amount_label','مقدار یا حجم','text'],['validity_label','اعتبار','text'],['description','توضیحات','textarea'],['tab_group','بخش نمایش','tab'],['price_afn','قیمت افغانی','moneyAFN'],['price_usd_minor','قیمت دالر','moneyUSD'],['price_toman','قیمت تومان','moneyTOMAN'],['image_key','تصویر','image'],['sort_order','ترتیب','integer'],['catalog_visible','نمایش در کاتالوگ','boolean'],['is_active','فروش فعال','boolean']],
 games:[['name','نام خدمت','text'],['category_id','دسته‌بندی','category'],['subtitle','زیرعنوان','text'],['description','توضیحات','textarea'],['badge_text','نشان کارت','text'],['service_type','نوع خدمت','service'],['requires_player_id','نیاز به شناسه بازیکن','boolean'],['image_key','تصویر','image'],['is_popular','خدمت محبوب','boolean'],['is_active','خدمت فعال','boolean']],
 telecom_providers:[['name','نام انگلیسی','text'],['persian_name','نام نمایشی','text'],['code','کد یکتا','text'],['brand_color_hex','رنگ ARGB (عدد)','integer'],['is_active','اپراتور فعال','boolean']],
 categories:[['title','نام دسته‌بندی','text'],['slug','شناسه متنی','text'],['type','نوع دسته','categoryType'],['sort_order','ترتیب','integer'],['is_active','دسته‌بندی فعال','boolean']],
 banners:[['title','عنوان','text'],['subtitle','زیرعنوان','text'],['badge','نشان','text'],['target_game_id','خدمت مقصد','game'],['image_key','تصویر','image'],['sort_order','ترتیب','integer'],['is_active','بنر فعال','boolean']]
};
async function catalogPage(args){
 const table=args.table||'products',titles={products:'بسته‌ها',games:'خدمات',telecom_providers:'اپراتورها',categories:'دسته‌بندی‌ها',banners:'بنرها'},data=await rows(table,{},'id.asc',Number(args.offset)||0),cat=await catalog(),wrap=node('div');
 wrap.append(controls(...Object.entries(titles).map(([key,title])=>button(title,()=>navigate('catalog',{table:key},false)))),button('افزودن '+titles[table],()=>catalogEditor(table,null,cat),'primary'),listPanel(titles[table],data,x=>recordCard(x.title||x.persian_name||x.name,x.subtitle||x.id,status(x.is_active?'approved':'rejected'),table==='products'?row('نمایش کاتالوگ',x.catalog_visible?'قابل نمایش':'پنهان'):null,button('ویرایش',()=>catalogEditor(table,x,cat)),table==='products'?button('قیمت خرید داخلی',async()=>openDialog('سند قیمت خرید',await costEditor({product:x.id,currency:args.costCurrency||'AFN'}))):null,table==='banners'?button('بایگانی',()=>confirmAction('بایگانی بنر',x.title,async()=>{await mutate('data/banners',{...x,is_active:false});await navigate('catalog',args,false);})) :null)),paging('catalog',{table},Number(args.offset)||0,data.length));return wrap;
}
async function catalogEditor(table,old,baseCat){
 const cat={...baseCat};
 for(const [key,type,list]of [['game_id','games','games'],['target_game_id','games','games'],['provider_id','telecom_providers','providers'],['category_id','categories','categories']]){
  if(old?.[key]&&!cat[list].some(x=>x.id===old[key])){const p=await catalogWindow(type,{id:old[key]});cat[list]=[...cat[list],...p.rows];}
 }
 const defaults=table==='products'?{game_id:cat.games[0]?.id||'',provider_id:null,title:'',subtitle:'',tab_group:'PACKAGES',amount_label:'',validity_label:null,description:'',price_afn:'0',price_usd_minor:'0',price_toman:'0',is_active:false,catalog_visible:false,sort_order:0,image_key:''}:
 table==='games'?{category_id:cat.categories[0]?.id||'',name:'',subtitle:'',description:'',image_key:'np_digital',badge_text:'',service_type:'game_topup',requires_player_id:true,is_popular:false,is_active:false}:
 table==='categories'?{title:'',slug:'category_'+crypto.randomUUID().replace(/-/g,''),type:'other',sort_order:0,is_active:false}:
 table==='banners'?{title:'',subtitle:'',badge:'',image_key:'np_pubg',target_game_id:cat.games[0]?.id||'',sort_order:0,is_active:false}:
 {name:'',persian_name:'',code:'',brand_color_hex:4278220255,is_active:false};
 const original=old||{id:crypto.randomUUID(),...defaults},inputs=[],choices={
 game:cat.games.map(x=>[x.id,x.name]),provider:[['','بدون اپراتور'],...cat.providers.map(x=>[x.id,x.persian_name])],category:cat.categories.map(x=>[x.id,x.title]),
 tab:[['PACKAGES','بسته‌ها'],['VARIETY','گزینه‌های دیگر']],service:[['game_topup','شارژ بازی'],['mobile_recharge','کردیت موبایل'],['internet_package','بسته اینترنت'],['other_service','خدمات دیجیتال']],categoryType:[['games','بازی‌ها'],['internet','اینترنت'],['recharge','کردیت موبایل'],['other','خدمات دیگر']]
 };
 for(const [key,label,type]of catalogFields[table]){
 let value=original[key],opts={required:!['subtitle','description','badge','badge_text','validity_label','image_key','provider_id'].includes(key),max:type==='textarea'?2000:300};
 if(type==='boolean'){opts={type:'checkbox'};}else if(choices[type])opts={options:choices[type]};
 else if(type==='textarea')opts.multiline=true;
 else if(type==='integer'){opts.inputMode='numeric';opts.dir='ltr';}
 else if(type.startsWith('money')){const unit=type.slice(5);value=unit==='USD'?(BigInt(value||0)/100n).toString()+'.'+String(BigInt(value||0)%100n).padStart(2,'0'):String(value||0);opts.inputMode='decimal';opts.dir='ltr';}
 const input=field(key,label,value,opts);
 const reference={game:['games','games','name'],provider:['telecom_providers','providers','persian_name'],category:['categories','categories','title']}[type];
 if(reference){
  const select=input.querySelector('select'),search=node('input');search.type='search';search.placeholder='جستجو در '+label;search.maxLength=100;search.setAttribute('aria-label','جستجو در '+label);
  let cursor=null,epoch=0;
  const load=async next=>{
   const own=++epoch,owner=session?.user.id,page=await catalogWindow(reference[0],{q:search.value.trim()},next?cursor:null);
   if(own!==epoch||owner!==session?.user.id||!input.isConnected)return;
   const selected=cat[reference[1]].find(x=>x.id===select.value),kept=selected?[selected]:[];
   cat[reference[1]]=Array.from(new Map([...kept,...page.rows].map(x=>[x.id,x])).values());
   const prior=select.value;select.replaceChildren();
   for(const [id,title]of [...(type==='provider'?[['','بدون اپراتور']]:[]),...cat[reference[1]].map(x=>[x.id,x[reference[2]]])]){
    const o=node('option',title);o.value=id;select.append(o);
   }
   if([...select.options].some(o=>o.value===prior))select.value=prior;cursor=page.next;more.disabled=!cursor;
  };
  const more=button('صفحه بعد گزینه‌ها',()=>load(true));more.disabled=true;
  input.append(search,controls(button('جستجوی گزینه‌ها',()=>load(false)),more));
 }
 if(old&&((table==='games'&&['service_type','requires_player_id'].includes(key))||(table==='categories'&&['slug','type'].includes(key))||(table==='telecom_providers'&&key==='code')))input.querySelector('input,select').disabled=true;
 inputs.push(input);
 }
 let imagePath=original.image_key;
 if(catalogFields[table].some(x=>x[2]==='image'))inputs.push(panel('تصویر کاتالوگ',picker(async file=>{
 if(!file)return;const normalized=file;imagePath='np_media_'+crypto.randomUUID().replace(/-/g,'')+'.jpg';await rawFile('files/catalog-media/'+imagePath,{method:'POST',file:normalized});inputs.find(el=>el.querySelector('[name="image_key"]'))?.querySelector('input').setAttribute('value',imagePath);const imageInput=inputs.find(el=>el.querySelector('[name="image_key"]'))?.querySelector('input');if(imageInput)imageInput.value=imagePath;
 },false,'catalog')));
 const f=form(inputs,'مرور و ذخیره',async d=>{
 const payload={};for(const [key,,type]of catalogFields[table]){
 if(type==='boolean')payload[key]=Object.hasOwn(d,key);
 else if(type.startsWith('money'))payload[key]=minor(d[key],type.slice(5),true);
 else if(type==='integer'){const raw=ascii(d[key]);if(!/^\d+$/.test(raw)||!Number.isSafeInteger(Number(raw)))throw new Error('عدد ترتیب یا رنگ معتبر نیست.');payload[key]=Number(raw);}
 else payload[key]=Object.hasOwn(d,key)?d[key].trim():original[key];
 if(['provider_id','validity_label'].includes(key)&&payload[key]==='')payload[key]=null;
 }
 if(table==='products'&&payload.is_active){if(!payload.catalog_visible||!cat.games.some(g=>g.id===payload.game_id&&g.is_active)||payload.provider_id&&!cat.providers.some(p=>p.id===payload.provider_id&&p.is_active)||!['price_afn','price_usd_minor','price_toman'].some(k=>BigInt(payload[k])>0n))throw new Error('برای فروش، مشخصات، خدمت فعال و قیمت مثبت تأییدشده لازم است.');}
 if(table==='games'&&payload.is_active&&!cat.categories.some(c=>c.id===payload.category_id&&c.is_active))throw new Error('دسته‌بندی فعال لازم است.');
 if(table==='telecom_providers')payload.code=payload.code.toUpperCase();
 payload.id=original.id;
 confirmAction('ذخیره کاتالوگ',(payload.title||payload.name||payload.persian_name)+' · '+(payload.is_active?'فعال':'غیرفعال'),async()=>{await mutate('data/'+table,payload);closeDialog();await navigate('catalog',{table},false);});
 });openDialog(old?'ویرایش کاتالوگ':'افزودن به کاتالوگ',f);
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
 out.push(panel('درخواست در انتظار پیگیری',uncertainNotice(),button('پیگیری همان درخواست '+({purchase:'خرید',deposit:'شارژ',hawala:'حواله'}[kind]),async()=>{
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
async function servicePage(args){
 const {id,tab='packages'}=args;
 const [cat,service,products]=await Promise.all([catalog(),catalogWindow('games',{id}),catalogWindow('catalog_products',{game_id:id,visible:'true'},args.cursor)]),game=service.rows[0];if(!game)throw new Error('خدمت در دسترس نیست.');
 const favorite=favorites().includes(id),wrap=panel(game.name,text(game.subtitle),controls(button(favorite?'حذف از علاقه‌مندی‌ها':'افزودن به علاقه‌مندی‌ها',async()=>{const next=favorites().filter(x=>x!==id);if(!favorite)next.push(id);localStorage.setItem('jahannet-favorites:'+session.user.id,JSON.stringify(next));await navigate('service',{id,tab},false);}),button('بسته‌ها',()=>navigate('service',{id,tab:'packages'},false)),button('راهنما',()=>navigate('service',{id,tab:'guide'},false))));
 if(tab==='guide'){wrap.append(text(game.description||'راهنمای دیگری ثبت نشده است.'));return wrap;}
 const all=products.rows;
 if(!all.length){wrap.append(empty());return wrap;}
 const filter=form([field('provider','اپراتور','',{options:[['','همه'],...cat.providers.filter(x=>x.is_active).map(x=>[x.id,x.persian_name])]}),field('validity','مدت اعتبار','',{options:[['','همه'],...Array.from(new Set(all.map(x=>x.validity_label).filter(Boolean))).map(x=>[x,x])]}),field('tab','بخش نمایش','',{options:[['','همه'],['PACKAGES','بسته‌ها'],['VARIETY','گزینه‌های دیگر']]})],'نمایش بسته‌ها',d=>navigate('services',{service:id,...d},false));
 wrap.append(filter);
 for(const p of all){const price=p[priceKey(profile.currency)],active=p.is_active&&BigInt(price||0)>0n;wrap.append(recordCard(p.title,[p.amount_label,p.validity_label].filter(Boolean).join(' · '),text(active?money(price,profile.currency):'خرید فعلاً فعال نیست','price'),button('جزئیات و سفارش',()=>navigate('product',{id:p.id}))));}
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

function refreshVisibleData(){
 const safe=['home','wallet','finance','orders','adminOrders','notifications','hawalaList','adminHawala','dashboard','customers','adminDeposits','registrations'];
 if(!guest&&session&&!document.hidden&&navigator.onLine&&!busy&&!dialog.open&&Date.now()-lastRefresh>30000&&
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
 const action=button(home?'کیف پول':'شارژ حساب',()=>navigate(home?'wallet':'deposit'),'wallet-shortcut'),icon=node('img');icon.src='/assets/af_wallet_action.png';icon.alt='';action.prepend(icon);balance.append(action);
 if(!home)balance.append(button('تراکنش‌ها',()=>navigate('ledger'),'link'));
 return balance;
}

async function previewPrivateReceipt(path,name){
 const blob=await rawFile(path);const body=node('div');showPreview(Object.assign(blob,{name}),body);
 const url=URL.createObjectURL(blob),link=node('a','دانلود رسید','contact');link.href=url;link.download=name;link.rel='noopener';body.append(link);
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
 openDialog('بازیابی همین حساب',row('مشتری',user.full_name),form([field('phone','شماره مالک حساب',user.phone,{type:'tel',required:true,dir:'ltr'}),field('identity','هویت و تذکره را تطبیق دادم',false,{type:'checkbox',required:true}),field('ownership','مالکیت شماره را بررسی کردم',false,{type:'checkbox',required:true})],'صدور کد خصوصی بازیابی',async d=>{const out=await mutate('assistance',{action:'recover_legacy_customer',targetUserId:user.id,phone:afghanPhone(d.phone),identityVerified:!!d.identity,phoneOwnershipVerified:!!d.ownership});showCode(out);}));
}

function customerAvatar(){
 const img=node('img');img.width=40;img.height=40;img.alt='';img.src='/assets/jahan_orbit.webp';
 try{const url=new URL(profile.avatar_url||'',location.origin);if(profile.avatar_url&&url.origin===location.origin&&!url.username&&!url.password&&!url.search&&!url.hash){img.src=url.href;img.className='user-avatar';}}catch{}
 img.onerror=()=>{img.onerror=null;img.className='';img.src='/assets/jahan_orbit.webp';};return img;
}
