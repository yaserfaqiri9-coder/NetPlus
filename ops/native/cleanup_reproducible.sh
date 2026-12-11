set -eu
[ "$(hostname)" = vmi2995128 ]
sudo -n python3 - <<'PY'
from pathlib import Path
import hashlib,json
deleted=[];freed=0
for base in [Path('/opt/netplus/tools'),Path('/home/codexdeploy/netplus-compact-20261209')]:
 cache=base/'__pycache__'
 if not cache.is_dir() or cache.is_symlink():continue
 for p in cache.glob('*.pyc'):
  source=base/(p.name.split('.cpython-')[0]+'.py')
  if p.is_symlink() or not p.is_file() or not source.is_file() or source.is_symlink():continue
  assert p.resolve().is_relative_to(base.resolve())
  n=p.stat().st_size;p.unlink();freed+=n;deleted.append(str(p))
# Transfer archive contains only reproducible application code; deployed files remain.
p=Path('/home/codexdeploy/jahannet-backend.tar.gz')
if p.is_file() and not p.is_symlink() and Path('/opt/netplus/production/backend/src/server.mjs').is_file():
 import tarfile
 with tarfile.open(p) as archive:
  members=[m for m in archive.getmembers() if m.isfile()]
  assert all(not m.name.startswith('/') and '..' not in Path(m.name).parts for m in members)
  for m in members:
   target=Path('/opt/netplus/production')/m.name
   assert target.is_file() and hashlib.sha256(archive.extractfile(m).read()).digest()==hashlib.file_digest(target.open('rb'),'sha256').digest()
 n=p.stat().st_size;p.unlink();freed+=n;deleted.append(str(p))
result={'removed_reproducible_files':len(deleted),'bytes_freed':freed,'paths':deleted,'backup_or_database_deleted':False}
Path('/opt/netplus/native-private/reproducible-cleanup.json').write_text(json.dumps(result,indent=2))
print(json.dumps({k:v for k,v in result.items() if k!='paths'}))
PY
