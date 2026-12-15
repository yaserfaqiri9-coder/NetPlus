"""Read-only owner TOTP acceptance. Manual confirmation is supplied only after the owner reports login."""
from pathlib import Path
import json,re,sys,subprocess
from remote import run
root=Path(__file__).resolve().parents[2]
assert sys.argv[1:] in (['inspect'],['--accept-owner-login'])
accept=sys.argv[1]=='--accept-owner-login'
grant=json.loads((root/'build/recovery/owner-grant-241.json').read_text())
assert grant['result']=='issued' and grant['ownerProofVerified'] and grant['financialAndOtherProtectedDataUnchanged']
receipt=str(Path(grant['privateGrantPath']).with_name('receipt.json')).replace('\\','/')
script=r'''
set -eu
test "$(hostname -s)" = vmi2995128
sudo -n python3 - <<'PY'
from pathlib import Path
import json,subprocess,datetime
receipt_path=Path(RECEIPT)
assert receipt_path.parent.parent==Path('/opt/netplus') and receipt_path.parent.name.startswith('manager-recovery-private-241-')
receipt=json.loads(receipt_path.read_text())
assert receipt['result']=='issued' and receipt['ownerProofVerified']
user='df3f392f-36e7-4fe7-bd4b-a92eb399e035'
assert receipt['user_id']==user
issued=datetime.datetime.fromisoformat(receipt['issued_at']).isoformat()
def pg(sql):
 p=subprocess.run(['sudo','-n','-u','postgres','psql','-XqAt','-v','ON_ERROR_STOP=1','-d','jahannet_initial_20261211_153243'],input="BEGIN READ ONLY; SET LOCAL statement_timeout='5s'; SET LOCAL TIME ZONE 'UTC';"+sql+";COMMIT;",text=True,capture_output=True)
 assert p.returncode==0,'Read-only acceptance query failed'
 return p.stdout.strip()
assert pg("SELECT pg_get_functiondef('arianagame_private.has_manager_auth_methods(jsonb)'::regprocedure) NOT LIKE '%aal1%'")=='t'
facts=json.loads(pg("""SELECT json_build_object(
'recoveryCompleted',EXISTS(SELECT 1 FROM jahannet_native.manager_code_audit WHERE user_id='"""+user+"' AND event='recovery_completed' AND created_at>='"+issued+"""'),
'normalTotpLoginVerified',EXISTS(SELECT 1 FROM jahannet_native.manager_code_audit a WHERE a.user_id='"""+user+"' AND a.event='totp_login_verified' AND a.created_at>now()-interval '15 minutes' AND a.created_at>(SELECT max(created_at) FROM jahannet_native.manager_code_audit WHERE user_id='"+user+"' AND event='recovery_completed' AND created_at>='"+issued+"""')),
'encryptedVerifiedFactors',(SELECT count(*) FROM auth.mfa_factors WHERE user_id='"""+user+"""' AND factor_type='totp' AND status='verified' AND secret LIKE 'totp:v1:%'),
'freshPasswordTotpSession',EXISTS(SELECT 1 FROM auth.sessions s JOIN jahannet_native.sessions n ON n.id=s.id JOIN auth.mfa_factors f ON f.id=s.factor_id WHERE s.user_id='"""+user+"""' AND s.not_after>now() AND n.access_expires>now() AND n.created_at>now()-interval '15 minutes' AND n.aal='aal2' AND n.amr @> '[{"method":"password"},{"method":"totp"}]'::jsonb AND f.user_id=s.user_id AND f.status='verified'),
'consumedRecoveryGrant',EXISTS(SELECT 1 FROM jahannet_native.manager_code_grants WHERE user_id='"""+user+"' AND purpose='recover' AND used_at IS NOT NULL AND issued_at>='"+issued+"'))"))
queries={k:'SELECT * FROM public.'+k for k in ('wallets','ledger_transactions','orders','profiles')}
queries.update({'credentials':"SELECT id,encrypted_password,raw_app_meta_data,banned_until,email,phone FROM auth.users",
 'other_factors':"SELECT * FROM auth.mfa_factors WHERE user_id<>'"+user+"'",
 'passkeys':"SELECT * FROM jahannet_native.manager_passkeys",
 'other_grants':"SELECT * FROM jahannet_native.manager_code_grants WHERE user_id<>'"+user+"'",
 'other_audit':"SELECT * FROM jahannet_native.manager_code_audit WHERE user_id<>'"+user+"'"})
unchanged=True
for name,query in queries.items():
 actual=json.loads(pg("""SELECT json_build_object('rows',count(*),'sha256',encode(sha256(convert_to(coalesce(string_agg(row_to_json(r)::text,E'\n' ORDER BY row_to_json(r)::text COLLATE "C"),''),'UTF8')),'hex')) FROM ("""+query+") r"))
 unchanged=unchanged and actual==receipt['protected_before'][name]
facts['financialAndOtherProtectedDataUnchanged']=unchanged
ready=all(facts[k] for k in ('recoveryCompleted','normalTotpLoginVerified','freshPasswordTotpSession','consumedRecoveryGrant','financialAndOtherProtectedDataUnchanged')) and facts['encryptedVerifiedFactors']>=1
if ACCEPT:
 assert ready,'Recovery, subsequent real TOTP login and protected-data checks must all pass'
 value={'result':'pass','method':'password-totp-v1','user_id':user,'ownerConfirmedLogin':True,'serverVerifiedFreshTotp':True,'verified_at':datetime.datetime.now(datetime.timezone.utc).isoformat(),'readOnly':True,'facts':facts}
else:value={'result':'ready' if ready else 'pending','readOnly':True,'facts':facts}
print(json.dumps(value))
PY
'''
for key,value in {'RECEIPT':receipt,'ACCEPT':accept}.items():script=re.sub(r'\b'+key+r'\b',lambda m:repr(value),script)
try:r=run(script,capture=True,timeout=60)
except subprocess.CalledProcessError:
 raise SystemExit('Read-only owner acceptance did not pass; no secret values printed')
value=json.loads(r.stdout)
name='owner-totp-acceptance-241.json' if accept else 'owner-totp-status-241.json'
out=root/'build/recovery'/name
if accept:assert not out.exists(),'Preserve previous acceptance evidence'
out.write_text(json.dumps(value,indent=2))
print(json.dumps(value))
