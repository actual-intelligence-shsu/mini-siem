#!/usr/bin/env python3
"""Print the files and workflows to review before the final demonstration."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CHECKS = (
    ('Acceptance fixture verifier', 'scripts/acceptance/verify-fixtures.py'),
    ('Requirements crosswalk', 'docs/required-requirements-crosswalk.md'),
    ('HTTPS Compose configuration', 'compose.https.yaml'),
    ('Application certificate generator', 'scripts/generate-app-certs.sh'),
    ('HTTPS smoke test', 'scripts/https-smoke-test.sh'),
    ('Recovery rehearsal', 'scripts/acceptance/restore-rehearsal.sh'),
    ('Scale dataset fixture', 'scripts/acceptance/scale-seed.sql'),
    ('API timing client', 'scripts/acceptance/measure-api.py'),
    ('Frontend API wiring guide', 'docs/frontend-api-ui-map.md'),
    ('Release checklist', 'docs/release-checklist.md'),
)


def frontend_summary():
    candidates = (ROOT / 'frontend/src/pages/App.tsx', ROOT / 'frontend/src/App.tsx',
                  ROOT / 'frontend/src/App.jsx')
    found = [path for path in candidates if path.is_file()]
    if not found:
        return 'FRONTEND - No standard App component found; review frontend/src'
    source = '\n'.join(path.read_text(encoding='utf-8') for path in found)
    starter_signals = ('setCount(', 'Edit <code>src/App.tsx', 'Get started',
                       'import viteLogo', 'className="counter"')
    if sum(signal in source for signal in starter_signals) >= 2:
        return 'FRONTEND - Vite starter screen found; integrate the real pages'
    return 'FRONTEND - Review login, investigation, dashboard, and admin workflows'


def main():
    for label, relative in CHECKS:
        path = ROOT / relative
        print(f'{"FOUND  " if path.is_file() else "MISSING"} - {label}')
    print(frontend_summary())
    paths = (ROOT / 'tests/e2e', ROOT / 'frontend/tests/e2e')
    specs = [file for base in paths if base.is_dir()
             for file in base.rglob('*.spec.ts')]
    specs += [file for base in paths if base.is_dir()
              for file in base.rglob('*.spec.js')]
    print(f'BROWSER TESTS - {len(specs)} Playwright spec file(s) found')
    print('Finish the browser and final acceptance checks using docs/release-checklist.md.')


if __name__ == '__main__':
    main()
