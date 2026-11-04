param([string]$DependencyCache = (Join-Path $PSScriptRoot 'build/dependencies'), [switch]$IncludeTestBinaries)
$ErrorActionPreference = 'Stop'
New-Item -ItemType Directory -Force -Path $DependencyCache | Out-Null
function Receive-PinnedFile([string]$Url, [string]$Path, [string]$Hash) {
    if (!(Test-Path -LiteralPath $Path)) { Invoke-WebRequest -Uri $Url -OutFile $Path }
    if ((Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash -ne $Hash) { throw "SHA256 mismatch: $Path" }
}
$aar = Join-Path $DependencyCache 'libbox.aar'
Receive-PinnedFile 'https://github.com/singbox-android/libbox/releases/download/1.14.4/libbox.aar' $aar 'D2685924A657705BEDA44E94C6DC499E781DF1AD20D65474E3591EC2F8B96465'
$mieru = Join-Path $DependencyCache 'mieru-android-arm64.tar.gz'
Receive-PinnedFile 'https://github.com/enfein/mieru/releases/download/v3.39.0/mieru_3.39.0_android_arm64.tar.gz' $mieru '849AF81E6A545782E27DDF860F48315BECB2315245AD865C4FC56C313FF7539F'
$xray = Join-Path $DependencyCache 'xray-arm64.zip'
Receive-PinnedFile 'https://github.com/XTLS/Xray-core/releases/download/v26.10.21/Xray-android-arm64-v8a.zip' $xray 'D81604F35A56C98EA6091142C1C744F4895C7384BC2E1C85CD910612C70794E9'
New-Item -ItemType Directory -Force -Path "$PSScriptRoot/app/libs", "$PSScriptRoot/app/src/main/jniLibs/arm64-v8a", "$DependencyCache/mieru", "$DependencyCache/xray" | Out-Null
Copy-Item -LiteralPath $aar -Destination "$PSScriptRoot/app/libs/libbox.aar" -Force
tar -xzf $mieru -C "$DependencyCache/mieru"
if ($LASTEXITCODE -ne 0) { throw 'Could not extract Mieru' }
Expand-Archive -LiteralPath $xray -DestinationPath "$DependencyCache/xray" -Force
Copy-Item -LiteralPath "$DependencyCache/mieru/mieru" -Destination "$PSScriptRoot/app/src/main/jniLibs/arm64-v8a/libmieru.so" -Force
Copy-Item -LiteralPath "$DependencyCache/xray/xray" -Destination "$PSScriptRoot/app/src/main/jniLibs/arm64-v8a/libxray.so" -Force
if ($IncludeTestBinaries) {
    $xrayTest = Join-Path $DependencyCache 'xray-amd64.zip'
    Receive-PinnedFile 'https://github.com/XTLS/Xray-core/releases/download/v26.10.21/Xray-android-amd64.zip' $xrayTest '58546B1A2711164DC0DB9B847FCA3D3D6829B2631AB8D6105DC6790A26C80934'
    Expand-Archive -LiteralPath $xrayTest -DestinationPath "$PSScriptRoot/build/dependencies/xray-amd64" -Force
    foreach($taskItem in @(@('mieru','81F549FFD7BE2DF6958B1051AAD10E58884889D92E691C1E43822C42091D1DFE'),@('mita','EA35FDEF84BEF1378F32B74A2D5A883D508A49DD4E64DBA9A3A8363BEED5798C'))){
        $taskName=$taskItem[0];$taskArchive=Join-Path $DependencyCache "$taskName-linux-amd64.tar.gz";$taskFolder=Join-Path $DependencyCache "$taskName-linux-amd64"
        Receive-PinnedFile "https://github.com/enfein/mieru/releases/download/v3.39.0/${taskName}_3.39.0_linux_amd64.tar.gz" $taskArchive $taskItem[1]
        New-Item -ItemType Directory -Force -Path $taskFolder | Out-Null
        tar -xzf $taskArchive -C $taskFolder
        if($LASTEXITCODE -ne 0){throw "Could not extract QA $taskName"}
    }

}
Write-Output 'Pinned native dependencies ready.'

New-Item -ItemType Directory -Force -Path "$PSScriptRoot/app/libs" | Out-Null
Receive-PinnedFile 'https://repo.maven.apache.org/maven2/com/google/zxing/core/3.5.3/core-3.5.3.jar' "$PSScriptRoot/app/libs/zxing-core-3.5.3.jar" '8D8064C1636FDAEF7189DD9055C7D59950A8940A12F2293956446EC3C109FD82'
