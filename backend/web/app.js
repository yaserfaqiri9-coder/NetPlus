'use strict';
const byId = id => document.getElementById(id);
const privateOwnerAcceptance = document.querySelector('meta[name="netplus-private-owner"]')?.content === 'true';
const sections = ['login','register','device','wallet','manager','portal'];
let session, profile, selected, nextAssertion, busy = false, refreshPromise;
let operationStage='idle';
let portalModule;
let managerCodeEpoch=0;
async function showManagerCode(transfer=false){
 const epoch=++managerCodeEpoch,owner=session?.user.id;
 const current=()=>epoch===managerCodeEpoch&&session?.user.id===owner;
 byId('device-form').hidden=true;display('device');
 const module=await import('/manager-secondary.mjs');if(!current())return;
 await module.managerSecondaryView({host:byId('manager-code-panel'),auth,first:session.user.app_metadata?.owner_bootstrap===true,transfer,current,
  legacy:()=>{byId('manager-code-panel').replaceChildren();byId('device-form').hidden=false;},
  complete:async result=>{if(!verifiedManagerSession(result)||result.user?.id!==owner)throw Error('تأیید نشست کامل نشد.');remember(result);await ensurePortal();await window.startPortal();}});
}
function verifiedManagerSession(s){return s?.aal==='aal1'&&s.manager_auth_policy==='dual-static-password-v2'&&s.amr?.some(x=>x.method==='password')&&s.amr?.some(x=>x.method==='secondary_password')&&!s.amr?.some(x=>x.method==='oauth');}
function ensurePortal(){return portalModule??=import(privateOwnerAcceptance?'/manager-private-portal.mjs':'/portal.js').catch(e=>{portalModule=null;throw e;});}
async function ensureIdentity(){await import('/identity.js');}
byId('guest-store').onclick=()=>action(async()=>{await ensurePortal();await window.startGuestPortal();});
byId('recover-account').onclick=()=>action(async()=>{const module=await ensurePortal();await module.recoverAccount();});
byId('copy-support-code').onclick=()=>{if(navigator.clipboard)navigator.clipboard.writeText(byId('support-code').textContent).catch(()=>{});};

function tell(message = '', error = false) {
  const box = byId('notice');
  box.textContent = digits(message);
  box.hidden = !message;
  if(!message)byId('support-error').hidden=true;
  box.classList.toggle('error', error);
}
function display(id) {
  sections.forEach(key => { byId(key).hidden = key !== id; });
  byId('logout').hidden = !session;
  document.title = byId(id).querySelector('h1').textContent + ' | جهان‌نت';
  byId(id).querySelector('h1').focus();
}
function closeDetail() {
  window.clearRegistrationReviews?.();
  selected = null;
  byId('detail').hidden = true;
  ['detail-name','detail-phone','detail-id'].forEach(id => { byId(id).textContent = ''; });
  byId('approve-form').reset();
  byId('detail-evidence').replaceChildren();
  byId('reject-form').reset();
  byId('detail').querySelector('details').open = false;
}
function reset() {
  ++managerCodeEpoch;byId('manager-code-panel').replaceChildren();
  window.clearPortal?.(); session = null; profile = null; nextAssertion = null; refreshPromise = null;
  closeDetail(); window.registrationIdentity?.clear();
  document.querySelectorAll('form').forEach(form => form.reset());
  byId('queue').replaceChildren(); byId('amount').textContent = ''; byId('customer-name').textContent = '';
  display('login');
}
function digits(text) {
  return text.replace(/[۰-۹]/g, c => String(c.charCodeAt(0) - 1776))
             .replace(/[٠-٩]/g, c => String(c.charCodeAt(0) - 1632));
}
function phone(text) { return digits(text.trim()).replace(/^07/,'+937').replace(/^937/,'+937'); }
const descriptions = {
  DEPOSIT_DUPLICATE_CREDIT:'این مرجع برای همین مقصد قبلاً به حساب منظور شده است. سند بانکی را تطبیق دهید. برای پرداخت جداگانه، درخواست با مرجع واقعی و یکتای همان پرداخت لازم است.',
  'insufficient treasury balance':'موجودی خزانه برای این شارژ کافی نیست.',
  'documented opening required':'ماندهٔ افتتاحیهٔ مستند خزانه برای این ارز ثبت نشده است.',
  DEPOSIT_ALREADY_REVIEWED:'این درخواست قبلاً بررسی شده است. فهرست را تازه کنید.',
  DEPOSIT_CURRENCY_CHANGED:'ارز درخواست با ارز فعلی کیف پول یکسان نیست.',
  secondary_password_format:'رمز امنیتی دوم باید حداقل 12 نویسه و حداکثر 72 بایت باشد.',
  secondary_password_rejected:'رمز امنیتی دوم یا مشخصات فعلی پذیرفته نشد.',
  independent_password_required:'رمز اصلی و رمز امنیتی دوم باید متفاوت و مستقل باشند.',
  secondary_recovery_required:'مجوز خصوصی فعال‌سازی یا بازیابی معتبر لازم است.',
  manager_policy_upgrade_required:'نسخه تازه جهان‌نت با روش دو رمز ثابت را نصب کنید.',
  manager_policy_unavailable:'سیاست ورود جدید هنوز روی سرور آماده نیست.',
  invalid_credentials:'نام کاربری، شماره یا رمز عبور درست نیست.', initial_password_expired:'مهلت رمز موقت به پایان رسیده است.',
  personal_password_required:'رمز شخصی تازه و متفاوت از رمز اولیه وارد کنید.',
  credentials_rejected:'رمز اولیه پذیرفته نشد.', manager_mfa_required:'کد امنیتی رمزساز مدیر لازم است.',
  mfa_rejected:'کد امنیتی پذیرفته نشد. ساعت رمزساز و کد تازه را بررسی کنید.',
  mfa_code_already_used:'این کد قبلاً استفاده شده؛ کد تازه رمزساز را وارد کنید.',
  secure_recovery_required:'مجوز خصوصی انتقال یا بازیابی معتبر لازم است.',
  primary_login_required:'برای این تغییر، دوباره با نام کاربری و رمز اصلی وارد شوید.',
  enrollment_expired:'مهلت فعال‌سازی تمام شد. دوباره وارد شوید.',
  passkey_challenge_expired:'مهلت تأیید تمام شد. دوباره تلاش کنید.',
  passkey_verification_failed:'کلید دستگاه تأیید نشد.', passkey_mismatch:'کلید انتخاب‌شده برای این حساب نیست.',
  passkey_enrollment_unavailable:'ثبت کلید برای این حساب در دسترس نیست.', session_expired:'نشست پایان یافته است. دوباره وارد شوید.',
  identity_photos_required:'تصویر تذکره و سلفی برای ثبت‌نام لازم است.', update_required:'برای ثبت‌نام، نسخه تازه اپلیکیشن را دریافت کنید.',
  ORDER_PRICE_CHANGED:'قیمت تغییر کرد. مبلغ تازه را بررسی و دوباره تأیید کنید.',recovery_unavailable:'تکمیل امن حساب در سرور فعال نیست. حساب ساخته نشد.',pin_setup_required:'پیش از خرید پین خود را تعیین کنید.',pin_invalid:'پین و تکرار آن را بررسی کنید.',
  pin_incorrect:'پین خرید نادرست است.',pin_blocked:'پس از 15 دقیقه دوباره تلاش کنید.',pin_required:'پین چهاررقمی را وارد کنید.',purchase_upgrade_required:'برای خرید نسخه جدید را نصب کنید.',registration_pending:'درخواست این شماره در انتظار بررسی است.',
  intake_expired:'مهلت ارسال تصاویر پایان یافته است. تصاویر را دوباره انتخاب و درخواست تازه بسازید.',
  registration_already_exists:'برای این شماره قبلاً حساب یا درخواست ثبت شده است. وضعیت ورود را بررسی کنید.',
  evidence_review_required:'پیش از تأیید، هر دو تصویر را باز و بررسی کنید.',
  already_reviewed:'این درخواست قبلاً بررسی شده است.', rate_limit:'درخواست‌های زیادی ارسال شد. کمی بعد دوباره تلاش کنید.'
};
async function request(path, data, bearer, options = {}) {
  const headers = { Accept:'application/json' };
  if (data !== undefined) headers['Content-Type'] = 'application/json';
  if (bearer) headers.Authorization = 'Bearer ' + bearer;
  const abort = new AbortController(), timer = setTimeout(() => abort.abort(), 20000);
  try {
    const response = await fetch('/api/' + path, { method:options.method || (data === undefined ? 'GET' : 'POST'),
      headers, body:data === undefined ? undefined : JSON.stringify(data), credentials:'omit', cache:'no-store', redirect:'error', signal:abort.signal });
    const text = await response.text();
    if (!response.ok) {
      let code; try {
        const fault=JSON.parse(text);code=fault.code;
        if(code==='PT409'&&['documented opening required','insufficient treasury balance','ORDER_PRICE_CHANGED','DEPOSIT_DUPLICATE_CREDIT','DEPOSIT_ALREADY_REVIEWED','DEPOSIT_CURRENCY_CHANGED'].includes(fault.message))code=fault.message;
      } catch {}
      const error = new Error(descriptions[code] || (response.status === 429 ? descriptions.rate_limit : 'درخواست انجام نشد. اتصال و مشخصات واردشده را بررسی کنید.'));
      error.status = response.status; error.code = code;
      if (code === 'passkey_challenge_expired') nextAssertion = null;
      throw error;
    }
    return JSON.parse(text, (key, value, context) => {
      if (typeof value === 'number' && (key.endsWith('_minor') || ['price_afn','price_toman'].includes(key) || !Number.isSafeInteger(value) && Number.isInteger(value))) {
        if (context?.source) return context.source;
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
async function accessToken(expiredToken) {
  const prior=session;
  if (!prior) throw new Error(descriptions.session_expired);
  if (Date.now() > prior.until - 60000 || expiredToken===prior.access_token) {
    if (!refreshPromise) {
      const current=request('auth/refresh',{refresh_token:prior.refresh_token}).then(result=>{
        if(session!==prior || result.session_id!==prior.session_id || result.user?.id!==prior.user.id)
          throw new DOMException('Session changed','AbortError');
        remember(result);
      }).catch(e=>{if(session===prior&&[401,403].includes(e.status))reset();throw e;})
        .finally(()=>{if(refreshPromise===current)refreshPromise=null;});
      refreshPromise=current;
    }
    await refreshPromise;
  }
  if (!session || session.session_id!==prior.session_id) throw new Error(descriptions.session_expired);
  return session.access_token;
}
async function auth(path, data, options = {}) {
  const id=session?.session_id, token=await accessToken();
  try { return await request(path, data, token, options); }
  catch (e) {
    if (session?.session_id!==id || e.status!==401) throw e;
    if(e.code==='session_revoked'){reset();throw e;}
    if(e.code!=='session_expired')throw e;
    const renewed=await accessToken(token);
    // Only the authentication middleware can return session_expired before dispatch.
    if(session?.session_id!==id)throw e;
    return request(path,data,renewed,options);
  }
}
async function action(work) {
  if (busy) return;
  busy = true;
  const previousDisabled = new Map(Array.from(document.querySelectorAll('button'),b=>[b,b.disabled]));
  previousDisabled.forEach((_,b) => b.disabled = true);
  tell();
  try { await work(); }
  catch (e) {
    const message = e.name === 'NotAllowedError' ? 'تأیید دستگاه لغو شد یا مهلت آن پایان یافت.' :
      ['AbortError','TypeError'].includes(e.name) ? 'ارتباط کامل نشد. اتصال و پشتیبانی مرورگر از کلید ورود را بررسی کنید.' : e.message;
    tell(message, true);
    // Only fixed stage names and script line numbers are exposed; no payload, URL, token or account data.
    const frame=/(app[.]js|portal[.]js|core[.]mjs|identity(?:-core)?[.](?:js|mjs)):([0-9]+)(?::[0-9]+)?/.exec(String(e.stack||''));
    const kind=/^[A-Za-z]{1,30}$/.test(e.name||'')?e.name:'Error';
    byId('support-code').textContent=[operationStage,kind,frame?frame[1]+':'+frame[2]:'browser'].join(' / ');
    byId('support-error').hidden=false;
  } finally { busy = false; previousDisabled.forEach((disabled,b)=>{if(b.isConnected)b.disabled=disabled;}); }
}
function submit(id, work) {
  byId(id).addEventListener('submit', event => { event.preventDefault(); const f=event.currentTarget; action(()=>work(f,Object.fromEntries(new FormData(f)))); });
}
document.querySelectorAll('[data-page]').forEach(b => b.onclick = () => action(async() => {
  if(b.dataset.page==='register')await ensureIdentity();
  byId('login-form').reset();
  if(!window.registrationIdentity?.hasPending()){byId('register-form').reset();window.registrationIdentity?.clear();}
  tell(); display(b.dataset.page);
}));
async function signedOut() {
  try { if (session) await auth('auth/logout',{}); } finally { reset(); }
}
byId('logout').onclick = () => action(signedOut);
window.addEventListener('pageshow', event => {
  if (event.persisted && session) action(async()=>{
    const owner=session.user.id;
    const rows=await auth('data/profiles?id=eq.'+encodeURIComponent(owner));
    if(session?.user.id===owner&&!rows.some(x=>x.id===owner&&x.is_active&&x.role===profile?.role))reset();
  });
});

submit('register-form', async (form, data) => {
  await ensureIdentity();
  if(!window.registrationIdentity)throw new Error('آماده‌سازی فورم کامل نشده است. دوباره تلاش کنید.');
  await window.registrationIdentity.submit(form,data);
});
submit('login-form', async (form, data) => {
  operationStage='password';
  data.login = phone(data.login).replace(/^00(?=[0-9]+$)/,'+');
  const result = await request('auth/password',{...data,auto_activate:!privateOwnerAcceptance}); form.reset();
  if(privateOwnerAcceptance&&result.user?.id!=='df3f392f-36e7-4fe7-bd4b-a92eb399e035'){
    if(result.access_token)await request('auth/logout',{},result.access_token).catch(()=>{});
    throw new Error('این مسیر فقط برای پذیرش خصوصی مالک است.');
  }
  if (result.registration_status === 'pending') { await window.awaitApproval(result); return; }
  if (result.registration_status === 'rejected') { tell('درخواست رد شده است. ' + (result.reason || ''),true); return; }
  await openSignedIn(result);
});
async function openSignedIn(result){
  forgetApproval();
  remember(result);
  try {
    operationStage='profile';
    const rows = await auth('data/profiles?id=eq.' + encodeURIComponent(session.user.id));
    profile = rows.find(row=> row.id===session.user.id);
    if (!profile || !profile.is_active) throw new Error('حساب فعال پیدا نشد.');
    if (profile.role === 'admin') {
      const first = session.user.app_metadata?.owner_bootstrap === true;
      byId('setup').hidden = !first; byId('setup').disabled = !first;
      byId('setup').querySelectorAll('input').forEach(el => {el.required = first;});
      byId('device-action').textContent=first?'ثبت کلید دستگاه':'تأیید با دستگاه';
      nextAssertion = null; await showManagerCode();
    } else { await ensurePortal();await window.startPortal(); }
  } catch(e) { if (!profile && session) await signedOut().catch(()=>{}); throw e; }
}
const waitingKey='jahannet-pending-activation-v1';
let approval=null,checking=false;
function forgetApproval(){
 approval=null;
 try { sessionStorage.removeItem(waitingKey); } catch {}
}
window.hasApproval=()=>!!approval;
window.stopApproval=()=>{forgetApproval();display('login');};
window.awaitApproval=async result=>{
 if(privateOwnerAcceptance||session)return;
 if(result?.approval_token&&result.approval_id){
  approval={approval_id:result.approval_id,approval_token:result.approval_token};
  try { sessionStorage.setItem(waitingKey,JSON.stringify(approval)); } catch {}
 }
 try {await ensurePortal();await window.startGuestPortal();}catch {display('login');}
 tell(approval?'در انتظار تأیید مدیر هستید. پس از تأیید، ورود در همین برگه خودکار است.':'درخواست ثبت شد. بعد از تأیید وارد شوید.');
};
async function pollApproval(){
 if(!approval||session||busy||checking||document.hidden||!navigator.onLine||privateOwnerAcceptance)return;
 checking=true;
 const claim=approval;
 try {
  const result=await request('auth/approval',claim);
  if(session||claim!==approval)return;
  if(result.registration_status==='pending')return;
  if(result.registration_status==='rejected'){
   window.stopApproval();tell('درخواست تأیید نشد. برای دیدن دلیل با شماره و رمز وارد شوید.',true);return;
  }
  await openSignedIn(result);
  tell('حساب شما فعال شد. خوش آمدید!');
 }catch(e){
  if(!approval){
   tell('حساب تأیید شد. بارگذاری کامل نشد، دوباره وارد شوید.',true);
   if(!session)display('login');
   return;
  }
  if(e.code==='approval_expired'&&approval===claim){
   window.stopApproval();tell('برای بررسی وضعیت، با شماره و رمز خود وارد شوید.',true);
  }
 }finally{checking=false;}
}
window.pollApproval=pollApproval;
if(!privateOwnerAcceptance){
 try { approval=JSON.parse(sessionStorage.getItem(waitingKey)||'null'); } catch {}
 if(approval)window.awaitApproval(approval).then(pollApproval);
 setInterval(pollApproval,20000);
 document.addEventListener('visibilitychange',pollApproval);
 window.addEventListener('online',pollApproval);
}
async function wallet() {
  byId('customer-name').textContent = profile.full_name;
  const rows = await auth('data/wallets?user_id=eq.'+encodeURIComponent(session.user.id));
  const row=rows.find(x=>x.user_id===session.user.id);
  if(!row){byId('amount').textContent='کیف پول یافت نشد';return;}
  const amount=BigInt(row.balance_minor), usd=row.currency==='USD';
  const unit={AFN:'افغانی',USD:'دالر',TOMAN:'تومان'}[row.currency];
  if (!unit || amount<0n) throw new Error('اطلاعات کیف پول قابل نمایش نیست.');
  const whole=usd?amount/100n:amount;
  const cents=usd?'.'+(amount%100n).toString().padStart(2,'0'):'';
  byId('amount').textContent=whole.toLocaleString('en-US')+cents+' '+unit;
}
byId('refresh-wallet').onclick=()=>action(wallet);

function bytes(s) {
  const raw=atob(s.replace(/-/g,'+').replace(/_/g,'/'));
  return Uint8Array.from(raw,c=>c.charCodeAt(0));
}
function b64(buffer) {
  if (!buffer) return null;
  return btoa(Array.from(new Uint8Array(buffer),n=>String.fromCharCode(n)).join('')).replace(/\+/g,'-').replace(/\//g,'_').replace(/=+$/,'');
}
function publicOptions(json,register) {
  const options={...json,challenge:bytes(json.challenge),userVerification:'required'};
  if(register){
    options.user={...json.user,id:bytes(json.user.id)};
    options.authenticatorSelection={...json.authenticatorSelection,userVerification:'required'};
  }
  for(const name of ['allowCredentials','excludeCredentials']){
    if(json[name]) options[name]=json[name].map(c=>({...c,id:bytes(c.id)}));
  }
  return options;
}
function wire(credential) {
  const response=credential.response;
  const data={ clientDataJSON:b64(response.clientDataJSON) };
  if(response.attestationObject){data.attestationObject=b64(response.attestationObject);if(response.getTransports)data.transports=response.getTransports();}
  else{data.authenticatorData=b64(response.authenticatorData);data.signature=b64(response.signature);if(response.userHandle)data.userHandle=b64(response.userHandle);}
  return {id:credential.id,rawId:b64(credential.rawId),type:credential.type,response:data,
    clientExtensionResults:credential.getClientExtensionResults(),authenticatorAttachment:credential.authenticatorAttachment || undefined};
}
submit('device-form',async(form,data)=>{
  operationStage='credential-options';
  if (!window.isSecureContext || !window.PublicKeyCredential || !navigator.credentials) throw new Error('برای کلید ورود، مرورگر سازگار و اتصال امن لازم است.');
  if(!nextAssertion){
    const first=session.user.app_metadata?.owner_bootstrap===true;
    if(first && (data.password!==data.confirmation||data.password===data.current_password||data.password.length<12)) throw new Error('رمز شخصی باید تازه، حداقل ۱۲ نویسه و با تکرار آن یکسان باشد.');
    const reply=await auth('auth/passkey/begin', first?{current_password:data.current_password,password:data.password}:{});
    if(reply.ceremony==='register'){
      const created=await navigator.credentials.create({publicKey:publicOptions(reply.options,true)});
      const next=await auth('auth/passkey/register',wire(created));
      if(next.ceremony!=='authenticate')throw new Error('پاسخ ثبت کلید معتبر نیست.');
      nextAssertion=next.options;
      byId('setup').hidden=true; byId('setup').disabled=true; form.reset();
      byId('device-action').textContent='تأیید و باز کردن پنل';
      tell('کلید ساخته شد. برای تکمیل فعال‌سازی، یک‌بار با همان کلید ورود را تأیید کنید.'); return;
    }
    if(reply.ceremony!=='authenticate')throw new Error('پاسخ تأیید کلید معتبر نیست.');
    nextAssertion=reply.options;
  }
  try {
    operationStage='credential-prompt';
    const result=await navigator.credentials.get({publicKey:publicOptions(nextAssertion,false)});
    operationStage='credential-verify';
    const verified=await auth('auth/passkey/verify',wire(result));
    if(verified.aal!=='aal2' || verified.user?.id!==session.user.id)throw new Error('تأیید نشست کامل نشد.');
    remember(verified); nextAssertion=null;
  } catch(e) {
    if(e.status && session?.user?.app_metadata?.owner_bootstrap){
      nextAssertion=null; byId('setup').disabled=false;byId('setup').hidden=false;
      byId('device-action').textContent='ثبت کلید دستگاه';
    } else if(e.status)nextAssertion=null;
    throw e;
  }
  operationStage='totp-transfer';
  await showManagerCode(true);
});
async function list() {
  closeDetail();const queue=byId('queue');queue.replaceChildren();
  const rows=await auth('manager/registrations');
  if(!rows.length){const p=document.createElement('p');p.className='empty';p.textContent='درخواستی در انتظار بررسی نیست.';queue.append(p);return;}
  for(const row of rows){
    const line=document.createElement('div'), label=document.createElement('div'), name=document.createElement('bdi'), phoneLabel=document.createElement('small'), button=document.createElement('button');
    line.className='row';name.textContent=row.name;phoneLabel.textContent=[row.phone,row.country,row.province].filter(Boolean).join(' · ');
    label.append(name,phoneLabel);button.className='quiet';button.textContent='بررسی';button.type='button';button.onclick=()=>action(()=>inspect(row));line.append(label,button);queue.append(line);
  }
}
async function inspect(row){
  closeDetail();
  const data=await auth('manager/registrations/'+encodeURIComponent(row.id),{action:'inspect'});
  await ensureIdentity();
  if(!window.registrationEvidence)throw new Error('آماده‌سازی بررسی تصاویر کامل نشده است. دوباره تلاش کنید.');
  const evidence=await window.registrationEvidence(row.id,data);
  selected={...row,identityMethod:data.identityMethod,evidence};byId('detail-name').textContent=row.name;byId('detail-phone').textContent=row.phone;
  byId('detail-id').textContent=[data.nationalId||'—',row.country||'',row.requested_currency||'',row.province||''].filter(Boolean).join(' · ');
  byId('detail-evidence').append(evidence.element);
  byId('detail').hidden=false;byId('detail').scrollIntoView({block:'start'});
}
submit('approve-form',async(form,data)=>{
  if(!selected || !data.identity || !data.phone)throw new Error('تأیید هویت و مالکیت شماره لازم است.');
  await auth('manager/registrations/'+encodeURIComponent(selected.id),{action:'approve',identityVerified:true,phoneVerified:true,verifiedPhone:selected.phone,...selected.evidence.approvalFields()});
  await list();tell('ثبت‌نام تأیید شد. مشتری اکنون می‌تواند وارد شود.');
});
submit('reject-form',async(form,data)=>{
  if(!selected || !data.reason.trim())throw new Error('دلیل رد را برای مشتری بنویسید.');
  await auth('manager/registrations/'+encodeURIComponent(selected.id),{action:'reject',reason:data.reason.trim()});
  await list();tell('رد درخواست با دلیل ثبت شد.');
});
byId('close-detail').onclick=closeDetail;
byId('reload').onclick=()=>action(list);
