$ErrorActionPreference = "Stop"

$RootDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$JarPath = Join-Path $RootDir "mat-importer\target\backgammon-mat-importer-0.1.0-SNAPSHOT.jar"

if (-not (Test-Path $JarPath)) {
    Write-Host "Building mat-importer..." -ForegroundColor Cyan
    Push-Location $RootDir
    try {
        mvn -pl mat-importer -am package -DskipTests
        if ($LASTEXITCODE -ne 0) {
            Write-Error "Failed to build mat-importer."
            exit $LASTEXITCODE
        }
    } finally {
        Pop-Location
    }
}

& java -jar $JarPath @args
exit $LASTEXITCODE
