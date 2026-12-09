param(
    [string]$SdkPath = "$env:LOCALAPPDATA/Android/Sdk",
    [string]$JdkPath = 'C:/Program Files/Android/Android Studio/jbr',
    [ValidateSet('arm64-v8a','x86_64')][string]$Abi = 'arm64-v8a',
    [switch]$Tests
)
$ErrorActionPreference = 'Stop'
$taskRoot = $PSScriptRoot
$taskVersionDoc=[xml][IO.File]::ReadAllText("$taskRoot/app/src/main/AndroidManifest.xml")
$taskVersion=$taskVersionDoc.manifest.GetAttribute('versionName','http://schemas.android.com/apk/res/android')
$taskIdentityVersion=[regex]::Match([IO.File]::ReadAllText("$taskRoot/app/src/main/java/app/aster/vpn/AppInfo.java"),'VERSION\s*=\s*"([^"]+)"').Groups[1].Value
if($taskIdentityVersion -ne $taskVersion){throw 'AppInfo/User-Agent version does not match AndroidManifest'}
$taskBuild = Join-Path $taskRoot "build/manual-$Abi"
$taskTools = Join-Path $SdkPath 'build-tools/36.1.0'
$taskAndroid = Join-Path $SdkPath 'platforms/android-36/android.jar'
foreach ($p in @($taskAndroid,"$taskTools/aapt2.exe","$JdkPath/bin/javac.exe")) { if (!(Test-Path -LiteralPath $p)) { throw "Missing build dependency: $p" } }
if (!(Test-Path -LiteralPath "$taskRoot/app/libs/libbox.aar") -or !(Test-Path -LiteralPath "$taskRoot/app/libs/zxing-core-3.5.3.jar")) { & "$taskRoot/bootstrap.ps1" }
if ($Abi -eq 'x86_64' -and (!(Test-Path -LiteralPath "$taskRoot/build/dependencies/xray-amd64/xray") -or ($Tests -and !(Test-Path -LiteralPath "$taskRoot/build/dependencies/mita-linux-amd64/mita")))) { & "$taskRoot/bootstrap.ps1" -IncludeTestBinaries }
New-Item -ItemType Directory -Force -Path $taskBuild,"$taskBuild/aar","$taskBuild/classes","$taskBuild/generated","$taskBuild/dex","$taskBuild/package/lib/$Abi" | Out-Null
$taskClassesPath=(Resolve-Path -LiteralPath "$taskBuild/classes").Path
$taskProjectPrefix=[IO.Path]::GetFullPath($taskRoot).TrimEnd('\','/')+[IO.Path]::DirectorySeparatorChar
if (!$taskClassesPath.StartsWith($taskProjectPrefix,[StringComparison]::OrdinalIgnoreCase) -or [IO.Path]::GetFileName($taskClassesPath) -ne 'classes') { throw 'Unexpected generated-class directory' }
Remove-Item -LiteralPath $taskClassesPath -Recurse -Force
New-Item -ItemType Directory -Path $taskClassesPath | Out-Null
function Invoke-Checked([string]$Program, [string[]]$Arguments) { & $Program @Arguments; if ($LASTEXITCODE -ne 0) { throw "$Program failed with code $LASTEXITCODE" } }
Push-Location "$taskBuild/aar"
try { Invoke-Checked "$JdkPath/bin/jar.exe" @('xf',"$taskRoot/app/libs/libbox.aar") } finally { Pop-Location }
$taskManifest = "$taskBuild/AndroidManifest.xml"
$taskXml = (Get-Content -LiteralPath "$taskRoot/app/src/main/AndroidManifest.xml" -Raw).Replace('<manifest ', '<manifest package="app.aster.vpn" ')
if ($Tests) {
    $taskXml = $taskXml.Replace('</manifest>', '<instrumentation android:name="app.aster.vpn.AppearanceReleaseTest" android:targetPackage="app.aster.vpn" android:label="Appearance settings and launcher" /></manifest>')
    $taskXml = $taskXml.Replace('</application>', '<provider android:name=".BackupTestProvider" android:authorities="app.aster.vpn.qa.backup" android:exported="false" /></application>')
    $taskXml = $taskXml.Replace('<queries>','<queries><package android:name="ru.gosuslugi.gosuslugi" />')
    $taskXml = $taskXml.Replace('</manifest>', '<instrumentation android:name="app.aster.vpn.CatalogTest" android:targetPackage="app.aster.vpn" android:label="Server catalog favorites and search" /><instrumentation android:name="app.aster.vpn.DnsRouteTest" android:targetPackage="app.aster.vpn" android:label="DNS route diagnostics" /><instrumentation android:name="app.aster.vpn.BugReportTest" android:targetPackage="app.aster.vpn" android:label="Crash report diagnostics" /><instrumentation android:name="app.aster.vpn.BackNavigationTest" android:targetPackage="app.aster.vpn" android:label="System back navigation" /><instrumentation android:name="app.aster.vpn.PlatformPolicyTest" android:targetPackage="app.aster.vpn" android:label="Android platform policy" /><instrumentation android:name="app.aster.vpn.StorageRecoveryTest" android:targetPackage="app.aster.vpn" android:label="Profile storage recovery" /><instrumentation android:name="app.aster.vpn.SidecarPortTest" android:targetPackage="app.aster.vpn" android:label="Sidecar SOCKS port collision checks" /><instrumentation android:name="app.aster.vpn.SidecarDeathTest" android:targetPackage="app.aster.vpn" android:label="Sidecar process death fixture" /><instrumentation android:name="app.aster.vpn.AlwaysOnFixtureTest" android:targetPackage="app.aster.vpn" android:label="Always-on VPN fixture" /></manifest>')
    $taskXml = $taskXml.Replace('</manifest>', '<instrumentation android:name="app.aster.vpn.SettingsFlowTest" android:targetPackage="app.aster.vpn" android:label="Grouped settings and sleep shutdown checks" /><instrumentation android:name="app.aster.vpn.SecureDirectDnsTest" android:targetPackage="app.aster.vpn" android:label="Direct DoH regression checks" /><instrumentation android:name="app.aster.vpn.TransferAutomationTest" android:targetPackage="app.aster.vpn" android:label="Backup transfer and optional automation" /><instrumentation android:name="app.aster.vpn.DualRulesTest" android:targetPackage="app.aster.vpn" android:label="Independent application routes and battery checks" /><instrumentation android:name="app.aster.vpn.RequestedFeaturesTest" android:targetPackage="app.aster.vpn" android:label="Requested Android features" /><instrumentation android:name="app.aster.vpn.AuditStabilityTest" android:targetPackage="app.aster.vpn" android:label="Security stability layout checks" /><instrumentation android:name="app.aster.vpn.AuditBench" android:targetPackage="app.aster.vpn" android:label="Audit before after metrics" /><instrumentation android:name="app.aster.vpn.QuickTileSubscriptionTest" android:targetPackage="app.aster.vpn" android:label="ClickHide tile and subscription checks" /><instrumentation android:name="app.aster.vpn.UpdateRecoveryTest" android:targetPackage="app.aster.vpn" android:label="ClickHide update recovery checks" /><instrumentation android:name="app.aster.vpn.EnergyLogTest" android:targetPackage="app.aster.vpn" android:label="ClickHide log CPU checks" /><instrumentation android:name="app.aster.vpn.IdentityLifecycleTest" android:targetPackage="app.aster.vpn" android:label="ClickHide reinstall identity checks" /><instrumentation android:name="app.aster.vpn.SmokeTest" android:targetPackage="app.aster.vpn" android:label="Aster core tests" /><instrumentation android:name="app.aster.vpn.UiSmokeTest" android:targetPackage="app.aster.vpn" android:label="Aster UI tests" /><instrumentation android:name="app.aster.vpn.UiReleaseTest" android:targetPackage="app.aster.vpn" android:label="ClickHide release tests" /><instrumentation android:name="app.aster.vpn.ResourceBench" android:targetPackage="app.aster.vpn" android:label="Resource measurements" /><instrumentation android:name="app.aster.vpn.ResourceTest" android:targetPackage="app.aster.vpn" android:label="Resource lifecycle tests" /><instrumentation android:name="app.aster.vpn.ImportFlowTest" android:targetPackage="app.aster.vpn" android:label="Automatic website import tests" /></manifest>')
}
[System.IO.File]::WriteAllText($taskManifest, $taskXml, [System.Text.UTF8Encoding]::new($false))
Invoke-Checked "$taskTools/aapt2.exe" @('compile','--dir',"$taskRoot/app/src/main/res",'-o',"$taskBuild/resources.zip")
Invoke-Checked "$taskTools/aapt2.exe" @('link','-o',"$taskBuild/base.apk",'-I',$taskAndroid,'--manifest',$taskManifest,'--java',"$taskBuild/generated",'-A',"$taskRoot/app/src/main/assets",'--auto-add-overlay',"$taskBuild/resources.zip")
$taskSources = @(Get-ChildItem -LiteralPath "$taskRoot/app/src/main/java","$taskRoot/app/src/direct/java","$taskBuild/generated" -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName)
if ($Tests) { $taskSources += @(Get-ChildItem -LiteralPath "$taskRoot/app/src/test/java" -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName) }
$taskArgsFile = "$taskBuild/javac-args.txt"
[System.IO.File]::WriteAllLines($taskArgsFile, @($taskSources | ForEach-Object { '"' + $_.Replace('\','/') + '"' }), [System.Text.UTF8Encoding]::new($false))
Invoke-Checked "$JdkPath/bin/javac.exe" @('-encoding','UTF-8','-source','17','-target','17','-classpath',"$taskAndroid;$taskBuild/aar/classes.jar;$taskRoot/app/libs/zxing-core-3.5.3.jar",'-d',"$taskBuild/classes","@$taskArgsFile")
Invoke-Checked "$JdkPath/bin/jar.exe" @('cf',"$taskBuild/app-classes.jar",'-C',"$taskBuild/classes",'.')
Invoke-Checked "$JdkPath/bin/java.exe" @('-cp',"$taskTools/lib/d8.jar",'com.android.tools.r8.D8','--min-api','26','--lib',$taskAndroid,'--output',"$taskBuild/dex", "$taskBuild/app-classes.jar","$taskBuild/aar/classes.jar","$taskRoot/app/libs/zxing-core-3.5.3.jar")
$taskClang = Join-Path $SdkPath 'ndk/29.0.14206865/toolchains/llvm/prebuilt/windows-x86_64/bin/clang.exe'
$taskTarget = if ($Abi -eq 'arm64-v8a') { 'aarch64-linux-android26' } else { 'x86_64-linux-android26' }
Invoke-Checked $taskClang @("--target=$taskTarget",'-fPIE','-pie','-O2','-Wall','-Wextra','-Werror','-Wl,--strip-all',"$taskRoot/app/src/main/c/sidecar_launcher.c",'-o',"$taskBuild/package/lib/$Abi/libsidecar_launcher.so")
Copy-Item -LiteralPath "$taskBuild/aar/jni/$Abi/libbox.so" -Destination "$taskBuild/package/lib/$Abi/libbox.so" -Force
if ($Abi -eq 'arm64-v8a') {
    Copy-Item -LiteralPath "$taskRoot/app/src/main/jniLibs/arm64-v8a/libmieru.so","$taskRoot/app/src/main/jniLibs/arm64-v8a/libxray.so" -Destination "$taskBuild/package/lib/$Abi" -Force
} elseif (Test-Path -LiteralPath "$taskRoot/build/dependencies/xray-amd64/xray") {
    Copy-Item -LiteralPath "$taskRoot/build/dependencies/xray-amd64/xray" -Destination "$taskBuild/package/lib/$Abi/libxray.so" -Force
}
if($Tests -and $Abi -eq 'x86_64') {foreach($taskName in @('mieru','mita')){Copy-Item -LiteralPath "$taskRoot/build/dependencies/$taskName-linux-amd64/$taskName" -Destination "$taskBuild/package/lib/$Abi/lib$taskName.so" -Force}}
Copy-Item -LiteralPath "$taskBuild/base.apk" -Destination "$taskBuild/unaligned.apk" -Force
Invoke-Checked "$JdkPath/bin/jar.exe" @('uf',"$taskBuild/unaligned.apk",'-C',"$taskBuild/dex",'.','-C',"$taskBuild/package",'lib')
# Some Windows aapt2 builds use backslashes in asset entry names. Android uses '/'.
Add-Type -AssemblyName System.IO.Compression, System.IO.Compression.FileSystem
$taskArchive = [System.IO.Compression.ZipFile]::Open("$taskBuild/unaligned.apk", [System.IO.Compression.ZipArchiveMode]::Update)
try {
    foreach ($taskEntry in @($taskArchive.Entries | Where-Object { $_.FullName.Contains('\') })) {
        $taskEntryName = $taskEntry.FullName.Replace('\','/')
        $taskMemory = [System.IO.MemoryStream]::new()
        $taskRead = $taskEntry.Open()
        try { $taskRead.CopyTo($taskMemory) } finally { $taskRead.Dispose() }
        $taskEntry.Delete()
        $taskNewEntry = $taskArchive.CreateEntry($taskEntryName)
        $taskWrite = $taskNewEntry.Open()
        try { $taskMemory.Position = 0; $taskMemory.CopyTo($taskWrite) } finally { $taskWrite.Dispose(); $taskMemory.Dispose() }
    }
} finally { $taskArchive.Dispose() }
Invoke-Checked "$taskTools/zipalign.exe" @('-f','4',"$taskBuild/unaligned.apk","$taskBuild/aligned.apk")
$taskKeystore = "$taskRoot/build/development-signing.jks"
if (!(Test-Path -LiteralPath $taskKeystore)) {
    Invoke-Checked "$JdkPath/bin/keytool.exe" @('-genkeypair','-keystore',$taskKeystore,'-storepass','android','-keypass','android','-alias','aster-dev','-keyalg','RSA','-keysize','3072','-validity','3650','-dname','CN=Aster Development,O=Aster,C=XX')
}
$taskApk = "$taskBuild/ClickHide-$taskVersion-$Abi.apk"
Invoke-Checked "$JdkPath/bin/java.exe" @('-jar',"$taskTools/lib/apksigner.jar",'sign','--ks',$taskKeystore,'--ks-key-alias','aster-dev','--ks-pass','pass:android','--key-pass','pass:android','--out',$taskApk,"$taskBuild/aligned.apk")
Invoke-Checked "$JdkPath/bin/java.exe" @('-jar',"$taskTools/lib/apksigner.jar",'verify','--verbose',$taskApk)
Write-Output "APK: $taskApk"
