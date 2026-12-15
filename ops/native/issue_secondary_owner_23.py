"""Issue one private enrollment grant after real, fresh provider verification. Never print it."""
from pathlib import Path
import hashlib,json,re,subprocess,sys,datetime
from remote import run
root=Path(__file__).resolve().parents[2]
out=root/'build/recovery/owner-secondary23-grant.json'
assert sys.argv[1:] in ([],['--renew-expired-unused'])
renew=bool(sys.argv[1:]);prior=json.loads(out.read_text()) if out.exists() else None
if renew:
 assert prior and prior['result']=='issued' and prior['purpose']=='enroll'
 assert (datetime.datetime.now(datetime.timezone.utc)-datetime.datetime.fromisoformat(prior['issued_at'])).total_seconds()>=900,'Do not replace an active grant'
else:assert prior is None,'Inspect the existing grant instead of issuing again'
activation=json.loads((root/'build/recovery/secondary23-private-activation.json').read_text())
proof=json.loads((root/'build/recovery/provider-secondary23-latest.json').read_text())
backup=json.loads((root/'build/recovery/backup-secondary23-latest.json').read_text())
assert activation['result']=='private_enrollment_ready' and activation['protectedDataUnchanged']
assert proof['result']=='verified' and proof['scope']=='manager-secondary-enrollment-only'
tool_hash=hashlib.sha256((root/'backend/tools/issue-manager-secondary-grant.mjs').read_bytes()).hexdigest()
script=r'''
set -eu
test "$(hostname -s)" = vmi2995128
sudo -n python3 - <<'PY'
from pathlib import Path
import json,datetime,hashlib,subprocess,os,pwd,secrets,stat,urllib.parse
os.umask(0o077)
activation=ACTIVATION
proof=PROOF
backup=BACKUP
prior=PRIOR_GRANT
now=datetime.datetime.now(datetime.timezone.utc)
assert 0<=(now-datetime.datetime.fromisoformat(proof['verified_at'].replace('Z','+00:00'))).total_seconds()<600,'Fresh provider proof required'
assert proof['method']=='dual-static-password-v2' and proof['scope']=='manager-secondary-enrollment-only'
f=proof['facts'];r=f['response']
assert f['trustedOrigin'] and f['secureContext'] and not f['loginFormVisible'] and not f['captchaVisible']
assert f['origin'] in ('https://my.contabo.com','https://new.contabo.com')
assert r['observed'] and r['status']==200 and r['trustedOrigin'] and r['targetIp'] and r['targetHost']
assert proof['user_id']=='df3f392f-36e7-4fe7-bd4b-a92eb399e035'
def cmd(args,**kw):
 p=subprocess.run(args,stdout=subprocess.PIPE,stderr=subprocess.PIPE,**kw)
 assert p.returncode==0,'Scoped grant operation failed; no diagnostic secrets printed'
 return p.stdout
current=Path(cmd(['systemctl','show','-p','WorkingDirectory','--value','jahannet-api.service'],text=True).strip()).resolve()
assert current==Path(activation['release'])/'backend'
tool=current/'tools/issue-manager-secondary-grant.mjs'
assert hashlib.file_digest(tool.open('rb'),'sha256').hexdigest()==TOOL_HASH
dest=Path(backup['backup_directory'])
assert dest.parent==Path('/opt/netplus/native-private')
assert hashlib.file_digest((dest/'manifest.json').open('rb'),'sha256').hexdigest()==backup['manifest_sha256']
b=json.loads((dest/'manifest.json').read_text())
assert b['restore']=='pass' and b['production_writes'] is False
assert 0<=(now-datetime.datetime.strptime(b['utc'],'%Y%m%dT%H%M%SZ').replace(tzinfo=datetime.timezone.utc)).total_seconds()<3600
db='jahannet_initial_20261211_153243'
unit=cmd(['systemctl','cat','jahannet-api.service'],text=True);targets=[]
for line in unit.splitlines():
 if line.startswith('EnvironmentFile='):
  for item in Path(line.partition('=')[2].strip().lstrip('-')).read_text().splitlines():
   if item.startswith('DATABASE_URL='):
    u=urllib.parse.urlsplit(item.partition('=')[2].strip().strip('"'));targets.append((u.hostname,u.path.lstrip('/')))
assert targets==[('127.0.0.1',db)],'Exact live API database must match the verified backup'
def pg(sql):return cmd(['sudo','-n','-u','postgres','psql','-XqAt','-v','ON_ERROR_STOP=1','-d',db],input="BEGIN READ ONLY;SET LOCAL TIME ZONE 'UTC';"+sql+';COMMIT;',text=True).strip()
user=proof['user_id']
assert pg("SELECT count(*) FROM public.profiles p JOIN auth.users u ON u.id=p.id WHERE p.id='"+user+"' AND p.role='admin' AND p.is_active AND coalesce((u.raw_app_meta_data->>'owner_bootstrap')::boolean,false)=false")=='1'
assert pg('SELECT count(*) FROM jahannet_native.manager_secondary_credentials WHERE user_id=\''+user+'\'')=='0','Owner already enrolled; inspect, do not overwrite'
if prior is not None:
 old_path=Path(prior['privateGrantPath'])
 assert old_path.name=='grant.txt' and old_path.parent.parent==Path('/opt/netplus') and old_path.parent.name.startswith('manager-secondary-private23-')
 old_hash=hashlib.sha256(old_path.read_bytes().strip()).hexdigest()
 assert pg("SELECT count(*) FROM jahannet_native.manager_secondary_grants WHERE token_hash='"+old_hash+"' AND user_id='"+user+"' AND purpose='enroll' AND used_at IS NULL AND expires_at<=now()")=='1','Prior grant is consumed or active; inspect instead of replacing'
before=json.loads((dest/'secondary23-private-before.json').read_text())['protected']
def protected():
 values={}
 for name in before:
  s,t=name.split('.');assert all(c.isalnum() or c=='_' for c in s+t)
  q="""SELECT json_build_object('rows',count(*),'sha256',encode(sha256(convert_to(coalesce(string_agg(row_to_json(r)::text,E'\n' ORDER BY row_to_json(r)::text COLLATE "C"),''),'UTF8')),'hex')) FROM """+'"'+s+'"."'+t+'" r'
  values[name]=json.loads(pg(q))
 return values
assert protected()==before,'Protected data changed; do not issue grant'
private=Path('/opt/netplus')/('manager-secondary-private23-'+secrets.token_hex(12));private.mkdir(mode=0o700)
account=pwd.getpwnam('postgres');os.chown(private,account.pw_uid,account.pw_gid)
review={'user_id':user,'method':'dual-static-password-v2','owner_review':'approved','independent_identity_verified':True,'operator':'authorized-jahannet-secondary-enrollment','reason':'Fresh independently authenticated Contabo target-server response; proof '+hashlib.sha256(json.dumps(proof,sort_keys=True).encode()).hexdigest(),'verified_backup_manifest_sha256':backup['manifest_sha256'],'reviewed_at':now.isoformat()}
review_path=private/'identity-review.json'
with review_path.open('x') as out:json.dump(review,out)
review_path.chmod(0o600);os.chown(review_path,account.pw_uid,account.pw_gid)
token=private/'grant.txt'
cmd(['sudo','-n','-u','postgres','env','PGHOST=/var/run/postgresql','PGUSER=postgres','PGPORT=5432','node',str(tool),'--database',db,'--user',user,'--purpose','enroll','--output',str(token),'--identity-review',str(review_path)])
assert stat.S_IMODE(token.stat().st_mode)==0o600 and protected()==before
result={'result':'issued','method':'dual-static-password-v2','purpose':'enroll','user_id':user,'ownerProofVerified':True,'issued_at':now.isoformat(),'expiresAfterMinutes':15,'privateGrantPath':str(token),'backupManifestSha256':backup['manifest_sha256'],'protectedDataUnchanged':True,'primaryPasswordChanged':False,'factorsReset':False,'replacedExpiredUnusedGrant':prior is not None}
(private/'receipt.json').write_text(json.dumps(result,indent=2));print(json.dumps(result))
PY
'''
for key,value in {'ACTIVATION':activation,'PROOF':proof,'BACKUP':backup,'TOOL_HASH':tool_hash,'PRIOR_GRANT':prior}.items():script=re.sub(r'\b'+key+r'\b',lambda _:repr(value),script)
try:result=run(script,capture=True,timeout=90)
except subprocess.CalledProcessError as e:
 message=next((x for x in reversed((e.stderr or b'').decode(errors='replace').splitlines()) if x.startswith('AssertionError:')),'Private grant did not pass; inspect retained state')
 raise SystemExit(message) from None
value=json.loads(result.stdout)
if prior is not None:
 old_stamp=datetime.datetime.fromisoformat(prior['issued_at']).strftime('%Y%m%dT%H%M%SZ')
 history=out.with_name('owner-secondary23-grant-'+old_stamp+'.json')
 if history.exists():assert json.loads(history.read_text())==prior
 else:history.write_text(json.dumps(prior,indent=2))
new_stamp=datetime.datetime.fromisoformat(value['issued_at']).strftime('%Y%m%dT%H%M%SZ')
history=out.with_name('owner-secondary23-grant-'+new_stamp+'.json');assert not history.exists();history.write_text(json.dumps(value,indent=2))
out.write_text(json.dumps(value,indent=2));print(json.dumps(value))
