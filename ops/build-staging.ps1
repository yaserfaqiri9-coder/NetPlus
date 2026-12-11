param(
    [string]$JavaHome = (Join-Path $env:USERPROFILE '.netplus-private\jdk21\jdk-21.0.13.1+2'),
    [string]$AndroidSdk = 'C:\android',
    [string]$DebugKeystore = (Join-Path $env:USERPROFILE '.android\debug.keystore'),
    [int]$VersionCode = 7,
    [string]$VersionName = '1.2.1'
)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
if (-not (Test-Path -LiteralPath (Join-Path $JavaHome 'bin\java.exe'))) { throw 'Java executable was not found.' }
if (-not (Test-Path -LiteralPath $AndroidSdk)) { throw 'Android SDK was not found.' }
if (-not (Test-Path -LiteralPath $DebugKeystore)) { throw 'Provide a local debug keystore outside the source tree.' }
if ($VersionCode -le 6) { throw 'Use an explicit version code greater than the 1.2.0 baseline (6).' }
$robolectricCache = Join-Path $projectRoot 'build\robolectric-maven'
if ($robolectricCache.Contains(' ')) { throw 'Provide a workspace path without spaces for the Robolectric native runtime cache.' }
# Robolectric API 36 treats an encoded Windows user-profile path as a literal
# filesystem path. Reuse existing public artifacts in a path without spaces.
$existingArtifacts = Join-Path $env:USERPROFILE '.m2\repository\org\robolectric\android-all-instrumented'
$cacheNamespace = Join-Path $robolectricCache 'org\robolectric'
New-Item -ItemType Directory -Force -Path $cacheNamespace | Out-Null
if (Test-Path -LiteralPath $existingArtifacts) {
    Copy-Item -LiteralPath $existingArtifacts -Destination $cacheNamespace -Recurse -Force
}
$values = @{
    JAVA_HOME = $JavaHome
    ANDROID_HOME = $AndroidSdk
    ARIANAGAME_STAGING_BUILD = 'true'
    ARIANAGAME_VERSION_CODE = [string]$VersionCode
    ARIANAGAME_VERSION_NAME = $VersionName
    NETPLUS_DEBUG_KEYSTORE_PATH = $DebugKeystore
    JAVA_TOOL_OPTIONS = "-Dmaven.repo.local=$($robolectricCache.Replace('\','/')) -Drobolectric.dependency.repo.url=https://repo.maven.apache.org/maven2"
}
$previous = @{}
foreach ($key in $values.Keys) {
    $previous[$key] = [Environment]::GetEnvironmentVariable($key, 'Process')
    [Environment]::SetEnvironmentVariable($key, $values[$key], 'Process')
}
Push-Location $projectRoot
try {
    & .\gradlew.bat --no-daemon --max-workers=2 :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest
    if ($LASTEXITCODE -ne 0) { throw 'Staging validation failed; no handoff APK prepared.' }
    $destination = Join-Path $projectRoot 'app\build\distribution'
    New-Item -ItemType Directory -Force -Path $destination | Out-Null
    Copy-Item -LiteralPath (Join-Path $projectRoot 'app\build\outputs\apk\debug\app-debug.apk') -Destination (Join-Path $destination "NetPlus-$VersionName-staging.apk")
} finally {
    Pop-Location
    foreach ($key in $previous.Keys) { [Environment]::SetEnvironmentVariable($key, $previous[$key], 'Process') }
}
