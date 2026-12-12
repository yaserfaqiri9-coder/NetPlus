'use strict';
const byId = id => document.getElementById(id);
const sections = ['login','register','recover','personal','payments','customers','treasury','wallet','manager','storefront','history'];
let session, profile, selected, detailOpener, kind='customer', busy = false;

function tell(message = '', error = false) {
  const box = byId('notice');
  box.textContent = message;
  box.hidden = !message;
  box.classList.toggle('error', error);
}
function display(id) {
  sections.forEach(key => { byId(key).hidden = key !== id; });
  byId('logout').hidden = !session;
  document.body.classList.toggle('signed-in', Boolean(session));
  const customer=Boolean(session&&profile?.role==='customer');
  document.body.classList.toggle('has-account-menu', Boolean(session?.manager_access)||customer);
  byId('customer-menu').hidden = !customer;
  byId('guest-return').hidden = Boolean(session);
  byId('menu').hidden = !session?.manager_access;
  document.querySelectorAll('[data-target]').forEach(b=>b.setAttribute('aria-pressed',String(b.dataset.target===id)));
  hidePasswords();
  document.title = byId(id).querySelector('h1').textContent + ' | جهان‌نت';
  byId(id).querySelector('h1').focus();
}
function closeDetail() {
  selected = null;
  byId('detail').hidden = true;
  ['detail-name','detail-phone','detail-id'].forEach(id => { byId(id).textContent = ''; });
  byId('approve-form').reset();
  byId('reject-form').reset();
  byId('detail').querySelector('details').open = false;
  detailOpener = null;
}
function reset() {
  currency='AFN'; treasuryPeriod='all'; snapshot=null; byId('fund').open=false;
  session = null; profile = null; byId("menu").hidden=true;
  closeDetail();
  ['clients','deposits','methods','totals','entries','catalog-services','catalog-records','history-records'].forEach(id=>byId(id).replaceChildren());
  document.querySelectorAll('form').forEach(form => form.reset());
  byId('queue').replaceChildren(); byId('amount').textContent = ''; byId('customer-name').textContent = '';
  chooseRole('customer'); display('login');
}
function digits(text) {
  return text.replace(/[۰-۹]/g, c => String(c.charCodeAt(0) - 1776))
             .replace(/[٠-٩]/g, c => String(c.charCodeAt(0) - 1632));
}
function phone(text) {
  const match=/^(?:(?:\+|00)?93)?0?(7[0-9]{8})$/.exec(digits(text).replace(/[\s().‎‏‐‑‒–—―-]/gu,''));
  return match ? '+93'+match[1] : '';
}
const descriptions = {
  invalid_credentials:'نام کاربری، شماره یا رمز عبور درست نیست.', initial_password_expired:'مهلت رمز موقت به پایان رسیده است.',
  personal_password_required:'رمز شخصی تازه و متفاوت از رمز اولیه وارد کنید.',
  credentials_rejected:'رمز فعلی درست نیست.', manager_required:'دسترسی مدیر لازم است.',
  migration_read_only:'ثبت مالی موقتاً بسته است.', session_expired:'نشست پایان یافته است. دوباره وارد شوید.',
  '23505':'این سند قبلاً ثبت شده است.', 'duplicate document':'این سند قبلاً ثبت شده است.',
  'documented opening required':'ابتدا افتتاحیهٔ این ارز را ثبت کنید.',
  'insufficient treasury balance':'موجودی قابل تخصیص صندوق کافی نیست.',
  'request conflict':'مشخصات سند با درخواست قبلی مطابقت ندارد.',
  'موجودی مشتری برای کسر کافی نیست':'موجودی کیف پول مشتری برای کسر کافی نیست.',
  DEPOSIT_DUPLICATE:'این مرجع پرداخت قبلاً ثبت شده است.',
  DEPOSIT_DUPLICATE_CREDIT:'این پرداخت قبلاً به کیف پول منتقل شده است.',
  DEPOSIT_ALREADY_REVIEWED:'درخواست قبلاً بررسی شده است.',
  PAYMENT_REFERENCE_REQUIRED:'شماره پیگیری معتبر با حداقل سه نویسه وارد کنید.',
  PAYMENT_METHOD_CHANGED:'روش پرداخت تغییر کرده است. معلومات را تازه کنید.',
  DEPOSIT_INPUT_INVALID:'مبلغ و شماره پیگیری پرداخت را بررسی کنید.',
  WALLET_CURRENCY_CHANGED:'واحد پول کیف پول تغییر کرده است. معلومات را تازه کنید.',
  concurrent_change:'معلومات هم‌زمان تغییر کرد. پیش از ثبت دوباره دفتر را تازه کنید.',
  'invalid document':'مرجع سند، مبلغ و دلیل را بررسی کنید.',
  invalid_login:'شماره موبایل یا نام کاربری معتبر وارد کنید.',
  invitation_invalid_or_expired:'کد بازیابی معتبر نیست یا مهلت آن گذشته است.',
  registration_verification_required:'هویت و مالکیت شمارهٔ متقاضی را دوباره بررسی کنید.',
  registration_reason_required:'دلیل رد درخواست را وارد کنید.',
  registration_password_unavailable:'رمز ثبت‌نام در دسترس نیست. وضعیت درخواست را بررسی کنید.',
  already_reviewed:'این درخواست قبلاً بررسی شده است.', rate_limit:'درخواست‌های زیادی ارسال شد. کمی بعد دوباره تلاش کنید.'
};
async function request(path, data, bearer) {
  const headers = { Accept:'application/json' };
  if (data !== undefined) headers['Content-Type'] = 'application/json';
  if (bearer) headers.Authorization = 'Bearer ' + bearer;
  const abort = new AbortController(), timer = setTimeout(() => abort.abort(), 20000);
  try {
    const response = await fetch('/api/' + path, { method:data === undefined ? 'GET' : 'POST',
      headers, body:data === undefined ? undefined : JSON.stringify(data), credentials:'omit', cache:'no-store', redirect:'error', signal:abort.signal });
    const text = await response.text();
    if (!response.ok) {
      let code, message; try { ({code,message} = JSON.parse(text)); } catch {}
      const error = new Error(descriptions[code] || descriptions[message] || (response.status === 429 ? descriptions.rate_limit : 'درخواست انجام نشد. اتصال و مشخصات واردشده را بررسی کنید.'));
      error.status = response.status;

      throw error;
    }
    return JSON.parse(text, (key, value, context) => {
      if (typeof value === 'number' && !Number.isSafeInteger(value)) {
        if (context?.source && /^-?\d+$/.test(context.source)) return context.source;
        if (!Number.isSafeInteger(value)) throw new Error('خواندن دقیق این موجودی به مرورگر به‌روز نیاز دارد.');
      }
      return value;
    });
  } finally { clearTimeout(timer); }
}
function remember(result) {
  if (!result.access_token || !result.refresh_token || !result.user?.id) throw new Error('پاسخ ورود کامل نیست.');
  session = { ...result, until:Date.now() + Number(result.expires_in) * 1000 };
  byId('logout').hidden = false;
}
async function auth(path, data) {
  if (!session) throw new Error(descriptions.session_expired);
  if (Date.now() > session.until - 30000) {
    try { remember(await request('auth/refresh',{refresh_token:session.refresh_token})); }
    catch (e) { if ([401,403].includes(e.status)) reset(); throw e; }
  }
  try { return await request(path, data, session.access_token); }
  catch (e) { if (e.status === 401) reset(); throw e; }
}
async function action(work) {
  if (busy) return;
  busy = true;
  document.querySelector('main').setAttribute('aria-busy','true');
  byId('loading').hidden = false;
  const controls = [...document.querySelectorAll('button:not([disabled])')].filter(b=>!b.closest('dialog'));
  controls.forEach(b => b.disabled = true);
  tell();
  try { await work(); }
  catch (e) {
    const message = ['AbortError','TypeError'].includes(e.name) ? 'ارتباط کامل نشد. پیش از تکرار، وضعیت ثبت را بررسی کنید.' : e.message;
    tell(message, true);
  } finally { document.querySelector('main').removeAttribute('aria-busy'); byId('loading').hidden = true; busy = false; controls.forEach(b => b.disabled = false); }
}
function submit(id, work) {
  byId(id).addEventListener('submit', event => { event.preventDefault(); const f=event.currentTarget; action(()=>work(f,Object.fromEntries(new FormData(f)))); });
}
document.querySelectorAll('[data-page]').forEach(b => b.onclick = () => {
  ['login-form','register-form','recover-form'].forEach(id => byId(id).reset()); tell();
  if(b.dataset.page==='storefront')return action(()=>navigate('storefront'));
  display(b.dataset.page);
});
async function signedOut() {
  try { if (session) await auth('auth/logout',{}); } finally { reset(); }
}
byId('logout').onclick = () => action(signedOut);
window.addEventListener('pageshow', event => { if (event.persisted) reset(); });

submit('register-form', async (form, data) => {
  validatePassword(data);
  data.phone = phone(data.phone);
  if (!/^\+937\d{8}$/.test(data.phone)) throw new Error('شمارهٔ موبایل افغانستان را کامل وارد کنید.');
  if (data.password !== data.confirmation) throw new Error('رمز و تکرار آن یکسان نیستند.');
  await request('auth/register',data); form.reset(); display('login'); tell('درخواست ارسال شد. پس از تأیید مدیر با شماره و رمز خود وارد شوید.');
});
submit('login-form', async (form, data) => {
  data.kind=kind;
  if(kind==='customer' && !(data.login=phone(data.login)))throw new Error('شماره موبایل معتبر افغانستان وارد کنید.');
  const result = await request('auth/password',data); form.reset();
  if (result.registration_status === 'pending') { tell('درخواست ثبت‌نام شما در انتظار تأیید مدیر است.'); return; }
  if (result.registration_status === 'rejected') { tell('درخواست رد شده است. ' + (result.reason || ''),true); return; }
  remember(result);
  try {
    const rows = await auth('data/profiles?id=eq.' + encodeURIComponent(session.user.id));
    profile = rows.find(row=> row.id===session.user.id);
    if (!profile || !profile.is_active) throw new Error('حساب فعال پیدا نشد.');
    if (profile.role === 'admin') {
      if(session.user.app_metadata?.owner_bootstrap) {
        byId('return').hidden=true; display('personal'); return;
      }
      if(!session.manager_access) { await signedOut(); throw new Error(descriptions.manager_required); }
      await navigate('manager');
    } else { display('wallet'); await wallet(); }
  } catch(e) { if (!profile?.is_active && session) await signedOut().catch(()=>{}); throw e; }
});
async function wallet() {
  byId('methods').replaceChildren();
  byId('customer-name').textContent = profile.full_name;
  const rows = await auth('data/wallets?user_id=eq.'+encodeURIComponent(session.user.id));
  const row=rows.find(x=>x.user_id===session.user.id);
  if(!row){byId('amount').textContent='کیف پول یافت نشد';return;}
  const amount=BigInt(row.balance_minor);
  const unit={AFN:'افغانی',USD:'دالر',TOMAN:'تومان'}[row.currency];
  if (!unit || amount<0n) throw new Error('اطلاعات کیف پول قابل نمایش نیست.');
  byId('amount').textContent=money(amount,row.currency);
  await paymentMethods(row.currency);
}
byId('refresh-wallet').onclick=()=>action(wallet);

async function list() {
  closeDetail();const queue=byId('queue');queue.replaceChildren();
  const rows=await auth('manager/registrations');
  if(!rows.length){const p=document.createElement('p');p.className='empty';p.textContent='درخواستی در انتظار بررسی نیست.';queue.append(p);return;}
  for(const row of rows){
    const line=document.createElement('div'), label=document.createElement('div'), name=document.createElement('bdi'), phoneLabel=document.createElement('small'), button=document.createElement('button');
    line.className='row';name.textContent=row.name;phoneLabel.dir='ltr';phoneLabel.textContent=[row.phone,row.province].filter(Boolean).join(' · ');
    label.append(name,phoneLabel);button.className='quiet';button.textContent='بررسی';button.type='button';button.onclick=()=>action(()=>inspect(row,button));line.append(label,button);queue.append(line);
  }
}
async function inspect(row,opener){
  closeDetail();
  const data=await auth('manager/registrations/'+encodeURIComponent(row.id),{action:'inspect'});
  if(typeof data.nationalId!=='string')throw new Error('درخواست دیگر برای بررسی در دسترس نیست.');
  selected=row; detailOpener=opener; byId('detail-name').textContent=row.name;byId('detail-phone').textContent=row.phone;byId('detail-id').textContent=data.nationalId;
  byId('detail').hidden=false;byId('detail-heading').focus();
}
submit('approve-form',async(form,data)=>{
  if(!selected || !data.identity || !data.phone)throw new Error('تأیید هویت و مالکیت شماره لازم است.');
  await auth('manager/registrations/'+encodeURIComponent(selected.id),{action:'approve',identityVerified:true,phoneVerified:true,verifiedPhone:selected.phone});
  await list();tell('ثبت‌نام تأیید شد. مشتری اکنون می‌تواند وارد شود.');
});
submit('reject-form',async(form,data)=>{
  if(!selected || !data.reason.trim())throw new Error('دلیل رد را برای مشتری بنویسید.');
  await auth('manager/registrations/'+encodeURIComponent(selected.id),{action:'reject',reason:data.reason.trim()});
  await list();tell('رد درخواست با دلیل ثبت شد.');
});
byId('close-detail').onclick=()=>{const opener=detailOpener;closeDetail();opener?.focus();};
byId('reload').onclick=()=>action(list);

function chooseRole(next) {
  kind=next;
  byId('login-form').reset();
  const field=byId('login-form').elements.login;
  const admin=kind==='admin';
  byId('customer-tab').setAttribute('aria-pressed',String(!admin));
  byId('manager-tab').setAttribute('aria-pressed',String(admin));
  byId('login-label').textContent=admin?'نام کاربری یا ایمیل مدیر':'شمارهٔ موبایل';
  byId('login-hint').textContent=admin?'معلومات حساب مدیریتی خود را وارد کنید.':'با ۰۷ یا ‎+۹۳ وارد کنید.';
  field.type=admin?'text':'tel';
  field.inputMode=admin?'text':'tel';
  field.placeholder=admin?'نام کاربری یا ایمیل':'07xx xxx xxx';
  field.maxLength=admin?254:64;
  byId('signup').hidden=admin;
  byId('guest-entry').hidden=admin;
  hidePasswords(); tell();
}
byId('manager-tab').onclick=()=>chooseRole('admin');
byId('customer-tab').onclick=()=>chooseRole('customer');

function element(tag,text,style) {
  const node=document.createElement(tag);
  if(text!=null)node.textContent=text;
  if(style)node.className=style;
  return node;
}
for(const field of document.querySelectorAll('input[type=password]')){
  const wrap=element('span',null,'secret');
  const toggle=element('button','نمایش','link');
  toggle.type='button';
  toggle.setAttribute('aria-pressed','false');
  field.dir='ltr';
  field.replaceWith(wrap);wrap.append(field,toggle);
  toggle.onclick=()=>{
    field.type=field.type==='text'?'password':'text';
    toggle.textContent=field.type==='text'?'پنهان':'نمایش';
    toggle.setAttribute('aria-pressed',String(field.type==='text'));
  };
}
function hidePasswords(){
  for(const field of document.querySelectorAll('.secret input')){
    field.type='password'; field.nextElementSibling.textContent='نمایش';
    field.nextElementSibling.setAttribute('aria-pressed','false');
  }
}
function validatePassword(data) {
  if([...data.password].length<6 || new TextEncoder().encode(data.password).length>72)
    throw new Error('رمز باید حداقل ۶ نویسه و حداکثر ۷۲ بایت باشد.');
  if(data.password!==data.confirmation)throw new Error('رمزها یکسان نیستند.');
}
submit('recover-form',async(form,data)=>{
  validatePassword(data);
  await request('assistance',{action:'redeem',code:data.code.toLowerCase(),password:data.password});
  form.reset(); display('login'); tell('رمز جدید ثبت شد. دوباره وارد شوید.');
});
submit('password-form',async(form,data)=>{
  validatePassword(data);
  await auth('auth/password/change',{current_password:data.current_password,password:data.password});
  if(session.manager_access || profile.role==='customer')await signedOut();
  else reset();
  tell('رمز جدید ثبت شد. دوباره وارد شوید.');
});
byId('return').onclick=()=>action(()=>navigate(session.manager_access?'manager':'wallet'));
async function navigate(page){
  closeDetail(); byId('password-form').reset(); byId('return').hidden=false;
  display(page);
  const load={manager:list,customers:clients,payments:deposits,treasury,wallet,history,storefront};
  if(load[page]) await load[page]();
}
document.querySelectorAll('[data-target]').forEach(b=>b.onclick=()=>action(()=>navigate(b.dataset.target)));
const rpc=(name,data)=>auth('rpc/'+name,data);
function money(value,currency){
  if(value==null)return '—';
  const unit={AFN:'افغانی',USD:'دالر',TOMAN:'تومان'}[currency];
  if(!unit)throw new Error('واحد پول قابل نمایش نیست.');
  const n=BigInt(value), v=n<0n?-n:n;
  const number=currency==='USD'?(v/100n).toLocaleString('en-US')+'.'+String(v%100n).padStart(2,'0'):v.toLocaleString('en-US');
  // Directional isolates keep signs and decimal digits together without reordering the Dari unit.
  return '\u2066'+(n<0n?'−':'')+number+'\u2069 '+unit;
}
function minor(text,currency,zero=false){
  const value=digits(text.trim()).replace('٫','.');
  if(!(currency==='USD'?/^\d{1,17}(\.\d{1,2})?$/:/^\d{1,19}$/).test(value))throw new Error('مبلغ را مطابق واحد پول وارد کنید.');
  const [whole,fraction='']=value.split('.');
  const n=BigInt(currency==='USD'?whole+fraction.padEnd(2,'0'):whole);
  if((!zero&&!n)||n>9223372036854775807n)throw new Error('مبلغ معتبر وارد کنید.');
  return n.toString();
}
function row(parent,heading,description){
  const line=element('div',null,'row'),label=element('div');
  label.append(element('bdi',heading),element('small',description));line.append(label);parent.append(line);
  return line;
}
function button(text,fn,style='quiet'){
  const b=element('button',text,style);b.type='button';b.onclick=()=>action(fn);return b;
}
// Deliberately render transaction details as text; never put customer data into HTML.
function verifyOperation(title, details, { note='', destructive=false } = {}) {
  const dialog=byId('verify-operation'), form=byId('verify-form'), field=byId('verify-note');
  byId('verify-title').textContent=title;
  byId('verify-information').textContent=details.filter(Boolean).join('\n');
  byId('verify-note-title').textContent=note;
  byId('verify-note-label').hidden=!note;
  const submitButton=byId('verify-submit');
  submitButton.className=destructive?'danger':'primary';
  submitButton.textContent=destructive?'ثبت رد درخواست':'تأیید و ثبت';
  field.required=Boolean(note);
  field.value='';
  field.setCustomValidity('');
  dialog.returnValue='';
  return new Promise(resolve=>{
    let result=null;
    form.oninput=()=>field.setCustomValidity('');
    form.onsubmit=event=>{
      event.preventDefault();
      const value=field.value.trim();
      if(note&&!value){field.setCustomValidity('توضیح بررسی لازم است.');field.reportValidity();return;}
      result={note:value};
      dialog.close();
    };
    byId('verify-cancel').onclick=()=>dialog.close();
    dialog.addEventListener('close',()=>{
      form.oninput=null;
      form.onsubmit=null;
      byId('verify-cancel').onclick=null;
      field.value='';byId('verify-information').textContent='';
      resolve(result);
    },{once:true});
    dialog.showModal();
    byId('verify-cancel').focus();
  });
}
function pager(target,offset,hasMore,load){
  if(!offset&&!hasMore)return;
  const bar=element('div',null,'bar');
  if(offset)bar.append(button('قبلی',()=>load(offset-50)));
  if(hasMore)bar.append(button('بعدی',()=>load(offset+50)));
  target.append(bar);
}
function empty(target,message='موردی برای نمایش نیست.'){target.append(element('p',message,'empty'));}
function record(target){const item=element('div',null,'record');target.append(item);return item;}
function time(value){return new Date(value).toLocaleString('fa-AF',{timeZone:'Asia/Kabul'});}
function formFor(parent,title,labels,work){
  const wrap=element('details'),form=element('form');
  wrap.append(element('summary',title),form);parent.append(wrap);
  for(const [key,name] of Object.entries(labels)){
    const label=element('label',name),field=element('input');
    field.required=true;field.name=key;field.maxLength=key==='note'?500:120;
    if(key==='amount'){field.inputMode='decimal';field.dir='ltr';}
    label.append(field);form.append(label);
  }
  form.append(element('button','بررسی و ثبت','primary'));
  form.onsubmit=e=>{e.preventDefault();action(()=>work(Object.fromEntries(new FormData(form))));};
}
// Persist only a random key indexed by a digest, never a bearer token or form content.
async function postOnce(name,args,key){
  const source=JSON.stringify([session.user.id,name,args]);
  const bytes=await crypto.subtle.digest('SHA-256',new TextEncoder().encode(source));
  const id='jn-operation:'+Array.from(new Uint8Array(bytes)).join('-');
  const value=localStorage.getItem(id)||crypto.randomUUID();
  localStorage.setItem(id,value);
  await rpc(name,{...args,[key]:value});
  localStorage.removeItem(id);
}
let currency='AFN',treasuryPeriod='all',snapshot;
const kabulDateParts=new Intl.DateTimeFormat('en-GB',{timeZone:'Asia/Kabul',year:'numeric',month:'2-digit',day:'2-digit'});
function kabulStart(period,now=new Date()){
  if(period==='all')return null;
  const {year,month,day}=Object.fromEntries(kabulDateParts.formatToParts(now).map(p=>[p.type,p.value]));
  // All reporting periods are in modern Kabul time (UTC+04:30), not the browser's local zone.
  return new Date(Date.UTC(Number(year),Number(month)-1,period==='month'?1:Number(day))-16200000).toISOString();
}
document.querySelectorAll('[data-period]').forEach(b=>b.onclick=()=>action(async()=>{
  treasuryPeriod=b.dataset.period;await treasury();
}));
document.querySelectorAll('[data-currency]').forEach(b=>b.onclick=()=>action(async()=>{
  currency=b.dataset.currency;byId('fund-form').reset();await treasury();
}));
async function treasury(offset=0){
  const totals=byId('totals'),entries=byId('entries');
  snapshot=null;totals.replaceChildren();entries.replaceChildren();byId('fund').hidden=true;
  document.querySelectorAll('[data-currency]').forEach(b=>b.setAttribute('aria-pressed',String(b.dataset.currency===currency)));
  document.querySelectorAll('[data-period]').forEach(b=>b.setAttribute('aria-pressed',String(b.dataset.period===treasuryPeriod)));
  const result=await rpc('jahan_treasury_report',{p_currency:currency,p_from:kabulStart(treasuryPeriod),p_to:null,p_customer:null,p_manager:null,p_kind:null,p_amount:null,p_offset:offset});
  snapshot=result;
  for(const [key,label] of Object.entries({balance:'قابل تخصیص',cash_net:'خالص نقد ثبت‌شده',allocated_net:'خالص تخصیص',wallet_total:'کیف پول مشتریان',sales:'فروش تکمیل‌شده',expenses:'مصارف',profit:'مفاد'})){
    const box=element('div');box.append(element('small',label),element('strong',money(result[key],currency)));totals.append(box);
  }
  if(result.profit==null)totals.append(element('small','اسناد بهای تحویل یا مصارف کامل نیست.'));
  byId('fund').hidden=false;byId('fund').querySelector('summary').textContent=result.opened?'افزایش موجودی نقدی':'ثبت افتتاحیه';
  const kinds={opening:'افتتاحیه',funding:'تأمین نقدی',allocation:'تخصیص',return:'برگشت اعتبار',correction:'اصلاح سند'};
  for(const x of result.entries){
    row(entries,kinds[x.kind]+' · '+money(x.delta,currency),[x.actor_name,time(x.created_at),x.reference,x.reason].join(' · ')).append(element('strong',money(x.after_minor,currency)));
  }
  if(!result.entries.length)empty(entries);
  pager(entries,offset,result.entries.length===50,treasury);
}
submit('fund-form',async(form,d)=>{
  if(snapshot?.currency!==currency)return;
  const p_amount=minor(d.amount,currency,!snapshot.opened);
  if(!await verifyOperation(snapshot.opened?'افزایش نقدی':'افتتاحیه',[money(p_amount,currency),d.doc,d.note]))return;
  await postOnce('jahan_treasury_fund',{p_currency:currency,p_kind:snapshot.opened?'funding':'opening',p_amount,p_document:d.doc.trim(),p_reason:d.note.trim()},'p_key');
  form.reset();byId('fund').open=false;await treasury();tell('سند صندوق ثبت شد.');
});
async function clients(offset=0){
  const target=byId('clients');target.replaceChildren();
  const users=await auth('data/profiles?role=eq.customer&order=full_name.asc,id.asc&limit=51&offset='+offset);
  const wallets=new Map();
  const wanted=new Set(users.slice(0,50).map(x=>x.id));
  for(let start=0;wallets.size<wanted.size;start+=500){
    const batch=await auth('data/wallets?order=user_id.asc&limit=500&offset='+start);
    for(const w of batch)if(wanted.has(w.user_id))wallets.set(w.user_id,w);
    if(batch.length<500)break;
  }
  for(const u of users.slice(0,50)){
    const w=wallets.get(u.id);
    const item=record(target), line=row(item,u.full_name,u.phone);line.querySelector('small').dir='ltr';
    if(!w)continue;
    line.append(element('strong',money(w.balance_minor,w.currency)));
    for(const credit of [true,false]){
      const label=credit?'افزایش اعتبار':'کسر اعتبار';
      formFor(item,label,{amount:'مبلغ به '+w.currency,doc:'مرجع سند',note:'دلیل'},async d=>{
        const amount=minor(d.amount,w.currency);
        if(!await verifyOperation(label,[u.full_name,u.phone,money(amount,w.currency),d.doc,d.note]))return;
        await postOnce('admin_adjust_wallet_balance_v2',{p_target_user_id:u.id,p_expected_currency:w.currency,p_is_credit:credit,p_amount_minor:amount,p_payment_reference:d.doc.trim(),p_notes:d.note.trim()},'p_idempotency_key');
        await clients(offset);tell('سند کیف پول ثبت شد.');
      });
    }
  }
  if(!users.length)empty(target);
  pager(target,offset,users.length>50,clients);
}
async function deposits(offset=0){
  const target=byId('deposits');target.replaceChildren();
  const rows=await auth('data/deposit_requests?status=eq.pending&order=created_at.asc,id.asc&limit=51&offset='+offset);
  for(const r of rows.slice(0,50)){
    const title=r.user_name+' · '+money(r.amount_minor,r.currency);
    const item=record(target);
    row(item,title,[time(r.created_at),r.payment_reference,r.payment_method_snapshot?.account_number,r.notes].filter(Boolean).join(' · '));
    const actions=element('div',null,'record-actions');item.append(actions);
    for(const approve of [true,false]){
      const label=approve?'تأیید پس از تطبیق پرداخت':'رد درخواست';
      actions.append(button(label,async()=>{
        const result=await verifyOperation(label,[title,r.payment_reference],{note:approve?'مرجع تطبیق پرداخت':'دلیل رد',destructive:!approve});
        if(!result)return;
        await rpc('admin_review_deposit_request',{p_deposit_id:r.id,p_approve:approve,p_admin_note:result.note});
        await deposits(offset);tell('نتیجهٔ بررسی ثبت شد.');
      },approve?'primary':'danger'));
    }
  }
  if(!rows.length)empty(target);
  pager(target,offset,rows.length>50,deposits);
}
async function paymentMethods(unit){
  const target=byId('methods');
  const methods=await auth('data/payment_methods?currency=eq.'+unit+'&is_active=eq.true');
  for(const m of methods){
    const item=record(target);
    row(item,m.name,[m.account_number,m.account_holder,m.instructions].filter(Boolean).join(' · '));
    formFor(item,'ثبت درخواست',{amount:'مبلغ به '+unit,doc:'شماره پیگیری پرداخت'},async d=>{
      const amount=minor(d.amount,unit);
      if(!await verifyOperation('ثبت درخواست شارژ',[m.name,money(amount,unit),d.doc]))return;
      await postOnce('submit_deposit_request_v2',{p_payment_method_id:m.id,p_expected_method_revision:m.revision,p_amount_minor:amount,p_payment_reference:d.doc.trim(),p_notes:'',p_receipt_path:null},'p_id');
      await wallet();tell('درخواست شارژ برای بررسی مدیر ارسال شد.');
    });
  }
  if(!methods.length)empty(target,'در حال حاضر روش پرداخت فعالی برای این ارز نیست.');
}
async function storefront() {
  const chips=byId('catalog-services'), results=byId('catalog-records');
  chips.replaceChildren();results.replaceChildren();
  const records=await request('storefront');
  if(!Array.isArray(records))throw new Error('فهرست خدمات قابل نمایش نیست.');
  const products=records.filter(r=>r.kind==='product');
  const options=[{id:null,title:'همهٔ خدمات'},...records.filter(r=>r.kind==='service'&&typeof r.title==='string')];
  let active=null, visible=24;
  const fields={AFN:'price_afn',USD:'price_usd_minor',TOMAN:'price_toman'};
  function render() {
    for(const chip of chips.children)chip.setAttribute('aria-pressed',String(chip.dataset.service===(active??'')));
    results.replaceChildren();
    const matching=products.filter(p=>active===null||p.service_id===active);
    for(const r of matching.slice(0,visible)){
      const item=record(results),line=row(item,r.title,r.description);
      const prices=Object.entries(fields).flatMap(([currency,key])=>r[key]==null?[]:[money(r[key],currency)]);
      line.append(element('strong',prices.length?prices.join(' · '):'قیمت فعال ندارد'));
    }
    if(!matching.length)empty(results,'محصولی برای نمایش نیست.');
    if(matching.length>visible){
      const more=element('button','محصولات بیشتر','quiet');more.type='button';
      more.onclick=()=>{const next=visible;visible+=24;render();const first=results.children[next]?.querySelector('bdi');first?.setAttribute('tabindex','-1');first?.focus();};
      results.append(more);
    }
  }
  if(options.length>1)for(const service of options){
    const chip=element('button',service.title,'quiet');chip.type='button';chip.dataset.service=service.id??'';
    chip.onclick=()=>{active=service.id;visible=24;render();};chips.append(chip);
  }
  render();
}
async function history(offset=0) {
  if(!session||profile?.role!=='customer')throw new Error(descriptions.session_expired);
  const target=byId('history-records');
  target.replaceChildren();
  const userId=session.user.id;
  const data=await auth('data/orders?user_id=eq.'+encodeURIComponent(userId)+'&order=created_at.desc,id.desc&limit=51&offset='+offset);
  const matching=data.filter(r=>r.user_id===userId);
  const states={pending:'در انتظار',processing:'در حال اجرا',completed:'تکمیل‌شده',cancelled:'لغوشده'};
  for(const r of matching.slice(0,50)){
    const line=row(record(target),r.product_title,[r.order_number,time(r.created_at),states[r.status]||'وضعیت نامشخص'].filter(Boolean).join(' · '));
    line.append(element('strong',money(r.price_minor,r.currency)));
  }
  if(!matching.length)empty(target,'هنوز سفارشی ثبت نشده است.');
  pager(target,offset,matching.length>50,history);
}
window.addEventListener('offline',()=>tell('اتصال انترنت قطع است. عملیات مالی را تا بررسی وضعیت تکرار نکنید.',true));
window.addEventListener('online',()=>tell('اتصال برقرار شد. معلومات حساب را تازه کنید.'));
