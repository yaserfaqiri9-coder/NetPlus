"""Browser-only integration using a local synthetic JSON API (no production/database access).

Requires Python Playwright and installed Chromium. For before + after, pass an
archived baseline backend/web directory with --before. Set BROWSER_PATH to use
an existing Chromium executable instead of Playwright's bundled browser.
"""
from pathlib import Path
import argparse, json, os, threading
from http.server import ThreadingHTTPServer, SimpleHTTPRequestHandler
from urllib.parse import urlparse, parse_qs
from collections import Counter
from playwright.sync_api import sync_playwright
HERE=Path(__file__).resolve().parent
cli=argparse.ArgumentParser(description=__doc__)
cli.add_argument('--before',type=Path)
cli.add_argument('--after',type=Path,default=HERE.parent/'web')
cli.add_argument('--captures',type=Path,help='Optional PNG directory; synthetic fixture data only')
options=cli.parse_args()
AF='evidence-customer'; AD='evidence-manager'
records=Counter()
def fixture(path,method,args,role):
 if path=='/api/auth/password':
  key=AD if args.get('kind')=='admin' else AF
  if key==AF: assert args.get('login')=='+93781234567'
  if args.get('password')!='abcdef':return (401,{'code':'invalid_credentials'})
  if key==AD:assert args.get('login')=='second'
  return (200,dict(access_token=key,refresh_token=key,expires_in=900,user={'id':key},manager_access=key==AD))
 if path=='/api/auth/logout': return 200,{}
 if path=='/api/storefront':return 200,[{'kind':'service','title':'بستهٔ انترنت','id':'s'},{'kind':'service','title':'شارژ موبایل','id':'s2'},{'kind':'product','id':'p','title':'بستهٔ آزمایشی','description':'دادهٔ ساختگی','service_id':'s','price_afn':100,'price_usd_minor':1250,'price_toman':None}, {'kind':'product','id':'p2','title':'شارژ آزمایشی','description':'دادهٔ ساختگی','service_id':'s2','price_afn':25,'price_usd_minor':None,'price_toman':None}]
 if path=='/api/data/profiles':
  if args.get('role'):
   return 200,[dict(id=AF,role='customer',full_name='مشتری آزمایشی',phone='+93781234567',is_active=True)]
  return 200,[dict(id=role,role='admin' if role==AD else 'customer',full_name='مشتری آزمایشی',is_active=True)]
 if path=='/api/data/wallets':return 200,[dict(user_id=AF,currency='USD',balance_minor=1250)]
 if path=='/api/data/payment_methods':return 200,[dict(id='m',name='پرداخت آزمایشی',account_number='مرجع آزمایشی', account_holder='آزمایشی',instructions='برای بررسی جعبهٔ تأیید',revision=1)]
 if path=='/api/data/orders':
  assert role==AF and args.get('user_id')==['eq.'+AF]
  return 200,[dict(user_id=AF,product_title='سفارش آزمایشی',status='completed',price_minor=1250,currency='USD',order_number='SYNTHETIC',created_at='2026-12-12T00:00:00Z')]
 if path=='/api/manager/registrations':return 200,[dict(id='r',name='درخواست آزمایشی',phone='+93781234567',province='هرات')]
 if path=='/api/manager/registrations/r':return 200,dict(nationalId='TEST-000000')
 if path=='/api/data/deposit_requests':return 200,[dict(id='d',user_name='مشتری آزمایشی',currency='USD',amount_minor=1250,created_at='2026-12-12T00:00:00Z',payment_reference='ref-fixture-1',payment_method_snapshot={})]
 if path=='/api/rpc/jahan_treasury_report':
  if args.get('p_from') is not None:
   assert args['p_from'].endswith('T19:30:00.000Z')
   records['filtered_treasury']+=1
  return 200,dict(currency=args['p_currency'],opened=True,balance=1234,cash_net=4321,allocated_net=1234,wallet_total=900,sales=0,expenses=0,profit=None,entries=[])
 if path=='/api/rpc/submit_deposit_request_v2':
  assert role==AF and args['p_amount_minor']=='1250'
 elif path=='/api/rpc/admin_review_deposit_request':
  assert role==AD and args['p_admin_note']=='تطبیق آزمایشی'
 elif path=='/api/rpc/jahan_treasury_fund':
  assert role==AD and args['p_amount']=='1250'
 elif path=='/api/rpc/admin_adjust_wallet_balance_v2':
  assert role==AD and args['p_amount_minor']=='1250' and args['p_target_user_id']==AF
 elif path=='/api/auth/register':
  assert args['phone']=='+93781234567' and args['password']=='abcdef'
 elif path=='/api/assistance':
  assert args['password']=='abcdef' and args['code']=='abcdef01'*8
 else:raise AssertionError(path)
 records[path]+=1
 return 200,{}
def server(directory):
 class Handler(SimpleHTTPRequestHandler):
  def __init__(self,*a,**k):super().__init__(*a, directory=str(directory), **k)
  def log_message(self,*a):pass
  def do_GET(self):
   if self.path.startswith('/api/'):return self.api('GET')
   return super().do_GET()
  def do_POST(self):return self.api('POST')
  def api(self,method):
   path=urlparse(self.path)
   args=json.loads(self.rfile.read(int(self.headers['Content-Length']))) if method=='POST' else parse_qs(path.query)
   try: status,value=fixture(path.path,method,args,self.headers.get('Authorization','').removeprefix('Bearer '))
   except AssertionError as e:raise RuntimeError(path.path) from e
   b=json.dumps(value).encode();self.send_response(status);self.send_header('Content-Type','application/json');self.end_headers();self.wfile.write(b)
 http=ThreadingHTTPServer(('127.0.0.1',0),Handler)
 threading.Thread(target=http.serve_forever,daemon=True).start()
 return 'http://127.0.0.1:'+str(http.server_port)
dirs=[('before',options.before),('after',options.after)]
for _, directory in dirs:
 if directory is not None and not (directory/'index.html').is_file():
  cli.error(f'Not a web checkout: {directory}')
urls={phase:server(d) for phase,d in dirs if d is not None}
capt=options.captures
if capt:capt.mkdir(parents=True, exist_ok=True)
ALL=(320,360,375,390,414,580,768,1024,1440)
with sync_playwright() as p:
 b=p.chromium.launch(headless=True,executable_path=os.environ.get('BROWSER_PATH') or None)
 for phase,url in urls.items():
  count=[0]; pg=b.new_page(viewport={'width':580,'height':953},locale='fa-AF')
  pg.route('**/*',lambda r:r.continue_() if r.request.url.startswith(url+'/') else r.abort())
  errs=[];pg.on('pageerror',lambda e:errs.append(str(e)))
  pg.goto(url)
  f=lambda s,v:pg.locator(s).first.fill(v)
  c=lambda s:pg.locator(s).first.click()
  w=lambda s:pg.locator(s).first.wait_for(state='visible',timeout=8000)
  wait=lambda:pg.locator('main:not([aria-busy])').wait_for()
  def sweep(name,s,modal=False):
   w(s)
   if not modal:wait()
   if phase=='after':
    assert pg.evaluate('''() => document.fonts.check('400 15px Vazir')'''), 'bundled font'
   for width in ALL:
    pg.set_viewport_size({'width':width,'height':953})
    bad=pg.evaluate("""() => [...document.querySelectorAll('body,button,section,form,header,nav,article,dialog,.row,.metrics,.tabs')].flatMap(e=>{const b=e.getBoundingClientRect();return b.width&&(e.clientWidth+2<e.scrollWidth||b.left< -1||b.right>innerWidth+1)?[e.id||e.className||e.tagName]:[]})""")
    assert not bad,(phase,name,width,bad)
    if capt and width in (390,580,1440):
      pg.screenshot(path=capt/f'{phase}-{name}-{width}.png',animations='disabled')
    count[0]+=1
   pg.set_viewport_size({'width':580,'height':953})
  def login(k):
   f('#login-form [name=login]',k);f('#login-form [name=password]','abcdef');c('#login-form .primary')
  sweep('login','#login')
  c('#login-form .secret button'); assert pg.locator('#login-form [name=password]').get_attribute('type')=='text'
  c('#login-form .secret button'); assert pg.locator('#login-form [name=password]').get_attribute('type')=='password'
  c('[data-page=register]');sweep('register','#register')
  if phase=='after':
   for name,value in {'name':'مشتری آزمایشی','phone':'۰۰۹۳ (۷۸) ۱۲۳-۴۵۶۷','nationalId':'123456','password':'abcdef','confirmation':'abcdef'}.items():f('#register-form [name='+name+']',value)
   c('#register-form .primary');w('#login');w('#notice');wait()
  else:c('#register [data-page=login]')
  c('[data-page=recover]');sweep('recover','#recover')
  if phase=='after':
   for name,value in {'code':'ABCDEF01'*8,'password':'abcdef','confirmation':'abcdef'}.items():f('#recover-form [name='+name+']',value)
   c('#recover-form .primary');w('#login');wait()
   c('#guest-entry');sweep('storefront','#catalog-records .record')
   assert pg.locator('#catalog-records .record').count()==2
   pg.get_by_role('button',name='شارژ موبایل',exact=True).click()
   assert pg.locator('#catalog-records .record').count()==1
   c('#guest-return')
  else:c('#recover [data-page=login]')
  login('۰۷۸ ۱۲۳-۴۵۶۷');sweep('wallet','#methods summary')
  if phase=='after':
   assert '12.50' in pg.locator('#amount').inner_text()
   c('#customer-menu [data-target=history]');sweep('history','#history-records .record')
   c('#customer-menu [data-target=wallet]');wait()
  c('#methods summary')
  if phase=='after':
   f('#methods [name=amount]','۱۲٫۵۰');f('#methods [name=doc]','ref-fixture')
   c('#methods .primary');sweep('deposit-confirm','#verify-operation[open]',True)
   pg.keyboard.press('Escape');wait();assert records['/api/rpc/submit_deposit_request_v2']==0
   c('#methods .primary');c('#verify-submit');wait();assert records['/api/rpc/submit_deposit_request_v2']==1
  c('#logout');wait();c('#manager-tab');sweep('admin-login','#login');login('second')
  sweep('manager','#queue button');c('#queue button');sweep('detail','#detail');c('#close-detail')
  for name,sel in [('customers','#clients summary'),('payments','#deposits .primary'),('treasury','#totals strong'),('personal','#personal')]:
   c('#menu [data-target='+name+']');sweep(name,sel)
   if name=='customers' and phase=='after':
    c('#clients summary');f('#clients [name=amount]','۱۲٫۵۰');f('#clients [name=doc]','wallet-fixture');f('#clients [name=note]','تست')
    c('#clients .primary');c('#verify-cancel');wait();assert records['/api/rpc/admin_adjust_wallet_balance_v2']==0
    c('#clients .primary');c('#verify-submit');wait();assert records['/api/rpc/admin_adjust_wallet_balance_v2']==1
   if name=='payments' and phase=='after':
    c('#deposits .primary');sweep('payment-verify','#verify-operation[open]',True)
    f('#verify-note','تطبیق آزمایشی');c('#verify-submit');wait();assert records['/api/rpc/admin_review_deposit_request']==1
   if name=='treasury':
    c('[data-currency=USD]');wait()
    if phase=='after':
     c('[data-period=day]');wait();c('[data-period=month]');wait();c('[data-period=all]');wait();assert records['filtered_treasury']==2
    c('#fund summary')
    if phase=='after':
     f('#fund-form [name=amount]','۱۲٫۵۰');f('#fund-form [name=doc]','treasury-fixture');f('#fund-form [name=note]','تست')
     c('#fund-form .primary');sweep('fund-confirm','#verify-operation[open]',True)
     c('#verify-submit');wait();assert records['/api/rpc/jahan_treasury_fund']==1
     pg.context.set_offline(True)
     c('#treasury .quiet');w('#notice.error');wait();assert not pg.locator('#fund-form').is_visible()
     pg.context.set_offline(False)
  if phase=='after':
   c('#logout');w('#login');wait()
   f('#login-form [name=login]','0781234567');f('#login-form [name=password]','bad-password');c('#login-form .primary')
   w('#notice.error'); wait(); assert not pg.locator('#customer-menu').is_visible()
  print(phase,count[0],'viewport checks', 'JS errors:',errs,flush=True)
  assert not errs
  pg.close()
 b.close()
print(dict(records))
