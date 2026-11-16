#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

# Git Bash/MSYS can rewrite OpenSSL's /CN=... subject to a Windows path! (evil!)
# Disable that rewrite for the native openssl.exe used on Windows!
if [[ -n "${MSYSTEM:-}" ]]; then
  export MSYS_NO_PATHCONV=1
  export MSYS2_ARG_CONV_EXCL='*'
fi

if [[ -e local-certs/ca.key || -e local-certs/server.key ]]; then
  echo 'Existing TLS keys found; refusing to overwrite them.' >&2
  exit 1
fi
mkdir -p local-certs
chmod 700 local-certs

openssl req -x509 -newkey rsa:3072 -nodes -sha256 -days 365 \
  -subj '/CN=Mini-SIEM Local Development CA' \
  -addext 'basicConstraints=critical,CA:TRUE' \
  -addext 'keyUsage=critical,keyCertSign,cRLSign' \
  -addext 'subjectKeyIdentifier=hash' \
  -keyout local-certs/ca.key -out local-certs/ca.crt
openssl req -new -newkey rsa:3072 -nodes -sha256 \
  -subj '/CN=db' \
  -keyout local-certs/server.key -out local-certs/server.csr
cat > local-certs/server.ext <<'EXT'
subjectAltName=DNS:db,DNS:localhost,IP:127.0.0.1
extendedKeyUsage=serverAuth
basicConstraints=CA:FALSE
EXT
openssl x509 -req -sha256 -days 365 \
  -in local-certs/server.csr -CA local-certs/ca.crt \
  -CAkey local-certs/ca.key -CAcreateserial \
  -extfile local-certs/server.ext -out local-certs/server.crt
chmod 600 local-certs/ca.key local-certs/server.key
chmod 644 local-certs/ca.crt local-certs/server.crt
rm local-certs/server.csr local-certs/server.ext local-certs/ca.srl
openssl verify -CAfile local-certs/ca.crt local-certs/server.crt
printf '\nGenerated local PostgreSQL TLS certificates in local-certs/. Do not commit this folder.\n'
