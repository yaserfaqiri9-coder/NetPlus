"""Read-only validation of independently placed owner proof. Never creates proof or grants."""
from pathlib import Path
import datetime, json, re, subprocess
from remote import run

root = Path(__file__).resolve().parents[2]
challenge = json.loads((root / 'build/recovery/owner-secondary23-challenge.json').read_text())
provider_path = root / 'build/recovery/provider-secondary23-latest.json'
provider = json.loads(provider_path.read_text()) if provider_path.exists() else None
assert challenge['scope'] == 'manager-secondary-enrollment-only'
assert challenge['method'] == 'dual-static-password-v2'
assert challenge['user_id'] == 'df3f392f-36e7-4fe7-bd4b-a92eb399e035'
script = r'''
set -eu
test "$(hostname -s)" = vmi2995128
sudo -n python3 - <<'PY'
from pathlib import Path
import datetime, hashlib, json, os, re, stat
c=CHALLENGE
provider=PROVIDER
now=datetime.datetime.now(datetime.timezone.utc)
issued=datetime.datetime.fromisoformat(c['issued_at'])
expires=datetime.datetime.fromisoformat(c['expires_at'])
p=Path(c['proof_path'])
assert p.parent==Path('/opt/netplus/native-private')
assert re.fullmatch(r'owner-proof-secondary23-[0-9a-f]{24}\.txt',p.name)
if provider is not None:
 assert provider['result']=='verified' and provider['user_id']==c['user_id']
 assert provider['scope']==c['scope'] and provider['method']==c['method']
 assert provider['channel']=='owner-interactive-authenticated-contabo-panel'
 assert provider['targetIp']=='157.173.109.255' and provider['targetHost']=='vmi2995128'
 assert provider['readOnly'] is True and provider['credentialsCaptured'] is False and provider['serverSettingsChanged'] is False
 facts=provider['facts'];response=facts['response']
 assert facts['origin'] in ('https://my.contabo.com','https://new.contabo.com')
 assert facts['trustedOrigin'] and facts['secureContext'] and not facts['loginFormVisible'] and not facts['captchaVisible']
 assert facts['targetIpVisible'] and facts['targetHostVisible']
 assert response['observed'] and response['status']==200 and response['trustedOrigin'] and response['targetIp'] and response['targetHost']
 verified=datetime.datetime.fromisoformat(provider['verified_at'].replace('Z','+00:00'))
 if not 0<=(now-verified).total_seconds()<600:
  print(json.dumps({'result':'pending','reason':'fresh_provider_review_required','productionWrites':False}))
 else:
  print(json.dumps({'result':'verified','method':c['method'],'scope':c['scope'],
   'channel':provider['channel'],'proof_sha256':hashlib.sha256(json.dumps(provider,sort_keys=True).encode()).hexdigest(),
   'verified_at':verified.isoformat(),'productionWrites':False,'credentialsCaptured':False}))
elif not issued<=now<expires:
 print(json.dumps({'result':'pending','reason':'owner_challenge_expired','productionWrites':False}))
elif not p.exists():
 print(json.dumps({'result':'pending','reason':'independent_owner_proof_not_present','productionWrites':False}))
else:
 fd=os.open(p,os.O_RDONLY|os.O_NOFOLLOW)
 with os.fdopen(fd) as f:
  s=os.fstat(f.fileno())
  assert stat.S_ISREG(s.st_mode) and s.st_uid==0 and stat.S_IMODE(s.st_mode)==0o600
  assert issued.timestamp()<=s.st_mtime<=now.timestamp()
  value=f.read(512)
  assert value==c['challenge']+'\n'
 print(json.dumps({'result':'verified','method':'dual-static-password-v2','scope':c['scope'],
  'channel':'owner-authenticated-independent-ssh','proof_sha256':hashlib.sha256(value.encode()).hexdigest(),
  'verified_at':now.isoformat(),'productionWrites':False,'credentialsCaptured':False}))
PY
'''
script = re.sub(r'\bCHALLENGE\b', lambda _: repr(challenge), script)
script = re.sub(r'\bPROVIDER\b', lambda _: repr(provider), script)
try:
    result = run(script, capture=True, timeout=45)
except subprocess.CalledProcessError:
    raise SystemExit('Independent proof verification failed; no grant issued or secrets printed') from None
value = json.loads(result.stdout)
stamp = datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%dT%H%M%SZ')
out = root / 'build/recovery' / ('owner-secondary23-proof-' + stamp + '.json')
assert not out.exists()
out.write_text(json.dumps(value, indent=2), encoding='utf-8')
print(json.dumps(value))
