"""Carry forward the owner's newer private-v9 catalog and non-demo safeguards."""
from pathlib import Path
root=Path(__file__).resolve().parents[2]
p=root/'app/src/main/java/com/example/data/local/DemoSeedData.kt'
out=root/'app/src/offline/java/com/example/data/local/DemoSeedData.kt'
if p.exists():out.parent.mkdir(parents=True,exist_ok=True);p.rename(out)
p=root/'app/src/main/java/com/example/data/repository/ArianaRepository.kt';s=p.read_text(encoding='utf-8')
s=s.replace('deviceOnline && !local.simulatedOffline','deviceOnline && (!com.example.BuildConfig.DEBUG || !local.simulatedOffline)')
s=s.replace('DemoSeedData.','LocalAccounts.')
s=s.replace('if (role == UserRole.ADMIN) "admin_novatech" else "user_ali_ahmad"','LocalAccounts.accountId(role)')
p.write_text(s,encoding='utf-8')
p=root/'app/src/main/java/com/example/ui/screens/AuthScreens.kt';s=p.read_text(encoding='utf-8').replace('if (backendMode == BackendMode.LocalSandbox) {','if (com.example.BuildConfig.DEBUG && backendMode == BackendMode.LocalSandbox) {');p.write_text(s,encoding='utf-8')
p=root/'app/src/main/java/com/example/ui/screens/ProfileAndSupportScreens.kt';s=p.read_text(encoding='utf-8').replace('// Environment & QA Offline Toggle Card\n        Surface(', '// Environment & QA Offline Toggle Card\n        if (com.example.BuildConfig.DEBUG) Surface(');p.write_text(s,encoding='utf-8')
p=root/'app/build.gradle.kts';s=p.read_text(encoding='utf-8')
if 'kotlin.directories += "src/commercial/java"' not in s:
 s=s.replace('  signingConfigs {','''  sourceSets {
    getByName("debug").kotlin.directories += "src/offline/java"
    getByName("release").kotlin.directories += "src/commercial/java"
    maybeCreate("prelaunch").kotlin.directories += "src/commercial/java"
  }

  signingConfigs {''',1)
p.write_text(s,encoding='utf-8')
print('Private-v9 safeguards preserved; next Android versionCode is 10')
