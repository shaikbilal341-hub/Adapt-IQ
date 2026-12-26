param([Parameter(Mandatory=$true)][uri]$ServerUrl, [ValidateSet('Participant','Admin','Both')][string]$App='Both')
$ErrorActionPreference = 'Stop'
if ($ServerUrl.Scheme -ne 'https' -or $ServerUrl.UserInfo -or $ServerUrl.Query -or $ServerUrl.Fragment) { throw 'Enter a public HTTPS server URL.' }
foreach ($name in @('RELEASE_KEYSTORE_PATH','RELEASE_KEY_ALIAS','RELEASE_KEYSTORE_PASSWORD','RELEASE_KEY_PASSWORD')) {
    if (-not [Environment]::GetEnvironmentVariable($name)) { throw "Set $name before release signing." }
}
if (-not (Test-Path -LiteralPath $env:RELEASE_KEYSTORE_PATH -PathType Leaf)) { throw 'Private keystore file missing.' }
$modules = switch ($App) { Participant { 'app' }; Admin { 'admin' }; Both { 'app'; 'admin' } }
Push-Location (Join-Path $PSScriptRoot '..')
try {
    $tasks = @($modules | ForEach-Object { ":${_}:assembleRelease" })
    .\gradlew.bat @tasks "-PprodBackendUrl=$($ServerUrl.AbsoluteUri)"
    if ($LASTEXITCODE -ne 0) { throw 'Gradle build failed.' }
    foreach ($module in $modules) { Get-Item "$module/build/outputs/apk/release/$module-release.apk" }
} finally { Pop-Location }
