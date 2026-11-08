#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ ! -f .env ]]; then
  echo 'Copy .env.example to .env and set passwords first.' >&2
  exit 1
fi
set -a
# Local developer-owned file; never run untrusted .env contents pretty plz
source .env
set +a
cd backend
exec ./mvnw spring-boot:run
