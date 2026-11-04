# Run after build.ps1 and signing Distribution/latest.json with the release key.
$ErrorActionPreference='Stop'
Push-Location -LiteralPath $PSScriptRoot
try {
    $setupVersion=([xml](Get-Content ./ClickHide.csproj -Raw)).Project.PropertyGroup.Version
    $setupArchive=Get-Item -LiteralPath "dist/ClickHide-$setupVersion-windows-x64.zip"
    $setupEnvelope=Get-Content ./Distribution/latest.json -Raw | ConvertFrom-Json
    $setupRelease=[Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($setupEnvelope.payload)) | ConvertFrom-Json
    if($setupRelease.version -ne $setupVersion -or $setupRelease.sha256 -ne (Get-FileHash -LiteralPath $setupArchive.FullName -Algorithm SHA256).Hash.ToLowerInvariant()){throw 'Sign the current ZIP before building Setup'}
    & ./tools/dotnet/dotnet.exe publish ./Setup/ClickHide.Setup.csproj -c Release -r win-x64 --self-contained true -o ./dist/Setup "-p:PackageVersion=$setupVersion" "-p:Version=$setupVersion" -v minimal
    if($LASTEXITCODE -ne 0){throw 'Setup publish failed'}
    $setupTarget=Join-Path $PSScriptRoot "dist/ClickHide-$setupVersion-windows-x64-setup.exe"
    Copy-Item -LiteralPath ./dist/Setup/ClickHide.Setup.exe -Destination $setupTarget -Force
    $setupCheck=Start-Process -FilePath $setupTarget -ArgumentList '--verify-only' -WindowStyle Hidden -Wait -PassThru
    if($setupCheck.ExitCode -ne 0){throw "Setup package verification failed: $env:LOCALAPPDATA/ClickHide/setup-check.log"}
    Get-FileHash -LiteralPath $setupTarget -Algorithm SHA256
} finally { Pop-Location }
