// Pipe-only grant delivery into the exact first-party setup field; never reads any password.
import assert from 'node:assert/strict';
import {readFile,writeFile} from 'node:fs/promises';
import {spawnSync} from 'node:child_process';
const root=new URL('../../',import.meta.url),cfg=JSON.parse(await readFile(new URL('build/recovery/phone-secondary23-review-port.json',root),'utf8'));
assert(!cfg.forwardClosed&&cfg.serial==='R9JNC07XWYJ'&&Number.isInteger(cfg.port));
const tabs=await fetch('http://127.0.0.1:'+cfg.port+'/json/list').then(r=>r.json());
const pages=tabs.filter(t=>{const u=new URL(t.url);return u.origin==='https://netplus.novatechsoft.com'&&u.pathname==='/manager-private-setup.html';});
if(pages.length!==1){console.log(JSON.stringify({result:'pending',reason:'single_private_form_not_open',matchingTabs:pages.length,credentialsRead:false}));process.exit(0);}
const u=new URL(pages[0].webSocketDebuggerUrl);assert(['localhost','127.0.0.1'].includes(u.hostname)&&Number(u.port)===cfg.port);
const ws=new WebSocket(u);let id=0;const waiting=new Map();
ws.addEventListener('message',e=>{const m=JSON.parse(e.data);if(m.id&&waiting.has(m.id)){const p=waiting.get(m.id);waiting.delete(m.id);clearTimeout(p.timer);m.error?p.reject(Error('Private browser command failed')):p.resolve(m.result);}});
await new Promise((resolve,reject)=>{ws.addEventListener('open',resolve,{once:true});ws.addEventListener('error',()=>reject(Error('Private USB browser connection failed')),{once:true});});
const call=(method,params)=>new Promise((resolve,reject)=>{const key=++id,timer=setTimeout(()=>{waiting.delete(key);reject(Error('Private form inspection timed out'));},8000);waiting.set(key,{resolve,reject,timer});ws.send(JSON.stringify({id:key,method,params}));});
const findField="[...document.querySelectorAll('label')].find(l=>l.textContent.includes('مجوز خصوصی فعال‌سازی یا بازیابی'))?.querySelector('input')";
try{
 const reply=await call('Runtime.evaluate',{expression:`(()=>{const field=${findField};return {expectedPage:location.origin==='https://netplus.novatechsoft.com'&&location.pathname==='/manager-private-setup.html',primaryVisible:!document.querySelector('#primary')?.hidden,grantFieldReady:!!field,visible:document.visibilityState==='visible'};})()`,returnByValue:true});
 assert(!reply.exceptionDetails&&reply.result?.value,'Private form state unavailable');
 const state=reply.result.value;
 if(!state.expectedPage||state.primaryVisible||!state.grantFieldReady||!state.visible){console.log(JSON.stringify({result:'pending',state,credentialsRead:false}));}
 else{
  const grant=JSON.parse(await readFile(new URL('build/recovery/owner-secondary23-grant.json',root),'utf8'));
  assert(grant.result==='issued'&&grant.method==='dual-static-password-v2'&&grant.purpose==='enroll'&&grant.ownerProofVerified&&grant.protectedDataUnchanged);
  assert(grant.user_id==='df3f392f-36e7-4fe7-bd4b-a92eb399e035'&&Date.now()-Date.parse(grant.issued_at)>=0&&Date.now()-Date.parse(grant.issued_at)<900000,'Private enrollment grant expired');
  assert(/^\/opt\/netplus\/manager-secondary-private23-[0-9a-f]{24}\/grant\.txt$/.test(grant.privateGrantPath));
  const python="import sys;sys.dont_write_bytecode=True;sys.path.insert(0,'ops/native');from remote import run;r=run("+JSON.stringify('sudo -n cat -- '+grant.privateGrantPath)+",capture=True,timeout=25);sys.stdout.buffer.write(r.stdout.strip())";
  const pipe=spawnSync('python',['-B','-c',python],{cwd:new URL('../../',import.meta.url),encoding:'utf8',timeout:30000,maxBuffer:16384});
  assert(pipe.status===0&&/^[A-Za-z0-9_-]{43}$/.test(pipe.stdout),'Private pipe unavailable; no secret printed');
  const expression=`(()=>{if(location.origin!=='https://netplus.novatechsoft.com'||location.pathname!=='/manager-private-setup.html')return false;const input=${findField};if(!input||!document.querySelector('#primary')?.hidden)return false;Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set.call(input,${JSON.stringify(pipe.stdout)});input.dispatchEvent(new Event('input',{bubbles:true}));return true;})()`;
  const filled=await call('Runtime.evaluate',{expression,returnByValue:true});
  assert(!filled.exceptionDetails&&filled.result?.value===true,'Grant field changed; inspect before retry');
  const receipt={result:'grant_field_prepared',utc:new Date().toISOString(),exactHttpsOrigin:true,passwordsRead:false,grantPrinted:false,formSubmitted:false,ownerMustChooseAndSubmitSecondary:true};
  await writeFile(new URL('build/recovery/secondary23-grant-field.json',root),JSON.stringify(receipt,null,2));console.log(JSON.stringify(receipt));
 }
}finally{ws.close();for(const p of waiting.values()){clearTimeout(p.timer);p.reject(Error('Private browser connection closed'));}waiting.clear();}
