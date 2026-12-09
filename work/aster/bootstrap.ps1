param(
    [string]$DependencyCache = (Join-Path $PSScriptRoot 'build/dependencies'),
    [switch]$IncludeTestBinaries,
    [switch]$IncludePlayBinaries,
    [string]$SdkPath = "$env:LOCALAPPDATA/Android/Sdk"
)
$ErrorActionPreference = 'Stop'
New-Item -ItemType Directory -Force -Path $DependencyCache | Out-Null
function Receive-PinnedFile([string]$Url, [string]$Path, [string]$Hash) {
    if (!(Test-Path -LiteralPath $Path)) { Invoke-WebRequest -Uri $Url -OutFile $Path }
    if ((Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash -ne $Hash) { throw "SHA256 mismatch: $Path" }
}
$aar = Join-Path $DependencyCache 'libbox-1.14.6.aar'
if (!(Test-Path -LiteralPath $aar)) {
    & "$PSHOME/pwsh.exe" -NoProfile -File "$PSScriptRoot/build-libbox.ps1" -Output $aar
    if ($LASTEXITCODE -ne 0) { throw 'Could not build libbox 1.14.6' }
}
$mieru = Join-Path $DependencyCache 'mieru-android-arm64.tar.gz'
Receive-PinnedFile 'https://github.com/enfein/mieru/releases/download/v3.39.0/mieru_3.39.0_android_arm64.tar.gz' $mieru '849AF81E6A545782E27DDF860F48315BECB2315245AD865C4FC56C313FF7539F'
$xray = Join-Path $DependencyCache 'xray-26.11.9-arm64.zip'
Receive-PinnedFile 'https://github.com/XTLS/Xray-core/releases/download/v26.11.9/Xray-android-arm64-v8a.zip' $xray 'EDCEFC25B9B3195B11E18624C8269A969D6AABC39C6298A9A5AB29DE15D46F3B'
New-Item -ItemType Directory -Force -Path "$PSScriptRoot/app/libs", "$PSScriptRoot/app/src/main/jniLibs/arm64-v8a", "$DependencyCache/mieru", "$DependencyCache/xray" | Out-Null
Copy-Item -LiteralPath $aar -Destination "$PSScriptRoot/app/libs/libbox.aar" -Force
tar -xzf $mieru -C "$DependencyCache/mieru"
if ($LASTEXITCODE -ne 0) { throw 'Could not extract Mieru' }
Expand-Archive -LiteralPath $xray -DestinationPath "$DependencyCache/xray" -Force
Copy-Item -LiteralPath "$DependencyCache/mieru/mieru" -Destination "$PSScriptRoot/app/src/main/jniLibs/arm64-v8a/libmieru.so" -Force
Copy-Item -LiteralPath "$DependencyCache/xray/xray" -Destination "$PSScriptRoot/app/src/main/jniLibs/arm64-v8a/libxray.so" -Force
if ($IncludeTestBinaries -or $IncludePlayBinaries) {
    $xrayTest = Join-Path $DependencyCache 'xray-26.11.9-amd64.zip'
    Receive-PinnedFile 'https://github.com/XTLS/Xray-core/releases/download/v26.11.9/Xray-android-amd64.zip' $xrayTest '48C266CDB9660DADE968814E2F91D84E6AFF534B7C3762CA3E385FB8AA475BD8'
    Expand-Archive -LiteralPath $xrayTest -DestinationPath "$PSScriptRoot/build/dependencies/xray-amd64" -Force
}
if ($IncludePlayBinaries) {
    $playNative = Join-Path $PSScriptRoot 'app/src/play/jniLibs/x86_64'
    New-Item -ItemType Directory -Force -Path $playNative | Out-Null
    Copy-Item -LiteralPath "$PSScriptRoot/build/dependencies/xray-amd64/xray" -Destination "$playNative/libxray.so" -Force

    $goArchive = Join-Path $DependencyCache 'go1.26.0.windows-amd64.zip'
    $mieruSource = Join-Path $DependencyCache 'mieru-v3.39.0-source.tar.gz'
    $revision = 'bcd14b88d0fb7e7707bb80e5d7f6c33675d26c06'
    Receive-PinnedFile 'https://go.dev/dl/go1.26.0.windows-amd64.zip' $goArchive '9BBE0FC64236B2B51F6255C05C4232532B8ECC0E6D2E00950BD3021D8A4D07D4'
    Receive-PinnedFile "https://codeload.github.com/enfein/mieru/tar.gz/$revision" $mieruSource '8853A026ABF90B35036E3BC3EBF441D6123EE7E94CE490A64165342805416DB7'
    foreach ($archive in @($goArchive, $mieruSource)) {
        tar -xf $archive -C $DependencyCache
        if ($LASTEXITCODE -ne 0) { throw "Could not extract $archive" }
    }
    $clang = Join-Path $SdkPath 'ndk/29.0.14206865/toolchains/llvm/prebuilt/windows-x86_64/bin/clang.exe'
    if (!(Test-Path -LiteralPath $clang)) { throw "Android NDK clang missing at $clang" }
    $buildEnvironment = @{ GOOS='android'; GOARCH='amd64'; CGO_ENABLED='1'; CC="$clang --target=x86_64-linux-android26" }
    $previous = @{}
    Push-Location -LiteralPath "$DependencyCache/mieru-$revision"
    try {
        foreach ($name in $buildEnvironment.Keys) {
            $previous[$name] = [Environment]::GetEnvironmentVariable($name)
            [Environment]::SetEnvironmentVariable($name, $buildEnvironment[$name])
        }
        & "$DependencyCache/go/bin/go.exe" build -trimpath -buildmode=pie '-ldflags=-s -w -linkmode=external -extldflags=-Wl,-z,max-page-size=16384' -o "$playNative/libmieru.so" ./cmd/mieru
        if ($LASTEXITCODE -ne 0) { throw 'Android x86-64 Mieru build failed' }
    } finally {
        Pop-Location
        foreach ($name in $previous.Keys) { [Environment]::SetEnvironmentVariable($name, $previous[$name]) }
    }
}
if ($IncludeTestBinaries) {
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
