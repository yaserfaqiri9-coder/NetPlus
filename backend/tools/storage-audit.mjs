// Read-only inventory. No delete/quarantine/apply mode exists in this tool.
import {spawnSync} from 'node:child_process';
import assert from 'node:assert/strict';
import {readdir,lstat,writeFile,mkdir,readFile} from 'node:fs/promises';
import {resolve,join,relative,dirname} from 'node:path';
import {createHash} from 'node:crypto';
const args=Object.fromEntries(process.argv.slice(2).reduce((a,x,i,all)=>{if(i%2===0)a.push([x,all[i+1]]);return a;},[]));
assert(args['--database']==='jahannet_initial_20261211_153243'&&args['--root']==='/var/lib/jahannet/files');
const root=resolve(args['--root']),output=resolve(args['--output']||'');
assert(output.startsWith('/opt/netplus/native-private/')&&output.endsWith('.json'));
// Root reads file metadata; PostgreSQL peer authentication remains under its own OS user.
assert(process.getuid?.()===0,'Run the read-only inventory as the authorized host operator');
function select(sql){
 const r=spawnSync('sudo',['-n','-u','postgres','psql','-XqAt','-v','ON_ERROR_STOP=1','-d',args['--database']],
 {input:"BEGIN READ ONLY;SET LOCAL statement_timeout='10s';SELECT coalesce(json_agg(t),'[]') FROM ("+sql+") t;COMMIT;",encoding:'utf8',maxBuffer:16*1024*1024});
 assert.equal(r.status,0,'Read-only inventory query failed');return JSON.parse(r.stdout);
}
{
 const objects=select('SELECT bucket_id,name FROM storage.objects');
 const assets=select('SELECT id,intake_id FROM jahannet_native.registration_assets');
 const receipts=select('SELECT id,user_id,mime FROM public.hawala_receipts');
 const known=new Set(objects.map(x=>x.bucket_id+'/'+x.name));
 for(const x of assets)known.add('identity/'+x.intake_id+'/'+x.id+'.enc');
 const ext={'image/jpeg':'jpg','image/png':'png','image/webp':'webp','application/pdf':'pdf'};
 for(const x of receipts){assert(ext[x.mime]);known.add('hawala/'+x.user_id+'/'+x.id+'.'+ext[x.mime]);}
 const files=[],seen=new Set();let logicalBytes=0,physicalBytes=0;
 async function walk(dir){
  for(const entry of await readdir(dir,{withFileTypes:true})){
   if(entry.isSymbolicLink())continue;
   const path=join(dir,entry.name);
   if(entry.isDirectory())await walk(path);else if(entry.isFile()){
    const stat=await lstat(path),rel=relative(root,path).replaceAll('\\','/'),inode=stat.dev+':'+stat.ino;
    logicalBytes+=stat.size;if(!seen.has(inode)){physicalBytes+=stat.size;seen.add(inode);}
    files.push({path:rel,bytes:stat.size,modified:stat.mtime.toISOString(),referenced:known.has(rel),olderThan30Days:Date.now()-stat.mtimeMs>30*86400000});
   }
  }
 }
 await walk(root);
 const present=new Set(files.map(x=>x.path));
 const summary={readOnly:true,productionRowsModified:false,filesDeleted:0,fileCount:files.length,logicalBytes,uniqueInodeBytes:physicalBytes,deduplicatedLogicalBytes:logicalBytes-physicalBytes,
  referencedFiles:files.filter(x=>x.referenced).length,unreferencedFiles:files.filter(x=>!x.referenced).length,
  unreferencedOlderThan30Days:files.filter(x=>!x.referenced&&x.olderThan30Days).length,missingReferencedFiles:[...known].filter(x=>!present.has(x)).length};
 await mkdir(dirname(output),{recursive:true,mode:0o700});
 await writeFile(output,JSON.stringify({createdAt:new Date().toISOString(),root,summary,files,missing:[...known].filter(x=>!present.has(x))},null,2),{mode:0o600,flag:'wx'});
 console.log(JSON.stringify({...summary,manifestSha256:createHash('sha256').update(await readFile(output)).digest('hex')}));
}
