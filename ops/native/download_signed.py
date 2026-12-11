from pathlib import Path,PurePosixPath
import sys,json,urllib.request,urllib.parse,hashlib,zipfile
payload=json.loads(sys.stdin.readline())
url=urllib.parse.urlsplit(payload['url'])
assert url.scheme=='https' and url.hostname.endswith('.oaiusercontent.com') and url.username is None
dest=Path(__file__).resolve().parents[2]/'delivery/jahannet-v10-private'
dest.mkdir(parents=True,exist_ok=True)
archive=dest/'JahanNet-native-private-v10.zip'
assert not archive.exists(),'Existing artifact must be inspected, never silently overwritten'
urllib.request.urlretrieve(payload['url'],archive)
assert hashlib.file_digest(archive.open('rb'),'sha256').hexdigest()=='473e44e4eda7db9898dc50ea5ecbaa9ba13b457eedf42e3d1bc88f99c4e6fe2d'
with zipfile.ZipFile(archive) as z:
 assert z.testzip() is None
 for info in z.infolist():
  p=PurePosixPath(info.filename)
  assert not p.is_absolute() and '..' not in p.parts and '\\' not in info.filename
  assert p.name in ['JahanNet-2.0.0-private-prelaunch-signed.apk','SHA256SUMS','certificate.txt']
  assert (dest/Path(*p.parts)).resolve().is_relative_to(dest.resolve())
 z.extractall(dest)
for line in (dest/'SHA256SUMS').read_text().splitlines():
 expected,name=line.split(maxsplit=1);p=dest/name.lstrip('*')
 assert p.resolve().is_relative_to(dest.resolve()) and hashlib.file_digest(p.open('rb'),'sha256').hexdigest()==expected
apk=dest/'JahanNet-2.0.0-private-prelaunch-signed.apk'
print(json.dumps({'signed_private_apk':str(apk),'bytes':apk.stat().st_size,'sha256':hashlib.file_digest(apk.open('rb'),'sha256').hexdigest()}))
