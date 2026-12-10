$ErrorActionPreference = 'Stop'
$compose = Join-Path $PSScriptRoot '../docker-compose.prod.yml'
docker compose -f $compose up --build -d
if ($LASTEXITCODE -ne 0) { throw 'Backend startup failed. Check Docker and the required environment variables.' }
