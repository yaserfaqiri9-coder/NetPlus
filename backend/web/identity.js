import {afghanPhone} from './core.mjs';
import {evidenceLimit,evidenceMimes,registrationPayload,validateEvidenceFile} from './identity-core.mjs';

const element=id=>document.getElementById(id);
const selections={document:null,selfie:null}, previews=new Map(), reviews=new Set();
let intake=null,assets={},pending=null,uploadPhone=null;
const progress=message=>{const el=element('registration-progress');el.textContent=message;el.hidden=!message;};
function clearSelection(kind){
 const input=element('registration-'+kind),preview=element('registration-'+kind+'-preview');
 if(previews.has(kind))URL.revokeObjectURL(previews.get(kind));
 previews.delete(kind);selections[kind]=null;delete assets[kind];input.value='';input.required=true;preview.replaceChildren();preview.hidden=true;
 element('registration-'+kind+'-remove').hidden=true;
 element('registration-'+kind+'-select').textContent=kind==='document'?'انتخاب تصویر تذکره':'گرفتن یا انتخاب سلفی';
}
function clearRegistration(){
 for(const kind of ['document','selfie'])clearSelection(kind);
 intake=null;assets={};pending=null;uploadPhone=null;
 element('registration-details').disabled=false;element('registration-submit').textContent='ارسال درخواست';progress('');
}
async function normalizedImage(file){
 if(!file||!evidenceMimes.includes(file.type)||file.size<1||file.size>12*1024*1024)throw new Error('یک تصویر JPG، PNG یا WebP واضح انتخاب کنید.');
 const bitmap=await createImageBitmap(file);
 try{
  if(bitmap.width<1||bitmap.height<1||bitmap.width*bitmap.height>25000000)throw new Error('ابعاد تصویر بیش از حد بزرگ است.');
  const scale=Math.min(1,1800/Math.max(bitmap.width,bitmap.height)),canvas=document.createElement('canvas');
  canvas.width=Math.max(1,Math.round(bitmap.width*scale));canvas.height=Math.max(1,Math.round(bitmap.height*scale));
  const context=canvas.getContext('2d',{alpha:false});if(!context)throw new Error('آماده‌سازی تصویر در این مرورگر ممکن نیست.');
  context.fillStyle='#fff';context.fillRect(0,0,canvas.width,canvas.height);context.drawImage(bitmap,0,0,canvas.width,canvas.height);
  for(const quality of [.92,.84,.76]){
   const blob=await new Promise(resolve=>canvas.toBlob(resolve,'image/jpeg',quality));
   if(blob&&blob.size<=evidenceLimit){validateEvidenceFile(blob);return blob;}
  }
  throw new Error('تصویر هنوز بزرگ است. تصویر کوچک‌تر و خوانا انتخاب کنید.');
 }finally{bitmap.close();}
}
for(const kind of ['document','selfie']){
 const input=element('registration-'+kind);
 input.addEventListener('change',()=>action(async()=>{
  if(pending)return;
  const source=input.files?.[0];if(!source){clearSelection(kind);return;}
  progress('آماده‌سازی '+(kind==='document'?'تصویر تذکره':'سلفی')+'…');
  try{
   const file=await normalizedImage(source);clearSelection(kind);selections[kind]=file;
   // Re-selecting/removing a file does not retain its name or original metadata.
   const url=URL.createObjectURL(file);previews.set(kind,url);
   const img=document.createElement('img');img.src=url;img.alt=kind==='document'?'پیش‌نمایش تصویر تذکره':'پیش‌نمایش سلفی';
   const preview=element('registration-'+kind+'-preview');preview.append(img);preview.hidden=false;
   element('registration-'+kind+'-remove').hidden=false;
   element('registration-'+kind+'-select').textContent=kind==='document'?'تعویض تصویر تذکره':'گرفتن دوباره یا تعویض سلفی';
   input.required=false;progress('');
  }catch(e){clearSelection(kind);input.required=true;progress('');throw e;}
 }));
 element('registration-'+kind+'-remove').onclick=()=>{if(!pending){clearSelection(kind);input.required=true;}};
}
window.registrationIdentity={
 clear:clearRegistration,
 hasPending:()=>!!pending,
 submit:async(form,data)=>{
  if(!pending){
   const normalizedPhone=afghanPhone(data.phone);
   if(!selections.document||!selections.selfie)throw new Error('تصویر تذکره و عکس سلفی را انتخاب کنید.');
   // Validate all text before allocating an intake or uploading private bytes.
   registrationPayload(data,{id:'validation',token:'validation'},{document:{id:'validation'},selfie:{id:'validation'}});
   if(uploadPhone!==normalizedPhone){intake=null;assets={};uploadPhone=normalizedPhone;}
   element('registration-details').disabled=true;
   try{
    if(!intake){progress('آماده‌سازی ارسال امن…');intake=await request('auth/registration-intake',{phone:normalizedPhone});}
    for(const kind of ['document','selfie'])if(!assets[kind]){
     progress(kind==='document'?'در حال ارسال تصویر تذکره…':'در حال ارسال سلفی…');
     const controller=new AbortController(),timer=setTimeout(()=>controller.abort(),30000);
     try{
      const response=await fetch('/api/auth/registration-intake/'+encodeURIComponent(intake.id)+'/'+kind,{
       method:'POST',headers:{Authorization:'Bearer '+intake.token,'Content-Type':selections[kind].type},
       body:selections[kind],cache:'no-store',credentials:'omit',redirect:'error',signal:controller.signal});
      if(!response.ok){const e=new Error('ارسال '+(kind==='document'?'تصویر تذکره':'سلفی')+' تأیید نشد. اتصال، نوع و حجم تصویر را بررسی کنید.');e.status=response.status;throw e;}
      assets[kind]=await response.json();
     }finally{clearTimeout(timer);}
    }
    pending=registrationPayload(data,intake,assets);
   }catch(e){element('registration-details').disabled=false;progress('');if([401,403,410].includes(e.status)){intake=null;assets={};}throw e;}
  }
  progress('در حال ثبت درخواست…');
  try{
   await request('auth/register',pending);
   clearRegistration();form.reset();display('login');tell('درخواست همراه با تصویر تذکره و سلفی ثبت شد. پس از بررسی مدیر می‌توانید وارد شوید.');
  }catch(e){
   if(e.status&&e.status>=400&&e.status<500&&![408,409,429].includes(e.status)){
    pending=null;element('registration-details').disabled=false;
    if([401,403,410].includes(e.status)){intake=null;assets={};}
    progress('درخواست ثبت نشد. مورد اعلام‌شده را اصلاح کنید و دوباره بفرستید.');
   }else progress('پاسخ قطعی دریافت نشد. برای پیگیری، همین درخواست را دوباره بفرستید؛ معلومات و تصاویر آن تغییر نمی‌کنند.');
   element('registration-submit').textContent=pending?'پیگیری همان درخواست':'ارسال درخواست';throw e;
  }
 }
};
window.clearRegistrationReviews=()=>{for(const review of [...reviews])review.dispose();};
window.registrationEvidence=async(id,detail)=>{
 const host=document.createElement('div');host.className='identity-review';
 const urls=[],checks={},ready={document:false,selfie:false};let disposed=false;
 const review={element:host,dispose(){disposed=true;for(const url of urls)URL.revokeObjectURL(url);urls.length=0;reviews.delete(review);},
  approvalFields(){
   if(detail.identityMethod!=='photos')return {};
   if(!ready.document||!ready.selfie||!checks.document?.checked||!checks.selfie?.checked)throw new Error('هر دو تصویر را مشاهده و تطبیق تذکره و سلفی را تأیید کنید.');
   return {documentReviewed:true,selfieReviewed:true};
  }};
 reviews.add(review);
 if(detail.identityMethod!=='photos'){
  const legacy=document.createElement('p');legacy.className='muted';legacy.textContent='مدرک درخواست قدیمی: '+String(detail.nationalId||'—');host.append(legacy);return review;
 }
 const explanation=document.createElement('p');explanation.className='muted';explanation.textContent='تصاویر را با هم تطبیق دهید و مالکیت شماره را جداگانه بررسی کنید. سلفی تأیید خودکار هویت نیست.';host.append(explanation);
 const grid=document.createElement('div');grid.className='identity-comparison';host.append(grid);
 await Promise.all(['document','selfie'].map(async kind=>{
  const figure=document.createElement('figure'),caption=document.createElement('figcaption'),state=document.createElement('p');
  caption.textContent=kind==='document'?'تصویر تذکره':'سلفی متقاضی';figure.append(caption,state);grid.append(figure);state.textContent='دریافت تصویر خصوصی…';
  const controller=new AbortController(),timer=setTimeout(()=>controller.abort(),20000);
  try{
   const bearer=await accessToken();
   const response=await fetch('/api/manager/registrations/'+encodeURIComponent(id)+'/documents/'+kind,{
    headers:{Authorization:'Bearer '+bearer},cache:'no-store',credentials:'omit',redirect:'error',signal:controller.signal});
   if(!response.ok)throw new Error('دریافت تصویر مجاز نشد.');
   const blob=await response.blob();validateEvidenceFile(blob);
   if(disposed)return;
   const url=URL.createObjectURL(blob);urls.push(url);
   const img=document.createElement('img');img.src=url;img.alt=caption.textContent;await img.decode();
   if(disposed){URL.revokeObjectURL(url);return;}
   state.remove();figure.append(img);ready[kind]=true;
   const label=document.createElement('label'),check=document.createElement('input');check.type='checkbox';check.name=kind==='document'?'documentReviewed':'selfieReviewed';check.required=true;checks[kind]=check;label.className='check';
   label.append(check,document.createTextNode(kind==='document'?'تصویر تذکره را خواندم و بررسی کردم.':'چهره سلفی را با تصویر تذکره تطبیق دادم.'));figure.append(label);
  }catch(e){state.textContent=e.name==='AbortError'?'دریافت تصویر کامل نشد. درخواست را دوباره باز کنید.':'تصویر دریافت یا باز نشد. تأیید حساب تا بررسی هر دو تصویر بسته است.';}
  finally{clearTimeout(timer);}
 }));
 return review;
};
window.addEventListener('pagehide',()=>{clearRegistration();window.clearRegistrationReviews();});
