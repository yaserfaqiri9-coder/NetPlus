import {accountPhone} from './account-country.mjs';
import {ascii} from './core.mjs';

export const evidenceLimit = 1536 * 1024;
export const evidenceMimes = ['image/jpeg','image/png','image/webp'];
export function validateEvidenceFile(file) {
 if(!file || !evidenceMimes.includes(file.type) || !Number.isSafeInteger(file.size) || file.size<1 || file.size>evidenceLimit)
  throw new Error('تصویر JPG، PNG یا WebP با حجم حداکثر 1.5 MB انتخاب کنید.');
}
export function registrationPayload(data,intake,assets) {
 const name=String(data.name||'').trim(),province=String(data.province||'').trim(),password=String(data.password||''),confirmation=String(data.confirmation||'');
 if(name.length<3||name.length>100||province.length>60)throw new Error('نام کامل و ولایت را بررسی کنید.');
 if(password!==confirmation||password.length<12||new TextEncoder().encode(password).length>72)throw new Error('رمز باید حداقل 12 نویسه و با تکرار آن یکسان باشد.');
 if(!intake?.id||!intake?.token||!assets.document?.id||!assets.selfie?.id)throw new Error('تصویر تذکره و سلفی را کامل کنید.');
 const fields={};
 if(data.pin!==undefined){
  const pin=ascii(data.pin),document_number=ascii(data.document_number||'').replace(/[\s-]/g,'');
  if(!/^[0-9]{4}$/.test(pin)||pin!==ascii(data.pin_confirmation||''))throw new Error('پین چهاررقمی و تکرار آن را بررسی کنید.');
  if(!/^[0-9]{5,32}$/.test(document_number))throw new Error('شماره تذکره را بررسی کنید.');
  Object.assign(fields,{pin,pin_confirmation:pin,document_number,currency:data.currency});
 }
 return {...fields,name,phone:accountPhone(data.phone,data.country),...(data.country?{country:data.country}:{}),province,password,confirmation,
  intake_id:intake.id,intake_token:intake.token,document_id:assets.document.id,selfie_id:assets.selfie.id};
}
/** Stable id ordering, no silently truncated catalog; caller supplies current-session guard. */
export async function collectCatalogPages(fetchPage,isCurrent=()=>true,pageSize=500) {
 const found=new Map();
 for(let offset=0;offset<=100000;offset+=pageSize){
  if(!isCurrent())throw new DOMException('Session changed','AbortError');
  const page=await fetchPage(offset,pageSize);
  if(!isCurrent())throw new DOMException('Session changed','AbortError');
  if(!Array.isArray(page)||page.length>pageSize)throw new Error('پاسخ کاتالوگ معتبر نیست.');
  for(const item of page){if(!item||typeof item.id!=='string')throw new Error('شناسه کاتالوگ معتبر نیست.');found.set(item.id,item);}
  if(page.length<pageSize)return [...found.values()];
 }
 throw new Error('کاتالوگ بزرگ‌تر از محدوده دریافت است. با پشتیبانی تماس بگیرید.');
}
