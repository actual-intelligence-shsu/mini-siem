#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

# Use the existing local CA from generate-db-certs.sh. Never commit private keys.
for file in local-certs/ca.key local-certs/ca.crt; do
  [[ -f "$file" ]] || { echo "Missing $file; run scripts/generate-db-certs.sh first." >&2; exit 1; }
done
if [[ -e local-certs/app-server.key || -e local-certs/app-server.crt ]]; then
  echo 'App TLS files already exist; refusing to replace them.' >&2
  exit 1
fi
if [[ -n "${MSYSTEM:-}" ]]; then
  export MSYS_NO_PATHCONV=1 MSYS2_ARG_CONV_EXCL='*'
fi
umask 077
# Keep temporary files in a relative path so native Windows OpenSSL can open them.
# Git Bash /tmp paths can fail when MSYS path conversion is disabled for -subj.
scratch=$(mktemp -d local-certs/.app-cert.XXXXXX)
trap 'rm -rf "$scratch"' EXIT
openssl req -new -newkey rsa:3072 -nodes -sha256 \
  -subj '/CN=localhost' \
  -keyout local-certs/app-server.key -out "$scratch/app.csr"
cat > "$scratch/app.ext" <<'EXT'
subjectAltName=DNS:localhost,IP:127.0.0.1
extendedKeyUsage=serverAuth
basicConstraints=CA:FALSE
EXT
openssl x509 -req -sha256 -days 180 \
  -in "$scratch/app.csr" -CA local-certs/ca.crt \
  -CAkey local-certs/ca.key -CAcreateserial \
  -extfile "$scratch/app.ext" -out local-certs/app-server.crt
chmod 600 local-certs/app-server.key
chmod 644 local-certs/app-server.crt
openssl verify -CAfile local-certs/ca.crt local-certs/app-server.crt
printf '\nApp certificate created for https://localhost:8443.\n'
printf 'Trust local-certs/ca.crt on the demo computer before browser testing!\n'
