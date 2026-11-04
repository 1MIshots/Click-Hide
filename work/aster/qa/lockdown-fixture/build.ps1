$ErrorActionPreference='Stop'
$sdk="$env:LOCALAPPDATA/Android/Sdk"
$tools="$sdk/build-tools/36.1.0"
$jar="$sdk/platforms/android-36/android.jar"
$jdk='C:/Program Files/Android/Android Studio/jbr/bin'
function Invoke-Checked([string]$program,[string[]]$arguments) {
    & $program @arguments
    if($LASTEXITCODE){throw "Fixture tool failed: $program"}
}
Push-Location $PSScriptRoot
try {
    New-Item -ItemType Directory -Force classes,dex | Out-Null
    Invoke-Checked "$jdk/javac.exe" @('-encoding','UTF-8','-source','17','-target','17','-classpath',$jar,'-d','classes','Admin.java')
    Invoke-Checked "$tools/aapt2.exe" @('compile','--dir','res','-o','resources.zip')
    Invoke-Checked "$tools/aapt2.exe" @('link','-o','base.apk','-I',$jar,'--manifest','AndroidManifest.xml','resources.zip')
    $sources=Get-ChildItem classes -Filter '*.class' -Recurse | Select-Object -ExpandProperty FullName
    Invoke-Checked "$jdk/java.exe" (@('-cp',"$tools/lib/d8.jar",'com.android.tools.r8.D8','--lib',$jar,'--min-api','29','--output','dex')+$sources)
    Invoke-Checked "$jdk/jar.exe" @('uf','base.apk','-C','dex','classes.dex')
    Invoke-Checked "$tools/zipalign.exe" @('-f','4','base.apk','aligned.apk')
    Invoke-Checked "$jdk/java.exe" @('-jar',"$tools/lib/apksigner.jar",'sign','--ks','../../build/development-signing.jks','--ks-key-alias','aster-dev','--ks-pass','pass:android','--key-pass','pass:android','--out','fixture.apk','aligned.apk')
} finally { Pop-Location }
