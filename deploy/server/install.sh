#!/usr/bin/env bash
# Installs or updates Money Monkey on a small server of your own (AlmaLinux/RHEL 9 or Ubuntu/Debian), running on
# SQLite: the app as a systemd service, nginx in front of it on 127.0.0.1:8080, and a nightly database backup.
#
# nginx listens on this machine only. The site reaches the internet through a Cloudflare Tunnel (cloudflared),
# which needs no open port and works behind a provider's shared IP; Cloudflare holds the HTTPS certificate.
# Setting up the tunnel is a one-time step described in the README ("On a server of your own").
#
# Run as root, with the two files build.ps1 made uploaded to /tmp first:
#   /tmp/folio-release.tgz   the app
#   /tmp/folio.env           its settings; only read on the first install (later runs keep /etc/folio/folio.env)
#
# A version that does not start is taken out again: the one before it and its database come back, and the script ends
# with exit code 3. It also installs folio-update, which can do all this by itself once turned on.
set -euo pipefail

RELEASE=${RELEASE:-/tmp/folio-release.tgz}
UPLOADED_SETTINGS=${UPLOADED_SETTINGS:-/tmp/folio.env}
APP=/opt/folio
DATA=/var/lib/folio
BACKUPS=/var/backups/folio
SETTINGS=/etc/folio/folio.env
PORT=8090
WEB_PORT=8080
HEALTH_SECONDS=${HEALTH_SECONDS:-90}
UNIT_FILE=/etc/systemd/system/folio.service

[ "$(id -u)" = 0 ] || { echo "Run as root (sudo)." >&2; exit 1; }
[ -f "$RELEASE" ] || { echo "Upload the release to $RELEASE first." >&2; exit 1; }

# --- Settings: installed once, then left alone, so an update never resets the allowed email list ----------------
if [ -f "$SETTINGS" ]; then
  [ -f "$UPLOADED_SETTINGS" ] && echo "kept the settings already in $SETTINGS (the uploaded copy was not used)"
elif [ -f "$UPLOADED_SETTINGS" ]; then
  # Read by systemd as root before the service starts, so nobody else needs to see the mail password in it.
  install -d -m 700 "$(dirname "$SETTINGS")"
  (umask 077 && tr -d '\r' < "$UPLOADED_SETTINGS" > "$SETTINGS")
  echo "installed the settings in $SETTINGS"
else
  echo "First install: upload the settings file to $UPLOADED_SETTINGS as well." >&2
  exit 1
fi
rm -f "$UPLOADED_SETTINGS"

setting() { sed -n "s/^$1=//p" "$SETTINGS" | tail -n 1; }
PUBLIC_URL=$(setting Auth__PublicUrl)
HOST=${PUBLIC_URL#*://}
HOST=${HOST%%/*}
[ -n "$HOST" ] || { echo "$SETTINGS has no Auth__PublicUrl." >&2; exit 1; }
if [ -n "$(setting Email__User)" ] && [ -z "$(setting Email__Password)" ]; then
  echo "WARNING: Email__Password is empty in $SETTINGS, so sign-in emails cannot be sent yet."
fi

# --- Packages ---------------------------------------------------------------------------------------------------
if command -v dnf >/dev/null; then
  # The app is built with its own .NET runtime, which still needs the system's Unicode and TLS libraries.
  dnf install -y -q nginx sqlite libicu openssl-libs curl policycoreutils-python-utils >/dev/null
else
  export DEBIAN_FRONTEND=noninteractive
  apt-get update -qq
  apt-get install -y -qq nginx sqlite3 curl \
    "$(apt-cache search --names-only '^libicu[0-9]+$' | cut -d' ' -f1 | sort -V | tail -n 1)" >/dev/null
fi

# --- Swap: a safety net on a server with 1 GB of memory -----------------------------------------------------------
if [ "$(swapon --noheadings | wc -l)" = 0 ] && [ ! -f /swapfile ]; then
  dd if=/dev/zero of=/swapfile bs=1M count=2048 status=none
  chmod 600 /swapfile
  mkswap /swapfile >/dev/null
  swapon /swapfile
  grep -q '^/swapfile ' /etc/fstab || echo '/swapfile none swap defaults 0 0' >> /etc/fstab
  echo "added 2 GB of swap"
fi

# --- Account and folders ----------------------------------------------------------------------------------------
id folio >/dev/null 2>&1 || useradd --system --home-dir "$DATA" --shell /usr/sbin/nologin folio
install -d -o folio -g folio -m 750 "$DATA" "$BACKUPS"
install -d -m 755 "$APP"

stage=$(mktemp -d)
swapping=no

healthy() {
  for _ in $(seq 1 "$HEALTH_SECONDS"); do
    curl -fsS --max-time 5 "http://127.0.0.1:$PORT/health" >/dev/null 2>&1 && return 0
    sleep 1
  done
  return 1
}

# Undoes a swap that did not end in a running app. A first install has nothing to go back to and is left as it is.
put_back() {
  if [ ! -d "$APP/app.previous" ]; then
    systemctl start folio
    echo "The app is NOT running: see journalctl -u folio -n 50" >&2
    return
  fi
  echo "The new version did not start. Its last messages:" >&2
  journalctl -u folio -n 20 --no-pager >&2
  systemctl stop folio
  rm -rf "$APP/app"
  mv "$APP/app.previous" "$APP/app"
  [ -f "$stage/folio.service.previous" ] && cp -p "$stage/folio.service.previous" "$UNIT_FILE"
  # The new version may already have changed the database in a way the old one cannot read.
  if [ -f "$APP/data.previous/folio.db" ]; then
    rm -f "$DATA/folio.db" "$DATA/folio.db-wal" "$DATA/folio.db-shm"
    cp -p "$APP/data.previous/"folio.db* "$DATA/"
  fi
  rm -rf "$APP/data.previous"
  command -v restorecon >/dev/null && restorecon -R "$APP" "$DATA" "$UNIT_FILE"
  systemctl daemon-reload
  systemctl reset-failed folio
  systemctl start folio
  if healthy; then
    echo "The version before it is back and running, with its database as it was." >&2
  else
    echo "The version before it is back but NOT running: see journalctl -u folio -n 50" >&2
  fi
}

finish() {
  local code=$?
  trap - EXIT
  set +e
  if [ "$swapping" = yes ]; then
    put_back
    code=3
  fi
  rm -rf "$stage"
  exit "$code"
}
trap finish EXIT

tar -xzf "$RELEASE" -C "$stage"
[ -f "$stage/app/Folio.Api" ] || { echo "$RELEASE is not a Money Monkey release." >&2; exit 1; }
chown -R root:root "$stage/app"
chmod -R a+rX "$stage/app"
chmod 755 "$stage/app/Folio.Api"

# --- The service ------------------------------------------------------------------------------------------------
[ -f "$UNIT_FILE" ] && cp -p "$UNIT_FILE" "$stage/folio.service.previous"
cat > "$UNIT_FILE" <<UNIT
[Unit]
Description=Money Monkey portfolio tracker
After=network-online.target
Wants=network-online.target

[Service]
User=folio
Group=folio
WorkingDirectory=$APP/app
ExecStart=$APP/app/Folio.Api
Environment=ASPNETCORE_ENVIRONMENT=Production
Environment=ASPNETCORE_URLS=http://127.0.0.1:$PORT
Environment=Database__Provider=Sqlite
Environment=Database__SqliteFile=$DATA/folio.db
# nginx, on this machine, is the only proxy whose forwarded client address and scheme are believed.
Environment=Auth__TrustedProxies__0=127.0.0.1
Environment=Auth__InboxUrl=
# Logs go to the journal: journalctl -u folio
Environment=LogFile__Path=
# A small server: one garbage-collector heap that gives memory back.
Environment=DOTNET_gcServer=0
Environment=DOTNET_GCConserveMemory=5
EnvironmentFile=-$APP/app/build.env
EnvironmentFile=$SETTINGS
Restart=always
RestartSec=5
MemoryHigh=350M
MemoryMax=500M
NoNewPrivileges=true
ProtectSystem=strict
ProtectHome=true
PrivateTmp=true
ReadWritePaths=$DATA

[Install]
WantedBy=multi-user.target
UNIT

# --- Backups: a consistent copy every night while the app runs, kept for 30 days ----------------------------------
cat > /usr/local/bin/folio-backup <<BACKUP
#!/usr/bin/env bash
# Copies the database with SQLite's own backup, which is safe while the app is writing. Run as the folio user
# (runuser -u folio -- folio-backup): as root it would leave files beside the database the app cannot write to.
set -euo pipefail
# Started from a folder the folio user cannot enter (root's home), find would fail on its way back to it.
cd /
[ -f $DATA/folio.db ] || { echo "no database yet"; exit 0; }
file=$BACKUPS/folio-\$(date +%Y-%m-%d-%H%M%S).db
sqlite3 $DATA/folio.db ".timeout 20000" ".backup '\$file'"
[ "\$(sqlite3 "\$file" 'pragma integrity_check')" = ok ] || { echo "backup \$file failed its integrity check" >&2; exit 1; }
find $BACKUPS -name 'folio-*.db' -mtime +30 -delete
echo "saved \$file"
BACKUP
chmod 755 /usr/local/bin/folio-backup

cat > /usr/local/bin/folio-restore <<RESTORE
#!/usr/bin/env bash
# Replaces the whole database with a backup file. Run as root: folio-restore $BACKUPS/folio-<date>.db
set -euo pipefail
source=\${1:?give the backup file to restore}
[ "\$(sqlite3 "\$source" 'pragma integrity_check')" = ok ] || { echo "\$source is not a sound database" >&2; exit 1; }
systemctl stop folio
[ -f $DATA/folio.db ] && cp -p $DATA/folio.db $BACKUPS/before-restore-\$(date +%Y-%m-%d-%H%M%S).db
# The log files beside the database belong to the one being replaced and must not be replayed onto the backup.
rm -f $DATA/folio.db-wal $DATA/folio.db-shm
install -o folio -g folio -m 640 "\$source" $DATA/folio.db
command -v restorecon >/dev/null && restorecon $DATA/folio.db
systemctl start folio
echo "restored \$source"
RESTORE
chmod 755 /usr/local/bin/folio-restore

cat > /etc/systemd/system/folio-backup.service <<UNIT
[Unit]
Description=Back up the Money Monkey database

[Service]
Type=oneshot
User=folio
Group=folio
ExecStart=/usr/local/bin/folio-backup
UNIT

cat > /etc/systemd/system/folio-backup.timer <<UNIT
[Unit]
Description=Back up the Money Monkey database every night

[Timer]
OnCalendar=*-*-* 03:30:00
Persistent=true

[Install]
WantedBy=timers.target
UNIT

# --- Updates: off until "folio-update on" ---------------------------------------------------------------------------
# Written beside its final place and moved there, because an update runs this script from inside the old copy.
cat > /usr/local/bin/.folio-update.new <<'UPDATE'
#!/usr/bin/env bash
# Keeps Money Monkey up to date from its GitHub releases. The server asks GitHub; GitHub knows nothing about the
# server, and no account or token is involved. A release is installed only if its signed proof says that this
# repository's release workflow built it on GitHub from the tag of the same name.
#
#   folio-update on       look for a new version every ten minutes
#   folio-update off      stop looking
#   folio-update now      look once, and try again a version that failed before
#   folio-update status   what is installed, what is published, and whether it looks by itself
set -euo pipefail

REPO=andreschardong/money-monkey
VERSION_FILE=/opt/folio/app/version.txt
STATE=/var/lib/folio-update
# GitHub's own tool checks the proof. It is fixed to one version, known by its checksum.
GH_VERSION=2.102.0
GH_SHA256=bb766f710eef8ede859c18578c72c327597cd4c8a85b06001b1f3843c6019386
GH=/usr/local/lib/folio/gh-$GH_VERSION

[ "$(id -u)" = 0 ] || { echo "Run as root (sudo)." >&2; exit 1; }
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
install -d -m 700 "$STATE"

web() { curl --proto '=https' --proto-redir '=https' --tlsv1.2 -fsS --retry 3 --max-time 600 "$@"; }

installed() { cat "$VERSION_FILE" 2>/dev/null || echo 0.0.0; }

# The newest published version, or nothing. /releases/latest redirects to it, with no limit on how often to ask.
published() {
  local tag
  tag=$(web -o /dev/null -w '%{redirect_url}' "https://github.com/$REPO/releases/latest")
  tag=${tag##*/tag/v}
  [[ $tag =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] && echo "$tag" || true
}

newer() { [ "$1" != "$2" ] && [ "$(printf '%s\n%s\n' "$1" "$2" | sort -V | tail -n 1)" = "$1" ]; }

get_gh() {
  [ -x "$GH" ] && return
  [ "$(uname -m)" = x86_64 ] || { echo "Releases are built for x86-64 only." >&2; exit 1; }
  local name=gh_${GH_VERSION}_linux_amd64
  web -L -o "$work/gh.tgz" "https://github.com/cli/cli/releases/download/v$GH_VERSION/$name.tar.gz"
  echo "$GH_SHA256  $work/gh.tgz" | sha256sum -c --quiet
  tar -xzf "$work/gh.tgz" -C "$work" "$name/bin/gh"
  install -D -m 755 "$work/$name/bin/gh" "$GH"
}

# With an empty environment and home, so the tool has nothing of this machine's to read or send.
verified() {
  env -i PATH=/usr/bin:/bin HOME="$work" GH_TELEMETRY=false GH_NO_UPDATE_NOTIFIER=1 \
    "$GH" attestation verify "$work/folio-release.tgz" --bundle "$work/proof.json" --repo "$REPO" \
    --signer-workflow "$REPO/.github/workflows/release.yml" --source-ref "refs/tags/v$1" --deny-self-hosted-runners
}

look() {
  local by_hand=$1 version
  exec 9> /run/folio-update.lock
  flock -n 9 || { echo "Another update is running."; return; }

  version=$(published)
  [ -n "$version" ] || { echo "Nothing is published yet."; return; }
  newer "$version" "$(installed)" || { echo "Version $(installed) is up to date."; return; }
  if [ "$by_hand" = no ]; then
    [ "$(cat "$STATE/failed" 2>/dev/null)" != "$version" ] ||
      { echo "Version $version did not start here before. Try it again with: folio-update now"; return; }
    # A download or a check that went wrong is tried again, but not every ten minutes.
    [ -z "$(find "$STATE/held" -mmin -360 2>/dev/null)" ] || [ "$(cat "$STATE/held")" != "$version" ] ||
      { echo "Version $version could not be checked; trying again within six hours."; return; }
  fi

  echo "Installing version $version over $(installed)."
  echo "$version" > "$STATE/held"
  get_gh
  local from=https://github.com/$REPO/releases/download/v$version
  web -L -o "$work/proof.json" "$from/folio-release.sigstore.json"
  web -L -o "$work/folio-release.tgz" "$from/folio-release.tgz"
  verified "$version" || { echo "REFUSED: version $version has no valid proof of where it was built." >&2; return 1; }

  tar -xzf "$work/folio-release.tgz" -C "$work" install.sh
  local code=0
  RELEASE=$work/folio-release.tgz UPLOADED_SETTINGS=$work/none bash "$work/install.sh" 9>&- || code=$?
  [ "$code" != 3 ] || echo "$version" > "$STATE/failed"
  [ "$code" = 0 ] || return "$code"
  rm -f "$STATE/held" "$STATE/failed"
}

case "${1:-}" in
  on)
    get_gh
    systemctl enable --now folio-update.timer
    echo "On: new versions install themselves. See them with: journalctl -u folio-update"
    ;;
  off)
    systemctl disable --now folio-update.timer
    echo "Off: version $(installed) stays until you install another."
    ;;
  now) look yes ;;
  timer) look no ;;
  status)
    echo "installed: $(installed)"
    echo "published: $(published)"
    echo "by itself: $(systemctl is-active --quiet folio-update.timer && echo on || echo off)"
    ;;
  *) echo "usage: folio-update on|off|now|status" >&2; exit 2 ;;
esac
UPDATE
chmod 755 /usr/local/bin/.folio-update.new
mv /usr/local/bin/.folio-update.new /usr/local/bin/folio-update

cat > /etc/systemd/system/folio-update.service <<UNIT
[Unit]
Description=Install a new version of Money Monkey, if there is one
After=network-online.target
Wants=network-online.target

[Service]
Type=oneshot
ExecStart=/usr/local/bin/folio-update timer
UNIT

cat > /etc/systemd/system/folio-update.timer <<UNIT
[Unit]
Description=Look for a new version of Money Monkey

[Timer]
OnCalendar=*:0/10
RandomizedDelaySec=120

[Install]
WantedBy=timers.target
UNIT

# --- nginx: one file per site, on this machine only ---------------------------------------------------------------
nginx_sites=/etc/nginx/conf.d
[ -d /etc/nginx/sites-enabled ] && rm -f /etc/nginx/sites-enabled/default
cat > "$nginx_sites/folio.conf" <<NGINX
# Money Monkey, reached through the Cloudflare Tunnel. Cloudflare passes the visitor's address in CF-Connecting-IP.
server {
    listen 127.0.0.1:$WEB_PORT;
    server_name $HOST;
    client_max_body_size 10m;
    server_tokens off;

    location / {
        proxy_pass http://127.0.0.1:$PORT;
        proxy_http_version 1.1;
        proxy_set_header Host \$host;
        proxy_set_header X-Forwarded-For \$http_cf_connecting_ip;
        proxy_set_header X-Forwarded-Proto https;
        proxy_read_timeout 300s;
    }
}
NGINX
if command -v getenforce >/dev/null && [ "$(getenforce)" != Disabled ]; then
  # nginx may connect to the apps on this machine, and listen on the site port.
  setsebool -P httpd_can_network_connect 1
  semanage port -l | grep -E "^http_port_t .*\b$WEB_PORT\b" >/dev/null ||
    semanage port -a -t http_port_t -p tcp "$WEB_PORT" 2>/dev/null ||
    semanage port -m -t http_port_t -p tcp "$WEB_PORT"
fi
nginx -t 2>/dev/null || { nginx -t; echo "nginx refuses its configuration." >&2; exit 1; }

# --- Swap the new version in, with a copy of the database taken first ---------------------------------------------
systemctl daemon-reload
if [ -f "$DATA/folio.db" ]; then
  runuser -u folio -- /usr/local/bin/folio-backup
fi
# An earlier run cut off halfway may have left the app under its other name.
[ ! -d "$APP/app" ] && [ -d "$APP/app.previous" ] && mv "$APP/app.previous" "$APP/app"
rm -rf "$APP/app.previous" "$APP/data.previous"

swapping=yes
systemctl stop folio 2>/dev/null || true
if [ -f "$DATA/folio.db" ]; then
  install -d -m 700 "$APP/data.previous"
  cp -p "$DATA/"folio.db* "$APP/data.previous/"
fi
[ -d "$APP/app" ] && mv "$APP/app" "$APP/app.previous"
mv "$stage/app" "$APP/app"
command -v restorecon >/dev/null && restorecon -R "$APP" "$DATA" "$BACKUPS" /usr/local/bin

systemctl enable --now folio >/dev/null 2>&1
systemctl enable --now folio-backup.timer >/dev/null 2>&1
systemctl enable nginx >/dev/null 2>&1
systemctl reload nginx 2>/dev/null || systemctl restart nginx

healthy || exit 1
swapping=no
rm -rf "$APP/app.previous" "$APP/data.previous"
rm -f "$RELEASE"
echo "health: $(curl -fsS "http://127.0.0.1:$PORT/health" 2>&1 || echo DOWN, see journalctl -u folio -n 50)"
echo "through nginx: $(curl -fsS -H "Host: $HOST" "http://127.0.0.1:$WEB_PORT/health" 2>&1 || echo DOWN)"
echo "version: $(curl -fsS "http://127.0.0.1:$PORT/api/version" 2>/dev/null || echo unknown)"
echo "services: folio=$(systemctl is-active folio) nginx=$(systemctl is-active nginx) backup timer=$(systemctl is-active folio-backup.timer)"
echo "address: https://$HOST once the Cloudflare Tunnel sends it to http://127.0.0.1:$WEB_PORT"
