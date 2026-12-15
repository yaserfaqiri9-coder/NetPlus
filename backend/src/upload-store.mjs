import {open,link,lstat,unlink} from 'node:fs/promises';
// Keep every logical/audited path. Reuse disk blocks only for identical server-hashed bytes
// in the same owner and bucket; callers obtain candidates through their existing RLS.
export async function writeUpload(file,bytes,candidate=null){
 if(candidate&&candidate!==file){
  try{
   const stat=await lstat(candidate);
   if(stat.isFile()&&!stat.isSymbolicLink()&&stat.size===bytes.length){await link(candidate,file);return {deduplicated:true};}
  }catch(e){if(!['ENOENT','EXDEV','ENOTSUP','EOPNOTSUPP','EPERM'].includes(e.code))throw e;}
 }
 const fd=await open(file,'wx',0o600);
 try{await fd.writeFile(bytes);await fd.sync();}
 catch(e){await fd.close().catch(()=>{});await unlink(file).catch(()=>{});throw e;}
 await fd.close();return {deduplicated:false};
}
