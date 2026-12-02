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
set -euo pipefail

RELEASE=${RELEASE:-/tmp/folio-release.tgz}
UPLOADED_SETTINGS=${UPLOADED_SETTINGS:-/tmp/folio.env}
APP=/opt/folio
DATA=/var/lib/folio
BACKUPS=/var/backups/folio
SETTINGS=/etc/folio/folio.env
PORT=8090
WEB_PORT=8080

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
trap 'rm -rf "$stage"' EXIT
tar -xzf "$RELEASE" -C "$stage"
[ -f "$stage/app/Folio.Api" ] || { echo "$RELEASE is not a Money Monkey release." >&2; exit 1; }
chown -R root:root "$stage/app"
chmod -R a+rX "$stage/app"
chmod 755 "$stage/app/Folio.Api"

# --- The service ------------------------------------------------------------------------------------------------
cat > /etc/systemd/system/folio.service <<UNIT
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
systemctl stop folio 2>/dev/null || true
rm -rf "$APP/app"
mv "$stage/app" "$APP/app"
command -v restorecon >/dev/null && restorecon -R "$APP" "$DATA" "$BACKUPS" /usr/local/bin/folio-backup /usr/local/bin/folio-restore
rm -f "$RELEASE"

systemctl enable --now folio >/dev/null 2>&1
systemctl enable --now folio-backup.timer >/dev/null 2>&1
systemctl enable nginx >/dev/null 2>&1
systemctl reload nginx 2>/dev/null || systemctl restart nginx

for _ in $(seq 1 90); do
  curl -fsS "http://127.0.0.1:$PORT/health" >/dev/null 2>&1 && break
  sleep 1
done
echo "health: $(curl -fsS "http://127.0.0.1:$PORT/health" 2>&1 || echo DOWN, see journalctl -u folio -n 50)"
echo "through nginx: $(curl -fsS -H "Host: $HOST" "http://127.0.0.1:$WEB_PORT/health" 2>&1 || echo DOWN)"
echo "version: $(curl -fsS "http://127.0.0.1:$PORT/api/version" 2>/dev/null || echo unknown)"
echo "services: folio=$(systemctl is-active folio) nginx=$(systemctl is-active nginx) backup timer=$(systemctl is-active folio-backup.timer)"
echo "address: https://$HOST once the Cloudflare Tunnel sends it to http://127.0.0.1:$WEB_PORT"
