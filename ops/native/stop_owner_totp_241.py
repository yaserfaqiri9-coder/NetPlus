"""Expire only this unused owner-recovery grant after the owner's request to stop TOTP."""
from pathlib import Path
import json,re,subprocess
from remote import run
root=Path(__file__).resolve().parents[2]
grant=json.loads((root/'build/recovery/owner-grant-241.json').read_text())
backup=json.loads((root/'build/recovery/backup-owner-totp-241.json').read_text())
assert grant['result']=='issued' and grant['user_id']=='df3f392f-36e7-4fe7-bd4b-a92eb399e035'
script=r'''
set -eu
test "$(hostname -s)" = vmi2995128
sudo -n python3 - <<'PY'
from pathlib import Path
import json,subprocess,hashlib,datetime
grant=GRANT
backup=BACKUP
token_path=Path(grant['privateGrantPath'])
assert token_path.parent.parent==Path('/opt/netplus') and token_path.name=='grant.txt' and token_path.parent.name.startswith('manager-recovery-private-241-')
manifest=Path(backup['backup_directory'])/'manifest.json'
assert manifest.parent.parent==Path('/opt/netplus/native-private')
assert hashlib.file_digest(manifest.open('rb'),'sha256').hexdigest()==backup['manifest_sha256']
evidence=json.loads(manifest.read_text())
assert evidence['restore']=='pass' and evidence['production_writes'] is False
assert 0<=(datetime.datetime.now(datetime.timezone.utc)-datetime.datetime.strptime(evidence['utc'],'%Y%m%dT%H%M%SZ').replace(tzinfo=datetime.timezone.utc)).total_seconds()<3600
digest=hashlib.sha256(token_path.read_bytes().strip()).hexdigest()
user=grant['user_id']
sql="""BEGIN; SET LOCAL statement_timeout='5s'; SET LOCAL lock_timeout='3s';
WITH expired AS (
 UPDATE jahannet_native.manager_code_grants SET expires_at=least(expires_at,now())
 WHERE token_hash='"""+digest+"' AND user_id='"+user+"""' AND used_at IS NULL AND expires_at>now() RETURNING user_id
), logged AS (
 INSERT INTO jahannet_native.manager_code_audit(user_id,event)
 SELECT user_id,'operator_grant_revoked_owner_request' FROM expired RETURNING user_id
)
SELECT json_build_object('unusedGrantExpired',EXISTS(SELECT 1 FROM expired),'auditRecorded',EXISTS(SELECT 1 FROM logged));
COMMIT;
BEGIN READ ONLY;
SELECT json_build_object('grantUsable',EXISTS(SELECT 1 FROM jahannet_native.manager_code_grants WHERE token_hash='"""+digest+"' AND user_id='"+user+"""' AND used_at IS NULL AND expires_at>now()),
'verifiedTotpFactors',(SELECT count(*) FROM auth.mfa_factors WHERE user_id='"""+user+"""' AND factor_type='totp' AND status='verified'),
'pendingCandidates',(SELECT count(*) FROM auth.mfa_factors WHERE user_id='"""+user+"""' AND factor_type='totp' AND status='unverified'));
COMMIT;"""
p=subprocess.run(['sudo','-n','-u','postgres','psql','-XqAt','-v','ON_ERROR_STOP=1','-d','jahannet_initial_20261211_153243'],input=sql,text=True,capture_output=True)
assert p.returncode==0,'Scoped grant expiration failed'
lines=[json.loads(line) for line in p.stdout.splitlines() if line.startswith('{')]
assert len(lines)==2 and lines[1]['grantUsable'] is False
print(json.dumps({'result':'stopped','scope':'only-issued-unused-owner-recovery-grant','grantExpiration':lines[0],'state':lines[1],'passwordsChanged':False,'factorsRemoved':False,'filesDeleted':False,'serverRestarted':False,'utc':datetime.datetime.now(datetime.timezone.utc).isoformat()}))
PY
'''
for key,value in {'GRANT':grant,'BACKUP':backup}.items():script=re.sub(r'\b'+key+r'\b',lambda m:repr(value),script)
try:r=run(script,capture=True,timeout=60)
except subprocess.CalledProcessError:
 raise SystemExit('Scoped TOTP stop did not complete; no secrets printed')
(root/'build/recovery/owner-totp-stopped-241.json').write_bytes(r.stdout)
print(r.stdout.decode().strip())
