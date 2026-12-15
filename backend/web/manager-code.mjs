// TOTP material stays in the visible enrollment view only; never in storage or logs.
export async function managerCodeView({host,auth,complete,legacy,first=false,transfer=false,current=()=>true}) {
 const own=()=>current()&&host.isConnected;
 host.replaceChildren();
 const el=(tag,text)=>{const n=document.createElement(tag);if(text)n.textContent=text;return n;};
 const note=el('p');note.setAttribute('role','status');host.append(note);
 const input=(label,type='text')=>{const l=el('label',label),i=el('input');i.type=type;l.append(i);host.append(l);return i;};
 const button=(label,run)=>{const b=el('button',label);b.type='button';b.className='quiet';b.onclick=()=>job(run);host.append(b);return b;};
 let busy=false,factor,secret;
 const job=async run=>{if(busy||!own())return;busy=true;host.querySelectorAll('button').forEach(b=>b.disabled=true);
  try{note.textContent='';await run();}catch(e){if(own())note.textContent=e.message||'درخواست تأیید نشد.';}
  finally{busy=false;if(own())host.querySelectorAll('button').forEach(b=>b.disabled=false);}
 };
 const status=await auth('auth/manager-code/status');if(!own())return;
 const setup=transfer||!status.enrolled;
 const renderSetup=()=>{
  host.replaceChildren(note);
  const needsGrant=!status.can_enroll&&!status.bootstrap;
  const grant=needsGrant?input('مجوز خصوصی انتقال یا بازیابی','password'):null;
  if(grant){grant.autocomplete='off';host.append(el('p','پس از احراز هویت مستقل مالک، مجوز یک‌بارمصرف و کوتاه‌مدت دریافت کنید. رمز اصلی به‌تنهایی کافی نیست.'));}
  const enroll=button('آماده‌سازی رمزساز',async()=>{
   const r=await auth('auth/manager-code/enroll',grant?{grant:grant.value.trim()}:{});
   if(!own())return;if(grant)grant.value='';factor=r.id;secret=r.secret;
   enroll.remove();grant?.parentElement.remove();
   host.append(el('p','این کلید را فقط در رمزساز شخصی ثبت کنید؛ آن را برای دیگران نفرستید.'));
   const key=el('code',secret);key.dir='ltr';host.append(key);
   // No external QR service and no third-party transmission of the TOTP seed.
   codeEntry();
  });
  if(status.legacy_available&&!status.can_enroll&&legacy)button('انتقال با کلید معتبر قبلی (اختیاری)',legacy);
 };
 const codeEntry=()=>{
  const box=el('div');box.dataset.codeEntry='true';host.append(box);
  const field=(label,type)=>{const l=el('label',label),i=el('input');i.type=type;l.append(i);box.append(l);return i;};
  let old,next,confirm;
  if(first){old=field('رمز موقت فعلی','password');next=field('رمز اصلی شخصی جدید','password');confirm=field('تکرار رمز جدید','password');next.minLength=12;}
  const code=field('کد امنیتی شش‌رقمی','text');code.inputMode='numeric';code.autocomplete='one-time-code';code.maxLength=6;code.dir='ltr';
  code.oninput=()=>{code.value=code.value.replace(/[۰-۹]/g,c=>String(c.charCodeAt(0)-1776)).replace(/[٠-٩]/g,c=>String(c.charCodeAt(0)-1632)).replace(/[^0-9]/g,'').slice(0,6);};
  const f=el('form'),submit=el('button','تأیید و ادامه');submit.className='primary';f.append(submit);box.append(f);
  f.onsubmit=e=>{e.preventDefault();job(async()=>{
   if(!/^[0-9]{6}$/.test(code.value))throw Error('کد شش‌رقمی رمزساز را وارد کنید.');
   if(first&&(next.value.length<12||next.value!==confirm.value||next.value===old.value))throw Error('رمز جدید باید متفاوت، حداقل 12 نویسه و با تکرار آن یکسان باشد.');
   const payload={code:code.value,...(factor?{factor_id:factor}:{})};
   if(first)Object.assign(payload,{current_password:old.value,password:next.value});
   try{const result=await auth('auth/manager-code/'+(first?'activate':'verify'),payload);
    if(!own())return;secret=null;host.replaceChildren();await complete(result);
   }finally{code.value='';if(old)old.value=next.value=confirm.value='';}
  });};
 };
 host.append(el('p','کد رمزساز مستقل خود را وارد کنید؛ اثر انگشت، PIN دستگاه یا Passkey برای این روش لازم نیست.'));
 if(setup)renderSetup();else{codeEntry();button('انتقال به گوشی جدید یا بازیابی رمزساز',renderSetup);}
}
