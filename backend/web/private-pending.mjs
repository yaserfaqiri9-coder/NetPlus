// Encrypted retry drafts only. No balance, authorization token or financial approval is cached.
// Non-extractable keys remain in IndexedDB; same-origin script access still requires a strong CSP.
const requestResult=request=>new Promise((resolve,reject)=>{request.onsuccess=()=>resolve(request.result);request.onerror=()=>reject(request.error);});
let database;
async function openDatabase(){
 return database??=new Promise((resolve,reject)=>{
  const request=indexedDB.open('jahannet-private-pending-v1',1);
  request.onupgradeneeded=()=>{request.result.createObjectStore('keys');request.result.createObjectStore('drafts',{keyPath:'id'});};
  request.onsuccess=()=>resolve(request.result);request.onerror=()=>reject(request.error);
 });
}
async function read(store,key){
 const db=await openDatabase();return requestResult(db.transaction(store).objectStore(store).get(key));
}
async function write(store,method,value,key){
 const db=await openDatabase();
 return new Promise((resolve,reject)=>{
  const tx=db.transaction(store,'readwrite');
  if(key===undefined)tx.objectStore(store)[method](value);else tx.objectStore(store)[method](value,key);
  tx.oncomplete=()=>resolve();tx.onerror=()=>reject(tx.error);tx.onabort=()=>reject(tx.error);
 });
}
export class PrivatePendingStore {
 owner=null;key=null;cache=new Map();epoch=0;
 async activate(owner){
  if(this.owner===owner)return;
  this.deactivate();
  const epoch=this.epoch;
  if(typeof owner!=='string'||!owner)throw new Error('نشست معتبر لازم است.');
  let key=await read('keys',owner);
  if(!key){
   const candidate=await crypto.subtle.generateKey({name:'AES-GCM',length:256},false,['encrypt','decrypt']);
   try{await write('keys','add',candidate,owner);key=candidate;}
   catch(e){if(e?.name!=='ConstraintError')throw e;key=await read('keys',owner);}
  }
  const db=await openDatabase(),prefix=owner+':';
  const rows=await requestResult(db.transaction('drafts').objectStore('drafts').getAll(IDBKeyRange.bound(prefix,prefix+'\uffff')));
  const cache=new Map();
  for(const row of rows){
   const aad=new TextEncoder().encode('JahanNetPendingV1:'+owner+':'+row.kind);
   const plaintext=await crypto.subtle.decrypt({name:'AES-GCM',iv:row.iv,additionalData:aad},key,row.ciphertext);
   cache.set(row.kind,JSON.parse(new TextDecoder().decode(plaintext)));
  }
  if(this.epoch!==epoch)throw new DOMException('Session changed','AbortError');
  this.owner=owner;this.key=key;this.cache=cache;
 }
 deactivate(){this.epoch++;this.owner=null;this.key=null;this.cache=new Map();}
 get(kind){const value=this.cache.get(kind);return value===undefined?null:structuredClone(value);}
 entries(){return [...this.cache.entries()];}
 async save(kind,value){
  if(!this.owner||!this.key)throw new Error('ذخیرهٔ امن درخواست آماده نیست.');
  if(typeof kind!=='string'||kind.length>100||JSON.stringify(value).length>65536)throw new Error('پیش‌نویس معتبر نیست.');
  const encoded=JSON.stringify(value),snapshot=JSON.parse(encoded);
  const owner=this.owner,key=this.key,iv=crypto.getRandomValues(new Uint8Array(12)),aad=new TextEncoder().encode('JahanNetPendingV1:'+owner+':'+kind);
  const ciphertext=await crypto.subtle.encrypt({name:'AES-GCM',iv,additionalData:aad},key,new TextEncoder().encode(encoded));
  if(this.owner!==owner||this.key!==key)throw new Error('نشست تغییر کرده است.');
  await write('drafts','put',{id:owner+':'+kind,kind,iv,ciphertext});
  if(this.owner===owner)this.cache.set(kind,snapshot);
 }
 async remove(kind){
  if(!this.owner)throw new Error('نشست معتبر لازم است.');
  const owner=this.owner;
  await write('drafts','delete',owner+':'+kind);
  if(this.owner===owner)this.cache.delete(kind);
 }
}
