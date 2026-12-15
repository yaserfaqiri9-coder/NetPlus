"""Verify independent owner proof; issue one account-bound grant without printing its token."""
from pathlib import Path
import json,subprocess,re,sys,hashlib
from remote import run
root=Path(__file__).resolve().parents[2]
assert sys.argv[1:] in (['verify'],['issue'])
issue=sys.argv[1]=='issue'
challenge=json.loads((root/'build/recovery/owner-challenge-241-resume.json').read_text())
provider_path=root/'build/recovery/provider-owner-review-241.json'
provider=json.loads(provider_path.read_text()) if provider_path.exists() else None
activation=json.loads((root/'build/recovery/activation-241.json').read_text())
backup=json.loads((root/'build/recovery/backup-owner-totp-241.json').read_text()) if issue else {}
if issue:
 assert backup['result']=='pass' and backup['tables_verified']>=86 and backup['production_writes'] is False
guard=json.loads((root/'build/recovery/other-services-latest-241.json').read_text())
assert guard['result']=='pass' and not guard['changedConfigurationFiles'] and not guard['changedOtherServices']
tool_hash=hashlib.sha256((root/'backend/tools/issue-manager-code-grant.mjs').read_bytes().replace(b'\r\n',b'\n')).hexdigest()
script=r'''
set -eu
test "$(hostname -s)" = vmi2995128
sudo -n python3 - <<'PY'
from pathlib import Path
import json,datetime,os,stat,subprocess,hashlib,pwd
os.umask(0o077)
challenge=CHALLENGE
provider=PROVIDER
backup=BACKUP
issue=ISSUE
expected_release=Path(RELEASE)/'backend'
user=challenge['user_id']
assert user=='df3f392f-36e7-4fe7-bd4b-a92eb399e035'
def cmd(args,**kw):
 p=subprocess.run(args,stdout=subprocess.PIPE,stderr=subprocess.PIPE,**kw)
 assert p.returncode==0,'Scoped recovery command failed; no diagnostic secrets printed'
 return p.stdout
now=datetime.datetime.now(datetime.timezone.utc)
if provider is not None:
 assert provider['result']=='verified' and provider['channel']=='owner-interactive-authenticated-contabo-panel'
 assert provider['user_id']==user and provider['scope']=='manager-totp-recovery-only'
 assert provider['targetIp']=='157.173.109.255' and provider['targetHost']=='vmi2995128'
 assert provider['trustedOrigin'] in ('https://my.contabo.com','https://new.contabo.com')
 assert provider['providerServerResponseObserved'] is True and provider['readOnly'] is True and provider['credentialsCaptured'] is False
 assert 0<=(now-datetime.datetime.fromisoformat(provider['verified_at'].replace('Z','+00:00'))).total_seconds()<600,'Fresh interactive provider verification required'
 proof_sha=hashlib.sha256(json.dumps(provider,sort_keys=True).encode()).hexdigest()
 channel='owner-interactive-authenticated-contabo-panel'
else:
 assert datetime.datetime.fromisoformat(challenge['issued_at'])<=now<datetime.datetime.fromisoformat(challenge['expires_at']),'Owner challenge expired'
 path=Path(challenge['proof_path'])
 assert path.parent==Path('/opt/netplus/native-private') and path.name.startswith('owner-proof-241-')
 assert path.exists(),'Owner proof not recorded; no grant issued'
 fd=os.open(path,os.O_RDONLY|os.O_NOFOLLOW)
 with os.fdopen(fd) as f:
  s=os.fstat(f.fileno())
  assert stat.S_ISREG(s.st_mode) and s.st_uid==0 and stat.S_IMODE(s.st_mode)==0o600,'Private root-owned owner proof required'
  assert datetime.datetime.fromisoformat(challenge['issued_at']).timestamp()<=s.st_mtime<=now.timestamp()
  value=f.read(512)
  assert value==challenge['challenge']+'\n','Owner proof mismatch'
 proof_sha=hashlib.sha256(value.encode()).hexdigest()
 channel='owner-authenticated-independent-ssh'
verified={'result':'verified','user_id':user,'scope':'manager-totp-recovery-only','channel':channel,'proof_sha256':proof_sha,'verified_at':now.isoformat(),'productionWrites':False}
if not issue:
 print(json.dumps(verified));raise SystemExit(0)
assert cmd(['systemctl','show','-p','WorkingDirectory','--value','jahannet-api.service'],text=True).strip()==str(expected_release)
tool=expected_release/'tools/issue-manager-code-grant.mjs'
assert hashlib.sha256(tool.read_bytes().replace(b'\r\n',b'\n')).hexdigest()==TOOL_HASH
manifest=Path(backup['backup_directory'])/'manifest.json'
assert manifest.parent.parent==Path('/opt/netplus/native-private') and manifest.parent.name.startswith('before-manager-recovery-241-')
assert hashlib.file_digest(manifest.open('rb'),'sha256').hexdigest()==backup['manifest_sha256']
evidence=json.loads(manifest.read_text())
assert evidence['restore']=='pass' and evidence['production_writes'] is False
assert 0<=(now-datetime.datetime.strptime(evidence['utc'],'%Y%m%dT%H%M%SZ').replace(tzinfo=datetime.timezone.utc)).total_seconds()<3600,'Fresh verified backup required'
assert hashlib.file_digest((manifest.parent/'database.dump').open('rb'),'sha256').hexdigest()==evidence['files']['database.dump']['sha256']
db='jahannet_initial_20261211_153243'
def pg(sql):
 return cmd(['sudo','-n','-u','postgres','psql','-XqAt','-v','ON_ERROR_STOP=1','-d',db],input="BEGIN READ ONLY; SET LOCAL statement_timeout='5s'; SET LOCAL TIME ZONE 'UTC';"+sql+";COMMIT;",text=True).strip()
assert pg("SELECT count(*) FROM public.profiles p JOIN auth.users u ON u.id=p.id WHERE p.id='"+user+"' AND p.role='admin' AND p.is_active AND coalesce((u.raw_app_meta_data->>'owner_bootstrap')::boolean,false)=false")=='1','Existing activated manager required; password will not be changed'
assert pg("SELECT pg_get_functiondef('arianagame_private.has_manager_auth_methods(jsonb)'::regprocedure) NOT LIKE '%aal1%'")=='t'
queries={k:'SELECT * FROM public.'+k for k in ('wallets','ledger_transactions','orders','profiles')}
queries.update({'credentials':"SELECT id,encrypted_password,raw_app_meta_data,banned_until,email,phone FROM auth.users",
 'other_factors':"SELECT * FROM auth.mfa_factors WHERE user_id<>'"+user+"'",
 'passkeys':"SELECT * FROM jahannet_native.manager_passkeys",
 'other_grants':"SELECT * FROM jahannet_native.manager_code_grants WHERE user_id<>'"+user+"'",
 'other_audit':"SELECT * FROM jahannet_native.manager_code_audit WHERE user_id<>'"+user+"'"})
def protected():
 result={}
 for name,query in queries.items():
  result[name]=json.loads(pg("""SELECT json_build_object('rows',count(*),'sha256',encode(sha256(convert_to(coalesce(string_agg(row_to_json(r)::text,E'\n' ORDER BY row_to_json(r)::text COLLATE "C"),''),'UTF8')),'hex')) FROM ("""+query+") r"))
 return result
before=protected()
for name in ('wallets','ledger_transactions','orders'):
 prior=next(x for x in evidence['table_fingerprint'] if x['schema']=='public' and x['table']==name)
 assert before[name]['rows']==prior['rows'] and before[name]['sha256']==prior['sha256'],'Financial data changed since backup; stop'
private=Path('/opt/netplus')/('manager-recovery-private-241-'+challenge['challenge'].removeprefix('JAHANNET-241-'))
assert not private.exists(),'Recovery attempt already exists; inspect before retry'
private.mkdir(mode=0o700)
account=pwd.getpwnam('postgres')
os.chown(private,account.pw_uid,account.pw_gid)
review={'user_id':user,'method':'password-totp-v1','owner_review':'approved','independent_identity_verified':True,
 'reason':'Independent owner authentication via '+channel+'; scoped review sha256 '+proof_sha,
 'operator':'authorized-jahannet-recovery','verified_backup_manifest_sha256':backup['manifest_sha256'],'reviewed_at':now.isoformat()}
review_path=private/'identity-review.json'
with review_path.open('x') as f:json.dump(review,f)
review_path.chmod(0o600);os.chown(review_path,account.pw_uid,account.pw_gid)
token_path=private/'grant.txt'
cmd(['sudo','-n','-u','postgres','env','PGHOST=/var/run/postgresql','PGUSER=postgres','PGPORT=5432','node',str(tool),'--database',db,'--user',user,'--purpose','recover','--output',str(token_path),'--identity-review',str(review_path)])
assert token_path.is_file() and stat.S_IMODE(token_path.stat().st_mode)==0o600
after=protected()
receipt={'result':'issued','user_id':user,'purpose':'recover','method':'password-totp-v1','issued_at':now.isoformat(),
 'ownerProofVerified':True,'proofSha256':proof_sha,'backupManifestSha256':backup['manifest_sha256'],
 'privateGrantPath':str(token_path),'financialAndOtherProtectedDataUnchanged':before==after,
 'passwordsChanged':False,'factorsReset':False,'otherAccountsChanged':False,'expiresAfterMinutes':15,'protected_before':before}
assert before==after,'Protected data changed concurrently; inspect before using the grant'
receipt_path=private/'receipt.json'
with receipt_path.open('x') as f:json.dump(receipt,f,indent=2)
receipt_path.chmod(0o600)
print(json.dumps({k:v for k,v in receipt.items() if k!='protected_before'}))
PY
'''
mapping={'CHALLENGE':challenge,'PROVIDER':provider,'BACKUP':backup,'ISSUE':issue,'RELEASE':activation['release'],'TOOL_HASH':tool_hash}
for k,v in mapping.items():script=re.sub(r'\b'+k+r'\b',lambda m:repr(v),script)
try:r=run(script,capture=True,timeout=90)
except subprocess.CalledProcessError as e:
 lines=(e.stderr or b'').decode(errors='replace').splitlines()
 print(next((s for s in reversed(lines) if s.startswith('AssertionError:')),'Recovery verification failed; no secrets printed.'))
 raise SystemExit(e.returncode)
value=json.loads(r.stdout)
name='owner-grant-241.json' if issue else 'owner-identity-241.json'
out=root/'build/recovery'/name
assert not out.exists(),'Preserve existing recovery evidence'
out.write_text(json.dumps(value,indent=2))
print(json.dumps(value))
