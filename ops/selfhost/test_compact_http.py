"""Non-destructive schema regression of ONLY the existing three synthetic users.

No migrations, real accounts, sales activation or real financial transactions.
Rotates disposable fixture passwords; keeps enrolled MFA factors intact.
"""
import base64
import fcntl
import json
from pathlib import Path
import secrets
import subprocess
import sys
import time
import uuid

sys.path.insert(0, '/opt/netplus/tools')
from test_staging_http import Staging

OPS = Path('/opt/netplus/staging-operations')


def main():
    with (OPS / 'backup.lock').open('a') as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        lab = Staging()
        lab.ok('only known synthetic fixture accounts', lab.sql(
            "SELECT count(*)=3 AND bool_and(email LIKE 'netplus-%@example.invalid') FROM auth.users;") == 't')
        rows = json.loads(lab.sql("SELECT json_agg(x) FROM (SELECT p.id,p.email,p.role FROM public.profiles p JOIN auth.users u ON u.id=p.id ORDER BY p.role,p.id) x;"))
        if len(rows) != 3 or sum(x['role'] == 'admin' for x in rows) != 1:
            raise RuntimeError('Unexpected fixture profiles')
        lab.ok('Auth health endpoint', lab.request('GET', '/auth/v1/health')[0] == 200)
        for row in rows:
            row['id'] = str(uuid.UUID(row['id']))
            password = secrets.token_urlsafe(32)
            status, _ = lab.request('PUT', '/auth/v1/admin/users/' + row['id'],
                                    {'password': password}, lab.env['SERVICE_ROLE_KEY'])
            lab.ok('rotate disposable fixture password', status == 200)
            row['token'] = lab.login(row['email'], password)
        manager = next(x for x in rows if x['role'] == 'admin')
        customer, other = [x for x in rows if x['role'] == 'customer']
        lab.ok('manager still requires TOTP AAL2', lab.rpc('admin_financial_summary', {}, manager['token'])[0] >= 400)
        lab.ok('customer denied manager financial RPC', lab.rpc('admin_financial_summary', {}, customer['token'])[0] >= 400)
        status, profiles = lab.request('GET', '/rest/v1/profiles?select=id', token=customer['token'])
        lab.ok('customer profile RLS isolation', status == 200 and [x['id'] for x in profiles] == [customer['id']])
        balances = {x['id']: lab.wallet(x['id'], x['token']) for x in [customer, other]}
        receipt_path = customer['id'] + '/' + str(uuid.uuid4()) + '.png'
        png = base64.b64decode('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jmZkAAAAASUVORK5CYII=')
        status, _ = lab.request('POST', '/storage/v1/object/receipts/' + receipt_path, png,
                                customer['token'], 'image/png')
        lab.ok('receipt upload without image transformation service', status in [200, 201])
        status, data = lab.request('GET', '/storage/v1/object/authenticated/receipts/' + receipt_path, token=customer['token'])
        lab.ok('receipt download bytes match', status == 200 and data == png)
        lab.ok('other customer cannot read private receipt', lab.request('GET', '/storage/v1/object/authenticated/receipts/' + receipt_path, token=other['token'])[0] >= 400)
        # Deliberately wrong quote for the original lab product: no wallet writes.
        status, _ = lab.rpc('place_order_quoted_v2', {'p_product_id': 'lab', 'p_recipient_id': 'compact-fixture',
            'p_notes': 'Synthetic denied quote', 'p_idempotency_key': str(uuid.uuid4()),
            'p_expected_currency': 'AFN', 'p_expected_price_minor': 1, 'p_custom_amount_minor': None}, customer['token'])
        lab.ok('incorrect quote rejected', status >= 400)
        lab.ok('both fixture wallets unchanged', all(lab.wallet(x['id'], x['token']) == balances[x['id']] for x in [customer, other]))
        node = r"""
const fs = require('node:fs');
const config = JSON.parse(fs.readFileSync(0, 'utf8'));
const ws = new WebSocket('ws://127.0.0.1:18181/realtime/v1/websocket?apikey=' + encodeURIComponent(config.key) + '&vsn=1.0.0');
const timer = setTimeout(() => { ws.close(); process.exit(2); }, 20000);
ws.onopen = () => ws.send(JSON.stringify({topic:'realtime:compact-fixture',event:'phx_join',ref:'1',payload:{
  config:{broadcast:{self:false},presence:{key:''},postgres_changes:[{event:'*',schema:'public',table:'orders'}]},
  access_token:config.token}}));
ws.onmessage = event => {
  const message = JSON.parse(event.data);
  if(message.event === 'phx_reply' && message.ref === '1') {
    clearTimeout(timer);
    const ok = message.payload?.status === 'ok' && Array.isArray(message.payload?.response?.postgres_changes) && message.payload.response.postgres_changes.length === 1;
    process.stdout.write(ok ? 'subscription-ok' : 'subscription-rejected');
    ws.close(); process.exit(ok ? 0 : 3);
  }
};
ws.onerror = () => { clearTimeout(timer); process.exit(4); };
"""
        result = subprocess.run(['node', '-e', node], input=json.dumps({'key': lab.env['SUPABASE_PUBLISHABLE_KEY'],
            'token': customer['token']}), text=True, capture_output=True, timeout=25)
        lab.ok('authenticated Realtime orders subscription', result.returncode == 0 and result.stdout == 'subscription-ok')
        evidence = {'scope': 'synthetic-compact-staging', 'result': 'pass', 'checks': lab.checks,
                    'production_data_imported': False, 'google_oauth_verified': False,
                    'imported_manager_mfa_verified': False, 'android_device_verified': False,
                    'checked_utc': time.strftime('%Y-%m-%dT%H:%M:%SZ', time.gmtime())}
        target = OPS / 'compact-http-evidence.json'
        target.write_text(json.dumps(evidence, indent=2))
        target.chmod(0o600)
        print(json.dumps({'result': 'pass', 'checks': len(lab.checks), 'scope': evidence['scope']}), flush=True)


if __name__ == '__main__':
    main()
