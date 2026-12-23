param(
    [Alias("Profile", "p")]
    [ValidateNotNullOrEmpty()]
    [string]$SpringProfile = "local",

    [Alias("fe", "f")]
    [ValidateSet("react", "angular", "jsf")]
    [string]$Frontend = "react",

    [Alias("s")]
    [switch]$Select
)

$ErrorActionPreference = "Stop"

if ($Select) {
    Write-Host "Select a Backgammon frontend to start:" -ForegroundColor Cyan
    Write-Host "  1) React   (frontend-react/   -> http://localhost:5173)"
    Write-Host "  2) Angular (frontend-angular/ -> http://localhost:4200)"
    Write-Host "  3) JSF     (frontend-jsf/     -> http://localhost:8082)"
    $choice = Read-Host "Enter choice [1-3] (default: 1)"
    switch ($choice.Trim()) {
        ""  { $Frontend = "react" }
        "1" { $Frontend = "react" }
        "2" { $Frontend = "angular" }
        "3" { $Frontend = "jsf" }
        default {
            Write-Error "Invalid selection '$choice'. Please enter 1, 2, or 3."
            exit 1
        }
    }
}

$Frontend = $Frontend.ToLowerInvariant()

$RootDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$AuthDir = Join-Path $RootDir "auth-service"
$BackendDir = Join-Path $RootDir "backend"

switch ($Frontend) {
    "react" {
        $FrontendLabel = "React (Vite)"
        $FrontendDir = Join-Path $RootDir "frontend-react"
        $FrontendUrl = "http://localhost:5173"
        $FrontendCmd = "npm run dev"
        $NeedsNpm = $true
    }
    "angular" {
        $FrontendLabel = "Angular"
        $FrontendDir = Join-Path $RootDir "frontend-angular"
        $FrontendUrl = "http://localhost:4200"
        $FrontendCmd = "npm start"
        $NeedsNpm = $true
    }
    "jsf" {
        $FrontendLabel = "JSF (Spring Boot + JoinFaces)"
        $FrontendDir = Join-Path $RootDir "frontend-jsf"
        $FrontendUrl = "http://localhost:8082"
        $FrontendCmd = "mvn spring-boot:run `"-Dspring-boot.run.profiles=$SpringProfile`""
        $NeedsNpm = $false
    }
}

if (-not (Get-Command mvn -ErrorAction SilentlyContinue)) {
    Write-Error "Maven (mvn) is not installed or not in PATH."
    exit 1
}

if ($NeedsNpm -and -not (Get-Command npm -ErrorAction SilentlyContinue)) {
    Write-Error "npm (Node.js) is not installed or not in PATH."
    exit 1
}

if ($NeedsNpm -and -not (Test-Path (Join-Path $FrontendDir "node_modules"))) {
    Write-Host "Installing $FrontendLabel dependencies in $FrontendDir..." -ForegroundColor Cyan
    Push-Location $FrontendDir
    try {
        cmd /c "npm install"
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

Write-Host "Starting Backgammon frontend [$FrontendLabel] ($FrontendUrl)..." -ForegroundColor Green
$frontendProc = Start-Process -FilePath "cmd.exe" `
    -ArgumentList "/c", $FrontendCmd `
    -WorkingDirectory $FrontendDir `
    -PassThru `
    -NoNewWindow

Write-Host ""
Write-Host "All services are starting:" -ForegroundColor Yellow
Write-Host "  Auth:     http://localhost:8081 (profile: $SpringProfile)"
Write-Host "  Backend:  http://localhost:8080 (profile: $SpringProfile)"
Write-Host "  Frontend: $FrontendUrl ($FrontendLabel)"
Write-Host "Tip: Switch frontend with -Frontend react|angular|jsf or -Select." -ForegroundColor DarkGray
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
