"""Scan tracked and intended new public source; never print a matched value."""
from pathlib import Path
import subprocess,re,json
root=Path(__file__).resolve().parents[1]
names=set(subprocess.check_output(['git','ls-files','-m','-o','--exclude-standard'],cwd=root,text=True).splitlines())
patterns=[rb'-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----',rb'\bgithub_pat_[A-Za-z0-9_]{30,}',rb'\bgh[pousr]_[A-Za-z0-9]{25,}',rb'postgres(?:ql)?://[^/\s:]+:[^@\s]+@',rb'\bsb_secret_[A-Za-z0-9_-]{20,}']
text_ext={'.kt','.kts','.mjs','.js','.py','.sh','.sql','.json','.md','.html','.css','.yml','.yaml','.xml','.properties'}
blocked=[]
for name in sorted(names):
 p=root/name
 if not p.is_file():continue
 if p.name=='.env' or p.suffix.lower() in {'.p12','.jks','.keystore','.pem','.key','.dump','.db','.apk'}:blocked.append(name);continue
 if p.suffix.lower() in text_ext and any(re.search(x,p.read_bytes()) for x in patterns):blocked.append(name)
result={'checkedFiles':len(names),'blockedPaths':blocked,'secretValuesPrinted':False}
print(json.dumps(result))
if blocked:raise SystemExit(1)
