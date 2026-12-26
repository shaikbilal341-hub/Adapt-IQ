@echo off
setlocal
docker exec -i adaptiq_backend_prod node - %* < "%~dp0Enable-Standard-Activities.cjs"
if errorlevel 1 (
  echo Setup failed. Check that Docker Desktop and the AdaptIQ backend are running.
  pause
  exit /b 1
)
echo Setup complete. You can close this window.
pause
