<#
.SYNOPSIS
    Builds Money Monkey for a Linux server of your own and writes the two files install.sh expects:
    release\folio-release.tgz (the app, with its own .NET runtime) and release\folio.env (its settings).
.DESCRIPTION
    The settings file is filled from .env: the host name, the allowed email list, the Gmail address that sends
    sign-in emails, the Android app builds and the backup quote key. The Gmail app password is left empty for you to
    type in. An existing release\folio.env is kept, so what you typed survives a rebuild.

    Both files go to the server's /tmp; install.sh reads the settings on the first install only, and later the
    server's own /etc/folio/folio.env is the one to edit.

    The archive also carries install.sh and the version, for a server that updates itself (folio-update). With -AppOnly
    neither .env nor folio.env is read or written, so nothing private is near the build: GitHub builds releases that way.
.EXAMPLE
    .\deploy\server\build.ps1
    scp release\folio-release.tgz release\folio.env deploy\server\install.sh <user>@<server>:/tmp/
    ssh <user>@<server> "sudo bash /tmp/install.sh"
#>
param(
    # The public host name (FOLIO_HOSTNAME in .env when not given).
    [string] $Hostname,
    # Who may sign in, comma-separated (FOLIO_ALLOWED_EMAILS in .env when not given).
    [string] $AllowedEmails,
    # Where the session cookie goes: empty for this host only, or a parent domain (example.com) so another app on a
    # name under it can use this sign-in.
    [string] $CookieDomain = '',
    # Only the archive: no settings are read or written.
    [switch] $AppOnly
)

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$release = Join-Path $root 'release'
$stage = Join-Path $release 'server'

$dotEnv = @{}
$envFile = Join-Path $root '.env'
if (-not $AppOnly -and (Test-Path $envFile)) {
    foreach ($line in Get-Content $envFile) {
        if ($line -match '^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*?)\s*$') { $dotEnv[$Matches[1]] = $Matches[2] }
    }
}

function Assert-Step([string] $Step) {
    if ($LASTEXITCODE -ne 0) { throw "$Step failed (exit code $LASTEXITCODE)" }
}

# --- The app ---------------------------------------------------------------------------------------------------
if (Test-Path $stage) { Remove-Item -Recurse -Force $stage }
New-Item -ItemType Directory -Force (Join-Path $stage 'app') | Out-Null

Push-Location (Join-Path $root 'web')
try {
    npx ng build --configuration production
    Assert-Step 'ng build'
}
finally { Pop-Location }

$sha = (git -C $root rev-parse --short=7 HEAD 2>$null)
$project = Join-Path $root 'src/Folio.Api/Folio.Api.csproj'
# The bundled runtime follows the ASP.NET Core packages. Left alone it is whatever this PC's SDK knows about, which can
# be an older one that security updates to the packages do not reach.
$runtime = (Select-Xml -Path $project -XPath "//PackageReference[@Include='Microsoft.AspNetCore.Identity.EntityFrameworkCore']/@Version").Node.Value
if (-not $runtime) { throw "No ASP.NET Core package version found in $project." }
dotnet publish $project -c Release -r linux-x64 --self-contained true `
    -o (Join-Path $stage 'app') "-p:SourceRevisionId=$sha" "-p:RuntimeFrameworkVersion=$runtime" --nologo -v q
Assert-Step 'dotnet publish'
Copy-Item -Recurse -Force (Join-Path $root 'web/dist/folio-web/browser') (Join-Path $stage 'app/wwwroot')
# Shown by GET /api/version; the container image sets the same variable.
[IO.File]::WriteAllText((Join-Path $stage 'app/build.env'), "App__BuiltAt=$((Get-Date).ToUniversalTime().ToString('yyyy-MM-ddTHH:mm:ssZ'))`n")
# Read on the server by folio-update, to tell whether a release is newer than what is installed.
$version = (Select-Xml -Path (Join-Path $root 'Directory.Build.props') -XPath '//Version').Node.InnerText
[IO.File]::WriteAllText((Join-Path $stage 'app/version.txt'), "$version`n")
Copy-Item (Join-Path $PSScriptRoot 'install.sh') $stage

$archive = Join-Path $release 'folio-release.tgz'
# From inside the folder and by relative names: GNU tar takes the colon in C:\ for the name of another machine.
Push-Location $stage
try {
    tar -czf ../folio-release.tgz app install.sh
    Assert-Step 'tar'
}
finally { Pop-Location }

if ($AppOnly) {
    Write-Host "Built $archive ($version, $([math]::Round((Get-Item $archive).Length / 1MB)) MB)."
    return
}

# --- Its settings ------------------------------------------------------------------------------------------------
$settings = Join-Path $release 'folio.env'
if (Test-Path $settings) {
    Write-Host "Kept $settings as it is."
}
else {
    if (-not $Hostname) { $Hostname = $dotEnv['FOLIO_HOSTNAME'] }
    if (-not $Hostname) { throw 'Give -Hostname (e.g. moneymonkey.example.com) or set FOLIO_HOSTNAME in .env.' }
    $gmail = $dotEnv['FOLIO_GMAIL_USER']
    if (-not $gmail) { throw 'Set FOLIO_GMAIL_USER in .env: the Gmail address that sends sign-in emails.' }
    if (-not $PSBoundParameters.ContainsKey('AllowedEmails')) { $AllowedEmails = $dotEnv['FOLIO_ALLOWED_EMAILS'] }

    $lines = @(
        "# Money Monkey on this server. Read when the service starts: sudo systemctl restart folio after a change.",
        "Auth__PublicUrl=https://$Hostname",
        "Auth__PasskeyDomain=$Hostname",
        "# Empty keeps the session cookie on this host; a parent domain (example.com) shares it with the names under it.",
        "Auth__CookieDomain=$CookieDomain",
        "# Who may sign in, comma-separated. Empty lets anyone with an email address in.",
        "Auth__AllowedEmails=$AllowedEmails",
        "Auth__AndroidApps=$($dotEnv['FOLIO_ANDROID_APPS'])",
        "Email__Host=smtp.gmail.com",
        "Email__Port=587",
        "Email__Security=StartTls",
        "Email__User=$gmail",
        "# The 16-character Gmail app password (Google Account, Security, 2-Step Verification, App passwords).",
        "Email__Password=",
        "Email__From=Money Monkey <$gmail>",
        "MarketData__AlphaVantageApiKey=$($dotEnv['ALPHAVANTAGE_API_KEY'])",
        "TZ=America/Toronto"
    )
    [IO.File]::WriteAllText($settings, (($lines -join "`n") + "`n"))
    $count = @($AllowedEmails -split '[,;]' | Where-Object { $_.Trim() }).Count
    Write-Host "Wrote $settings with $count allowed address(es). Type the Gmail app password into it before uploading."
}

Write-Host "Built $archive ($([math]::Round((Get-Item $archive).Length / 1MB)) MB)."
