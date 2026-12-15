"""Fresh JahanNet-only backup/restore for policy v2; preserve prior evidence and restores."""
from pathlib import Path
import ast, datetime, json, subprocess, sys
from remote import run

root = Path(__file__).resolve().parents[2]
stamp = datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%dT%H%M%SZ')
out = root / 'build/recovery' / ('backup-secondary23-' + stamp + '.json')
assert not out.exists(), 'Inspect the existing receipt before repeating'
source = Path(__file__).with_name('backup_verify_241.py').read_text(encoding='utf-8-sig')
tree = ast.parse(source)
script = next(ast.literal_eval(n.value) for n in tree.body if isinstance(n, ast.Assign)
              and any(isinstance(t, ast.Name) and t.id == 'script' for t in n.targets))
old = "dest=Path('/opt/netplus/native-private')/('before-241-'+stamp)"
assert old in script
script = script.replace(old, "dest=Path('/opt/netplus/native-private')/('before-secondary23-'+stamp)")
old = " if created:\n  cmd(['sudo','-n','-u','postgres','dropdb',restore])"
assert old in script
script = script.replace(old, " if created:\n  pg('postgres',f'ALTER DATABASE \"{restore}\" CONNECTION LIMIT 0;')")
script = script.replace("'restore_deleted':True", "'restore_deleted':False,'restore_retained':True,'restore_database':restore")
script = script.replace("'restore_deleted':created", "'restore_deleted':False,'restore_retained':created,'restore_database':restore if created else None")
script = script.replace('"$(hostname)"', '"$(hostname -s)"')
assert 'dropdb' not in script and 'DROP DATABASE' not in script
try:
    result = run(script, capture=True, timeout=600)
except subprocess.CalledProcessError as error:
    raise SystemExit('Scoped backup failed; inspect private server evidence without printing secrets') from None
value = json.loads(result.stdout)
out.write_text(json.dumps(value, indent=2), encoding='utf-8')
assert value['result'] == 'pass' and value['production_writes'] is False
assert value['restore_retained'] and value['tables_verified'] >= 86
(root / 'build/recovery/backup-secondary23-latest.json').write_text(
    json.dumps({'receipt': out.name, **value}, indent=2), encoding='utf-8')
print(json.dumps(value))
