param([Parameter(Mandatory=$true)][string]$Destination)
$ErrorActionPreference = 'Stop'
if (Test-Path $Destination) { throw 'Choose a new backup filename.' }
$compose = Join-Path $PSScriptRoot '../docker-compose.prod.yml'
$tmp = '/tmp/adaptiq-' + [guid]::NewGuid() + '.dump'
try {
    docker compose -f $compose exec -T postgres sh -c 'pg_dump -Fc -U "$POSTGRES_USER" -d "$POSTGRES_DB" -f "$0"' $tmp
    if ($LASTEXITCODE -ne 0) { throw 'Database backup failed.' }
    docker compose -f $compose cp "postgres:$tmp" $Destination
    if ($LASTEXITCODE -ne 0) { throw 'Copying the database backup failed.' }
} finally {
    docker compose -f $compose exec -T postgres rm -f $tmp
}
