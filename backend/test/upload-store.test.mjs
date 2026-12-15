import test from 'node:test';
import assert from 'node:assert/strict';
import {mkdtemp,readFile,stat,unlink,rm,symlink} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {writeUpload} from '../src/upload-store.mjs';
test('dedup keeps independent logical references and refuses to overwrite existing evidence',async()=>{
 const dir=await mkdtemp(join(tmpdir(),'jahan-upload-')),bytes=Buffer.from('synthetic-document-bytes');
 try{
  const a=join(dir,'a'),b=join(dir,'b'),c=join(dir,'c');
  assert.equal((await writeUpload(a,bytes)).deduplicated,false);
  assert.equal((await writeUpload(b,bytes,a)).deduplicated,true);
  assert.equal((await stat(a)).ino,(await stat(b)).ino);
  await assert.rejects(writeUpload(b,Buffer.from('different')),e=>e.code==='EEXIST');
  await unlink(a);assert.deepEqual(await readFile(b),bytes);
  assert.equal((await writeUpload(c,bytes,join(dir,'missing'))).deduplicated,false);
  assert.deepEqual(await readFile(c),bytes);
 }finally{await rm(dir,{recursive:true,force:true});}
});
