<#
.SYNOPSIS
  Runs the engine and API tests under code coverage and fails below the threshold (default 100 %).

.DESCRIPTION
  Runs the API tests on PostgreSQL and again on SQLite. Needs Docker running (the PostgreSQL run starts it with
  Testcontainers). Writes to coverage/:
  `Summary.txt`, `Summary.json`, the merged `Cobertura.xml` (line and branch detail per file) and an HTML
  report in `coverage/Index.html`.
  The web app has its own gate: `cd web; npm run coverage`.

.EXAMPLE
  .\coverage.ps1
  .\coverage.ps1 -SkipBuild -Threshold 98
#>
param(
    [switch]$SkipBuild,
    [double]$Threshold = 100
)

$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

if (-not $SkipBuild) {
    dotnet build Folio.slnx --nologo -v q
    if ($LASTEXITCODE -ne 0) { throw 'Build failed.' }
}

dotnet tool restore | Out-Null
Remove-Item -Recurse -Force coverage -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force coverage | Out-Null

# The API suite runs twice, once on each database the app supports: FOLIO_TEST_DATABASE picks it (see FolioApiFactory).
# Each run covers its own engine's code, so the gate is on the two reports merged.
$runs = @(
    @{ Suite = 'Folio.Core.Tests'; Name = 'Folio.Core.Tests'; Database = '' },
    @{ Suite = 'Folio.Api.Tests'; Name = 'Folio.Api.Tests.postgres'; Database = 'postgres' },
    @{ Suite = 'Folio.Api.Tests'; Name = 'Folio.Api.Tests.sqlite'; Database = 'sqlite' }
)
$previousDatabase = $env:FOLIO_TEST_DATABASE
try {
    foreach ($run in $runs) {
        # The test projects are Microsoft.Testing.Platform executables; running the dll through `dotnet` works on every OS.
        $dll = Join-Path $PSScriptRoot 'tests' $run.Suite 'bin' 'Debug' 'net10.0' "$($run.Suite).dll"
        $report = Join-Path 'coverage' "$($run.Name).cobertura.xml"
        $env:FOLIO_TEST_DATABASE = $run.Database
        dotnet dotnet-coverage collect --settings coverage.settings.xml -f cobertura -o $report dotnet $dll
        if ($LASTEXITCODE -ne 0) { throw "$($run.Name) failed." }
    }
}
finally {
    $env:FOLIO_TEST_DATABASE = $previousDatabase
}

$reports = ($runs | ForEach-Object { Join-Path 'coverage' "$($_.Name).cobertura.xml" }) -join ';'
dotnet reportgenerator "-reports:$reports" '-targetdir:coverage' '-reporttypes:TextSummary;JsonSummary;Html;Cobertura' '-assemblyfilters:+Folio.Api;+Folio.Core' | Out-Null
Get-Content (Join-Path 'coverage' 'Summary.txt')

$summary = (Get-Content (Join-Path 'coverage' 'Summary.json') -Raw | ConvertFrom-Json).summary
$failed = @()
if ($summary.linecoverage -lt $Threshold) { $failed += "lines $($summary.linecoverage) %" }
if ($summary.branchcoverage -lt $Threshold) { $failed += "branches $($summary.branchcoverage) %" }
if ($failed) { throw "Coverage below $Threshold %: $($failed -join ', '). Open coverage\Index.html." }
Write-Host "Coverage gate passed ($Threshold %)." -ForegroundColor Green
