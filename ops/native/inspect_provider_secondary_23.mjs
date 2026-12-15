// Read-only existing authorized USB browser inspection. Never reads form values/cookies.
import assert from 'node:assert/strict';
import {readFile,writeFile} from 'node:fs/promises';
const root=new URL('../../',import.meta.url),file=new URL('build/recovery/phone-secondary23-review-port.json',root);
const cfg=JSON.parse(await readFile(file,'utf8'));
assert(cfg.serial==='R9JNC07XWYJ'&&!cfg.forwardClosed&&Number.isInteger(cfg.port)&&cfg.port>1024&&cfg.port<65536);
const origins=['https://my.contabo.com','https://new.contabo.com'];
const tabs=await fetch('http://127.0.0.1:'+cfg.port+'/json/list').then(r=>r.json());
let candidates=tabs.filter(t=>origins.includes(new URL(t.url).origin));
const selectedId=process.argv.find(x=>x.startsWith('--tab-id='))?.slice(9);
if(selectedId)candidates=candidates.filter(t=>t.id===selectedId);
if(candidates.length>1){
 const visible=[];
 for(const candidate of candidates){
  const u=new URL(candidate.webSocketDebuggerUrl);
  assert(['localhost','127.0.0.1'].includes(u.hostname)&&Number(u.port)===cfg.port);
  const socket=new WebSocket(u);
  const state=await new Promise((resolve,reject)=>{
   const timer=setTimeout(()=>{socket.close();reject(Error('Official-tab selection timed out'));},8000);
   socket.addEventListener('open',()=>socket.send(JSON.stringify({id:1,method:'Runtime.evaluate',params:{expression:'document.visibilityState',returnByValue:true}})),{once:true});
   socket.addEventListener('message',e=>{const m=JSON.parse(e.data);if(m.id===1){clearTimeout(timer);socket.close();resolve(m.result?.result?.value);}});
   socket.addEventListener('error',()=>{clearTimeout(timer);reject(Error('Official-tab selection failed'));},{once:true});
  });
  if(state==='visible')visible.push(candidate);
 }
 candidates=visible;
}
assert(candidates.length===1,'Select a single official Contabo tab; no arbitrary tab inspected');
const tab=candidates[0],socketUrl=new URL(tab.webSocketDebuggerUrl);
assert(['localhost','127.0.0.1'].includes(socketUrl.hostname)&&Number(socketUrl.port)===cfg.port);
const ws=new WebSocket(socketUrl);let id=0;const waiting=new Map();
ws.addEventListener('message',e=>{const m=JSON.parse(e.data);if(m.id&&waiting.has(m.id)){const {resolve,reject,timer}=waiting.get(m.id);clearTimeout(timer);waiting.delete(m.id);m.error?reject(Error('Read-only browser command failed')):resolve(m.result);}});
await new Promise((resolve,reject)=>{ws.addEventListener('open',resolve,{once:true});ws.addEventListener('error',()=>reject(Error('USB browser connection failed')),{once:true});});
const call=(method,params={})=>new Promise((resolve,reject)=>{const key=++id,timer=setTimeout(()=>{waiting.delete(key);reject(Error('Read-only inspection timed out'));},20000);waiting.set(key,{resolve,reject,timer});ws.send(JSON.stringify({id:key,method,params}));});
try{
 let networkProof=null;const serverResponses=[];
 if(process.argv.includes('--fresh-network')){
  const pendingBodies=new Map();let resolveProof;
  const proofReady=new Promise(resolve=>{resolveProof=resolve;});
  ws.addEventListener('message',async event=>{
   const m=JSON.parse(event.data);
   if(m.method==='Network.responseReceived'){
    const r=m.params.response,u=new URL(r.url);
    const permitted=['https://api.contabo.com','https://gateway.contabo.com'].includes(u.origin);
    const serverPath=/instance|server|vps|virtual|compute/i.test(u.pathname)&&!/auth|login|password|invoice|payment|contact/i.test(u.pathname);
    if(permitted&&serverPath&&['XHR','Fetch'].includes(m.params.type)){
     serverResponses.push({origin:u.origin,path:u.pathname,status:r.status});
     if(r.status===200)pendingBodies.set(m.params.requestId,{origin:u.origin,path:u.pathname});
    }
   }
   if(m.method==='Network.loadingFinished'&&pendingBodies.has(m.params.requestId)){
    const endpoint=pendingBodies.get(m.params.requestId);pendingBodies.delete(m.params.requestId);
    try{
     const value=await call('Network.getResponseBody',{requestId:m.params.requestId});
     const text=value.base64Encoded?Buffer.from(value.body,'base64').toString('utf8'):value.body;
     if(text.includes('157.173.109.255')&&text.includes('vmi2995128')){
      networkProof={observed:true,status:200,trustedOrigin:true,targetIp:true,targetHost:true,...endpoint,source:'fresh-page-server-response'};
      resolveProof();
     }
    }catch{}
   }
  });
  await call('Network.enable',{maxTotalBufferSize:2097152,maxResourceBufferSize:1048576});
  await call('Page.reload',{ignoreCache:true});
  await Promise.race([proofReady,new Promise(resolve=>setTimeout(resolve,20000))]);
 }
 const expression=String.raw`(async()=>{
  const allowed=['https://my.contabo.com','https://new.contabo.com'];
  if(!allowed.includes(location.origin)||!isSecureContext)return {trustedOrigin:false};
  const visible=n=>!!n.getClientRects().length&&getComputedStyle(n).visibility!=='hidden'&&getComputedStyle(n).display!=='none';
  const walker=document.createTreeWalker(document.body,NodeFilter.SHOW_TEXT);let parts=[],node;
  while(node=walker.nextNode()){const p=node.parentElement;if(p&&!p.closest('input,textarea,[contenteditable],script,style')&&visible(p))parts.push(node.textContent);}
  const t=parts.join(' ').toLowerCase();
  const login=[...document.querySelectorAll('input[type=password]')].some(visible)||/\/(login|signin)(\/|$)/.test(location.pathname);
  const captcha=/verify you are human|checking your browser|just a moment|captcha/.test(t);
  let response={observed:false};
  if(!login&&!captcha){
   try{
    const r=await fetch(location.href,{credentials:'same-origin',cache:'no-store',redirect:'follow',signal:AbortSignal.timeout(10000)});
    const text=await r.text();
    response={observed:true,status:r.status,trustedOrigin:allowed.includes(new URL(r.url).origin),targetIp:text.includes('157.173.109.255'),targetHost:text.includes('vmi2995128')};
   }catch{response={observed:false,reason:'fresh_provider_response_unavailable'};}
  }
  const labels=['Customer Panel','Servers & Hosting','VPS control','VPS / VDS','VPS','Dashboard','Logout','Log out','Login'];
  const resources=[...new Set(performance.getEntriesByType('resource').filter(e=>['fetch','xmlhttprequest'].includes(e.initiatorType)).map(e=>{const u=new URL(e.name);return u.origin+u.pathname;}))].filter(u=>allowed.some(o=>u.startsWith(o+'/'))).slice(-20);
  const resourceOrigins=[...new Set(performance.getEntriesByType('resource').filter(e=>['fetch','xmlhttprequest'].includes(e.initiatorType)).map(e=>new URL(e.name).origin))];
  const navigation=[...document.querySelectorAll('a[href]')].filter(a=>visible(a)&&/vps|vds|servers|dashboard/i.test(a.textContent||'')).slice(0,12).map(a=>{const u=new URL(a.href);return {label:(a.textContent||'').trim().slice(0,60),origin:u.origin,path:u.pathname};}).filter(a=>allowed.includes(a.origin));
  return {trustedOrigin:true,origin:location.origin,secureContext:isSecureContext,online:navigator.onLine,visibility:document.visibilityState,loginFormVisible:login,captchaVisible:captcha,
   targetIpVisible:t.includes('157.173.109.255'),targetHostVisible:t.includes('vmi2995128'),knownLabels:labels.filter(x=>t.includes(x.toLowerCase())),navigation,response,resources,resourceOrigins};
 })()`;
 const reply=await call('Runtime.evaluate',{expression,returnByValue:true,awaitPromise:true});
 assert(!reply.exceptionDetails&&reply.result?.value,'Inspection did not return safe facts');
 const facts=reply.result.value;
 if(networkProof)facts.response=networkProof;
 if(process.argv.includes('--fresh-network'))facts.serverResponses=serverResponses;
 const verified=facts.trustedOrigin&&facts.secureContext&&!facts.loginFormVisible&&!facts.captchaVisible&&facts.targetIpVisible&&facts.targetHostVisible&&facts.response?.observed&&facts.response.status===200&&facts.response.trustedOrigin&&facts.response.targetIp&&facts.response.targetHost;
 const receipt={result:verified?'verified':'pending',user_id:'df3f392f-36e7-4fe7-bd4b-a92eb399e035',method:'dual-static-password-v2',scope:'manager-secondary-enrollment-only',channel:'owner-interactive-authenticated-contabo-panel',targetIp:'157.173.109.255',targetHost:'vmi2995128',verified_at:new Date().toISOString(),readOnly:true,credentialsCaptured:false,serverSettingsChanged:false,device:'SM-A025F',providerTabId:tab.id,backgroundInspection:!!selectedId,facts};
 const name='provider-secondary23-'+receipt.verified_at.replace(/[:.]/g,'-')+'.json';
 await writeFile(new URL('build/recovery/'+name,root),JSON.stringify(receipt,null,2),{flag:'wx'});
 if(verified)await writeFile(new URL('build/recovery/provider-secondary23-latest.json',root),JSON.stringify({receipt:name,...receipt},null,2));
 console.log(JSON.stringify(receipt));
}finally{ws.close();for(const p of waiting.values()){clearTimeout(p.timer);p.reject(Error('Inspection closed'));}waiting.clear();}
