export const ascii = value => String(value ?? '').replace(/[۰-۹]/g,c=>String(c.charCodeAt(0)-1776)).replace(/[٠-٩]/g,c=>String(c.charCodeAt(0)-1632));
export const units={AFN:'افغانی',USD:'دالر',TOMAN:'تومان',EUR:'یورو',PKR:'روپیه',AED:'درهم',TRY:'لیره',IRR:'ریال'};
export function money(value,currency='AFN') {
 if(value===null||value===undefined)return '—';
 const amount=BigInt(value),negative=amount<0n,n=negative?-amount:amount,scale=currency==='USD'?100n:1n;
 return (negative?'-':'')+(n/scale).toLocaleString('en-US')+(scale===100n?'.'+String(n%100n).padStart(2,'0'):'')+' '+(units[currency]||currency);
}
export function minor(raw,currency='AFN',zero=false) {
 const text=ascii(raw).trim().replace(/٬/g,',').replace(/٫/g,'.');
 if(!(currency==='USD'?/^(?:\d+|\d{1,3}(?:,\d{3})+)(?:\.\d{1,2})?$/:/^(?:\d+|\d{1,3}(?:,\d{3})+)$/).test(text))throw new Error('مبلغ را با عدد معتبر وارد کنید.');
 const [whole,cents='']=text.replace(/,/g,'').split('.');
 const amount=BigInt(whole)*(currency==='USD'?100n:1n)+(currency==='USD'?BigInt(cents.padEnd(2,'0')):0n);
 if(amount>(2n**63n-1n)||amount<(zero?0n:1n))throw new Error('مبلغ خارج از محدوده است.');
 return amount.toString();
}
export const priceKey = currency => ({AFN:'price_afn',USD:'price_usd_minor',TOMAN:'price_toman'}[currency]);
export function query(table,filters={},order='created_at.desc,id.asc',offset=0,limit=50) {
 if(!/^[a-z_]+$/.test(table))throw new Error('منبع نامعتبر است.');
 const p=new URLSearchParams({order,limit:String(limit),offset:String(offset)});
 for(const [key,value]of Object.entries(filters))if(value!==null&&value!==undefined&&value!=='')p.set(key,'eq.'+value);
 return 'data/'+table+'?'+p;
}
export function contactLink(kind,number) {
 if(!/^\+[1-9]\d{6,14}$/.test(number||''))return null;
 return kind==='whatsapp'?'https://wa.me/'+number.slice(1):'tel:'+number;
}
export const hawalaStatuses={pending:'در انتظار بررسی',approved:'تأیید شده',processing:'در حال انجام',completed:'تکمیل شده',rejected:'رد شده'};
export const allowedHawala={pending:['approved','rejected'],approved:['processing','rejected'],processing:['completed','rejected'],completed:[],rejected:[]};
export function hawalaPayload(data,receiptId) {
 const payload={};for(const key of ['sender_name','sender_phone','recipient_name','recipient_phone','destination_country','destination_city','description'])payload[key]=ascii(data[key]).trim();
 payload.amount=ascii(data.amount).trim();payload.currency=data.currency;payload.receipt_id=receiptId;
 if(!/^(?:0|[1-9]\d{0,11})(?:\.\d{1,2})?$/.test(payload.amount)||Number(payload.amount)<=0)throw new Error('مبلغ حواله معتبر نیست.');
 if(!units[payload.currency])throw new Error('ارز را انتخاب کنید.');
 if(!receiptId)throw new Error('رسید بانکی را انتخاب و آپلود کنید.');
 return payload;
}
export function safeArtwork(row) {
 const key=String(row.image_key||'');
 if(/^np_media_[a-f0-9]{32}(?:\.jpg)?$/.test(key))return '/storage/v1/object/public/catalog-media/'+key.replace(/\.jpg$/,'')+'.jpg';
 const text=(key+' '+(row.service_id||row.game_id||row.id||'')).toLowerCase();
 const art=text.includes('pubg')?'ref_gamepubg.webp':text.includes('free')?'ref_gamefree.webp':/cod|duty/.test(text)?'ref_gamecod.webp':text.includes('internet')?'ref_wifi.png':text.includes('recharge')?'ref_charge.png':text.includes('social')?'ref_social.png':'ref_tools.png';
 return '/assets/'+art;
}

export function afghanPhone(value){
 const stripped=ascii(value).trim().replace(/[\s\-().]/g,'');
 const national=stripped.startsWith('+93')?stripped.slice(3).replace(/^0/,''):stripped.startsWith('0093')?stripped.slice(4).replace(/^0/,''):stripped.startsWith('93')&&stripped.length>=11?stripped.slice(2).replace(/^0/,''):stripped.replace(/^0/,'');
 if(!/^7\d{8}$/.test(national))throw new Error('شماره موبایل معتبر افغانستان وارد کنید.');
 return '+93'+national;
}
export function operatorCode(value){
 // Keep partial allocation detection separate from the full E.164 check used at submission.
 const digits=ascii(value).replace(/[\s\-().]/g,'');
 const local=/^(?:\+93|0093|93)/.test(digits)?'0'+digits.replace(/^(?:\+93|0093|93)0?/,''):digits.startsWith('7')?'0'+digits:digits;
 if(!/^07\d{1,8}$/.test(local))return null;
 const four={'0711':'AWCC','0728':'ROSHAN','0729':'ROSHAN','0730':'ETISALAT','0744':'SALAAM','0747':'SALAAM','0748':'SALAAM','0749':'SALAAM','0764':'ATOMA','0765':'ATOMA','0766':'ATOMA','0767':'ATOMA'};
 return four[local.slice(0,4)]||({'070':'AWCC','075':'AFGHAN_TELECOM','077':'ATOMA','078':'ETISALAT','079':'ROSHAN'}[local.slice(0,3)])||null;
}
