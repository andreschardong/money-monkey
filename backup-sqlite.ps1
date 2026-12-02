<#
.SYNOPSIS
  Backs up or restores the SQLite database of the stack in docker-compose.sqlite.yml.

.DESCRIPTION
  The app is stopped for a moment either way. SQLite keeps the latest writes in a log beside the database file
  until it folds them in, which a clean stop does, so the copy taken then is complete.

.EXAMPLE
  .\backup-sqlite.ps1
  Writes backups\folio-<timestamp>.db.

.EXAMPLE
  .\backup-sqlite.ps1 -Restore backups\folio-2026-12-02-1405.db
  Replaces everything in the database with that file.
#>
param(
    [string]$Restore
)

$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

function Invoke-Compose {
    docker compose -f docker-compose.sqlite.yml @args
    if ($LASTEXITCODE -ne 0) { throw "docker compose $($args -join ' ') failed." }
}

if ($Restore) { $source = (Resolve-Path $Restore).Path }

Invoke-Compose stop app
try {
    if ($Restore) {
        Invoke-Compose cp $source app:/app/data/folio.db
        # The copy arrives owned by root, which the app cannot write to; and a log left behind by an unclean stop
        # belongs to the old database, so it must not be replayed onto the restored one.
        Invoke-Compose run --rm --no-deps --user root --entrypoint sh app -c 'rm -f /app/data/folio.db-wal /app/data/folio.db-shm && chown app /app/data/folio.db'
        "Restored $source"
    }
    else {
        New-Item -ItemType Directory -Force backups | Out-Null
        $file = Join-Path 'backups' "folio-$(Get-Date -Format 'yyyy-MM-dd-HHmm').db"
        Invoke-Compose cp app:/app/data/folio.db $file
        "Saved $((Get-Item $file).FullName) ($([math]::Round((Get-Item $file).Length / 1KB)) KB)"
    }
}
finally {
    Invoke-Compose start app
}
