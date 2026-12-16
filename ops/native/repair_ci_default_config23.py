"""Complete the exact CI source input with its tracked public defaults; retain prior input."""
from pathlib import Path
import subprocess,base64,json,hashlib,zipfile,datetime,shutil
root=Path(__file__).resolve().parents[2];work=root/'build/release23-private'
repo='alijoo00110011/netplus-release';branch='codex/jahannet-2.4.1-v23-20261215'
archive=work/'android-source.zip';old=work/'android-source-before-env-example.zip'
assert not old.exists(),'Inspect retained correction state before retry'
shutil.copy2(archive,old)
with zipfile.ZipFile(old) as z:entries={i.filename:z.read(i) for i in z.infolist()}
assert '.env' not in entries and '.env.example' not in entries
entries['.env.example']=subprocess.check_output(['git','show','9610ddb7ace71b24a1c7eefbfa0a76ce2777f78a:.env.example'],cwd=root)
assert b'YOUR_API_URL' in entries['.env.example'] and b'password' not in entries['.env.example'].lower()
with zipfile.ZipFile(archive,'w',zipfile.ZIP_DEFLATED,compresslevel=6) as z:
 for name,data in entries.items():z.writestr(name,data)
old_hash='f6489cea90988f96d4fe3704ed24cffd553bb9c9028d95a278b3cb8effd49fd3'
new_hash=hashlib.sha256(archive.read_bytes()).hexdigest()
evidence=work/'release-evidence.properties';text=evidence.read_text();assert old_hash in text
evidence.write_bytes(text.replace(old_hash,new_hash).encode('ascii'))
data=evidence.read_bytes();evidence_blob=hashlib.sha1(b'blob '+str(len(data)).encode()+b'\0'+data).hexdigest()
wf=work/'jahannet-official-v23.yml';text=wf.read_text();assert old_hash in text and 'edb76c0d07d0b489247844af70a3222177755268' in text
wf.write_bytes(text.replace(old_hash,new_hash).replace('edb76c0d07d0b489247844af70a3222177755268',evidence_blob).encode())
count=0
def api(method,path,payload=None):
 global count
 args=['gh','api','--method',method,'repos/'+repo+'/'+path]
 if payload is not None:
  count+=1;p=work/('default-config-fix-request-'+str(count)+'.json');p.write_text(json.dumps(payload));args+=['--input',str(p)]
 return json.loads(subprocess.check_output(args,text=True))
base=api('GET','git/ref/heads/'+branch)['object']['sha']
tree=api('GET','git/commits/'+base)['tree']['sha'];changes=[]
for name,p in [('android-source.zip',archive),('release-evidence.properties',evidence),('.github/workflows/jahannet-official-v23.yml',wf)]:
 blob=api('POST','git/blobs',{'content':base64.b64encode(p.read_bytes()).decode(),'encoding':'base64'})['sha']
 changes.append({'path':name,'mode':'100644','type':'blob','sha':blob})
tree=api('POST','git/trees',{'base_tree':tree,'tree':changes})['sha']
commit=api('POST','git/commits',{'message':'Include tracked public client defaults in reviewed Android source input','tree':tree,'parents':[base]})['sha']
state={'utc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'priorRun':49595531025,'sourceArchiveSha256':new_hash,'evidenceBlob':evidence_blob,'commit':commit,'change':'tracked public .env.example added; Android implementation unchanged','priorSignedArtifactProduced':False}
(work/'default-config-fix-prepared.json').write_text(json.dumps(state,indent=2))
api('PATCH','git/refs/heads/'+branch,{'sha':commit,'force':False})
(work/'ci-default-config-fix.json').write_text(json.dumps(state,indent=2));print(json.dumps(state))
