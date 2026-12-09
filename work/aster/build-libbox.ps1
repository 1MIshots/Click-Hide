param(
    [Parameter(Mandatory)][string]$Output,
    [string]$SdkPath = "$env:LOCALAPPDATA/Android/Sdk",
    [string]$JdkPath = 'C:/Program Files/Android/Android Studio/jbr'
)
$ErrorActionPreference = 'Stop'
$outputPath = [IO.Path]::GetFullPath($Output)
$cache = Join-Path $env:TEMP 'clickhide-libbox-146'
New-Item -ItemType Directory -Force -Path $cache | Out-Null

function Get-VerifiedArchive([string]$Url, [string]$Name, [string]$Hash) {
    $file = Join-Path $cache $Name
    if (!(Test-Path -LiteralPath $file)) {
        Invoke-WebRequest -Uri $Url -OutFile "$file.partial"
        if ((Get-FileHash -LiteralPath "$file.partial").Hash -ne $Hash) { throw "SHA256 mismatch: $Name" }
        Move-Item -LiteralPath "$file.partial" -Destination $file
    }
    if ((Get-FileHash -LiteralPath $file).Hash -ne $Hash) { throw "SHA256 mismatch: $Name" }
    return $file
}

$go = Get-VerifiedArchive 'https://go.dev/dl/go1.26.0.windows-amd64.zip' 'go1.26.0.windows-amd64.zip' '9BBE0FC64236B2B51F6255C05C4232532B8ECC0E6D2E00950BD3021D8A4D07D4'
$source = Get-VerifiedArchive 'https://codeload.github.com/SagerNet/sing-box/tar.gz/refs/tags/v1.14.6' 'sing-box-v1.14.6.tar.gz' '46BA93259C6E3301F85A7B492AA9C061157ED215DA52F1B7D73B0F4CDF9C809D'
foreach ($archive in @($go, $source)) {
    & tar.exe -xf $archive -C $cache
    if ($LASTEXITCODE -ne 0) { throw "Could not extract $archive" }
}

$env:GOPATH = "$cache/gopath"
$env:GOCACHE = "$cache/cache"
$env:ANDROID_HOME = $SdkPath
$env:ANDROID_SDK_ROOT = $SdkPath
$env:ANDROID_NDK_HOME = "$SdkPath/ndk/29.0.14206865"
$env:ANDROID_NDK_ROOT = $env:ANDROID_NDK_HOME
$env:JAVA_HOME = $JdkPath
$env:Path = "$cache/go/bin;$env:GOPATH/bin;$JdkPath/bin;$env:Path"
& "$cache/go/bin/go.exe" install github.com/sagernet/gomobile/cmd/gomobile@v0.1.13 github.com/sagernet/gomobile/cmd/gobind@v0.1.13
if ($LASTEXITCODE -ne 0) { throw 'Could not prepare gomobile' }

# Use the upstream Android feature set with the two ABIs used by ClickHide.
$tags = 'with_gvisor,with_quic,with_wireguard,with_utls,with_naive_outbound,with_clash_api,with_usbip,with_openvpn,with_openconnect,badlinkname,tfogo_checklinkname0,with_tailscale,ts_omit_logtail,ts_omit_ssh,ts_omit_drive,ts_omit_taildrop,ts_omit_webclient,ts_omit_doctor,ts_omit_capture,ts_omit_kube,ts_omit_aws,ts_omit_synology,ts_omit_bird'
Push-Location -LiteralPath "$cache/sing-box-1.14.6"
try {
    $candidate = "$cache/libbox-1.14.6.build.aar"
    & "$env:GOPATH/bin/gomobile.exe" bind -v -o $candidate -target 'android/arm64,android/amd64' -androidapi 24 '-javapkg=io.nekohasekai' '-libname=box' -trimpath '-buildvcs=false' -ldflags '-X github.com/sagernet/sing-box/constant.Version=1.14.6 -checklinkname=0 -s -w -buildid=' -tags $tags ./experimental/libbox
    if ($LASTEXITCODE -ne 0) { throw 'libbox build failed' }
    Copy-Item -LiteralPath $candidate -Destination $outputPath -Force
} finally { Pop-Location }
