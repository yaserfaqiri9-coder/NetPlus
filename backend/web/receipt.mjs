import {qrMatrix} from './receipt-qr.mjs';

const icons={
 person:'M0 -16a7 7 0 1 1 0 14a7 7 0 1 1 0 -14 M-15 15v-5q15 -14 30 0v5Z',
 money:'M14 -8V-16H-16V16H14V8 M18 -7H2V7H18Z M9 0h1',
 rate:'M-16 -10L-5 1L4 -7L17 6 M-16 -2V-10H-8',
 status:'M-8 0L-2 6L10 -7 M0 -18a18 18 0 1 0 0 36a18 18 0 1 0 0 -36',
 transfer:'M-16 8H5 M-16 8l6 -6 M-16 8l6 6 M16 -8H-5 M16 -8l-6 -6 M16 -8l-6 6',
 note:'M-13 17V-17H5L14 -8V17Z M-6 -1H7 M-6 7H7',
 chat:'M-17 16V-14H17V9H-10Z'
};
function icon(key){
 if(/نام|مشتری|گیرنده|کننده|فرستنده/.test(key))return 'person';
 if(/مبلغ|واریز|برداشت|مانده/.test(key))return 'money';
 if(/نرخ/.test(key))return 'rate';
 if(/وضعیت/.test(key))return 'status';
 if(/محصول|خدمت|نوع/.test(key))return 'transfer';
 return /یادداشت|پیام/.test(key)?'chat':'note';
}
function clean(x){return String(x??'').replace(/[\u202a-\u202e\u2066-\u2069]/g,'').trim();}
export async function makeReceipt(title,fields){
 await Promise.all([400,700].map(w=>document.fonts.load(w+' 38px Jahan','جهان نت')));
 const values=fields.map(([k,v])=>[k,clean(v)]).filter(x=>x[1]);
 const id=values.find(([k])=>/^(شماره|شناسه|شماره سفارش)$/.test(k))?.[1]||values.find(([k])=>k==='مرجع')?.[1]||'';
 const when=values.find(([k])=>k.startsWith('تاریخ'))?.[1]||'';
 const entries=values.filter(([k,v])=>!k.startsWith('تاریخ')&&!(v===id&&['شماره','شناسه'].includes(k)));
 const status=values.find(([k])=>k==='وضعیت')?.[1]||'';
 const ok=/^(موفق|تکمیل شده|تکمیل‌شده|تأیید شده|تأییدشده|تأیید شد|approved|completed)$/.test(status)||title==='رسید تراکنش';
 const canvas=document.createElement('canvas'),g=canvas.getContext('2d');
 function font(size,bold){g.font=(bold?'700 ':'400 ')+size+'px Jahan, sans-serif';}
 function lines(v){
  font(37,true);const out=[];let s='';
  for(const ch of v){if(s&&g.measureText(s+ch).width>426){out.push(s);s='';}s+=ch;}
  return [...out,s];
 }
 const rows=[];
 for(let i=0;i<entries.length;i+=2){
  const pair=entries.slice(i,i+2).map(([label,v])=>({label,parts:lines(v)}));
  rows.push({pair,h:Math.max(...pair.map(x=>96+48*x.parts.length))});
 }
 canvas.width=1338;canvas.height=498+rows.reduce((n,x)=>n+x.h,0)+824;
 const H=canvas.height;
 function box(x,y,w,h,r,fill,border){g.beginPath();g.roundRect(x,y,w,h,r);g.fillStyle=fill;g.fill();if(border){g.strokeStyle=border;g.lineWidth=4;g.stroke();}}
 function txt(v,x,y,size,bold=false,color='#222',align='center',max=1090){
  font(size,bold);g.fillStyle=color;g.textAlign=align;g.textBaseline='middle';g.direction=/^[+#0-9A-Za-z]/.test(v)&&!/[\u0600-\u06ff]/.test(v)?'ltr':'rtl';g.fillText(v,x,y,max);
 }
 function symbol(key,x,y){g.save();g.translate(x,y);g.strokeStyle='#191919';g.lineCap='round';g.lineJoin='round';g.lineWidth=4;g.stroke(new Path2D(icons[key]));g.restore();}
 function line(y,dash=false){g.beginPath();g.setLineDash(dash?[15,15]:[]);g.moveTo(114,y);g.lineTo(1224,y);g.strokeStyle=dash?'#ccc':'#e5e5e5';g.lineWidth=3;g.stroke();g.setLineDash([]);}
 box(0,0,1338,H,0,'#f4f4f4');g.shadowBlur=32;g.shadowColor='#0000000c';box(72,72,1194,H-144,48,'white');g.shadowBlur=0;
 g.strokeStyle='#696969';g.lineCap='round';g.lineJoin='round';g.lineWidth=14;
 g.stroke(new Path2D('M645 199V238L583 200L669 141V230L755 171L693 134V173'));
 txt(title,669,338,83,true);txt(when,669,433,40,false,'#606060');line(498,true);
 let y=498;
 for(const {pair,h} of rows){
  pair.forEach(({label,parts},index)=>{
   const x=index?612:1179;
   box(x-45,y+h/2-45,90,90,45,'#f1f1f1');symbol(icon(label),x,y+h/2);
   txt(label,x-63,y+47,34,false,'#505050','right',432);
   parts.forEach((v,i)=>txt(v,x-63,y+97+i*48,37,true,'#202020','right',434));
  });y+=h;line(y);
 }
 y+=44;
 box(116,y,544,544,27,'white','#e6e6e6');box(693,y,530,544,27,'white','#e3e8e4');
 if(id){
  const matrix=qrMatrix(id),size=Math.floor(460/matrix.length),pad=Math.floor((544-size*matrix.length)/2);
  g.fillStyle='#111';matrix.forEach((r,j)=>r.forEach((bit,i)=>{if(bit)g.fillRect(116+pad+i*size,y+pad+j*size,size,size);}));
 }else txt('جهان نت',388,y+272,55,true);
 box(928,y+136,60,60,30,ok?'#287e46':'#626973');
 txt(ok?'✓':'i',958,y+168,39,true,'white');
 txt('سپاس از اینکه از',958,y+263,47,true);txt('جهان نت استفاده',958,y+330,47,true);txt('می‌کنید.',958,y+397,47,true);
 box(72,H-204,1194,132,[0,0,48,48],'#efefef');
 txt(id?'#'+id:'جهان نت',138,H-137,33,false,'#666','left',560);
 txt('netplus.novatechsoft.com',1208,H-137,32,false,'#666','right',480);
 return {canvas,id};
}

// Embed the same rendered pixels so Persian shaping and the QR survive PDF export.
export function receiptPdf(canvas){
 const jpg=Uint8Array.from(atob(canvas.toDataURL('image/jpeg',.97).split(',')[1]),ch=>ch.charCodeAt(0));
 const chunks=[],offsets=[0],height=Math.round(595*canvas.height/canvas.width);let length=0;
 function add(value){const bytes=typeof value==='string'?new TextEncoder().encode(value):value;chunks.push(bytes);length+=bytes.length;}
 function obj(n,body){offsets[n]=length;add(n+' 0 obj\n'+body+'\nendobj\n');}
 add('%PDF-1.4\n');obj(1,'<< /Type /Catalog /Pages 2 0 R >>');obj(2,'<< /Type /Pages /Kids [3 0 R] /Count 1 >>');
 obj(3,'<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 '+height+'] /Resources << /XObject << /Im 4 0 R >> >> /Contents 5 0 R >>');
 offsets[4]=length;add('4 0 obj\n<< /Type /XObject /Subtype /Image /Width '+canvas.width+' /Height '+canvas.height+' /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length '+jpg.length+' >>\nstream\n');add(jpg);add('\nendstream\nendobj\n');
 const stream='q 595 0 0 '+height+' 0 0 cm /Im Do Q\n';obj(5,'<< /Length '+stream.length+' >>\nstream\n'+stream+'endstream');
 const start=length;add('xref\n0 6\n0000000000 65535 f \n'+offsets.slice(1).map(n=>String(n).padStart(10,'0')+' 00000 n \n').join('')+'trailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n'+start+'\n%%EOF\n');
 return new Blob(chunks,{type:'application/pdf'});
}
