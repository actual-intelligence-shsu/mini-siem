#!/usr/bin/env bash
set -euo pipefail

# The official Postgres image starts this script as root. Copy the read-only bind-mounted key to a postgres-owned volume because Postgres refuses loose permissions on its private key. Keep TLS files OUTSIDE PGDATA so initdb works!! TODO: split this comment up.
tls_dir=/var/lib/postgresql/data/tls
install -d -m 700 -o postgres -g postgres "$tls_dir"
install -m 600 -o postgres -g postgres /run/siem-certs/server.key "$tls_dir/server.key"
install -m 644 -o postgres -g postgres /run/siem-certs/server.crt "$tls_dir/server.crt"

exec /usr/local/bin/docker-entrypoint.sh postgres \
  -c ssl=on \
  -c ssl_min_protocol_version=TLSv1.2 \
  -c ssl_cert_file="$tls_dir/server.crt" \
  -c ssl_key_file="$tls_dir/server.key"
