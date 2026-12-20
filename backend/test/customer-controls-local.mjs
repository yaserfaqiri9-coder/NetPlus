import assert from 'node:assert/strict';
import {randomUUID,randomInt} from 'node:crypto';
import bcrypt from 'bcryptjs';
import {purchase} from '../src/purchase.mjs';
import {database} from '../src/db.mjs';
assert(/^[a-f0-9]{48}$/.test(process.env.NETPLUS_FIXTURE)&&process.env.PGHOST==='127.0.0.1'&&process.env.PGDATABASE==='jahannet');
const db=database(),claims={sub:'10000000-0000-4000-8000-000000000001',session_id:'20000000-0000-4000-8000-000000000001',aal:'aal1',amr:[{method:'password'}],role:'authenticated'};
try{
 assert((await db.pool.query('SELECT marker FROM public.synthetic_lab')).rows[0].marker===process.env.NETPLUS_FIXTURE);
 await db.initialize();
 const admin={...claims,sub:claims.sub.slice(0,-1)+'3',session_id:claims.session_id.slice(0,-1)+'3',amr:[{method:'password'},{method:'secondary_password'}]};
 await db.pool.query("UPDATE public.games SET requires_player_id=false WHERE id='fx-mobile'");
 await db.pool.query("INSERT INTO public.products(id,provider_id,game_id,title,amount_label,price_afn,price_usd_minor,price_toman,catalog_visible) VALUES('fx-two','fx-awcc','fx-mobile','Double','100 AFN',100,0,0,true)");
 for(const multiplier of [2000,2200,2000]){
  await db.transaction(admin,async q=>{
   const call=async key=>(await q.query("SELECT public.admin_catalog_sale_rate('AFN','TOMAN',1,$1,$2) r",[multiplier,key])).rows[0].r;
   const preview=await call('');await call(preview.preview);
  });
  const prices=(await db.pool.query("SELECT price_afn,price_toman FROM public.products WHERE id IN ('fx-one','fx-two') ORDER BY id")).rows;
  assert.deepEqual(prices.map(x=>Number(x.price_toman)),[50*multiplier,100*multiplier]);
  assert.deepEqual(prices.map(x=>Number(x.price_afn)),[50,100]);
 }
 console.log('PASS price round trip');
 const {createApp}=await import('../src/app.mjs');
 const {token,digest}=await import('../src/security.mjs');
 const manager=token();
 await db.pool.query('UPDATE jahannet_native.sessions SET access_hash=$1 WHERE id=$2',[digest(manager),admin.session_id]);
 const gateway=database('postgresql://postgres@127.0.0.1:'+process.env.PGPORT+'/jahannet?options=-c%20role%3Djahannet_api');
 await gateway.initialize();
 assert.equal((await gateway.pool.query('select current_user')).rows[0].current_user,'jahannet_api');
 const deliveries=[];
 const push={options:{packageName:'com.aistudio.arianagame.k7m2px.staging'},send:async row=>{deliveries.push(row);return 'accepted';}};
 const {dispatch,payload:pushPayload}=await import('../src/push.mjs');
 const api=createApp(gateway,{push,writeAuthority:true,recoveryEnabled:true,managerSecondary:true,filesRoot:process.env.LAB_FILES,androidUpgrade:Boolean(process.env.NETPLUS_BROWSER_PROOF),androidUpgradePath:process.env.TEST_APK});
 assert.equal((await api.request('/api/android/update')).status,401);
 async function browser(mode,fixture){
  if(!process.env.NETPLUS_BROWSER_PROOF)return;
  const {serve}=await import('@hono/node-server'),{serveStatic}=await import('@hono/node-server/serve-static'),{Hono}=await import('hono');
  const web=new Hono();
  web.all('/api/*',c=>api.fetch(c.req.raw));web.use('*',serveStatic({root:'./backend/web'}));
  const {spawn}=await import('node:child_process'),{once}=await import('node:events');
  const server=serve({hostname:'127.0.0.1',port:0,fetch:web.fetch});
  try{
   if(!server.listening)await once(server,'listening');
   const child=spawn(process.execPath,['run.js',process.env.NETPLUS_BROWSER_PROOF],{cwd:process.env.TEST_SKILL,windowsHide:true,env:{...process.env,TEST_ORIGIN:'http://127.0.0.1:'+server.address().port,TEST_MODE:mode,TEST_FIXTURE:JSON.stringify(fixture)},stdio:['ignore','pipe','pipe']});
   let proof='';child.stdout.on('data',d=>proof+=d);child.stderr.resume();
   const [code]=await once(child,'close');
   if(code!==0||!proof.includes('BROWSER_PASS_'+mode))throw Error('UI lab '+mode+' '+(proof.match(/BROWSER_FAIL_.+/)?.[0]||'runner failed'));
   console.log('PASS browser '+mode+(mode==='admin'?' two private images opened':' RTL 360, login and authenticated APK SHA256'));
  } finally {server.close();server.closeAllConnections();}
 }
 async function call(path,data,auth,status=200){
  const file=Buffer.isBuffer(data);
  const response=await api.request('/api/'+path,{method:data?'POST':'GET',headers:{'content-type':file?'image/png':'application/json',...(auth?{authorization:'Bearer '+auth}:{})},body:!data?undefined:file?data:JSON.stringify(data)});
  if(response.status!==status)throw Error(path.split('/').slice(0,2).join('/')+' '+response.status+' '+(await response.json()).code);
  return response.headers.get('content-type').startsWith('image/')?Buffer.from(await response.arrayBuffer()):response.json();
 }
 const image=Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=','base64');
 async function intake(phone){
  const g=await call('auth/registration-intake',{phone},null,201),path='auth/registration-intake/'+g.id+'/';
  await call(path+'document',Buffer.from('broken'),g.token,400);
  const document_id=(await call(path+'document',image,g.token,201)).id;
  const selfie_id=(await call(path+'selfie',image,g.token,201)).id;
  return {phone,intake_id:g.id,intake_token:g.token,document_id,selfie_id};
 }
 const phone='+93700000055',password=token(),doc=String(randomInt(100000,999999)),secret=String(randomInt(100,999)).padStart(4,'0');
 const details={...await intake('۰۷۰ ۰۰۰ ۰۰۵۵'),phone:phone.slice(1),name:'Lab Customer',currency:'TOMAN',password,confirmation:password,document_number:doc,pin:secret,pin_confirmation:secret};
 const submission=await call('auth/register',{...details,auto_activate:true},null,202);
 const claim={approval_id:submission.approval_id,approval_token:submission.approval_token};
 assert.equal((await call('auth/register',{...details,auto_activate:true},null,202)).approval_token,claim.approval_token);
 assert.deepEqual(await call('auth/approval',claim),{registration_status:'pending'});
 await call('auth/approval',{...claim,approval_token:'0'.repeat(64)},null,401);
 assert.equal((await call('auth/password',{login:phone,password,auto_activate:true})).approval_token,claim.approval_token);
 assert.equal((await call('auth/password',{login:phone,password})).registration_status,'pending');
 const entry=(await call('manager/registrations',null,manager)).find(x=>x.phone===phone);
 assert(entry);
 const review='manager/registrations/'+entry.id;
 await browser('admin',{access_token:manager,refresh_token:token(),expires_in:600,user:{id:admin.sub},manager_auth_policy:'dual-static-password-v2',amr:admin.amr,aal:'aal1'});
 assert((await call(review,{action:'inspect'},manager)).nationalId===doc);
 for(const kind of ['document','selfie'])assert(image.equals(await call(review+'/documents/'+kind,null,manager)));
 await call(review,{action:'approve',phoneVerified:true,identityVerified:true,verifiedPhone:phone,documentReviewed:true,selfieReviewed:true},manager);
 assert.deepEqual(await call('auth/approval',{...claim,check_only:true}),{registration_status:'approved'});
 const fresh=await call('auth/approval',claim);
 assert(fresh.access_token);
 assert((await call('purchase-pin',null,fresh.access_token)).configured);
 await call('manager/registrations',null,fresh.access_token,403);
 await call('auth/approval',claim,null,401);
 const login=await call('auth/password',{login:phone,password});
 assert.equal(fresh.user.id,login.user.id);
 console.log('PASS guest pending, invalid claim, automatic session, single use and same user');
 assert((await call('purchase-pin',null,login.access_token)).configured);
 await call(review+'/documents/document',null,login.access_token,403);
 assert((await call('manager/customer-evidence/'+login.user.id,null,manager)).registration===entry.id);
 const other='+93700000056';
 const manualPassword=token();
 const manual={...await intake(other),name:'Manual Test',currency:'AFN',nationalId:doc,phoneVerified:true,identityVerified:true,password:manualPassword,confirmation:manualPassword};
 await call('manager/customers/create',{...manual,confirmation:token()},manager,400);
 await call('manager/customers/create',{...manual,password:'short',confirmation:'short'},manager,400);
 const long='آ'.repeat(37);
 await call('manager/customers/create',{...manual,password:long,confirmation:long},manager,400);
 await call('manager/customers/create',{...manual,identityVerified:false},manager,400);
 const created=await call('manager/customers/create',manual,manager);
 await call('manager/customers/create',manual,manager,409);
 assert.deepEqual(created,{created:true});
 await call('auth/register',{...details,...await intake(phone)},null,409);
 await call('purchase-pin',{password,pin:secret,confirmation:secret},login.access_token);
 assert((await call('auth/password',{login:other,password:manualPassword})).access_token);
 console.log('PASS registration, review, identity access, manual account and direct password login');
 await browser('customer',{phone,password});
 await db.pool.query('UPDATE public.hawala_settings SET enabled=true');
 const balances=async()=>JSON.stringify((await db.pool.query("SELECT user_id,balance_minor::text,(SELECT count(*)::text FROM public.ledger_transactions) n FROM public.wallets ORDER BY user_id")).rows);
 const before=await balances();
 for(const who of [claims,{...claims,sub:claims.sub.slice(0,-1)+'2',session_id:claims.session_id.slice(0,-1)+'2'}]){
  const receipt=randomUUID(),key=randomUUID();
  const data={sender_name:'Fixture One',recipient_name:'Fixture Two',sender_phone:'+93700000001',recipient_phone:'+93700000002',destination_country:'Test',destination_city:'Test',amount:'500',currency:'AFN',description:'fixture',receipt_id:receipt};
  const request=await db.transaction(who,async q=>{
   await q.query("SELECT public.jahan_hawala_register_receipt($1,'image/jpeg',1024)",[receipt]);
   return (await q.query("SELECT public.jahan_hawala_submit($1,$2) r",[key,data])).rows[0].r;
  });
  assert.equal(await balances(),before);
  let revision=request.revision;
  for(const status of who===claims?['approved','processing','completed']:['rejected']){
   const review=()=>db.transaction(admin,q=>q.query("SELECT public.jahan_hawala_review($1,$2,$3,'',$4)",[request.id,revision,status,status==='rejected'?'test':'']));
   await Promise.all([review(),review()]);revision++;
   assert.equal(await balances(),before);
  }
 }
 console.log('PASS hawala zero/nonzero, concurrent review and ledger invariance');
 const pin=String(randomInt(1,999)).padStart(4,'0');
 await db.pool.query('INSERT INTO jahannet_native.purchase_pin(owner,hash) VALUES($1,$2)',[claims.sub,await bcrypt.hash(pin,12)]);
 const method='place_afghan_recharge_v3',payload={p_product_id:'fx-mobile-p',p_recipient_id:'+93700000000',p_notes:'',p_idempotency_key:'afn3:'+randomUUID(),p_expected_currency:'USD',p_expected_price_minor:63,p_custom_amount_minor:50,purchase_pin:pin};
 const submit=data=>purchase(gateway,claims,method,data);
 await assert.rejects(submit({...payload,purchase_pin:undefined}),e=>e.status===426);
 for(let i=0;i<5;i++)await assert.rejects(submit({...payload,purchase_pin:'9999'}),e=>e.code==='pin_incorrect');
 await assert.rejects(submit(payload),e=>e.code==='pin_blocked');
 await db.pool.query("UPDATE jahannet_native.purchase_pin SET blocked_until=now()-interval '1 second'");
 await assert.rejects(submit({...payload,p_expected_price_minor:62}),e=>e.code==='PT409');
 const orders=await Promise.all(Array.from({length:10},()=>submit(payload)));
 assert.equal(new Set(orders.map(x=>x.id)).size,1);
 async function check(count){
 count++;
 const row=(await db.pool.query('SELECT (SELECT count(*) FROM public.orders) n,(SELECT count(*) FROM public.ledger_transactions) l,(SELECT balance_minor FROM public.wallets WHERE user_id=$1) balance',[claims.sub])).rows[0];
 assert.equal(Number(row.n),count);assert.equal(Number(row.l),count);assert.equal(Number(row.balance),5000-count*63);
 }
 await check(1);
 for(let i=0;i<51;i++)await submit({...payload,p_idempotency_key:'afn3:'+randomUUID()});
 await check(52);
 const {Hono}=await import('hono');
 const {businessPages}=await import('../src/pages.mjs');
 const app=new Hono();
 businessPages(app,db,{withUser:(_,fn)=>db.transaction(claims,fn)});
 const first=await (await app.request('/api/pages/orders?service_type=mobile_recharge&user_id='+claims.sub)).json();
 assert.equal(first.rows.length,50);
 const second=await (await app.request('/api/pages/orders?service_type=mobile_recharge&user_id='+claims.sub+'&'+new URLSearchParams({after_id:first.next.id,after_at:first.next.at}))).json();
 assert.equal(second.rows.length,3);assert.equal(new Set([...first.rows,...second.rows].map(o=>o.id)).size,53);
 const receipt=async who=>db.transaction(who,async q=>(await q.query('SELECT public.jahan_receipt_info($1) r',[orders[0].id])).rows[0].r);
 assert.equal((await receipt(claims)).face,'50');
 assert.equal(await receipt({...claims,sub:claims.sub.slice(0,-1)+'2',session_id:claims.session_id.slice(0,-1)+'2'}),null);
 console.log('PASS pin lock, stale quote, 10 concurrent retries, 52 independent effects, receipt isolation');
 const id=orders[0].id,prior=await receipt(claims);
 await db.transaction(admin,async q=>{
  await q.query("SELECT public.jahan_order_execution($1,'claim','')",[id]);
  await q.query("SELECT public.admin_update_order_status($1,'completed','test-only')",[id]);
 });
 const cust=token();
 await db.pool.query("INSERT INTO jahannet_native.sessions(id,user_id,access_hash,refresh_hash,access_expires,refresh_expires,aal,amr) VALUES($1,$2,$3,$4,now()+interval '5 minutes',now()+interval '5 minutes','aal1',$5)",[claims.session_id,claims.sub,digest(cust),digest(token()),JSON.stringify(claims.amr)]);
 const totals=await call('recharges/summary',null,cust);
 assert.equal(totals[0].face,'50');assert.equal(totals[0].debit,'63');
 await db.transaction(admin,async q=>{
  await q.query("SELECT public.jahan_completed_order_change(id,'cancel',updated_at,NULL,NULL,NULL,'synthetic',gen_random_uuid()) FROM public.orders WHERE id=$1",[id]);
 });
 assert.equal((await call('recharges/summary',null,cust)).length,0);
 assert.equal(Number((await db.pool.query('select balance_minor from public.wallets where user_id=$1',[claims.sub])).rows[0].balance_minor),5000-52*63);
 assert.deepEqual(await receipt(claims),prior);
 console.log('PASS completed summary, cancellation and refund');
 await db.pool.query("INSERT INTO public.games(id,category_id,name,subtitle,service_type,market_kind,country_name,dial_prefix,national_length,delivery_verified,requires_player_id) VALUES('fx-intl','fx-fixture','Lab Foreign','Test','mobile_recharge','recharge','Lab','+90',10,false,false)");
 await db.pool.query("INSERT INTO public.products(id,provider_id,game_id,title,amount_label,price_afn,price_usd_minor,price_toman,catalog_visible) VALUES('fx-intl-p','fx-awcc','fx-intl','Fixed','25 TRY',100,125,0,true)");
 const intl=(recipient,p_notes='')=>purchase(gateway,claims,'place_order_quoted_v2',{...payload,p_notes,p_product_id:'fx-intl-p',p_recipient_id:recipient,p_idempotency_key:randomUUID(),p_expected_price_minor:125,p_custom_amount_minor:null});
 await assert.rejects(intl('+905000000000'),e=>['22023','PT409'].includes(e.code));
 await db.pool.query("UPDATE public.games SET delivery_verified=true WHERE id='fx-intl'");
 await assert.rejects(intl('+93700000000'),e=>['22023','PT409'].includes(e.code));
 await db.pool.query("UPDATE public.products SET requires_player_id=true WHERE id='fx-intl-p'");
 await assert.rejects(intl('+905000000000'),e=>e.code==='22023');
 await assert.rejects(intl('+905000000000','شناسه مشتری:    '),e=>e.code==='22023');
 const fixed=await intl('+905000000000','Lab\nشناسه مشتری: ID-37');
 assert.equal((await db.pool.query('SELECT notes FROM public.orders WHERE id=$1',[fixed.id])).rows[0].notes,'Lab\nشناسه مشتری: ID-37');
 console.log('PASS mobile destination plus required identifier, blank rejected');
 const fixedInfo=await call('receipts/'+fixed.id,null,cust);
 assert(fixedInfo.unit==='TRY'&&fixedInfo.face==='25');
 const change=await db.transaction(admin,async q=>(await q.query("SELECT public.admin_catalog_sale_rate('AFN','TOMAN',1,2300,'') r")).rows[0].r);
 await db.transaction(admin,q=>q.query("SELECT public.admin_catalog_sale_rate('AFN','TOMAN',1,2300,$1)",[change.preview]));
 assert.deepEqual(await receipt(claims),prior);
 console.log('PASS disabled market, wrong country, fixed foreign face and currency');
 const home=async query=>(await call('catalog-pages/'+query,null,cust)).rows;
 for(let i=1;i<=15;i++){
  const kind=['voice','sms','internet','recharge'][i%4];
  await call('data/games',{id:'lab-home-'+i,name:'Service '+i,subtitle:'Lab',category_id:'fx-fixture',service_type:kind==='recharge'?'mobile_recharge':'internet_package',market_kind:'',country_name:'Lab '+i,dial_prefix:'+90',national_length:10,is_active:true,is_popular:true,home_order:16-i},manager);
  if(i<=5)await call('data/banners',{id:'lab-banner-'+i,title:'Test '+i,subtitle:'Lab',target_game_id:'lab-home-'+i,sort_order:6-i,is_active:true},manager);
 }
 const regions={ir:['ایران','+98'],tr:['ترکیه','+90'],pk:['پاکستان','+92'],tj:['تاجیکستان','+992']};
 for(const [iso,[country,prefix]] of Object.entries(regions)){
  await call('data/telecom_providers',{id:'prov_jn_country_'+prefix.slice(1)+'_lab',code:'LAB'+iso.toUpperCase(),name:'Lab '+iso,persian_name:country,is_active:true},manager);
  for(const kind of ['internet','sms','voice']){
   await call('data/games',{id:'svc_jn_market_'+iso+'_'+kind,name:'Lab '+country,subtitle:kind,category_id:'fx-fixture',service_type:'internet_package',market_kind:kind,country_name:country,dial_prefix:prefix,national_length:iso==='tj'?9:10,is_active:true,is_popular:true},manager);
  }
 }
 for(const kind of ['internet','sms','voice']){
  const id='svc_jn_'+kind;
  await db.pool.query("INSERT INTO public.games(id,name,category_id,subtitle,service_type,is_active,is_popular) VALUES($1,$1,'fx-fixture','Lab','internet_package',true,false) ON CONFLICT(id) DO UPDATE SET is_active=true,is_popular=false",[id]);
  const guest=await api.request('/api/storefront-page?kind=service&market='+kind);
  assert.equal(guest.status,200);
  const choices=(await guest.json()).rows;
  assert.equal(choices.length,5);assert.equal(new Set(choices.map(c=>c.dial_prefix)).size,5);
  for(const g of choices.filter(c=>c.dial_prefix!=='+93')){
   const networks=await home('telecom_providers?for_game='+g.id);
   assert.deepEqual(networks.map(x=>x.id),['prov_jn_country_'+g.dial_prefix.slice(1)+'_lab']);
  }
 }
 const baseRows=(await (await api.request('/api/storefront-page?kind=service&market=base')).json()).rows;
 assert(baseRows.some(s=>s.id==='svc_jn_sms')&&!baseRows.some(s=>s.id.startsWith('svc_jn_market_')));
 for(const token of [cust,manager]){
  const list=async route=>(await call('catalog-pages/'+route,null,token)).rows;
  assert(!(await list('games?is_active=true')).some(s=>s.id.startsWith('svc_jn_market_')));
  const local=await list('telecom_providers?is_active=true');
  assert(local.some(t=>t.id==='fx-awcc')&&!local.some(t=>t.id.startsWith('prov_jn_country_')));
 }
 assert.equal((await call('catalog-pages/telecom_providers',null,manager)).rows.filter(t=>t.id.startsWith('prov_jn_country_')).length,4);
 console.log('PASS isolated country routing: guest, customer, manager shopping, complete editor');
 const services=await home('games?home=true');
 assert.equal(services.length,15);assert.equal(services[0].id,'lab-home-15');
 const banners=await home('banners?is_active=true');
 assert.equal(banners.length,5);assert.equal(banners[0].target_game_id,'lab-home-5');
 await call('data/banners',{...banners[0],is_active:false},manager);
 assert.equal((await home('banners?is_active=true')).length,4);
 await db.pool.query("UPDATE public.games SET is_popular=false WHERE id='lab-home-15'");
 assert.equal((await home('games?home=true')).length,14);
 for(const kind of ['internet','voice','sms','recharge']){
  const selected=await home('games?market='+kind);
  assert(selected.length&&selected.every(g=>g.market_kind===kind));
 }
 assert.equal((await home('telecom_providers?for_game=fx-intl')).length,1);
 assert(!(await home('catalog_products?visible=true&service_type=mobile_recharge')).some(p=>p.id==='fx-intl-p'));
 console.log('PASS home 15, banners 5, hidden service, four markets and provider separation');
 // Two keys compete for one remaining top-up. The response to the winner is deliberately discarded.
 const owner=login.user.id;
 const binding=randomUUID(),registration=token().slice(0,22);
 const authDevice={binding,registration,packageName:push.options.packageName,sessionId:login.session_id};
 await call('push/register',authDevice,null,401);
 await call('push/register',{...authDevice,sessionId:randomUUID()},login.access_token,400);
 await call('push/register',{...authDevice,packageName:'invalid'},login.access_token,409);
 await call('push/register',authDevice,login.access_token);
 const broadcast={user_id:owner,title:'آزمون خصوصی',body:'پیام آزمایشی'};
 await call('notifications/broadcast',broadcast,login.access_token,403);
 await call('notifications/broadcast',{title:broadcast.title,body:broadcast.body},manager,400);
 await call('notifications/broadcast',{...broadcast,user_id:''},manager,400);
 await call('notifications/broadcast',broadcast,manager);
 await Promise.all([dispatch(gateway,push),dispatch(gateway,push)]);
 assert.equal(deliveries.length,1);
 assert.equal(deliveries[0].binding,binding);
 assert.equal(deliveries[0].order_id,null);
 assert.deepEqual(Object.keys(pushPayload(deliveries[0]).message.data).sort(),['binding','channel','event','order']);
 assert.equal(pushPayload(deliveries[0]).message.fid,registration);
 assert.equal(pushPayload(deliveries[0]).message.android.restricted_package_name,push.options.packageName);
 assert.equal(pushPayload(deliveries[0]).message.android.priority,'HIGH');
 await dispatch(gateway,push); assert.equal(deliveries.length,1);
 console.log('PASS targeted manager message, no order, single scoped dispatch, no customer content');

 const service='fx-one',face=105;
 const tariff=await db.transaction({...claims,sub:owner,session_id:login.session_id},async q=>(await q.query("SELECT public.afghan_recharge_rate($1,'TOMAN') r",[service])).rows[0].r);
 const debit=Math.round(face*Number(tariff.quote)/Number(tariff.base));
 assert.equal(debit,241500);
 await db.pool.query("UPDATE public.wallets SET balance_minor=$1 WHERE user_id=$2 AND currency='TOMAN'",[debit,owner]);
 const make=()=>({...payload,p_product_id:service,p_idempotency_key:'afn3:'+randomUUID(),p_expected_currency:'TOMAN',p_expected_price_minor:debit,p_custom_amount_minor:face,purchase_pin:secret});
 const candidates=[make(),make()];
 const request=data=>api.request('/api/rpc/'+method,{method:'POST',headers:{authorization:'Bearer '+login.access_token,'content-type':'application/json'},body:JSON.stringify(data)});
 await call('rpc/'+method,{...candidates[0],purchase_pin:undefined},login.access_token,426);
 const race=await Promise.all(candidates.map(request));
 assert.equal(race.filter(r=>r.ok).length,1);
 assert(race.every(r=>r.ok||r.status===400||r.status===409));
 const won=candidates[race.findIndex(r=>r.ok)];
 const replay=await call('rpc/'+method,won,login.access_token);
 const effects=async()=> (await db.pool.query("SELECT (SELECT count(*) FROM public.orders WHERE user_id=$1)::int orders,(SELECT count(*) FROM public.ledger_transactions WHERE user_id=$1)::int ledger,(SELECT balance_minor FROM public.wallets WHERE user_id=$1)::text balance",[owner])).rows[0];
 assert.deepEqual(await effects(),{orders:1,ledger:1,balance:'0'});
 const detail=await call('receipts/'+replay.id,null,login.access_token);
 assert(detail.face==='105'&&detail.unit==='AFN'&&Number(replay.price_minor)===debit);
 await call('receipts/'+replay.id,null,cust,404);
 const claimJob={p_order_id:replay.id,p_action:'claim',p_reference:''};
 await db.transaction(admin,q=>q.query("SELECT public.jahan_order_execution($1,'claim','')",[replay.id]));
 const signal=await api.request('/api/order-events',{headers:{authorization:'Bearer '+login.access_token}});
 const confirm=()=>call('rpc/admin_update_order_status',{p_order_id:replay.id,p_new_status:'completed',p_note:'lab-confirm'},manager);
 await Promise.all([confirm(),confirm()]);
 assert.equal((await signal.json()).changed,true);
 assert.deepEqual(await effects(),{orders:1,ledger:1,balance:'0'});
 const inbox=await call('data/notifications?user_id=eq.'+owner+'&related_order_id=eq.'+replay.id,null,login.access_token);
 await dispatch(gateway,push);
 assert(deliveries.some(row=>row.order_id===replay.id && inbox.some(n=>n.id===row.event_id)));
 const otherLogin=await call('auth/password',{login:phone,password});
 const another={binding:randomUUID(),sessionId:otherLogin.session_id,registration:token().slice(0,22),packageName:authDevice.packageName};
 await call('push/register',another,otherLogin.access_token);
 await call('notifications/broadcast',broadcast,manager);
 const previous=deliveries.length;
 await dispatch(gateway,push);
 assert.equal(deliveries.length-previous,2);
 await call('auth/logout',{},otherLogin.access_token);
 assert.equal((await gateway.pool.query('SELECT count(*)::int n FROM jahannet_native.push_devices WHERE binding=$1',[another.binding])).rows[0].n,0);
 await call('notifications/broadcast',broadcast,manager);
 await dispatch(gateway,{...push,send:async()=>{throw Error('synthetic network interruption');}});
 assert.equal((await gateway.pool.query("SELECT count(*)::int n FROM jahannet_native.push_queue WHERE state='pending' AND attempts=1")).rows[0].n,1);
 await gateway.pool.query("UPDATE jahannet_native.push_queue SET retry_at=now() WHERE state='pending'");
 await dispatch(gateway,{...push,send:async()=> 'invalid'});
 assert.equal((await gateway.pool.query('SELECT count(*)::int n FROM jahannet_native.push_devices')).rows[0].n,0);
 console.log('PASS order push queue, two devices, logout cascade, transient failure and invalid device');
 assert(inbox.length>0&&inbox.every(x=>x.user_id===owner&&x.related_order_id===replay.id));
 const recent=await call('pages/orders?service_type=mobile_recharge&user_id='+owner,null,login.access_token);
 assert.equal(recent.rows.length,1);assert.equal(recent.rows[0].id,replay.id);assert.equal(recent.rows[0].status,'completed');
 for(const f of ['۰۷۰ ۰۰۰ ۰۰۵۵','93700000055','+93700000055']){
  const found=await call('pages/profiles?q='+encodeURIComponent(f),null,manager);
  assert(found.rows.some(x=>x.id===owner));
 }
 assert((await call('receipts/'+first.rows[0].id,null,cust)).face==='50');
 assert((await call('receipts/'+second.rows.at(-1).id,null,cust)).face==='50');
 const rejected=orders[0].id===first.rows[0].id?first.rows[1].id:first.rows[0].id;
 await db.transaction(admin,async q=>{
  await q.query("SELECT public.jahan_order_execution($1,'claim','')",[rejected]);
  await q.query("SELECT public.admin_update_order_status($1,'cancelled','lab-reject')",[rejected]);
 });
 assert.equal((await db.pool.query("SELECT status FROM public.orders WHERE id=$1",[rejected])).rows[0].status,'cancelled');
 console.log('PASS competing keys for one balance, response loss and retry, double confirmation, inbox, customer-only wake and 105 AFN receipt vs TOMAN, cancelled order and phone forms');
 await db.pool.query("INSERT INTO public.products(id,provider_id,game_id,title,amount_label,price_afn,price_usd_minor,price_toman,catalog_visible) VALUES('manual-test','fx-awcc','fx-mobile','Independent','50 AFN',50,123,89123,true)");
 const basisArgs={p_product:'manual-test',p_source:'AFN',p_target:'TOMAN',p_preview:''};
 const pathBasis='rpc/admin_product_price_basis';
 await call(pathBasis,basisArgs,login.access_token,403);
 const basisPreview=await call(pathBasis,basisArgs,manager);
 assert.equal(basisPreview.prices.TOMAN,'89123');
 assert.equal(basisPreview.amount,'115000');
 await db.pool.query("UPDATE public.products SET price_toman=89234 WHERE id='manual-test'");
 await call(pathBasis,{...basisArgs,p_preview:basisPreview.preview},manager,409);
 const again=await call(pathBasis,basisArgs,manager);
 assert.equal((await call(pathBasis,{...basisArgs,p_preview:again.preview},manager)).applied,again.preview);
 const afterBasis=await call(pathBasis,{...basisArgs,p_source:'',p_target:''},manager);
 assert.equal(afterBasis.basis.TOMAN,'AFN');
 assert.equal(afterBasis.prices.USD,'123');
 assert.equal(afterBasis.prices.AFN,'50');
 assert.equal(afterBasis.prices.TOMAN,'115000');
 console.log('PASS individual manual basis, stale preview, role isolation, fixed USD and AFN');
 const archived=(table,id,value,access=manager)=>call('data/'+table,{id,is_archived:value},access);
 const savedGame=(await call('data/games?id=eq.fx-mobile',null,manager))[0];
 const savedPack=(await call('data/products?id=eq.fx-two',null,manager))[0];
 assert(savedPack&&savedGame);
 await call('data/games',{...savedGame,requires_player_id:true,is_archived:undefined},manager);
 await call('data/products',{...savedPack,requires_player_id:false,is_archived:undefined},manager);
 const readPackage=async()=> (await home('catalog_products?id=fx-two'))[0];
 assert.equal((await readPackage()).requires_player_id,false);
 await call('data/products',{...savedPack,requires_player_id:null,is_archived:undefined},manager);
 assert.equal((await readPackage()).requires_player_id,null);
 assert.equal((await readPackage()).game.requires_player_id,true);
 await assert.rejects(archived('products','fx-two',true,cust));
 await archived('products','fx-two',true);
 assert.equal(await readPackage(),undefined);
 assert.equal((await call('catalog-pages/catalog_products?is_archived=true',null,manager)).rows.find(p=>p.id==='fx-two').is_active,false);
 await archived('products','fx-two',false);
 await archived('games','fx-mobile',true);
 assert.equal((await home('games?id=fx-mobile')).length,0);
 await archived('games','fx-mobile',false);
 assert.equal((await call('data/games?id=eq.fx-mobile',null,manager))[0].is_active,false);
 assert.equal((await call('data/products?id=eq.fx-two',null,manager))[0].catalog_visible,false);
 console.log('PASS identifier override, inherit, restricted archive, restore without sales');
 await gateway.pool.end();
}finally{await db.pool.end()}
