// Only called by the isolated secondary-policy finance suite after its USD round trip.
import assert from 'node:assert/strict';
import {randomUUID} from 'node:crypto';

export async function currencyChecks({admin,actors,db,passed,request,ok}) {
 const customer=actors.one.id;
 const rpc=(name,payload)=>ok('manager','rpc/'+name,payload);
 const path='rpc/admin_change_customer_currency';
 const change=(from,to)=>({p_customer:customer,p_expected_currency:from,p_currency:to,p_request_id:randomUUID()});
 const report=unit=>rpc('jahan_treasury_report',{p_currency:unit,p_from:null,p_to:null,
   p_customer:null,p_manager:null,p_kind:null,p_amount:null,p_offset:0});
 const rows=await rpc('admin_sales_week',{});
 assert.equal(rows.length,21);
 for(const unit of ['AFN','USD','TOMAN'])assert.equal(new Set(rows.filter(r=>r.currency===unit).map(r=>r.day)).size,7);
 assert.equal((await request('one','rpc/admin_sales_week',{})).status,403);
 const original=await report('USD');
 assert(original.opened);
 for (const [unit,amount] of [['AFN','0'],['TOMAN','1200000']]) {
   assert.equal((await report(unit)).opened,false);
   const payload={p_currency:unit,p_kind:'opening',p_amount:amount,p_document:'sample-opening',
     p_reason:'test only',p_key:randomUUID()};
   const ids=await Promise.all([rpc('jahan_treasury_fund',payload),rpc('jahan_treasury_fund',payload)]);
   assert.equal(ids[0],ids[1]);
   assert.equal((await request('manager','rpc/jahan_treasury_fund',{...payload,p_key:randomUUID()})).status,409);
   const after=await report(unit);
   assert.equal(after.opened,true);assert.equal(String(after.balance),amount);
   await rpc('jahan_treasury_fund',{...payload,p_key:randomUUID(),p_document:'topup',p_kind:'funding',p_amount:'100'});
   assert.equal(Number((await report(unit)).balance),Number(amount)+100);
 }
 assert.equal((await report('USD')).balance,original.balance);
 passed('independent opening, zero opening, funding, duplicate protection and 7 Kabul days for all currencies');
 const input=change('USD','TOMAN');
 const tx=(actor,sql,args)=>db.transaction(actors[actor].claims,q=>q.query(sql,args));
 const method=(await admin.query("SELECT id,revision FROM public.payment_methods WHERE currency='USD' AND is_active LIMIT 1")).rows[0];
 const pending=randomUUID();
 await tx('one','SELECT public.submit_deposit_request_v2($1,$2,$3,$4,$5,$6,$7)',
   [pending,method.id,method.revision,50,'pending-currency-test','isolated test',null]);
 const refused=await request('manager',path,input);
 assert.equal(refused.status,409);
 assert.equal((await refused.json()).message,'OPEN_FINANCIAL_REQUEST');
 await tx('manager',"SELECT public.admin_review_deposit_request($1,false,'isolated test')",[pending]);
 assert.equal((await request('one',path,input)).status,403);
 assert.equal((await request('manager',path,{...input,p_customer:actors.manager.id})).status,403);
 assert.equal((await request('manager',path,change('USD','EUR'))).status,400);
 const history=async()=> (await admin.query('SELECT * FROM public.ledger_transactions WHERE user_id=$1 ORDER BY id',[customer])).rows;
 const before=await history();
 const results=await Promise.all([ok('manager',path,input),ok('manager',path,input)]);
 assert.deepEqual(results[0],results[1]);
 assert.equal(results[0].currency,'TOMAN');
 assert.equal((await request('manager',path,{...input,p_currency:'AFN'})).status,409);
 assert.equal((await request('manager',path,change('USD','AFN'))).status,409);
 assert.equal((await admin.query("SELECT count(*)::int n FROM public.audit_logs WHERE action='CUSTOMER_CURRENCY_CHANGED'")).rows[0].n,1);
 assert.deepEqual(await history(),before);
 const wallet=async()=> (await admin.query('SELECT p.currency AS profile,w.currency AS wallet,w.balance_minor::text balance FROM public.profiles p JOIN public.wallets w ON w.user_id=p.id WHERE p.id=$1',[customer])).rows[0];
 assert.deepEqual(await wallet(),{profile:'TOMAN',wallet:'TOMAN',balance:'0'});
 await ok('manager',path,change('TOMAN','AFN'));
 await ok('manager',path,input);
 assert.equal((await wallet()).wallet,'AFN');
 passed('manager-only atomic change, preserved financial history, stale currency rejection and safe replay');
 const adjust=unit=>tx('manager','SELECT public.admin_adjust_wallet_balance_v2($1,100,true,$2,$3,$4,$5)',
   [customer,'sample-document','isolated test',randomUUID(),unit]);
 await assert.rejects(()=>adjust('TOMAN'),e=>e.code==='PT409');
 await adjust('AFN');
 const reject=async expected=>{
   const r=await request('manager',path,change('AFN','USD'));
   assert.equal(r.status,409);assert.equal((await r.json()).message,expected);
 };
 await reject('NONZERO_WALLET');
 const order=(await tx('one','SELECT (public.place_order_quoted_v2($1,$2,$3,$4,$5,$6,$7)).id',
   ['synthetic-product','12345678','sample',randomUUID(),'AFN',100,null])).rows[0].id;
 assert.equal((await wallet()).balance,'0');
 await reject('OPEN_FINANCIAL_REQUEST');
 await tx('manager',"SELECT public.jahan_order_execution($1,'claim','synthetic-claim')",[order]);
 await tx('manager',"SELECT public.admin_update_order_status($1,'completed','synthetic-delivery')",[order]);
 const sales=await rpc('admin_sales_week',{});
 assert.equal(sales.filter(r=>r.currency==='AFN').at(-1).amount,'100');
 assert.equal(sales.filter(r=>r.currency==='USD').at(-1).amount,'0');
 assert.equal(sales.filter(r=>r.currency==='TOMAN').at(-1).amount,'0');
 passed('blocked stale credit, nonzero balance, pending deposit and open order; actual sales by currency');
}
