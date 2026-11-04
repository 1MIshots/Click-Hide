# Requires PowerShell 7 and Python 3. Does not install system-wide tools.
param([switch]$Test,[switch]$SkipBootstrap)
$ErrorActionPreference='Stop'
Push-Location -LiteralPath $PSScriptRoot
try {
if(-not $SkipBootstrap){python ./tools/bootstrap.py;if($LASTEXITCODE -ne 0){throw 'Bootstrap failed'}}
$dotnet=Join-Path $PSScriptRoot 'tools/dotnet/dotnet.exe'
if($Test){
    & $dotnet build ./Tests/ClickHide.Tests.csproj -c Release -v minimal
    if($LASTEXITCODE -ne 0){throw 'Test build failed'}
    & ./Tests/bin/Release/net10.0-windows/win-x64/ClickHide.Tests.exe
    if($LASTEXITCODE -ne 0){throw 'Tests failed'}
}
$version=([xml](Get-Content ./ClickHide.csproj -Raw)).Project.PropertyGroup.Version
$target=Join-Path $PSScriptRoot "dist/ClickHide"
New-Item -ItemType Directory -Force -Path $target | Out-Null
& $dotnet publish ./ClickHide.csproj -c Release -r win-x64 --self-contained true -o $target -v minimal
if($LASTEXITCODE -ne 0){throw 'Publish failed'}
Copy-Item -LiteralPath ./README.md,./LICENSE,./THIRD-PARTY.md,./TEST-REPORT.md -Destination $target
$archive=Join-Path $PSScriptRoot "dist/ClickHide-$version-windows-x64.zip"
if(Test-Path -LiteralPath $archive){Remove-Item -LiteralPath $archive}
Compress-Archive -LiteralPath $target -DestinationPath $archive -CompressionLevel Optimal
Write-Output "Ready: $archive"
Get-FileHash -LiteralPath $archive -Algorithm SHA256

} finally { Pop-Location }
