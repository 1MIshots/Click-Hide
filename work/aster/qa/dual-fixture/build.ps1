$ErrorActionPreference='Stop'
$taskRoot=$PSScriptRoot
$taskSdk="$env:LOCALAPPDATA/Android/Sdk"
$taskTools="$taskSdk/build-tools/36.1.0"
$taskJdk='C:/Program Files/Android/Android Studio/jbr/bin'
New-Item -ItemType Directory -Force "$taskRoot/classes","$taskRoot/dex" | Out-Null
& "$taskJdk/javac.exe" -encoding UTF-8 -source 17 -target 17 -classpath "$taskSdk/platforms/android-36/android.jar" -d "$taskRoot/classes" "$taskRoot/NetworkCheck.java"
if($LASTEXITCODE -ne 0){throw 'Fixture javac failed'}
& "$taskTools/aapt2.exe" link -o "$taskRoot/base.apk" -I "$taskSdk/platforms/android-36/android.jar" --manifest "$taskRoot/AndroidManifest.xml"
& "$taskJdk/java.exe" -cp "$taskTools/lib/d8.jar" com.android.tools.r8.D8 --lib "$taskSdk/platforms/android-36/android.jar" --min-api 26 --output "$taskRoot/dex" "$taskRoot/classes/ru/clickhide/qa/tunnel/NetworkCheck.class"
& "$taskJdk/jar.exe" uf "$taskRoot/base.apk" -C "$taskRoot/dex" classes.dex
& "$taskTools/zipalign.exe" -f 4 "$taskRoot/base.apk" "$taskRoot/aligned.apk"
& "$taskJdk/java.exe" -jar "$taskTools/lib/apksigner.jar" sign --ks "$taskRoot/../../build/development-signing.jks" --ks-key-alias aster-dev --ks-pass pass:android --key-pass pass:android --out "$taskRoot/fixture.apk" "$taskRoot/aligned.apk"
if($LASTEXITCODE -ne 0){throw 'Fixture signing failed'}
