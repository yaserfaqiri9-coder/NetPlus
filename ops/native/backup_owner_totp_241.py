"""Fresh JahanNet-only recovery backup; retain the private restore database, delete nothing."""
from pathlib import Path
import ast,json,subprocess
from remote import run
source=Path(__file__).with_name('backup_verify_241.py').read_text(encoding='utf-8-sig')
tree=ast.parse(source)
script=next(ast.literal_eval(n.value) for n in tree.body if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='script' for t in n.targets))
assert "dest=Path('/opt/netplus/native-private')/('before-241-'+stamp)" in script
script=script.replace("dest=Path('/opt/netplus/native-private')/('before-241-'+stamp)","dest=Path('/opt/netplus/native-private')/('before-manager-recovery-241-'+stamp)")
original=" if created:\n  cmd(['sudo','-n','-u','postgres','dropdb',restore])"
assert original in script
script=script.replace(original," # This dedicated JahanNet restore is deliberately retained; no DROP or file cleanup.\n if created:\n  pg('postgres',f'ALTER DATABASE \"{restore}\" CONNECTION LIMIT 0;')")
script=script.replace("'restore_deleted':True","'restore_deleted':False,'restore_retained':True,'restore_database':restore")
script=script.replace("'restore_deleted':created","'restore_deleted':False,'restore_retained':created,'restore_database':restore if created else None")
assert 'dropdb' not in script and 'DROP DATABASE' not in script
try:r=run(script,capture=True,timeout=600)
except subprocess.CalledProcessError as e:
 print((e.stderr or b'').decode(errors='replace')[-1000:]);raise SystemExit(e.returncode)
value=json.loads(r.stdout)
out=Path(__file__).resolve().parents[2]/'build/recovery/backup-owner-totp-241.json'
assert not out.exists(),'Preserve previous recovery evidence'
out.write_text(json.dumps(value,indent=2))
assert value['result']=='pass' and value['production_writes'] is False
print(json.dumps(value))
