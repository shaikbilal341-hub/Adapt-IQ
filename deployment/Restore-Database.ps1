param([Parameter(Mandatory=$true)][string]$Backup,
      [Parameter(Mandatory=$true)][ValidatePattern('^[a-z][a-z0-9_]{0,47}$')][string]$NewDatabase)
$ErrorActionPreference = 'Stop'
$compose = Join-Path $PSScriptRoot '../docker-compose.prod.yml'
$tmp = '/tmp/adaptiq-' + [guid]::NewGuid() + '.dump'
$source = (Resolve-Path $Backup).Path
try {
    docker compose -f $compose cp $source "postgres:$tmp"
    if ($LASTEXITCODE -ne 0) { throw 'Copy failed.' }
    docker compose -f $compose exec -T postgres sh -c 'createdb -U "$POSTGRES_USER" "$0"' $NewDatabase
    if ($LASTEXITCODE -ne 0) { throw 'Choose a new database name.' }
    docker compose -f $compose exec -T postgres sh -c 'pg_restore --exit-on-error --single-transaction --no-owner -U "$POSTGRES_USER" -d "$0" "$1"' $NewDatabase $tmp
    if ($LASTEXITCODE -ne 0) { throw 'Restore failed. The new database requires inspection.' }
    Write-Output "Restored to $NewDatabase. Check counts before switching POSTGRES_DB."
} finally { docker compose -f $compose exec -T postgres rm -f $tmp }
