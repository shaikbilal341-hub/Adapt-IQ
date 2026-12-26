@echo off
setlocal EnableExtensions DisableDelayedExpansion
set "PROJECT=%~1"
if defined PROJECT goto checkProject
if exist "%~dp0..\docker-compose.prod.yml" set "PROJECT=%~dp0.."
if not defined PROJECT if exist "%USERPROFILE%\Downloads\AdaptIQ_Final_Deployment\docker-compose.prod.yml" set "PROJECT=%USERPROFILE%\Downloads\AdaptIQ_Final_Deployment"
if not defined PROJECT set /p "PROJECT=Paste the path of the existing AdaptIQ server folder: "

:checkProject
if not defined PROJECT goto wrongFolder
set "PROJECT=%PROJECT:"=%"
if not exist "%PROJECT%\docker-compose.prod.yml" goto wrongFolder
if not exist "%PROJECT%\backend\src\modules\experiments\enrollment.controller.ts" goto wrongFolder
cd /d "%PROJECT%" || goto failed
echo Updating the AdaptIQ server in "%CD%"
docker compose -f docker-compose.prod.yml ps --status running --services | findstr /X /C:"postgres" >nul
if errorlevel 1 goto noDatabase
set "DEST=backend\src\modules\experiments"
if not exist "%~dp0payload\earlyYears.ts" goto fullSource
if not exist "deployment\pre-1.6" mkdir "deployment\pre-1.6"
if not exist "deployment\pre-1.6\enrollment.controller.ts" copy /y "%DEST%\enrollment.controller.ts" "deployment\pre-1.6\enrollment.controller.ts" >nul
if errorlevel 1 goto failed
copy /y "%~dp0payload\earlyYears.ts" "%DEST%\earlyYears.ts" >nul || goto failed
copy /y "%~dp0payload\enrollment.controller.ts" "%DEST%\enrollment.controller.ts" >nul || goto failed
goto build

:fullSource
if not exist "%DEST%\earlyYears.ts" goto wrongFolder

:build
docker compose -f docker-compose.prod.yml up -d --build --no-deps backend
if errorlevel 1 goto failed
for /L %%I in (1,1,25) do (
  powershell.exe -NoProfile -Command "try { $r=Invoke-RestMethod -Uri 'http://127.0.0.1:4000/health/ready' -TimeoutSec 3; if($r.status -eq 'ready'){exit 0} } catch {}; exit 1" >nul 2>&1
  if not errorlevel 1 goto ready
  timeout /t 2 /nobreak >nul
)
echo The backend has not reported ready. Check the backend log.
goto failed

:ready
powershell.exe -NoProfile -Command "try { $body=@{ageYears=3;joinCode='adaptiq-standard-early-play-v1'} | ConvertTo-Json; $plan=Invoke-RestMethod -Method Post -ContentType 'application/json' -Uri 'http://127.0.0.1:4000/api/v1/auth/participant/experiment/preview' -Body $body -TimeoutSec 10; if($plan.activityProfile -eq 'early-3-4-v1' -and $plan.activities.Count -eq 3){exit 0} } catch {}; exit 1"
if errorlevel 1 goto closed
echo Under-5 activities ready. Install the 1.6 participant APK on the phone.
pause
exit /b 0

:closed
echo Backend is ready. The age-3 preview is unavailable.
echo Review the child study's age limits, approval reference and enrollment dates in the admin app.
echo The age-3 preview checks enrollment without creating a participant or session.
pause
exit /b 2

:wrongFolder
echo Select the existing server folder containing docker-compose.prod.yml and the backend source.
goto failed

:noDatabase
echo Start Docker Desktop and your usual AdaptIQ server, then run this update again.

:failed
echo Update did not complete. Read the message above.
pause
exit /b 1
