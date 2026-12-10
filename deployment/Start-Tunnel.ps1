$ErrorActionPreference = 'Stop'
Invoke-RestMethod 'http://127.0.0.1:4000/health/ready' | Out-Null
cloudflared tunnel --url http://127.0.0.1:4000
if ($LASTEXITCODE -ne 0) { throw 'Cloudflare Tunnel exited with an error.' }
