#!/usr/bin/env python3
"""Measure real Mini-SIEM HTTP response/import times with standard Python libraries.

Never prints/stores a password or CSRF token. Do NOT use HTTP for credentials except
localhost with the explicit --allow-local-http developer override.
"""
import argparse
import getpass
import hashlib
import http.cookiejar
import json
import platform
import ssl
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
from pathlib import Path
from threading import Barrier

class Session:
    def __init__(self, base, ssl_context):
        self.base = base.rstrip('/')
        self.opener = urllib.request.build_opener(
            urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()),
            urllib.request.HTTPSHandler(context=ssl_context))
        self.csrf = None

    def request(self, method, path, data=None, content_type=None, allowed_statuses=()):
        headers = {'Accept': 'application/json'}
        if data is not None:
            headers['Content-Type'] = content_type or 'application/json'
            if self.csrf:
                headers['X-XSRF-TOKEN'] = self.csrf
        request = urllib.request.Request(self.base + path, data=data, headers=headers, method=method)
        started = time.perf_counter()
        try:
            with self.opener.open(request, timeout=330) as response:
                body = response.read()
                status = response.status
        except urllib.error.HTTPError as exc:
            if exc.code not in allowed_statuses:
                # Never include credentials, tokens, or response bodies in errors.
                raise RuntimeError(f'{method} {path.split("?")[0]} returned HTTP {exc.code}') from None
            body, status = exc.read(), exc.code
        elapsed = round(time.perf_counter() - started, 4)
        if not 200 <= status < 300 and status not in allowed_statuses:
            raise RuntimeError(f'{method} {path.split("?")[0]} returned HTTP {status}')
        return body, elapsed, status

    def login(self, username, password):
        csrf, _, _ = self.request('GET', '/api/v1/session/csrf')
        self.csrf = json.loads(csrf)['token']
        credentials = json.dumps({'username': username, 'password': password}).encode('utf-8')
        self.request('POST', '/api/v1/session/login', credentials)
        new_csrf, _, _ = self.request('GET', '/api/v1/session/csrf')
        self.csrf = json.loads(new_csrf)['token']
        self.request('GET', '/api/v1/session/me')

    def import_jsonl(self, path, source_id):
        file_bytes = path.read_bytes()
        boundary = 'minisiem-' + uuid.uuid4().hex
        parts = [f'--{boundary}\r\nContent-Disposition: form-data; name="sourceId"\r\n\r\n{source_id}\r\n'.encode()]
        parts.append((f'--{boundary}\r\nContent-Disposition: form-data; name="file"; '
                      f'filename="{path.name}"\r\nContent-Type: application/x-ndjson\r\n\r\n').encode())
        parts.append(file_bytes)
        parts.append(f'\r\n--{boundary}--\r\n'.encode())
        return self.request('POST', '/api/v1/admin/ingest', b''.join(parts),
                            f'multipart/form-data; boundary={boundary}')

def concurrent_requests(sessions, path):
    barrier = Barrier(len(sessions))
    def work(session):
        barrier.wait(timeout=20)
        _, seconds, status = session.request('GET', path)
        return {'seconds': seconds, 'status': status}
    with ThreadPoolExecutor(max_workers=len(sessions)) as executor:
        return list(executor.map(work, sessions))

def incident_conflict_check(clients):
    """Run five mixed concurrent requests against a new fictional case."""
    # Incidents require at least one linked alert. Reuse an alert from the
    # disposable, pre-seeded benchmark DB instead of creating an invalid case.
    alert_body, _, _ = clients[0].request('GET', '/api/v1/alerts?size=1')
    available_alerts = json.loads(alert_body).get('content', [])
    if not available_alerts:
        raise RuntimeError('No alerts available; seed the disposable benchmark database first')
    alert_id = available_alerts[0].get('alertId')
    if not isinstance(alert_id, int) or alert_id <= 0:
        raise RuntimeError('Alert response did not contain a valid alertId')

    stamp = uuid.uuid4().hex[:12]
    create_body = json.dumps({'title': 'Acceptance concurrency ' + stamp,
                              'description': 'Disposable test case',
                              'severity': 'LOW', 'alertIds': [alert_id]}).encode()
    body, _, _ = clients[0].request('POST', '/api/v1/incidents', create_body)
    record = json.loads(body)['incident']
    incident_id = record['incidentId']
    version = record['rowVersion']
    path = f'/api/v1/incidents/{incident_id}'
    barrier = Barrier(5)

    def work(index):
        barrier.wait(timeout=20)
        if index < 2:
            description = f'Concurrent accepted edit {stamp}-{index}'
            payload = json.dumps({'rowVersion': version, 'description': description}).encode()
            response, seconds, status = clients[index].request('PATCH', path, payload,
                                                              allowed_statuses=(409,))
            return {'operation': 'incidentEdit', 'status': status, 'seconds': seconds,
                    'description': description if status == 200 else None}
        read_path = ('/api/v1/dashboard?period=7d',
                     '/api/v1/events?category=IAM&size=25',
                     '/api/v1/alerts?size=25')[index - 2]
        _, seconds, status = clients[index].request('GET', read_path)
        return {'operation': 'read', 'status': status, 'seconds': seconds}

    with ThreadPoolExecutor(max_workers=5) as pool:
        outcomes = list(pool.map(work, range(5)))
    edit_outcomes = [item for item in outcomes if item['operation'] == 'incidentEdit']
    statuses = sorted(item['status'] for item in edit_outcomes)
    expected = sorted((200, 409))
    if statuses != expected:
        raise RuntimeError(f'Expected exactly one accepted and one stale incident edit, got {statuses}')

    body, _, _ = clients[0].request('GET', path)
    detail = json.loads(body)
    accepted_description = next(item['description'] for item in edit_outcomes if item['status'] == 200)
    if detail['incident']['rowVersion'] != version + 1 or detail['description'] != accepted_description:
        raise RuntimeError('Accepted incident edit or row version was not preserved')

    note_text = 'Concurrent workflow note ' + stamp
    clients[2].request('POST', path + '/notes', json.dumps({'body': note_text}).encode())
    body, _, _ = clients[0].request('GET', path)
    if note_text not in [note['body'] for note in json.loads(body)['notes']]:
        raise RuntimeError('Incident note was not preserved')
    return {'incidentId': incident_id, 'concurrentOperations': outcomes,
            'oneEditAcceptedOneRejected': True, 'acceptedEditPreserved': True,
            'notePreserved': True}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--base-url', default='https://localhost:8443')
    parser.add_argument('--ca-file', default='local-certs/ca.crt')
    parser.add_argument('--allow-local-http', action='store_true')
    parser.add_argument('--username', required=True, help='Active ADMIN account name; not password')
    parser.add_argument('--import-file', type=Path, help='10k-row JSONL from generate-ingest-batch.py')
    parser.add_argument('--source-id', type=int, help='Fresh IAM source ID for the import')
    parser.add_argument('--repeats', type=int, default=3)
    parser.add_argument('--disposable-db', action='store_true',
                        help='Confirm only a disposable test DB is used for writes')
    parser.add_argument('--exercise-incident-conflict', action='store_true',
                        help='Create and update a fictional incident with five sessions')
    parser.add_argument('--output', type=Path, default=Path('tmp/acceptance-http-results.json'))
    args = parser.parse_args()
    url = urllib.parse.urlsplit(args.base_url)
    if url.scheme not in ('https', 'http'):
        parser.error('Only HTTP(S) URLs supported')
    if url.scheme == 'http' and not (args.allow_local_http and url.hostname in ('localhost', '127.0.0.1')):
        parser.error('Credentials require HTTPS; --allow-local-http is for localhost development ONLY')
    if args.repeats < 1 or args.repeats > 20:
        parser.error('--repeats must be 1..20')
    if (args.import_file or args.exercise_incident_conflict) and not args.disposable_db:
        parser.error('Writes require --disposable-db and a disposable database.')
    if args.exercise_incident_conflict and url.hostname not in ('localhost', '127.0.0.1'):
        parser.error('Incident conflict exercise is limited to localhost test deployments.')
    if bool(args.import_file) != bool(args.source_id):
        parser.error('--import-file and --source-id must be supplied together')
    if args.import_file and (not args.import_file.is_file() or not 1 <= args.source_id):
        parser.error('Supply an existing input file and a positive source ID')

    context = ssl.create_default_context(cafile=args.ca_file) if url.scheme == 'https' else ssl.create_default_context()
    password = getpass.getpass('Mini-SIEM ADMIN password (not recorded): ')
    clients = [Session(args.base_url, context) for _ in range(5)]
    for client in clients:
        client.login(args.username, password)
    del password

    results = {'startedAtUtc': datetime.now(timezone.utc).isoformat(),
               'baseUrl': args.base_url, 'platform': platform.platform(),
               'pythonVersion': platform.python_version(),
               'repeats': args.repeats,
               'measurements': {}}
    endpoints = {'dashboard7d': '/api/v1/dashboard?period=7d',
                 'filteredEvents': '/api/v1/events?category=IAM&accountKey=perf-user-1&size=25',
                 'alerts': '/api/v1/alerts?size=25',
                 'incidents': '/api/v1/incidents?size=25'}
    for label, endpoint in endpoints.items():
        samples = []
        for _ in range(args.repeats):
            _, elapsed, _ = clients[0].request('GET', endpoint)
            samples.append(elapsed)
        results['measurements'][label] = {'timesSeconds': samples,
                                          'maxSeconds': max(samples),
                                          'allUnder5s': all(t <= 5 for t in samples)}
        print(f'{label}: {samples} seconds')

    for label in ('dashboard7d', 'filteredEvents'):
        samples = concurrent_requests(clients, endpoints[label])
        results['measurements'][f'fiveConcurrent_{label}'] = samples
        print(f'fiveConcurrent_{label}: {[p["seconds"] for p in samples]} seconds')

    if args.exercise_incident_conflict:
        result = incident_conflict_check(clients)
        results['measurements']['fiveSessionIncidentConflict'] = result
        print('Five-session mixed work: one incident edit accepted, stale edit rejected; note preserved.')

    if args.import_file:
        body, duration, _ = clients[0].import_jsonl(args.import_file, args.source_id)
        try:
            summary = json.loads(body)
        except (ValueError, UnicodeDecodeError):
            summary = {'decodeFailure': 'Unexpected non-JSON import response'}
        results['measurements']['import10k'] = {
            'seconds': duration, 'meets5Minutes': duration <= 300,
            'inputSha256': hashlib.sha256(args.import_file.read_bytes()).hexdigest(),
            'inputRows': sum(1 for line in args.import_file.open(encoding='utf-8') if line.strip()),
            'response': summary,
            'completeValidBatchWithin5Minutes': (duration <= 300 and
                summary.get('accepted') == 10000 and
                summary.get('rejected') == 0 and summary.get('duplicates') == 0 and
                summary.get('detectionStatus') == 'COMPLETED'),
        }
        print(f'import: {duration} seconds; response summary: {summary}')

    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(results, indent=2) + '\n', encoding='utf-8')
    print(f'Wrote timings (no password/token): {args.output}')
    print('Next: confirm scale counts and complete browser/stability checks when ready.')

if __name__ == '__main__':
    try:
        main()
    except (RuntimeError, OSError, ValueError, KeyError, urllib.error.URLError) as exc:
        print(f'FAIL: {exc}', file=sys.stderr)
        sys.exit(1)
