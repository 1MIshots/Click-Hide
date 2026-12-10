[CmdletBinding(DefaultParameterSetName='Sign')]
param(
    [Parameter(Mandatory, ParameterSetName='Initialize')][switch]$Initialize,
    [Parameter(Mandatory, ParameterSetName='Sign')][string]$Manifest,
    [Parameter(Mandatory)][string]$PublicKey
)

$ErrorActionPreference = 'Stop'
$directory = Join-Path $env:LOCALAPPDATA 'ClickHide/ManifestSigning'
$keyFile = Join-Path $directory 'android-manifest-p256.dpapi'
foreach ($path in @($Manifest, $PublicKey)) {
    if ($path -and [IO.Path]::GetFullPath($path) -eq $keyFile) { throw 'Output cannot replace the private signing key' }
}
if ($Manifest -and [IO.Path]::GetFullPath($Manifest) -eq [IO.Path]::GetFullPath($PublicKey)) {
    throw 'The manifest and public key must have separate paths'
}
$scope = [Security.Cryptography.DataProtectionScope]::CurrentUser
$signer = [Security.Cryptography.ECDsa]::Create([Security.Cryptography.ECCurve+NamedCurves]::nistP256)
$secret = $null

try {
    if ($Initialize) {
        [IO.Directory]::CreateDirectory($directory) | Out-Null
        $secret = $signer.ExportPkcs8PrivateKey()
        $protected = [Security.Cryptography.ProtectedData]::Protect($secret, $null, $scope)
        # Refuse to replace an existing release key, including simultaneous initialization.
        $file = [IO.File]::Open($keyFile, [IO.FileMode]::CreateNew, [IO.FileAccess]::Write, [IO.FileShare]::None)
        try {
            $file.Write($protected, 0, $protected.Length)
            $file.Flush($true)
        } finally {
            $file.Dispose()
        }
    } else {
        if (!(Test-Path -LiteralPath $keyFile -PathType Leaf)) {
            throw 'The Android manifest signing key is missing from the current Windows user profile'
        }
        $secret = [Security.Cryptography.ProtectedData]::Unprotect([IO.File]::ReadAllBytes($keyFile), $null, $scope)
        $bytesRead = 0
        $signer.ImportPkcs8PrivateKey($secret, [ref]$bytesRead)
        if ($bytesRead -ne $secret.Length -or $signer.KeySize -ne 256) { throw 'Invalid Android signing key' }
        $pinned = Join-Path $PSScriptRoot 'android-update-public.pem'
        if (([IO.File]::ReadAllText($pinned) -replace '\s','') -cne ($signer.ExportSubjectPublicKeyInfoPem() -replace '\s','')) {
            throw 'The Windows signing key does not match the Android release public key'
        }

        $document = ConvertFrom-Json -AsHashtable ([IO.File]::ReadAllText($Manifest))
        $fields = @('versionCode','versionName','apkUrl','sha256','size','minSdk','notes')
        if ($document.Count -ne $fields.Count -or @($fields | Where-Object { !$document.Contains($_) }).Count -ne 0) {
            throw 'Expected unsigned Android release metadata'
        }
        $signed = [ordered]@{ schema = 1; platform = 'android-arm64' }
        foreach ($field in $fields) { $signed[$field] = $document[$field] }
        $payload = [Text.Encoding]::UTF8.GetBytes((ConvertTo-Json -InputObject $signed -Compress))
        $signature = $signer.SignData($payload, [Security.Cryptography.HashAlgorithmName]::SHA256,
            [Security.Cryptography.DSASignatureFormat]::Rfc3279DerSequence)
        $document['payload'] = [Convert]::ToBase64String($payload)
        $document['signature'] = [Convert]::ToBase64String($signature)
        [IO.File]::WriteAllText($Manifest, (ConvertTo-Json -InputObject $document) + "`n")
    }
    [IO.File]::WriteAllText($PublicKey, $signer.ExportSubjectPublicKeyInfoPem() + "`n")
} finally {
    if ($null -ne $secret) { [Array]::Clear($secret, 0, $secret.Length) }
    $signer.Dispose()
}
