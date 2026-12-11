"""Synthetic end-to-end acceptance against ONLY loopback Net Plus staging.

Bootstraps a NEW empty application schema, never an existing/imported database.
Does not certify Google OAuth, Android installation or Production migration.
Passwords, access tokens and TOTP material remain in process memory.
"""
import base64
import hashlib
import hmac
import json
from pathlib import Path
import secrets
import struct
import subprocess
import time
import urllib.request
import urllib.error
import uuid

ROOT = Path('/opt/netplus/staging')
SOURCE = Path('/opt/netplus/lab-source')
BASE = 'http://127.0.0.1:18181'
COMPOSE = ['/opt/netplus/tools/docker-compose', '--project-directory', str(ROOT),
           '--env-file', str(ROOT / '.env'), '-f', str(ROOT / 'docker-compose.yml')]


def totp(secret):
    raw = base64.b32decode(secret.upper() + '=' * (-len(secret) % 8))
    mac = hmac.new(raw, struct.pack('>Q', int(time.time()) // 30), hashlib.sha1).digest()
    offset = mac[-1] & 15
    return str((struct.unpack('>I', mac[offset:offset+4])[0] & 0x7fffffff) % 1000000).zfill(6)


class Staging:
    def __init__(self):
        self.env = dict(line.split('=', 1) for line in (ROOT / '.env').read_text().splitlines() if '=' in line and not line.startswith('#'))
        self.container = subprocess.check_output(COMPOSE + ['ps', '-q', 'db'], text=True).strip()
        labels = json.loads(subprocess.check_output(['docker','inspect','--format','{{json .Config.Labels}}', self.container]))
        if labels.get('com.docker.compose.project') != 'netplus_staging' or labels.get('com.docker.compose.service') != 'db':
            raise RuntimeError('Wrong database target')
        self.checks = []

    def sql(self, query):
        result = subprocess.run(['docker','exec','-i',self.container,'psql','-X','-U','supabase_admin',
                                 '-d','postgres','-v','ON_ERROR_STOP=1','-At'],
                                input=query, text=True, capture_output=True, check=False)
        if result.returncode:
            raise RuntimeError('Staging SQL failed; private diagnostics retained on server')
        return result.stdout.strip()

    def request(self, method, path, body=None, token=None, content_type='application/json', headers=None):
        payload = body if isinstance(body, bytes) else (json.dumps(body).encode() if body is not None else None)
        request_headers = {'apikey': self.env['SUPABASE_PUBLISHABLE_KEY'], 'Content-Type': content_type}
        if token:
            request_headers['Authorization'] = 'Bearer ' + token
        request_headers.update(headers or {})
        request = urllib.request.Request(BASE + path, data=payload, method=method, headers=request_headers)
        try:
            with urllib.request.urlopen(request, timeout=30) as response:
                raw, status = response.read(), response.status
        except urllib.error.HTTPError as error:
            raw, status = error.read(), error.code
        try:
            data = json.loads(raw)
        except (ValueError, UnicodeDecodeError):
            data = raw
        return status, data

    def ok(self, label, condition):
        if not condition:
            raise RuntimeError('Acceptance failed: ' + label)
        self.checks.append(label)
        print(json.dumps({'check': label, 'result': 'pass'}), flush=True)

    def rpc(self, name, params, token):
        return self.request('POST', '/rest/v1/rpc/' + name, params, token)

    def login(self, email, password):
        status, data = self.request('POST', '/auth/v1/token?grant_type=password', {'email': email, 'password': password})
        self.ok('password session issued', status == 200 and bool(data.get('access_token')))
        return data['access_token']

    def wallet(self, user_id, token):
        status, rows = self.request('GET', '/rest/v1/wallets?select=balance_minor&user_id=eq.' + user_id, token=token)
        if status != 200 or len(rows) != 1:
            raise RuntimeError('Authoritative wallet unavailable')
        return int(rows[0]['balance_minor'])

    def run(self):
        self.ok('Auth health endpoint', self.request('GET', '/auth/v1/health')[0] == 200)
        self.ok('fresh staging schema only', self.sql("select count(*) from pg_tables where schemaname='public';") == '0')
        users = {}
        for role in ['manager', 'customer', 'other']:
            password = secrets.token_urlsafe(32)
            email = f'netplus-{role}-{uuid.uuid4().hex[:8]}@example.invalid'
            status, data = self.request('POST', '/auth/v1/admin/users',
                                        {'email': email, 'password': password, 'email_confirm': True},
                                        self.env['SERVICE_ROLE_KEY'])
            self.ok('synthetic Auth account bootstrap', status in [200, 201] and bool(data.get('id')))
            uid = str(uuid.UUID(data['id']))
            users[role] = {'id': uid, 'email': email, 'password': password}
        # Account bootstrap occurs before 011; GoTrue confirms email after INSERT.
        # This avoids weakening the provider guard to provision a synthetic manager.
        applied = []
        private_log = Path('/opt/netplus/staging-operations/migrations.log')
        for migration in sorted((SOURCE / 'supabase/migrations').glob('*.sql')):
            result = subprocess.run(['docker','exec','-i',self.container,'psql','-X','-U','supabase_admin',
                                     '-d','postgres','-v','ON_ERROR_STOP=1'], input=migration.read_bytes(), capture_output=True)
            with private_log.open('ab') as log:
                log.write(migration.name.encode() + b'\n' + result.stdout + result.stderr)
            private_log.chmod(0o600)
            if result.returncode:
                raise RuntimeError('Staging migration failed: ' + migration.name)
            applied.append({'file': migration.name, 'sha256': hashlib.sha256(migration.read_bytes()).hexdigest()})
        self.ok('all sixteen source migrations applied', len(applied) == 16)
        for role, user in users.items():
            db_role = 'admin' if role == 'manager' else 'customer'
            self.sql(f"INSERT INTO public.profiles(id,full_name,email,role,currency) VALUES ('{user['id']}','Synthetic {role}','{user['email']}','{db_role}','AFN');"
                     f"INSERT INTO public.wallets(user_id,currency,balance_minor) VALUES ('{user['id']}','AFN',0);")
        self.sql("""INSERT INTO public.app_settings(id,receipt_upload_enabled) VALUES ('global',true);
          INSERT INTO public.categories(id,slug,title,type) VALUES ('lab','lab','Synthetic lab','games');
          INSERT INTO public.games(id,category_id,name,subtitle,service_type) VALUES ('lab','lab','Synthetic lab','','game_topup');
          INSERT INTO public.products(id,game_id,title,amount_label,price_afn,price_usd_minor,price_toman,is_active,catalog_visible)
          VALUES ('lab','lab','Synthetic package','Test only',40,125,1000,false,true);""")
        self.sql("NOTIFY pgrst,'reload schema';")
        time.sleep(2)
        manager = self.login(users['manager']['email'], users['manager']['password'])
        customer = self.login(users['customer']['email'], users['customer']['password'])
        other = self.login(users['other']['email'], users['other']['password'])
        self.ok('manager AAL1 cannot read financial summary', self.rpc('admin_financial_summary', {}, manager)[0] >= 400)
        self.ok('customer cannot read manager summary', self.rpc('admin_financial_summary', {}, customer)[0] >= 400)
        status, factor = self.request('POST','/auth/v1/factors', {'factor_type':'totp','friendly_name':'NetPlus synthetic lab','issuer':'NetPlus'},manager)
        self.ok('TOTP enrollment', status in [200, 201] and bool(factor.get('totp',{}).get('secret')))
        factor_id, factor_secret = factor['id'], factor['totp']['secret']
        status, challenge = self.request('POST',f'/auth/v1/factors/{factor_id}/challenge',{},manager)
        self.ok('TOTP challenge', status in [200, 201] and bool(challenge.get('id')))
        status, verified = self.request('POST',f'/auth/v1/factors/{factor_id}/verify',
                                       {'challenge_id':challenge['id'],'code':totp(factor_secret)},manager)
        self.ok('TOTP verified AAL2 session', status == 200 and bool(verified.get('access_token')))
        manager = verified['access_token']
        self.ok('password plus TOTP unlocks server manager RPC', self.rpc('admin_financial_summary',{},manager)[0] == 200)
        status, rows = self.request('GET','/rest/v1/profiles?select=id',token=customer)
        self.ok('customer profile RLS isolation', status == 200 and [row['id'] for row in rows] == [users['customer']['id']])
        status, rows = self.request('GET','/rest/v1/products?id=eq.lab&select=id,is_active,catalog_visible',token=customer)
        self.ok('inactive visible catalog preview', status == 200 and len(rows)==1 and rows[0]['is_active'] is False)
        order_params = {'p_product_id':'lab','p_recipient_id':'fixture-1234','p_notes':'Synthetic only',
                        'p_idempotency_key':str(uuid.uuid4()),'p_expected_currency':'AFN',
                        'p_expected_price_minor':40,'p_custom_amount_minor':None}
        self.ok('server rejects preview purchase', self.rpc('place_order_quoted_v2',order_params,customer)[0] >= 400)
        method_params = {'p_id':None,'p_name':'Synthetic test route','p_account_number':'NO-REAL-PAYMENT',
                         'p_account_holder':'Fixture','p_instructions':'Isolated test only; never send money',
                         'p_image_path':None,'p_currency':'AFN','p_is_active':True,'p_sort_order':0,'p_expected_revision':None}
        status, method = self.rpc('admin_save_payment_method',method_params,manager)
        if isinstance(method,list): method=method[0]
        self.ok('AAL2 manager payment-method RPC', status == 200 and bool(method.get('id')))
        receipt_path = users['customer']['id'] + '/' + str(uuid.uuid4()) + '.png'
        png = base64.b64decode('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jmZkAAAAASUVORK5CYII=')
        status, _ = self.request('POST','/storage/v1/object/receipts/'+receipt_path,png,customer,'image/png')
        self.ok('private receipt upload', status in [200,201])
        status, raw = self.request('GET','/storage/v1/object/authenticated/receipts/'+receipt_path,token=customer)
        self.ok('owner receipt bytes match', status == 200 and raw == png)
        self.ok('other customer cannot read receipt', self.request('GET','/storage/v1/object/authenticated/receipts/'+receipt_path,token=other)[0] >= 400)
        deposit = {'p_id':str(uuid.uuid4()),'p_payment_method_id':method['id'],'p_expected_method_revision':method['revision'],
                   'p_amount_minor':100,'p_payment_reference':'SYN-'+uuid.uuid4().hex,'p_notes':'No real money','p_receipt_path':receipt_path}
        self.ok('deposit submission', self.rpc('submit_deposit_request_v2',deposit,customer)[0] == 200)
        self.ok('submission does not credit wallet', self.wallet(users['customer']['id'],customer) == 0)
        review={'p_deposit_id':deposit['p_id'],'p_approve':True,'p_admin_note':'Synthetic test'}
        for _ in range(2):
            self.ok('safe deposit approval retry',self.rpc('admin_review_deposit_request',review,manager)[0] in [200,204])
        self.ok('wallet credited exactly once',self.wallet(users['customer']['id'],customer) == 100)
        status, _ = self.request('PATCH','/rest/v1/products?id=eq.lab',{'is_active':True},manager)
        self.ok('verified manager can activate synthetic package',status in [200,204])
        status, order = self.rpc('place_order_quoted_v2',order_params,customer)
        if isinstance(order,list): order=order[0]
        self.ok('atomic purchase',status==200 and bool(order.get('id')))
        status, repeated=self.rpc('place_order_quoted_v2',order_params,customer)
        if isinstance(repeated,list): repeated=repeated[0]
        self.ok('same order replay without second debit',status==200 and repeated['id']==order['id'] and self.wallet(users['customer']['id'],customer)==60)
        status,_=self.request('PATCH','/rest/v1/products?id=eq.lab',{'price_afn':55},manager)
        self.ok('catalog price edit',status in [200,204])
        status,_=self.rpc('place_order_quoted_v2',{**order_params,'p_idempotency_key':str(uuid.uuid4())},customer)
        self.ok('stale quote rejected without debit',status>=400 and self.wallet(users['customer']['id'],customer)==60)
        cancellation={'p_order_id':order['id'],'p_new_status':'cancelled','p_note':'Synthetic refund'}
        for _ in range(2):
            self.ok('safe cancellation retry',self.rpc('admin_update_order_status',cancellation,manager)[0] in [200,204])
        self.ok('refund uses original price exactly once',self.wallet(users['customer']['id'],customer)==100)
        # Capture no tokens, passwords, TOTP secret or customer document content.
        evidence={'scope':'synthetic-selfhosted-staging','checks':self.checks,'migrations':applied,
                  'google_oauth_verified':False,'android_device_verified':False,'production_data_imported':False,
                  'receipt_sha256':hashlib.sha256(png).hexdigest()}
        target=Path('/opt/netplus/staging-operations/http-evidence.json')
        target.write_text(json.dumps(evidence,indent=2)); target.chmod(0o600)
        print(json.dumps({'result':'pass','checks':len(self.checks),'scope':'synthetic-selfhosted-staging'}))


if __name__ == '__main__':
    Staging().run()
