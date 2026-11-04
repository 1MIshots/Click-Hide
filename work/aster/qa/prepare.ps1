param([string]$Serial="emulator-5554")
$ErrorActionPreference='Stop'
$taskRoot=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$taskBuild=Join-Path $taskRoot 'build/manual-x86_64'
$taskJdk='C:/Program Files/Android/Android Studio/jbr/bin'
$taskTools=Join-Path $env:LOCALAPPDATA 'Android/Sdk/build-tools/36.1.0'
$taskAdb=Join-Path $env:LOCALAPPDATA 'Android/Sdk/platform-tools/adb.exe'
$taskSourceManifest=[xml][IO.File]::ReadAllText("$taskRoot/app/src/main/AndroidManifest.xml")
$taskFixtureTag=[regex]::Replace($taskSourceManifest.manifest.GetAttribute('versionName','http://schemas.android.com/apk/res/android'),'[^0-9A-Za-z_-]','')
if([string]::IsNullOrEmpty($taskFixtureTag)){throw 'Missing QA version tag'}
$taskFixture=Join-Path $PSScriptRoot $taskFixtureTag
New-Item -ItemType Directory -Force -Path $taskFixture | Out-Null
if(!(Test-Path -LiteralPath "$taskFixture/probe.p12")){& "$taskJdk/keytool.exe" -genkeypair -keystore "$taskFixture/probe.p12" -storetype PKCS12 -storepass fixturepass -keypass fixturepass -alias probe -keyalg RSA -keysize 2048 -validity 90 -startdate '-1d' -dname 'CN=localhost' -ext 'SAN=DNS:localhost,IP:127.0.0.1' -ext 'EKU=serverAuth' -ext 'KU=digitalSignature,keyEncipherment';if($LASTEXITCODE -ne 0){throw 'QA certificate creation failed'}}
& "$taskJdk/java.exe" "$PSScriptRoot/ExportCert.java" "$taskFixture/probe.p12" "$taskFixture/probe-cert.pem" "$taskFixture/probe-key.pem"
$taskManifest=[regex]::Replace([IO.File]::ReadAllText("$taskBuild/AndroidManifest.xml"),'android:versionCode="[0-9]+"','android:versionCode="900"')
[IO.File]::WriteAllText("$PSScriptRoot/candidate-manifest.xml",$taskManifest,[Text.UTF8Encoding]::new($false))
& "$taskTools/aapt2.exe" link -o "$PSScriptRoot/candidate-base.apk" -I "$env:LOCALAPPDATA/Android/Sdk/platforms/android-36/android.jar" --manifest "$PSScriptRoot/candidate-manifest.xml" -A "$taskRoot/app/src/main/assets" --auto-add-overlay "$taskBuild/resources.zip"
& "$taskJdk/jar.exe" uf "$PSScriptRoot/candidate-base.apk" -C "$taskBuild/dex" . -C "$taskBuild/package" lib
& "$taskTools/zipalign.exe" -f 4 "$PSScriptRoot/candidate-base.apk" "$PSScriptRoot/candidate-aligned.apk"
& "$taskJdk/java.exe" -jar "$taskTools/lib/apksigner.jar" sign --ks "$taskRoot/build/development-signing.jks" --ks-key-alias aster-dev --ks-pass pass:android --key-pass pass:android --out "$PSScriptRoot/candidate.apk" "$PSScriptRoot/candidate-aligned.apk"
if(!(Test-Path -LiteralPath "$PSScriptRoot/other.jks")){& "$taskJdk/keytool.exe" -genkeypair -keystore "$PSScriptRoot/other.jks" -storepass fixturepass -keypass fixturepass -alias other -keyalg RSA -keysize 2048 -validity 365 -dname 'CN=Untrusted QA'}
& "$taskJdk/java.exe" -jar "$taskTools/lib/apksigner.jar" sign --ks "$PSScriptRoot/other.jks" --ks-key-alias other --ks-pass pass:fixturepass --key-pass pass:fixturepass --out "$PSScriptRoot/bad-signer.apk" "$PSScriptRoot/candidate-aligned.apk"
& $taskAdb -s $Serial shell mkdir -p /sdcard/Android/data/app.aster.vpn/files/qa
foreach($taskName in @('candidate.apk','bad-signer.apk')){& $taskAdb -s $Serial push "$PSScriptRoot/$taskName" /sdcard/Android/data/app.aster.vpn/files/qa/}
foreach($taskName in @('probe-cert.pem','probe-key.pem','probe.p12')){& $taskAdb -s $Serial push "$taskFixture/$taskName" /sdcard/Android/data/app.aster.vpn/files/qa/}

foreach($taskName in @("geoip-ru.srs","geosite-category-ru.srs")){& $taskAdb -s $Serial push "$taskRoot/app/src/main/assets/rules/$taskName" /sdcard/Android/data/app.aster.vpn/files/qa/}
