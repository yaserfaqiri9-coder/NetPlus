// No original filename, EXIF or GPS is copied to the new JPEG.
export const imagePolicies=Object.freeze({
 selfie:{maxSide:1600,target:200000},document:{maxSide:2200,target:350000},
 receipt:{maxSide:2200,target:300000},catalog:{maxSide:1000,target:100000}
});
export async function prepareImage(file,purpose='receipt') {
 const policy=imagePolicies[purpose];
 if(!policy||!file||!['image/jpeg','image/png','image/webp'].includes(file.type)||file.size<1||file.size>12000000)
  throw new Error('یک تصویر JPG، PNG یا WebP واضح و حداکثر 12 MB انتخاب کنید.');
 // Inspect encoded dimensions before asking the browser to allocate pixels.
 const {width,height}=await headerDimensions(file);
 if(width<1||height<1||width>16000||height>16000||width*height>25000000)
  throw new Error('ابعاد تصویر بیش از حد بزرگ است.');
 const bitmap=await createImageBitmap(file);
 const canvas=document.createElement('canvas');
 try{
  const scale=Math.min(1,policy.maxSide/Math.max(bitmap.width,bitmap.height));
  canvas.width=Math.max(1,Math.round(bitmap.width*scale));canvas.height=Math.max(1,Math.round(bitmap.height*scale));
  const context=canvas.getContext('2d',{alpha:false});
  if(!context)throw new Error('آماده‌سازی تصویر در این مرورگر ممکن نیست.');
  context.fillStyle='#fff';context.fillRect(0,0,canvas.width,canvas.height);context.drawImage(bitmap,0,0,canvas.width,canvas.height);
  let fallback=null;
  for(const quality of [.92,.86,.80]){
   const blob=await new Promise(resolve=>canvas.toBlob(resolve,'image/jpeg',quality));
   if(blob?.type==='image/jpeg'&&blob.size<=1572864&&(!fallback||blob.size<fallback.size))fallback=blob;
   if(blob?.type==='image/jpeg'&&blob.size<=policy.target)return blob;
  }
  if(fallback)return fallback;
  throw new Error('تصویر هنوز بزرگ است؛ تصویر کوچک‌تر و خوانا انتخاب کنید.');
 }finally{bitmap.close();canvas.width=0;canvas.height=0;}
}
// A bounded header probe. The API independently validates the container on upload.
export async function headerDimensions(file){
 const data=new Uint8Array(await file.slice(0,262144).arrayBuffer()),v=new DataView(data.buffer);
 const text=(p,n)=>String.fromCharCode(...data.subarray(p,p+n));
 if(file.type==='image/png'&&data.length>=24&&text(1,3)==='PNG')return {width:v.getUint32(16),height:v.getUint32(20)};
 if(file.type==='image/webp'&&data.length>=30&&text(0,4)==='RIFF'&&text(8,4)==='WEBP'){
  const kind=text(12,4);
  if(kind==='VP8X')return {width:1+data[24]+(data[25]<<8)+(data[26]<<16),height:1+data[27]+(data[28]<<8)+(data[29]<<16)};
  if(kind==='VP8 ')return {width:v.getUint16(26,true)&16383,height:v.getUint16(28,true)&16383};
  if(kind==='VP8L'&&data[20]===47){const bits=v.getUint32(21,true);return {width:1+(bits&16383),height:1+((bits>>>14)&16383)};}
 }
 if(file.type==='image/jpeg'&&data[0]===255&&data[1]===216){
  let p=2;
  while(p+4<=data.length){
   if(data[p++]!==255)break;
   while(data[p]===255)p++;
   const marker=data[p++];if(p+2>data.length)break;
   const size=v.getUint16(p);if(size<2||p+size>data.length)break;
   if([192,193,194,195,197,198,199,201,202,203,205,206,207].includes(marker)&&size>=8)
    return {width:v.getUint16(p+5),height:v.getUint16(p+3)};
   if(marker===218)break;p+=size;
  }
 }
 throw new Error('ساختار تصویر معتبر نیست؛ تصویر دیگری انتخاب کنید.');
}
