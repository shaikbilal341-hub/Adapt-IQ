$ErrorActionPreference = 'Stop'
function New-Secret {
    $bytes = New-Object byte[] 48
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    return [BitConverter]::ToString($bytes).Replace('-', '').ToLowerInvariant()
}
$path = Join-Path $PSScriptRoot '../.env'
$content = "POSTGRES_USER=adaptiq`nPOSTGRES_DB=adaptiq_research`nPOSTGRES_PASSWORD=$(New-Secret)`nJWT_SECRET=$(New-Secret)`n"
$file = [IO.File]::Open($path, [IO.FileMode]::CreateNew, [IO.FileAccess]::Write)
try {
    $bytes = [Text.Encoding]::ASCII.GetBytes($content)
    $file.Write($bytes, 0, $bytes.Length)
} finally { $file.Dispose() }
Write-Output 'Created private deployment settings. Store a secure backup.'
