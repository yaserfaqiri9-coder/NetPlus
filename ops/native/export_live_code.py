"""Copy only scanned application source for local diff; never environment or data files."""
from pathlib import Path
import sys,tarfile,io,json,hashlib
from remote import run
script=r"""
sudo -n python3 - <<'PY'
from pathlib import Path
import io,tarfile,re,sys
root=Path('/opt/netplus/production/backend')
files=[*sorted((root/'src').glob('*.mjs')),root/'package.json',root/'package-lock.json']
patterns=[r'-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----',r'\bgh[pousr]_[A-Za-z0-9]{25,}',r'\bgithub_pat_[A-Za-z0-9_]{30,}',r'\bsb_secret_[A-Za-z0-9_-]{20,}',r'postgres(?:ql)?://[^/\s:]+:[^@\s]+@']
for p in files:
 text=p.read_text()
 if any(re.search(pattern,text) for pattern in patterns):raise SystemExit('Possible secret pattern; source export stopped')
out=io.BytesIO()
with tarfile.open(fileobj=out,mode='w:gz') as tar:
 for p in files:tar.add(p,arcname=p.relative_to(root).as_posix(),recursive=False)
sys.stdout.buffer.write(out.getvalue())
PY
"""
result=run(script,capture=True,timeout=60)
dest=Path(__file__).resolve().parents[2]/'build/safety/live-backend-baseline'
dest.mkdir(exist_ok=True,parents=True)
with tarfile.open(fileobj=io.BytesIO(result.stdout)) as tar:
 for entry in tar.getmembers():
  assert entry.name in ('package.json','package-lock.json') or (entry.name.startswith('src/') and entry.name.endswith('.mjs') and '..' not in entry.name)
 tar.extractall(dest,filter='data')
print(json.dumps({'exported_source_directory':str(dest),'configuration_or_customer_data':False,'files':len(list(dest.rglob('*.mjs')))}))
