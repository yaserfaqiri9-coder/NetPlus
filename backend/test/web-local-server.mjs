// Static source preview only. No proxy, credentials or remote API connection.
import {createServer} from 'node:http';
import {readFile} from 'node:fs/promises';
import {resolve,extname} from 'node:path';
import {fileURLToPath} from 'node:url';
const baseline=process.env.JAHAN_WEB_BASELINE==='1',port=baseline?18762:18761;
const root=fileURLToPath(new URL(baseline?'../build/optimization/baseline/backend/web/':'../web/',import.meta.url));
const mime={'.html':'text/html; charset=utf-8','.css':'text/css','.js':'text/javascript','.mjs':'text/javascript','.ttf':'font/ttf','.woff2':'font/woff2','.webp':'image/webp','.png':'image/png'};
const server=createServer(async(req,res)=>{
 const path=new URL(req.url,'http://127.0.0.1').pathname;
 res.setHeader('Cache-Control','no-store');
 if(path==='/api/storefront'){res.setHeader('Content-Type','application/json');res.end(JSON.stringify({categories:[],games:[],products:[],providers:[],banners:[]}));return;}
 if(path.startsWith('/api/')){res.writeHead(401,{'Content-Type':'application/json'});res.end('{"code":"authentication_required"}');return;}
 const file=resolve(root,'.'+(path==='/'?'/index.html':path));
 if(!file.startsWith(resolve(root)+'/')&&!file.startsWith(resolve(root)+'\\')){res.writeHead(404);res.end();return;}
 try{res.setHeader('Content-Type',mime[extname(file)]||'application/octet-stream');res.end(await readFile(file));}catch{res.writeHead(404);res.end();}
});
server.listen(port,'127.0.0.1',()=>console.log('Static synthetic preview on loopback port '+port+'; no production proxy.'));
process.on('SIGINT',()=>server.close());process.on('SIGTERM',()=>server.close());
