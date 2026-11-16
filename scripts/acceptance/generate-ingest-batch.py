#!/usr/bin/env python3
"""Deterministic, dependency-free example JSONL generator for real ingestion benchmarks.

Uses fictional data. Measure ingestion by importing through the application API.
"""
import argparse
import json
import random
import sys
from datetime import datetime, timedelta, timezone
from pathlib import Path

CATEGORIES = ('IAM', 'MFA', 'WINDOWS', 'LINUX', 'FIREWALL', 'DNS')

def rows(category, count, seed, start):
    random_source = random.Random(seed)
    for i in range(count):
        # Spread timestamps across 8+ hours. The output stays reproducible across runs.
        at = (start + timedelta(seconds=i * 3)).isoformat().replace('+00:00', 'Z')
        row = {'timestamp': at, 'event_type': 'LOGIN', 'outcome': 'SUCCESS',
               'acceptance_fixture': True, 'seq': i, 'seed': seed}
        if category == 'IAM':
            row.update(account_key=f'perf-user-{i % 317}', host=f'auth-{i % 11:02d}')
        elif category == 'MFA':
            row.update(account_key=f'perf-user-{i % 317}', event_type='MFA_CHALLENGE')
        elif category == 'WINDOWS':
            row.update(account_key=f'perf-user-{i % 317}', host=f'win-{i % 17:02d}', event_type='SERVICE_START')
        elif category == 'LINUX':
            row.update(account_key=f'perf-user-{i % 317}', host=f'linux-{i % 17:02d}', event_type='SUDO')
        elif category == 'FIREWALL':
            row.update(event_type='CONNECTION', outcome='ALLOW',
                       src_ip=f'10.20.{i % 100}.{(i % 250) + 1}',
                       dst_ip=f'198.51.100.{(i % 200) + 1}', dst_port=443)
        elif category == 'DNS':
            row.update(event_type='DNS_QUERY', domain=f'node{i % 17}.perf.example',
                       src_ip=f'10.20.{i % 100}.{(i % 250) + 1}')
        # Include synthetic variable text, but don't make output depend on system randomness.
        row['request_id'] = f'{random_source.getrandbits(64):016x}'
        yield row

def generate(path, category='IAM', count=10000, seed=4319, start=None):
    if category not in CATEGORIES:
        raise ValueError(f'Unsupported category: {category}')
    if not 1 <= count <= 20000:
        raise ValueError('Choose 1..20000 rows (ingestion has a 20k-row cap)')
    if start is None:
        start = datetime(2026, 11, 15, 0, 0, tzinfo=timezone.utc)
    if start.tzinfo is None:
        raise ValueError('Start must include UTC offset')
    path = Path(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open('w', encoding='utf-8', newline='\n') as output:
        for item in rows(category, count, seed, start.astimezone(timezone.utc)):
            output.write(json.dumps(item, sort_keys=True, separators=(',', ':')) + '\n')
    return path

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--category', choices=CATEGORIES, default='IAM')
    parser.add_argument('--count', type=int, default=10000)
    parser.add_argument('--seed', type=int, default=4319)
    parser.add_argument('--start', default='2026-11-15T00:00:00Z', help='UTC ISO-8601 start, fixed by default')
    parser.add_argument('--output', type=Path, default=Path('tmp/acceptance-10k-iam.jsonl'))
    options = parser.parse_args()
    try:
        start = datetime.fromisoformat(options.start.replace('Z', '+00:00'))
        destination = generate(options.output, options.category, options.count, options.seed, start)
        print(f'Generated {options.count} synthetic {options.category} records: {destination}')
    except (OSError, ValueError) as exc:
        parser.error(str(exc))

if __name__ == '__main__':
    main()
