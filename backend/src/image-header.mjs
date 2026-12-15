import {assert} from './security.mjs';

// Header/container checks, not a full entropy decoder or malware scanner.
// Bound dimensions before a browser/device allocates decoded pixel memory.
export function imageDimensions(bytes,mime) {
 const reject=()=>assert(false,400,'file_type_rejected');
 let width,height;
 if(mime==='image/png'){
  assert(bytes.length>=45 && bytes.subarray(0,8).equals(Buffer.from([137,80,78,71,13,10,26,10])),400,'file_type_rejected');
  assert(bytes.readUInt32BE(8)===13 && bytes.toString('ascii',12,16)==='IHDR',400,'file_type_rejected');
  width=bytes.readUInt32BE(16);height=bytes.readUInt32BE(20);
  let offset=8,hasData=false,ended=false;
  while(offset+12<=bytes.length){
   const size=bytes.readUInt32BE(offset),kind=bytes.toString('ascii',offset+4,offset+8);
   assert(size<=bytes.length-offset-12,400,'file_type_rejected');
   if(kind==='IDAT')hasData=true;
   if(kind==='acTL')reject(); // Private evidence is a still image, not an animation.
   offset+=size+12;
   if(kind==='IEND'){assert(size===0 && offset===bytes.length,400,'file_type_rejected');ended=true;break;}
  }
  assert(hasData&&ended,400,'file_type_rejected');
 }else if(mime==='image/jpeg'){
  assert(bytes.length>=12 && bytes[0]===255 && bytes[1]===216 && bytes[bytes.length-2]===255 && bytes[bytes.length-1]===217,400,'file_type_rejected');
  let offset=2,scan=false;
  const frames=new Set([0xc0,0xc1,0xc2,0xc3,0xc5,0xc6,0xc7,0xc9,0xca,0xcb,0xcd,0xce,0xcf]);
  while(offset<bytes.length-2){
   assert(bytes[offset++]===255,400,'file_type_rejected');
   while(bytes[offset]===255)offset++;
   const marker=bytes[offset++];
   assert(offset+2<=bytes.length && marker!==0 && marker!==0xd8 && marker!==0xd9,400,'file_type_rejected');
   const size=bytes.readUInt16BE(offset);
   assert(size>=2 && offset+size<=bytes.length-2,400,'file_type_rejected');
   if(frames.has(marker)){
    assert(width===undefined && size>=8 && [1,3,4].includes(bytes[offset+7]) && size===8+3*bytes[offset+7],400,'file_type_rejected');
    height=bytes.readUInt16BE(offset+3);width=bytes.readUInt16BE(offset+5);
   }
   if(marker===0xda){scan=true;break;}
   offset+=size;
  }
  assert(scan,400,'file_type_rejected');
 }else if(mime==='image/webp'){
  assert(bytes.length>=26 && bytes.toString('ascii',0,4)==='RIFF' && bytes.toString('ascii',8,12)==='WEBP' && bytes.readUInt32LE(4)+8===bytes.length,400,'file_type_rejected');
  let offset=12,canvas;
  while(offset+8<=bytes.length){
   const kind=bytes.toString('ascii',offset,offset+4),size=bytes.readUInt32LE(offset+4),p=offset+8;
   assert(size<=bytes.length-p,400,'file_type_rejected');
   if(kind==='VP8X'){
    assert(!canvas && size===10 && !(bytes[p]&2),400,'file_type_rejected');
    canvas=[1+bytes.readUIntLE(p+4,3),1+bytes.readUIntLE(p+7,3)];
   }else if(kind==='VP8 '){
    assert(width===undefined && size>=10 && !(bytes[p]&1) && bytes.subarray(p+3,p+6).equals(Buffer.from([157,1,42])),400,'file_type_rejected');
    width=bytes.readUInt16LE(p+6)&16383;height=bytes.readUInt16LE(p+8)&16383;
   }else if(kind==='VP8L'){
    assert(width===undefined && size>=5 && bytes[p]===47 && !(bytes[p+4]&224),400,'file_type_rejected');
    const bits=bytes.readUInt32LE(p+1);width=1+(bits&16383);height=1+((bits>>>14)&16383);
   }
   offset=p+size+(size&1);
  }
  assert(offset===bytes.length && (!canvas || canvas[0]===width&&canvas[1]===height),400,'file_type_rejected');
 }else reject();
 assert(Number.isInteger(width)&&Number.isInteger(height)&&width>0&&height>0,400,'file_type_rejected');
 assert(width<=16000&&height<=16000&&width*height<=25000000,400,'image_too_large');
 return {width,height};
}
