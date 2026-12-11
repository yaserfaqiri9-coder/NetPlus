from pathlib import Path,PurePosixPath
import sys,json,urllib.request,urllib.parse,hashlib,zipfile
payload=json.loads(sys.stdin.readline())
url=urllib.parse.urlsplit(payload['url'])
assert url.scheme=='https' and url.hostname.endswith('.oaiusercontent.com') and url.username is None
dest=Path(__file__).resolve().parents[2]/'delivery/jahannet-v11-private'
dest.mkdir(parents=True,exist_ok=True)
archive=dest/'JahanNet-native-private-v11.zip'
assert not archive.exists(),'Existing artifact must be inspected, never silently overwritten'
urllib.request.urlretrieve(payload['url'],archive)
assert hashlib.file_digest(archive.open('rb'),'sha256').hexdigest()=='db3dc110e2afd28597f79e90a8ec6ebff21006c9bda27e1fcd871707ea8dad21'
with zipfile.ZipFile(archive) as z:
 assert z.testzip() is None
 for info in z.infolist():
  p=PurePosixPath(info.filename)
  assert not p.is_absolute() and '..' not in p.parts and '\\' not in info.filename
  assert p.name in ['JahanNet-2.1.0-private-prelaunch-signed.apk','SHA256SUMS','certificate.txt']
  assert (dest/Path(*p.parts)).resolve().is_relative_to(dest.resolve())
 z.extractall(dest)
for line in (dest/'SHA256SUMS').read_text().splitlines():
 expected,name=line.split(maxsplit=1);p=dest/name.lstrip('*')
 assert p.resolve().is_relative_to(dest.resolve()) and hashlib.file_digest(p.open('rb'),'sha256').hexdigest()==expected
apk=dest/'JahanNet-2.1.0-private-prelaunch-signed.apk'
print(json.dumps({'signed_private_apk':str(apk),'bytes':apk.stat().st_size,'sha256':hashlib.file_digest(apk.open('rb'),'sha256').hexdigest()}))
