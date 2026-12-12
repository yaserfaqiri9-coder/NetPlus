import {chromium,webkit} from 'playwright-core';
import {serve} from '@hono/node-server';
import {readFile,mkdir} from 'node:fs/promises';
import {once} from 'node:events';
import assert from 'node:assert/strict';

export async function checkWeb(app) {
  for (const [name,mime] of Object.entries({'index.html':'text/html; charset=utf-8','app.css':'text/css','app.js':'text/javascript','brand.png':'image/png'})){
    const bytes=await readFile('../web/'+name);
    app.get(name==='index.html'?'/':'/'+name,c=>c.body(bytes,200,{'content-type':mime}));
  }
  const server=serve({fetch:app.fetch,hostname:'127.0.0.1',port:0});
  await once(server,'listening');
  const engine=process.env.BROWSER_TEST==='webkit'?webkit:chromium;
  const browser=await engine.launch({executablePath:process.env.BROWSER_PATH||undefined});
  try{
    const page=await browser.newPage({viewport:{width:390,height:844},locale:'fa-AF'});
    const errors=[];
    page.setDefaultTimeout(12000);
    page.on('pageerror',err=>errors.push(err.message));
    page.on('response',r=>{if(r.status()>=400)console.error(r.status(),new URL(r.url()).pathname);});
    await page.goto('http://127.0.0.1:'+server.address().port);
    const click=selector=>page.locator(selector).click();
    const fill=(selector,s)=>page.locator(selector).fill(s);
    const widths=[320,360,375,390,414,768,1024,1440];
    let count=0;
    async function sweep(name,selector='#'+name,modal=false){
      await page.locator(selector).waitFor();
      if(!modal) await page.locator('main:not([aria-busy])').waitFor();
      for(const width of widths){
        await page.setViewportSize({width,height:844});
        const issues=await page.evaluate(()=>{
          const bad=[];
          for(const e of document.querySelectorAll('body,button,section,form,header,nav,article,dialog,.row,.metrics,.tabs')){
            const box=e.getBoundingClientRect();
            if(box.width && (e.scrollWidth>e.clientWidth+2||box.left< -1||box.right>innerWidth+1))bad.push(e.id||e.className||e.tagName);
          }
          return bad;
        });
        assert.deepEqual(issues,[],name+' '+width+' overflow '+issues);
        if(width===390 && process.env.CAPTURES){
          await mkdir(process.env.CAPTURES,{recursive:true});
          await page.screenshot({path:process.env.CAPTURES+'/'+name+'.png',fullPage:true});
        }
        count++;
      }
      await page.setViewportSize({width:390,height:844});
    }
    async function login(id){
      await fill('#login-form [name=login]',id);
      await fill('#login-form [name=password]','abcdef');
      await click('#login-form .primary');
    }
    await sweep('login');
    for(const name of ['register','recover']){
      await click('[data-page='+name+']');
      await sweep(name);
      await click('#'+name+' [data-page=login]');
    }
    await click('#guest-entry');
    await sweep('storefront','#catalog-records .record');
    await click('#guest-return');
    await login('۰۷۸ ۱۲۳-۴۵۶۷');
    await sweep('wallet','#methods summary');
    await click('#customer-menu [data-target=history]');
    await sweep('history','#history-records .record');
    await click('#customer-menu [data-target=wallet]');
    await page.locator('#methods summary').waitFor();
    await click('#methods summary');
    await fill('#methods input[name=amount]','۱۲');
    await fill('#methods input[name=doc]','fixture-777');
    // Cancellation must not send a financial request; submit only after a fresh confirmation.
    let depositWrites=0;
    page.on('request',r=>{if(r.url().endsWith('/rpc/submit_deposit_request_v2'))depositWrites++;});
    await click('#methods .primary');
    await sweep('deposit-confirm','#verify-operation[open]',true);
    await click('#verify-cancel');
    assert.equal(depositWrites,0);
    await click('#methods .primary');
    await click('#verify-submit');
    await page.getByText('درخواست شارژ برای بررسی مدیر ارسال شد.').waitFor();
    assert.equal(depositWrites,1);
    await click('#logout');
    await click('#manager-tab');
    await sweep('admin-login','#login');
    await login('second');
    await sweep('manager','#queue button');
    await click('#queue button');
    await sweep('detail');
    await click('#close-detail');
    for(const name of ['customers','payments','treasury','personal']){
      await click('#menu [data-target='+name+']');
      await sweep(name,({customers:'#clients summary',payments:'#deposits .primary',treasury:'#totals strong',personal:'#personal'})[name]+' >> nth=0');
      if(name==='payments'){
        await click('#deposits .primary >> nth=0');
        await fill('#verify-note','تست');
        await click('#verify-submit');
        await page.getByText('نتیجهٔ بررسی ثبت شد.').waitFor();
      }
      if(name==='treasury'){
        await click('#fund summary');
        await fill('#fund-form [name=amount]','۱۰');
        await fill('#fund-form [name=doc]','browser-fixture');
        await fill('#fund-form [name=note]','تست');
        // Commit to the isolated database, then drop the reply before the UI receives it.
        let originalKey;
        await page.route('**/api/rpc/jahan_treasury_fund', async route=>{
          const response=await route.fetch();
          assert.equal(response.status(),200);
          originalKey=route.request().postDataJSON().p_key;
          await route.abort();
        },{times:1});
        await click('#fund-form .primary');
        await click('#verify-submit');
        await page.locator('#notice.error').waitFor();
        assert(originalKey);
        await page.reload();
        await click('#manager-tab');
        await login('second');
        await click('#menu [data-target=treasury]');
        await click('#fund summary');
        await fill('#fund-form [name=amount]','۱۰');
        await fill('#fund-form [name=doc]','browser-fixture');
        await fill('#fund-form [name=note]','تست');
        const retry=page.waitForRequest('**/api/rpc/jahan_treasury_fund');
        await click('#fund-form .primary');
        await click('#verify-submit');
        assert.equal((await retry).postDataJSON().p_key,originalKey);
        await page.getByText('سند صندوق ثبت شد.').waitFor();
        await click('#fund summary');
        await sweep('fund','#fund-form');
        await page.context().setOffline(true);
        await click('#treasury .quiet');
        await page.locator('#notice.error').waitFor();
        assert.equal(await page.locator('#fund-form').isVisible(),false);
        await page.context().setOffline(false);
      }
    }
    await click('#logout');
    await page.locator('#login').waitFor();
    assert.deepEqual(errors,[]);
    console.log(engine.name(),count,'viewport checks; customer deposit, manager approval, funding, offline failure and logout passed');
  } finally {await browser.close();server.close();}
}
