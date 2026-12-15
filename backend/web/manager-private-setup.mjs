// Private owner acceptance UI. Credentials and sessions stay only in this page's memory.
import {managerSecondaryView} from './manager-secondary.mjs';
const form=document.querySelector('#primary'),host=document.querySelector('#secondary'),note=document.querySelector('#status'),again=document.querySelector('#again');
let session=null,epoch=0;
async function auth(path,data){
 const r=await fetch('/api/'+path,{method:data===undefined?'GET':'POST',cache:'no-store',credentials:'omit',headers:{'content-type':'application/json',...(session?{authorization:'Bearer '+session.access_token}:{})},body:data===undefined?undefined:JSON.stringify(data)});
 const value=await r.json();
 if(!r.ok)throw Error(({invalid_credentials:'نام کاربری یا رمز اصلی پذیرفته نشد.',authentication_rate_limit:'محدودیت تلاش فعال است؛ کمی بعد دوباره تلاش کنید.',secondary_password_rejected:'رمز امنیتی دوم پذیرفته نشد.',secondary_recovery_required:'مجوز خصوصی ثبت اولیه معتبر لازم است.'})[value.code]||'درخواست تأیید نشد.');
 return value;
}
form.onsubmit=async e=>{
 e.preventDefault();const password=form.elements.password.value,login=form.elements.login.value;form.elements.password.value='';
 const button=form.querySelector('button');button.disabled=true;note.textContent='';
 try{
  session=await auth('auth/password',{login,password});
  if(session.user?.id!=='df3f392f-36e7-4fe7-bd4b-a92eb399e035'){
   await auth('auth/logout',{}).catch(()=>{});session=null;throw Error('این صفحه فقط برای پذیرش خصوصی مالک است.');
  }
  const own=++epoch;form.hidden=true;
  await managerSecondaryView({host,auth,current:()=>own===epoch,complete:async result=>{
   if(result.aal!=='aal1'||result.manager_auth_policy!=='dual-static-password-v2'||result.user?.id!==session.user.id||
    !result.amr?.some(x=>x.method==='password')||!result.amr?.some(x=>x.method==='secondary_password')||result.amr.some(x=>x.method==='oauth'))throw Error('اثبات نشست تأیید نشد.');
   session=result;note.textContent='تأیید سروری انجام شد. اگر اکنون رمز دوم را ثبت کردید، با دکمهٔ زیر خارج شوید و یک بار با نام کاربری، رمز اصلی و رمز دوم وارد شوید. پس از ورود مجدد موفق، در گفتگو اعلام کنید.';again.hidden=false;
  }});
 }catch(err){note.textContent=err.message;form.hidden=false;}
 finally{button.disabled=false;}
};
again.onclick=async()=>{
 again.disabled=true;try{if(session)await auth('auth/logout',{});}catch{}finally{session=null;epoch++;host.replaceChildren();again.hidden=true;again.disabled=false;form.hidden=false;note.textContent='برای پذیرش نهایی، یک بار با نام کاربری، رمز اصلی و رمز دوم وارد شوید.';}
};
window.addEventListener('pagehide',()=>{session=null;epoch++;form.reset();host.replaceChildren();});
