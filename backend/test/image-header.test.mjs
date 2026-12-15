import test from 'node:test';
import assert from 'node:assert/strict';
import {readFile} from 'node:fs/promises';
import {imageDimensions} from '../src/image-header.mjs';
import {validateHawalaFile} from '../src/hawala.mjs';
import {headerDimensions} from '../web/upload-image.mjs';
for(const [file,mime] of [['upload.jpg','image/jpeg'],['upload.png','image/png'],['upload-lossy.webp','image/webp'],['upload-lossless.webp','image/webp'],['upload-extended.webp','image/webp']]){
 test('real synthetic '+file+' has matching bounded client/server dimensions',async()=>{
  const bytes=await readFile(new URL('./fixtures/'+file,import.meta.url));
  assert.deepEqual(imageDimensions(bytes,mime),{width:32,height:16});
  assert.deepEqual(await headerDimensions(new Blob([bytes],{type:mime})),{width:32,height:16});
  assert(validateHawalaFile(bytes,mime));
  assert.throws(()=>imageDimensions(bytes.subarray(0,24),mime));
  assert.throws(()=>imageDimensions(bytes,'image/unknown'));
 });
}
test('JPEG, PNG and WebP dimension bombs and malformed containers are rejected',async()=>{
 const png=Buffer.from(await readFile(new URL('./fixtures/upload.png',import.meta.url)));png.writeUInt32BE(16000,16);png.writeUInt32BE(16000,20);
 assert.throws(()=>imageDimensions(png,'image/png'),{code:'image_too_large'});
 const jpeg=Buffer.from(await readFile(new URL('./fixtures/upload.jpg',import.meta.url)));
 const marker=jpeg.indexOf(Buffer.from([255,192]));assert(marker>0);
 jpeg.writeUInt16BE(16000,marker+5);jpeg.writeUInt16BE(16000,marker+7);
 assert.throws(()=>imageDimensions(jpeg,'image/jpeg'),{code:'image_too_large'});
 const webp=Buffer.from(await readFile(new URL('./fixtures/upload-extended.webp',import.meta.url)));
 webp.fill(255,24,30);
 assert.throws(()=>imageDimensions(webp,'image/webp'));
 const broken=Buffer.from(await readFile(new URL('./fixtures/upload-lossless.webp',import.meta.url)));broken.writeUInt32LE(0xffffffff,16);
 assert.throws(()=>imageDimensions(broken,'image/webp'));
});
