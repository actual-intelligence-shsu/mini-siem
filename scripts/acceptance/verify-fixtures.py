#!/usr/bin/env python3
"""Read-only structural check for six event categories and detection fixtures."""
import csv
import json
import sys
from datetime import datetime
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]
CATEGORIES = {'iam': 'IAM', 'mfa': 'MFA', 'windows': 'WINDOWS',
              'linux': 'LINUX', 'firewall': 'FIREWALL', 'dns': 'DNS'}
# Expected row counts for the committed detection fixtures.
EXPECTED = {
    'det01-iam': (5, 4), 'det02-mfa': (4, 2), 'det03-iam': (1, 1),
    'det04-windows': (1, 1), 'det05-firewall': (10, 9),
    'det06-firewall': (1, 1), 'det07-dns': (25, 24),
    'det08-iam': (16, 15),
}

def load(path):
    rows = []
    for line_number, line in enumerate(path.read_text(encoding='utf-8').splitlines(), 1):
        if not line.strip():
            continue
        value = json.loads(line)
        if not isinstance(value, dict):
            raise ValueError(f'{path}:{line_number}: JSON object required')
        if not value.get('event_type') or not value.get('outcome'):
            raise ValueError(f'{path}:{line_number}: missing type/outcome')
        timestamp = value.get('timestamp') or value.get('occurred_at')
        if timestamp:
            datetime.fromisoformat(timestamp.replace('Z', '+00:00'))
        rows.append(value)
    if not rows:
        raise ValueError(f'{path}: empty fixture')
    return rows

def validate():
    for name in CATEGORIES:
        path = REPO / 'sample-data' / 'events' / (name + '.jsonl')
        rows = load(path)
        if name == 'dns' and any(not r.get('domain') for r in rows):
            raise ValueError(f'{path}: missing DNS domain')
        if name == 'firewall' and any(not (r.get('src_ip') and r.get('dst_ip')) for r in rows):
            raise ValueError(f'{path}: missing firewall addresses')
        print(f'OK category {name.upper()}: {len(rows)} row(s)')
    for stem, (positive, control) in EXPECTED.items():
        for group, count in (('positive', positive), ('control', control)):
            path = REPO / 'sample-data' / 'detections' / group / (stem + '.jsonl')
            rows = load(path)
            if len(rows) != count:
                raise ValueError(f'{path}: expected {count} rows, got {len(rows)}')
        print(f'OK {stem}: positive={positive}, control={control}')
    context = REPO / 'sample-data/acceptance/context-det03.csv'
    with context.open(encoding='utf-8-sig', newline='') as stream:
        items = list(csv.DictReader(stream))
    if {r['account_key']: r['status'] for r in items} != {
        'det03-terminated': 'TERMINATED', 'det03-active': 'ACTIVE',
        'det03-inactive-failure': 'INACTIVE',
    }:
        raise ValueError(f'{context}: missing DET-03 context states')
    extra = load(REPO / 'sample-data/acceptance/det03-inactive-failure.jsonl')
    if len(extra) != 1 or extra[0]['account_key'] != 'det03-inactive-failure' or extra[0]['outcome'] != 'FAILURE':
        raise ValueError('Wrong inactive-failure DET-03 event')
    print('OK DET-03 extra: terminated/inactive context CSV + inactive-failure event')
    print('PASS: 6 source fixtures, 16 rule fixtures, and DET-03 context extras are well-formed.')
    print('Next: import rule cases into an isolated database and inspect the generated alerts.')

# I cannot stand python get me out of here </3
# C++ > Java >>> Python >:(
if __name__ == '__main__':
    try:
        validate()
    except (ValueError, OSError, json.JSONDecodeError) as exc:
        print(f'FAIL: {exc}', file=sys.stderr)
        sys.exit(1)
