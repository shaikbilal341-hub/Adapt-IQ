param([Parameter(Mandatory=$true)][ValidateSet('Database','Migrate','Health','Restart','Stop','CreateAdmin')][string]$Action,
      [string]$Email, [ValidateSet('RESEARCHER','SUPER_ADMIN')][string]$Role='RESEARCHER')
$ErrorActionPreference = 'Stop'
$compose = Join-Path $PSScriptRoot '../docker-compose.prod.yml'
switch ($Action) {
    'Database' { docker compose -f $compose up -d postgres }
    'Migrate' { docker compose -f $compose run --rm backend ./node_modules/.bin/prisma migrate deploy }
    'Health' { Invoke-RestMethod 'http://127.0.0.1:4000/health/ready'; return }
    'Restart' { docker compose -f $compose restart backend }
    'Stop' { docker compose -f $compose stop }
    'CreateAdmin' {
        if (-not $Email) { throw 'Supply -Email for the account.' }
        $password = Read-Host 'Admin password' -AsSecureString
        $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($password)
        try {
            [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr) | docker compose -f $compose exec -T backend node dist/scripts/create-admin.js --email $Email --role $Role --password-stdin
        } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr) }
    }
}
if ($LASTEXITCODE -ne 0) { throw "Docker operation failed ($Action)." }
