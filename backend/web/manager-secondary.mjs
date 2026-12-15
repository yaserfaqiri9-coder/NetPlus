// Static secondary password. No password is persisted, returned or logged.
export async function managerSecondaryView({host,auth,complete,first=false,transfer=false,current=()=>true}){
 const own=()=>current()&&host.isConnected;
 const el=(tag,text)=>{const n=document.createElement(tag);if(text)n.textContent=text;return n;};
 host.replaceChildren();let busy=false;
 const note=el('p');note.setAttribute('role','status');host.append(note);
 const run=async fn=>{if(busy||!own())return;busy=true;host.querySelectorAll('button').forEach(b=>b.disabled=true);
  try{note.textContent='';await fn();}catch(e){if(own())note.textContent=e.message||'درخواست تأیید نشد.';}
  finally{busy=false;if(own())host.querySelectorAll('button').forEach(b=>b.disabled=false);}
 };
 const status=await auth('auth/manager-secret/status');if(!own())return;
 if(status.policy!=='dual-static-password-v2')throw Error('نسخه سرور با سیاست ورود جدید هماهنگ نیست.');
 let recovering=transfer;
 const render=()=>{
  host.replaceChildren(note);note.textContent='';
  const setup=recovering||!status.enrolled;
  host.append(el('p',setup?'رمز امنیتی دوم شخصی و متفاوت از رمز اصلی تعیین کنید.':'رمز امنیتی دوم خود را وارد کنید.'));
  const form=el('form');host.append(form);
  const input=(label,autocomplete='current-password')=>{const l=el('label',label),i=el('input');i.type='password';i.autocomplete=autocomplete;i.minLength=12;i.maxLength=72;i.required=true;l.append(i);form.append(l);return i;};
  let grant,primary,nextPrimary,primaryConfirm;
  if(setup&&!status.can_enroll){
   grant=input('مجوز خصوصی فعال‌سازی یا بازیابی','off');grant.minLength=43;grant.maxLength=43;
   host.append(el('p','برای ثبت اولیه یا بازیابی، هویت مالک باید مستقل تأیید شود.'));
  }
  if(setup&&status.bootstrap){
   primary=input('رمز موقت فعلی');nextPrimary=input('رمز اصلی شخصی جدید','new-password');primaryConfirm=input('تکرار رمز اصلی جدید','new-password');
  }
  const second=input('رمز امنیتی دوم',setup?'new-password':'current-password');
  const confirm=setup?input('تکرار رمز امنیتی دوم','new-password'):null;
  const submit=el('button',setup?'ثبت رمز امنیتی دوم':'تأیید و ادامه');submit.type='submit';submit.className='primary';form.append(submit);
  form.onsubmit=e=>{e.preventDefault();run(async()=>{
   if(second.value.length<12||new TextEncoder().encode(second.value).length>72)throw Error('رمز دوم باید حداقل 12 نویسه و حداکثر 72 بایت باشد.');
   if(confirm&&confirm.value!==second.value)throw Error('تکرار رمز امنیتی دوم یکسان نیست.');
   if(nextPrimary&&(nextPrimary.value.length<12||nextPrimary.value!==primaryConfirm.value||nextPrimary.value===second.value))throw Error('رمز اصلی جدید و تکرار آن را بررسی کنید؛ دو رمز باید متفاوت باشند.');
   const payload={second_password:second.value};
   if(grant)payload.grant=grant.value.trim();
   if(primary)Object.assign(payload,{current_password:primary.value,password:nextPrimary.value});
   try{
    const result=await auth('auth/manager-secret/'+(setup?'enroll':'verify'),payload);
    if(!own())return;host.replaceChildren();await complete(result);
   }finally{
    second.value='';if(confirm)confirm.value='';if(primary)primary.value=nextPrimary.value=primaryConfirm.value='';
   }
  });};
  if(!setup){const recover=el('button','بازیابی رمز امنیتی دوم');recover.type='button';recover.className='quiet';recover.onclick=()=>{recovering=true;render();};host.append(recover);}
 };
 render();
}
