#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

# Repair a legacy local CA certificate without changing its private key.
# Existing database/app server certificates retain valid signatures.
ca=local-certs/ca.crt
key=local-certs/ca.key
backup=local-certs/ca.crt.before-keyusage
for file in "$ca" "$key" local-certs/server.crt local-certs/app-server.crt; do
  [[ -f "$file" ]] || { echo "Missing $file; refusing to modify certificates." >&2; exit 1; }
done
if openssl x509 -in "$ca" -noout -ext keyUsage | grep -q 'Certificate Sign'; then
  echo 'Local CA already permits certificate signing. No changes needed.'
  exit 0
fi
if [[ -e "$backup" ]]; then
  echo "Backup already exists: $backup. Refusing to overwrite it." >&2
  exit 1
fi

# This procedure is specific to the local CA created by this repository.
actual_subject=$(openssl x509 -in "$ca" -noout -subject -nameopt RFC2253)
[[ "$actual_subject" == 'subject=CN=Mini-SIEM Local Development CA' ]] || {
  echo "Unexpected CA subject ($actual_subject); refusing to change it." >&2
  exit 1
}

if [[ -n "${MSYSTEM:-}" ]]; then
  export MSYS_NO_PATHCONV=1 MSYS2_ARG_CONV_EXCL='*'
fi
scratch=$(mktemp -d local-certs/.ca-repair.XXXXXX)
trap 'rm -rf "$scratch"' EXIT

# Make sure the original public certificate matches the existing CA key.
openssl x509 -in "$ca" -pubkey -noout > "$scratch/old-public.pem"
openssl pkey -in "$key" -pubout > "$scratch/key-public.pem"
cmp -s "$scratch/old-public.pem" "$scratch/key-public.pem" || {
  echo 'CA certificate and private key do not match. Nothing changed.' >&2
  exit 1
}

# First verify both old server certificates under the original CA.
openssl verify -CAfile "$ca" local-certs/server.crt local-certs/app-server.crt

openssl req -x509 -new -key "$key" -sha256 -days 365 \
  -subj '/CN=Mini-SIEM Local Development CA' \
  -addext 'basicConstraints=critical,CA:TRUE' \
  -addext 'keyUsage=critical,keyCertSign,cRLSign' \
  -addext 'subjectKeyIdentifier=hash' \
  -out "$scratch/ca.crt"

# Strict verification must succeed before touching the installed CA.
openssl verify -x509_strict -purpose sslserver \
  -CAfile "$scratch/ca.crt" local-certs/server.crt local-certs/app-server.crt

cp -p "$ca" "$backup"
cp "$scratch/ca.crt" "$ca"
chmod 644 "$ca"
if ! openssl verify -x509_strict -purpose sslserver \
  -CAfile "$ca" local-certs/server.crt local-certs/app-server.crt; then
  echo 'New CA verification failed; restoring original CA certificate.' >&2
  cp "$backup" "$ca"
  exit 1
fi
printf '\nPASS: local CA now has CA:TRUE and keyCertSign usage.\n'
printf 'Unchanged: CA private key, DB certificate, HTTPS certificate, database data.\n'
printf 'Old CA certificate backed up at: %s\n' "$backup"
printf 'If the old CA was trusted by Windows, import the updated ca.crt again.\n'
