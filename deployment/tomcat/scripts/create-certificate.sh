#!/usr/bin/env bash
# Creates the HTTPS key and self-signed certificate Tomcat serves on https://localhost:8443:
#   conf/ssl/candidatelite.key   RSA 3072 private key (readable by you only)
#   conf/ssl/candidatelite.crt   X.509 certificate, valid 365 days, for localhost / 127.0.0.1 / ::1
# The zip already contains a pair (made by package-tomcat.sh), so the interviewer's machine needs
# no openssl. bin/tomcat.sh start runs this only when the files are missing; --force replaces
# them (renewal, or your own key instead of the bundled one). Works with OpenSSL and LibreSSL.
# CERT_DIR and CERT_DAYS override the folder and the validity (package-tomcat.sh uses both).
[ -n "${BASH_VERSION:-}" ] || exec bash "$0" "$@"
set -euo pipefail
source "$(dirname "$0")/common.sh"

SSL_DIR="${CERT_DIR:-$CATALINA_BASE/conf/ssl}"
KEY="$SSL_DIR/candidatelite.key"
CRT="$SSL_DIR/candidatelite.crt"
DAYS="${CERT_DAYS:-365}"

if [ -f "$KEY" ] && [ -f "$CRT" ] && [ "${1:-}" != "--force" ]; then
  echo "Certificate already exists: $CRT (use --force to replace it)"; exit 0
fi
command -v openssl >/dev/null \
  || die "No HTTPS certificate in $SSL_DIR and no openssl to create one. Install openssl, or copy conf/ssl/ from the zip."

mkdir -p "$SSL_DIR"; chmod 700 "$SSL_DIR"
CONFIG="$(mktemp)"; trap 'rm -f "$CONFIG"' EXIT
cat > "$CONFIG" <<'CNF'
[req]
distinguished_name = dn
x509_extensions    = server_cert
prompt             = no
[dn]
CN = localhost
O  = CandidateLite
[server_cert]
subjectAltName         = DNS:localhost, IP:127.0.0.1, IP:::1
basicConstraints       = critical, CA:FALSE
keyUsage               = critical, digitalSignature, keyEncipherment
extendedKeyUsage       = serverAuth
subjectKeyIdentifier   = hash
CNF

(umask 077 && openssl req -x509 -newkey rsa:3072 -sha256 -nodes -days "$DAYS" \
    -config "$CONFIG" -keyout "$KEY" -out "$CRT" 2>/dev/null)
chmod 600 "$KEY"; chmod 644 "$CRT"
echo "Created $CRT (valid $DAYS days):"
openssl x509 -in "$CRT" -noout -subject -enddate
