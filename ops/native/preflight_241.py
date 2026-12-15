"""Read-only active-target verification. Prints only aggregate health and code metadata."""
from remote import run
script=r'''
set -eu
[ "$(hostname)" = vmi2995128 ]
sudo -n python3 - <<'PY'
from pathlib import Path
import subprocess,json,urllib.parse,hashlib
def cmd(args,**kw):
 p=subprocess.run(args,stdout=subprocess.PIPE,stderr=subprocess.PIPE,**kw)
 if p.returncode:raise RuntimeError('target inspection failed')
 return p.stdout
unit=cmd(['systemctl','cat','jahannet-api.service'],text=True)
work=cmd(['systemctl','show','-p','WorkingDirectory','--value','jahannet-api.service'],text=True).strip()
root=Path(work).resolve()
assert str(root).startswith('/opt/netplus/') and (root/'src/server.mjs').is_file()
targets=[]
for entry in unit.splitlines():
 if entry.startswith('EnvironmentFile='):
  for line in Path(entry.partition('=')[2].strip().lstrip('-')).read_text().splitlines():
   if line.startswith('DATABASE_URL='):
    u=urllib.parse.urlsplit(line.partition('=')[2].strip().strip('"'));targets.append((u.hostname,u.path.lstrip('/')))
db='jahannet_initial_20261211_153243'
assert targets==[('127.0.0.1',db)],'Active database mapping differs; stop'
def pg(sql):
 return cmd(['sudo','-n','-u','postgres','psql','-XqAt','-v','ON_ERROR_STOP=1','-d',db],input="BEGIN READ ONLY; SET LOCAL statement_timeout='5s';"+sql+";COMMIT;",text=True).strip()
security=json.loads(pg("""SELECT json_build_object(
 'strict_mfa',pg_get_functiondef('arianagame_private.has_manager_auth_methods(jsonb)'::regprocedure) NOT LIKE '%aal1%',
 'verified_totp',(SELECT count(*) FROM auth.mfa_factors WHERE status='verified' AND factor_type='totp'),
 'legacy_passkeys',(SELECT count(*) FROM jahannet_native.manager_passkeys),
 'live_aal2',(SELECT count(*) FROM auth.sessions s JOIN jahannet_native.sessions n ON n.id=s.id WHERE s.not_after>now() AND n.aal='aal2'),
 'manager_code_schema',to_regclass('jahannet_native.manager_code_grants') IS NOT NULL,
 'profiles_index',to_regclass('public.profiles_recent_page') IS NOT NULL)"""))
assert security['strict_mfa']
summary=json.loads(pg("SELECT json_build_object('wallets',(SELECT count(*) FROM public.wallets),'ledger',(SELECT count(*) FROM public.ledger_transactions),'orders',(SELECT count(*) FROM public.orders))"))
files={p.name:hashlib.sha256(p.read_bytes().replace(b'\r\n',b'\n')).hexdigest() for p in sorted((root/'src').glob('*.mjs'))}
health=json.loads(cmd(['curl','-fsS','--max-time','5','http://127.0.0.1:18185/health'],text=True))
print(json.dumps({'host':'vmi2995128','active_backend':str(root),'database_mapping_verified':True,'database':db,'security':security,'counts':summary,'health':health,'source_hashes':files,'production_writes':False}))
PY
'''
run(script,timeout=60)
