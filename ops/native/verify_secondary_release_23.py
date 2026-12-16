"""Read-only exact-artifact and CI verification; never retrieve signing material."""
from pathlib import Path
import hashlib,json,os,re,subprocess,datetime

ROOT=Path(__file__).resolve().parents[2]
APK=ROOT/'delivery/official-release-2.4.1-v23/JahanNet-2.4.1-v23.apk'
HASH='2fb82d67590e1332e443727475d139b24cea2d77ffed3c0a7a6b9d2a6d903cd2'
CERT='4e04b6a20893d9ed7c2e0cf2ccca4cacd4e4c66ea1f6869dbcfc6104bc792847'
PKG='com.aistudio.arianagame.k7m2px'
RUN=49596754878
HEAD='911945f2b66a142d9b43e2b8acd17ecd3b8a68e1'
ENV=dict(os.environ,JAVA_HOME='C:/Program Files/Android/Android Studio/jbr')

def command(args):
    return subprocess.check_output(args,cwd=ROOT,env=ENV,text=True,encoding='utf-8',errors='replace',timeout=120)

def verify():
    assert APK.is_file() and hashlib.file_digest(APK.open('rb'),'sha256').hexdigest()==HASH
    assert (APK.parent/'SHA256SUMS').read_text().strip()==HASH+'  '+APK.name
    base='repos/alijoo00110011/netplus-release/'
    run=json.loads(command(['gh','api',base+f'actions/runs/{RUN}']))
    jobs=json.loads(command(['gh','api',base+f'actions/runs/{RUN}/jobs']))['jobs']
    assert run['conclusion']=='success' and run['head_sha']==HEAD
    assert run['head_branch']=='codex/jahannet-2.4.1-v23-20261215'
    assert all(next(j for j in jobs if j['name']==n)['conclusion']=='success' for n in ('signed-apk','upgrade-acceptance'))
    log=command(['gh','run','view',str(RUN),'-R','alijoo00110011/netplus-release','--log'])
    assert HASH+'  /home/runner/work/_temp/new/'+APK.name in log
    signature=command(['C:/android/build-tools/36.0.0/apksigner.bat','verify','--print-certs',str(APK)])
    assert 'Signer #1 certificate SHA-256 digest: '+CERT in signature
    manifest=command(['C:/android/build-tools/36.0.0/aapt.exe','dump','badging',str(APK)])
    assert f"package: name='{PKG}' versionCode='23' versionName='2.4.1'" in manifest
    assert 'application-debuggable' not in manifest
    command(['C:/android/build-tools/36.0.0/zipalign.exe','-c','-P','16','4',str(APK)])
    result={'result':'pass','utc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'versionCode':23,'versionName':'2.4.1','package':PKG,'apkSha256':HASH,'bytes':APK.stat().st_size,'signingCertificateSha256':CERT,'ciRun':RUN,'ciHead':HEAD,'signedJob':'success','isolatedExactArtifactUpgrade':'success','isolatedOldCode':22,'isolatedNewCode':23,'isolatedUidFirstInstallAndPrivateMarkerRetained':True,'debuggable':False,'zipAligned':True,'signingKeysRetrieved':False}
    (ROOT/'build/recovery/official-secondary23-verification.json').write_text(json.dumps(result,indent=2))
    return result

if __name__=='__main__':print(json.dumps(verify()))
