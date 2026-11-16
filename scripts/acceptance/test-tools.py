#!/usr/bin/env python3
"""Unit checks for the Python-only fixture tools. Runs without Docker/Java."""
import importlib.util
import json
import tempfile
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent

def load_module(name, filename):
    spec = importlib.util.spec_from_file_location(name, HERE / filename)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module

fixtures = load_module('fixtures', 'verify-fixtures.py')
generator = load_module('generator', 'generate-ingest-batch.py')

class FixtureTests(unittest.TestCase):
    def test_existing_fixtures_are_structurally_valid(self):
        fixtures.validate()

    def test_generated_batches_are_reproducible(self):
        with tempfile.TemporaryDirectory() as directory:
            one = Path(directory) / 'one.jsonl'
            two = Path(directory) / 'two.jsonl'
            generator.generate(one, 'IAM', 100, 123)
            generator.generate(two, 'IAM', 100, 123)
            self.assertEqual(one.read_bytes(), two.read_bytes())
            self.assertEqual(len(one.read_text().splitlines()), 100)
            self.assertNotEqual(json.loads(one.read_text().splitlines()[0])['request_id'],
                                json.loads(one.read_text().splitlines()[1])['request_id'])

    def test_each_category_has_expected_fields(self):
        for category in generator.CATEGORIES:
            row = next(generator.rows(category, 1, 4319,
                 generator.datetime(2026, 11, 15, tzinfo=generator.timezone.utc)))
            self.assertTrue(row.get('timestamp'))
            self.assertTrue(row.get('event_type'))
            self.assertTrue(row.get('outcome'))
            if category in ('IAM', 'MFA'):
                self.assertTrue(row.get('account_key'))
            if category in ('WINDOWS', 'LINUX'):
                self.assertTrue(row.get('host'))
            if category == 'DNS':
                self.assertTrue(row.get('domain'))
            if category == 'FIREWALL':
                self.assertTrue(row.get('src_ip') and row.get('dst_ip'))

    def test_row_limit_is_enforced(self):
        with tempfile.TemporaryDirectory() as directory:
            for count in (0, 20001):
                with self.assertRaises(ValueError):
                    generator.generate(Path(directory) / 'x', count=count)

if __name__ == '__main__':
    unittest.main(verbosity=2)
