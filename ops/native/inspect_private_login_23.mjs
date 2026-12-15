// Safe diagnostics only: never reads input values, session objects, tokens or page data.
import assert from 'node:assert/strict';
import {readFile,writeFile} from 'node:fs/promises';
const root=new URL('../../',import.meta.url),cfg=JSON.parse(await readFile(new URL('build/recovery/phone-secondary23-review-port.json',root),'utf8'));
assert(!cfg.forwardClosed&&cfg.serial==='R9JNC07XWYJ');
const tabs=await fetch('http://127.0.0.1:'+cfg.port+'/json/list').then(r=>r.json());
const requestedId=process.argv.find(x=>x.startsWith('--tab-id='))?.slice(9);
const pages=tabs.filter(t=>{const u=new URL(t.url);return u.origin==='https://netplus.novatechsoft.com'&&(u.pathname==='/manager-private-setup.html'||(requestedId&&u.pathname==='/'))&&(!requestedId||t.id===requestedId);});
assert(pages.length===1,'Select a single private owner tab before inspecting');
const url=new URL(pages[0].webSocketDebuggerUrl);assert(['localhost','127.0.0.1'].includes(url.hostname)&&Number(url.port)===cfg.port);
const ws=new WebSocket(url);const waiting=new Map();let id=0;const errors=[];
ws.addEventListener('message',e=>{
 const m=JSON.parse(e.data);
 if(m.id&&waiting.has(m.id)){const p=waiting.get(m.id);waiting.delete(m.id);clearTimeout(p.timer);m.error?p.reject(Error('Safe diagnostic failed')):p.resolve(m.result);}
 if(m.method==='Runtime.exceptionThrown'){const d=m.params.exceptionDetails;errors.push({type:d.exception?.className||'Error',line:d.lineNumber,column:d.columnNumber});}
 if(m.method==='Log.entryAdded'&&m.params.entry.level==='error'){const d=m.params.entry;errors.push({source:d.source,line:d.lineNumber});}
});
await new Promise((resolve,reject)=>{ws.addEventListener('open',resolve,{once:true});ws.addEventListener('error',()=>reject(Error('USB unavailable')),{once:true});});
const call=(method,params={})=>new Promise((resolve,reject)=>{const key=++id,timer=setTimeout(()=>reject(Error('Diagnostic timed out')),8000);waiting.set(key,{resolve,reject,timer});ws.send(JSON.stringify({id:key,method,params}));});
try{
 await call('Runtime.enable');await call('Log.enable');
 const result=await call('Runtime.evaluate',{returnByValue:true,expression:`(()=>{
 const n=document.querySelector('#status'),text=n?.textContent||'';
 const paths=['/api/auth/password','/api/auth/manager-secret/status','/api/auth/manager-secret/enroll','/api/auth/manager-secret/verify','/api/data/profiles','/api/rpc/admin_dashboard_counts','/api/rpc/admin_financial_summary'];
 return {visibility:document.visibilityState,privateForm:location.pathname==='/manager-private-setup.html',primaryVisible:(!!document.querySelector('#primary')&&!document.querySelector('#primary').hidden)||(!!document.querySelector('#login')&&!document.querySelector('#login').hidden),
 successNoticeVisible:text.includes('تأیید سروری انجام شد'),againVisible:!!document.querySelector('#again')&&!document.querySelector('#again').hidden,
 dashboardShellPresent:!!document.querySelector('#portal'),dashboardVisible:!!document.querySelector('#portal')&&!document.querySelector('#portal').hidden,
 dashboardTitle:document.querySelector('#page-title')?.textContent==='داشبورد مدیریت',startPortalAvailable:typeof window.startPortal==='function',
 dashboardContentReady:[...document.querySelectorAll('#page-content h2')].some(n=>n.textContent==='مدیریت جهان‌نت'),
 resources:performance.getEntriesByType('resource').filter(e=>paths.includes(new URL(e.name).pathname)).map(e=>({path:new URL(e.name).pathname,status:e.responseStatus||null})),passwordsRead:false,sessionsRead:false};})()`});
 assert(!result.exceptionDetails&&result.result?.value,'Safe diagnostic facts unavailable');
 const evidence={utc:new Date().toISOString(),readOnly:true,...result.result.value,safeBrowserErrors:errors};
 await writeFile(new URL('build/recovery/private-login-diagnostic-'+Date.now()+'.json',root),JSON.stringify(evidence,null,2),{flag:'wx'});console.log(JSON.stringify(evidence));
}finally{ws.close();for(const p of waiting.values()){clearTimeout(p.timer);p.reject(Error('Diagnostic closed'));}waiting.clear();}
