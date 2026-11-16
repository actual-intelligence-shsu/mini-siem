#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
base=${MINISIEM_HTTPS_URL:-https://localhost:8443}
ca=${MINISIEM_CA_FILE:-local-certs/ca.crt}
[[ -f "$ca" ]] || { echo "Missing CA: $ca" >&2; exit 1; }

# Windows Schannel cannot always check revocation status for locally issued CA certs (as in, it didnt work on my machine and has wasted an hour of my time figuring this thing out, god i hate microsoft)
# Keep certificate-chain and hostname verification enabled on every platform!
curl_options=()
if curl -V | grep -qi 'schannel'; then
  curl_options+=(--ssl-revoke-best-effort)
fi

# No -k/--insecure! If certificate or hostname is wrong, fail the test.
http_code=$(curl "${curl_options[@]}" --silent --show-error --max-time 15 --cacert "$ca" \
  -o /dev/null -w '%{http_code}' "$base/api/v1/session/me")
[[ "$http_code" == 401 ]] || { echo "Expected anonymous /me 401, received $http_code" >&2; exit 1; }
echo 'PASS: protected session endpoint rejects anonymous requests (401).'

response=$(curl "${curl_options[@]}" --silent --show-error --max-time 15 --cacert "$ca" \
  --fail-with-body "$base/api/v1/session/csrf")
# We validate JSON structure without printing the actual token or any cookie.
# Windows Git Bash commonly has `python` while Linux uses `python3`.
if command -v python >/dev/null 2>&1 && python -c 'import sys; assert sys.version_info.major == 3' >/dev/null 2>&1; then
  python_cmd=python
else
  python_cmd=python3
fi
command -v "$python_cmd" >/dev/null 2>&1 || { echo 'Python 3 is required for the smoke test.' >&2; exit 1; }
RESPONSE_JSON="$response" "$python_cmd" - <<'PY_CHECK'
import json, os
payload = json.loads(os.environ['RESPONSE_JSON'])
assert payload.get('headerName') == 'X-XSRF-TOKEN'
assert isinstance(payload.get('token'), str) and payload['token']
print('PASS: HTTPS CSRF endpoint returns a header name and token.')
PY_CHECK
printf 'PASS: HTTPS certificate chain and hostname verified using %s\n' "$ca"
printf 'Still needed: login with real accounts, inspect Secure/HttpOnly cookies, Analyst/Admin 403, and browser E2E.\n'
