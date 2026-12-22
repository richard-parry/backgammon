param(
    [Alias("Profile", "p")]
    [ValidateNotNullOrEmpty()]
    [string]$SpringProfile = "local"
)

$ErrorActionPreference = "Stop"

$RootDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$AuthDir = Join-Path $RootDir "auth-service"
$BackendDir = Join-Path $RootDir "backend"
$FrontendDir = Join-Path $RootDir "frontend"

if (-not (Get-Command mvn -ErrorAction SilentlyContinue)) {
    Write-Error "Maven (mvn) is not installed or not in PATH."
    exit 1
}

if (-not (Get-Command npm -ErrorAction SilentlyContinue)) {
    Write-Error "npm (Node.js) is not installed or not in PATH."
    exit 1
}

if (-not (Test-Path (Join-Path $FrontendDir "node_modules"))) {
    Write-Host "Installing frontend dependencies..." -ForegroundColor Cyan
    Push-Location $FrontendDir
    try {
        npm install
        if ($LASTEXITCODE -ne 0) {
            Write-Error "npm install failed."
            exit $LASTEXITCODE
        }
    } finally {
        Pop-Location
    }
}

Write-Host "Starting Backgammon auth service (http://localhost:8081, profile: $SpringProfile)..." -ForegroundColor Green
$authProc = Start-Process -FilePath "cmd.exe" `
    -ArgumentList "/c", "mvn spring-boot:run `"-Dspring-boot.run.profiles=$SpringProfile`"" `
    -WorkingDirectory $AuthDir `
    -PassThru `
    -NoNewWindow

Write-Host "Starting Backgammon backend (http://localhost:8080, profile: $SpringProfile)..." -ForegroundColor Green
$backendProc = Start-Process -FilePath "cmd.exe" `
    -ArgumentList "/c", "mvn spring-boot:run `"-Dspring-boot.run.profiles=$SpringProfile`"" `
    -WorkingDirectory $BackendDir `
    -PassThru `
    -NoNewWindow

Write-Host "Starting Backgammon frontend (http://localhost:5173)..." -ForegroundColor Green
$frontendProc = Start-Process -FilePath "cmd.exe" `
    -ArgumentList "/c", "npm run dev" `
    -WorkingDirectory $FrontendDir `
    -PassThru `
    -NoNewWindow

Write-Host ""
Write-Host "All services are starting:" -ForegroundColor Yellow
Write-Host "  Auth:     http://localhost:8081 (profile: $SpringProfile)"
Write-Host "  Backend:  http://localhost:8080 (profile: $SpringProfile)"
Write-Host "  Frontend: http://localhost:5173"
Write-Host "Press Ctrl+C to stop all services." -ForegroundColor Yellow
Write-Host ""

try {
    while (-not $authProc.HasExited -and -not $backendProc.HasExited -and -not $frontendProc.HasExited) {
        Start-Sleep -Milliseconds 500
    }
} finally {
    Write-Host "`nStopping services..." -ForegroundColor Cyan
    foreach ($proc in @($authProc, $backendProc, $frontendProc)) {
        if ($proc -and -not $proc.HasExited) {
            taskkill /PID $proc.Id /T /F 2>$null | Out-Null
        }
    }
}
