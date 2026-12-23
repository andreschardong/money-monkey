#!/usr/bin/env bash
# Installs the release on a machine made to be thrown away (CI's), then plays through updates: one with no valid proof,
# a good one, one that does not start and ruins the database, and an older one. Run as root after build.ps1 -AppOnly.
set -euo pipefail
[ "${THROWAWAY_MACHINE:-}" = yes ] || { echo "Changes the whole machine: set THROWAWAY_MACHINE=yes on one you can lose." >&2; exit 1; }
[ ! -e /etc/folio ] && [ ! -e /opt/folio ] || { echo "Money Monkey is installed here; not touching it." >&2; exit 1; }

root=$(cd "$(dirname "$0")/../.." && pwd)
archive=$root/release/folio-release.tgz
db=/var/lib/folio/folio.db
export HEALTH_SECONDS=30
t=$(mktemp -d)
trap 'rm -rf "$t"' EXIT

check() { if [ "$2" = "$3" ]; then echo "ok    $1"; else echo "FAIL  $1: expected '$3', got '$2'" >&2; exit 1; fi; }
version() { cat /opt/folio/app/version.txt; }
health() { curl -fsS -o /dev/null -w '%{http_code}' http://127.0.0.1:8080/health -H 'Host: moneymonkey.example.com' || true; }
rows() { runuser -u folio -- sqlite3 "$db" 'select count(*) from kept'; }

# --- First install ----------------------------------------------------------------------------------------------
cp "$archive" "$t/first.tgz"
printf 'Auth__PublicUrl=https://moneymonkey.example.com\nAuth__PasskeyDomain=moneymonkey.example.com\nMarketData__EnableScheduler=false\n' > "$t/folio.env"
built=$(tar -xzOf "$archive" app/version.txt)
RELEASE=$t/first.tgz UPLOADED_SETTINGS=$t/folio.env bash "$root/deploy/server/install.sh"
check "the app answers through nginx" "$(health)" 200
check "the version is the one built" "$(version)" "$built"
check "the settings are for root only" "$(stat -c '%a %U' /etc/folio/folio.env)" "600 root"
check "updates are off until asked for" "$(systemctl is-enabled folio-update.timer 2>/dev/null || true)" disabled
runuser -u folio -- sqlite3 "$db" 'create table kept(x); insert into kept values (1)'

# --- A pretend GitHub, for this repository's releases only --------------------------------------------------------
mkdir "$t/bin" "$t/web"
cat > "$t/bin/curl" <<STUB
#!/usr/bin/env bash
out=; url=; previous=
for a in "\$@"; do [ "\$previous" = -o ] && out=\$a; case \$a in https://*) url=\$a;; esac; previous=\$a; done
case \$url in
  https://github.com/andreschardong/money-monkey/releases/latest) printf 'https://github.com/andreschardong/money-monkey/releases/tag/v%s' "\$(cat $t/web/latest)";;
  https://github.com/andreschardong/money-monkey/releases/download/*) cp "$t/web/\${url##*/}" "\$out";;
  *) exec /usr/bin/curl "\$@";;
esac
STUB
chmod 755 "$t/bin/curl"
export PATH=$t/bin:$PATH
publish() { # version, and optionally a program to put in place of the app
  rm -rf "$t/new"; mkdir "$t/new"; tar -xzf "$archive" -C "$t/new"
  echo "$1" > "$t/new/app/version.txt"
  [ -z "${2:-}" ] || cp "$2" "$t/new/app/Folio.Api"
  tar -czf "$t/web/folio-release.tgz" -C "$t/new" app install.sh
  echo '{}' > "$t/web/folio-release.sigstore.json"
  echo "$1" > "$t/web/latest"
}
update() { local code=0; folio-update "$1" > "$t/log" 2>&1 || code=$?; sed 's/^/      | /' "$t/log" >&2; echo "$code"; }

# --- GitHub's real tool, and a release nobody signed --------------------------------------------------------------
publish 99.0.0
check "updates turn on" "$(update on)" 0
check "the timer runs" "$(systemctl is-active folio-update.timer)" active
check "a release with no proof is refused" "$(update now)" 1
grep -q REFUSED "$t/log"
check "and nothing changed" "$(version)" "$built"
check "nor is it fetched again right away" "$(update timer)" 0
grep -q 'could not be checked' "$t/log"

# --- From here the proof is taken as good, as long as the right one was asked for ---------------------------------
for gh in /usr/local/lib/folio/gh-*; do
  cat > "$gh" <<'STUB'
#!/usr/bin/env bash
case "$*" in
  "attestation verify "*" --repo andreschardong/money-monkey --signer-workflow andreschardong/money-monkey/.github/workflows/release.yml --source-ref refs/tags/v99.0."[01]" --deny-self-hosted-runners") exit 0;;
  *) echo "unexpected: $*" >&2; exit 1;;
esac
STUB
done
check "a good release installs" "$(update now)" 0
check "it is the new version" "$(version) $(health)" "99.0.0 200"
check "with the same data" "$(rows)" 1
check "and is then up to date" "$(update timer)" 0
grep -q 'up to date' "$t/log"

printf '#!/bin/sh\necho ruined > %s\nexit 1\n' "$db" > "$t/broken"
publish 99.0.1 "$t/broken"
check "a release that does not start ends with code 3" "$(update timer)" 3
check "the version before it is back" "$(version) $(health)" "99.0.0 200"
check "with its data" "$(rows)" 1
check "nothing of the attempt is left" "$(ls /opt/folio)" app
check "it is not tried again by itself" "$(update timer)" 0
grep -q 'did not start here before' "$t/log"

publish 98.0.0
check "an older release is left alone" "$(update now) $(version)" "0 99.0.0"
check "updates turn off" "$(update off) $(systemctl is-active folio-update.timer || true)" "0 inactive"
echo "All server checks passed."
