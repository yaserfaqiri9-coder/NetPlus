"""Upgrade only the known owner handset, preserving installation and app data."""
from pathlib import Path
import hashlib,json,os,re,subprocess,datetime

ROOT=Path(__file__).resolve().parents[2]
SERIAL='R9JNC07XWYJ'
PKG='com.aistudio.arianagame.k7m2px'
HASH='2fb82d67590e1332e443727475d139b24cea2d77ffed3c0a7a6b9d2a6d903cd2'
CERT='4e04b6a20893d9ed7c2e0cf2ccca4cacd4e4c66ea1f6869dbcfc6104bc792847'
APK=ROOT/'delivery/official-release-2.4.1-v23/JahanNet-2.4.1-v23.apk'
ENV=dict(os.environ,JAVA_HOME='C:/Program Files/Android/Android Studio/jbr')

def command(args,timeout=120):
    return subprocess.check_output(args,env=ENV,text=True,encoding='utf-8',errors='replace',timeout=timeout).strip()

def adb(*args):return command(['C:/android/platform-tools/adb.exe','-s',SERIAL,*args])

def identity():
    raw=adb('shell','dumpsys','package',PKG)
    patterns={'uid':r'^\s*userId=(\d+)','firstInstallTime':r'^\s*firstInstallTime=(.+)$','versionCode':r'\bversionCode=(\d+)','versionName':r'^\s*versionName=(.+)$'}
    return {k:re.search(p,raw,re.M).group(1).strip() for k,p in patterns.items()}

if __name__=='__main__':
    assert hashlib.file_digest(APK.open('rb'),'sha256').hexdigest()==HASH
    verified=json.loads((ROOT/'build/recovery/official-secondary23-verification.json').read_text())
    assert verified['result']=='pass' and verified['apkSha256']==HASH
    assert adb('get-state')=='device','Connect and authorize the known owner handset'
    before_path=ROOT/'build/recovery/device-before-secondary23.json'
    current=identity()
    assert current['uid']=='10288' and current['versionCode'] in ('22','23'),'Unexpected installation; inspect without modifying'
    if before_path.exists():before=json.loads(before_path.read_text(encoding='utf-8'))
    else:
        assert current['versionCode']=='22','Missing original upgrade evidence; inspect before proceeding'
        before=current
        with before_path.open('x',encoding='utf-8') as f:json.dump(before,f,ensure_ascii=False,indent=2)
    for k in ('uid','firstInstallTime'):assert current[k]==before[k]
    paths=adb('shell','pm','path',PKG).splitlines()
    assert len(paths)==1 and paths[0].startswith('package:')
    installed=ROOT/'build/recovery'/('device-code-'+current['versionCode']+'-secondary23.apk')
    if not installed.exists():adb('pull',paths[0][8:],str(installed))
    sign=command(['C:/android/build-tools/36.0.0/apksigner.bat','verify','--print-certs',str(installed)])
    assert 'Signer #1 certificate SHA-256 digest: '+CERT in sign
    if current['versionCode']=='22':
        assert hashlib.file_digest(installed.open('rb'),'sha256').hexdigest()=='fab327e842fc1987218dd5bdd028a12a35a8dd9db7a371c9b5d33d9de9828e75'
        assert 'Success' in adb('install','-r',str(APK))
    else:assert hashlib.file_digest(installed.open('rb'),'sha256').hexdigest()==HASH
    after=identity()
    assert after['versionCode']=='23' and after['versionName']=='2.4.1'
    assert all(after[k]==before[k] for k in ('uid','firstInstallTime'))
    launch=adb('shell','am','start','-W','-n',PKG+'/com.example.MainActivity')
    assert 'Status: ok' in launch
    assert adb('shell','pidof',PKG)
    result={'result':'pass','utc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'package':PKG,'before':before,'after':after,'sameUid':True,'sameFirstInstallTime':True,'matchingPermanentSigner':True,'apkSha256':HASH,'launch':'ok','uninstallOrClearData':False,'customerDataContentsRead':False,'installMode':'adb install -r' if current['versionCode']=='22' else 'already-upgraded-exact-artifact'}
    (ROOT/'build/recovery/device-upgrade-secondary23.json').write_text(json.dumps(result,ensure_ascii=False,indent=2),encoding='utf-8')
    with (ROOT/'PROJECT-CHECKPOINT.md').open('a',encoding='utf-8') as f:f.write('\n## Handset code23 upgrade verified\n\n- Exact official APK '+HASH+'; original UID and first-install timestamp retained; launch passed. No uninstall, clear-data or customer-data read. Evidence: device-upgrade-secondary23.json. Next: fresh verified backup and guarded public APK publication; do not repeat upgrade.\n')
    print(json.dumps(result,ensure_ascii=True))
