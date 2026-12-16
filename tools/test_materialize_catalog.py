import hashlib
import json
import tempfile
import unittest
from pathlib import Path

from materialize_catalog import materialize


class MaterializeTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory(prefix='bd2-materialize-')
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.catalog = self.root / 'catalog'
        self.catalog.mkdir()
        contents = {'complete-001.jsonl': b'ab\n', 'complete-002.jsonl': b'cd\n', 'hardcoded.jsonl': b'{}\n'}
        sha = lambda value: hashlib.sha256(value).hexdigest()
        for name, value in contents.items():
            (self.catalog / name).write_bytes(value)
        self.manifest = {'files': [{'file': n, 'bytes': len(v), 'sha256': sha(v)} for n, v in contents.items()],
                         'runtimeFiles': [
                             {'file': 'complete.jsonl', 'parts': ['complete-001.jsonl', 'complete-002.jsonl'], 'bytes': 6, 'sha256': sha(b'ab\ncd\n')},
                             {'file': 'hardcoded.jsonl', 'parts': ['hardcoded.jsonl'], 'bytes': 3, 'sha256': sha(b'{}\n')} ]}
        self.output = self.root / 'output'

    def save(self):
        (self.catalog / 'manifest.json').write_text(json.dumps(self.manifest), encoding='utf8')

    def test_reassembly_preserves_all_bytes(self):
        self.save()
        self.assertTrue(materialize(self.catalog, self.output)['byte_identical'])
        self.assertEqual((self.output / 'complete.jsonl').read_bytes(), b'ab\ncd\n')

    def test_corrupted_part_is_rejected_before_output(self):
        self.save()
        (self.catalog / 'complete-001.jsonl').write_bytes(b'xx\n')
        with self.assertRaisesRegex(ValueError, 'identity mismatch'):
            materialize(self.catalog, self.output)
        self.assertFalse(self.output.exists())

    def test_reordered_parts_cannot_change_the_release(self):
        self.manifest['runtimeFiles'][0]['parts'].reverse()
        self.save()
        with self.assertRaisesRegex(ValueError, 'Reassembled release identity mismatch'):
            materialize(self.catalog, self.output)

    def test_duplicate_parts_are_rejected(self):
        self.manifest['runtimeFiles'][0]['parts'].append('complete-001.jsonl')
        self.save()
        with self.assertRaisesRegex(ValueError, 'exactly once'):
            materialize(self.catalog, self.output)

    def test_path_traversal_is_rejected(self):
        self.manifest['runtimeFiles'][0]['parts'][0] = '../complete-001.jsonl'
        self.save()
        with self.assertRaisesRegex(ValueError, 'Invalid source part'):
            materialize(self.catalog, self.output)

    def test_existing_output_is_preserved(self):
        self.save()
        self.output.mkdir()
        sentinel = self.output / 'user-file.txt'
        sentinel.write_text('preserve', encoding='utf8')
        with self.assertRaisesRegex(ValueError, 'new directory'):
            materialize(self.catalog, self.output)
        self.assertEqual(sentinel.read_text(encoding='utf8'), 'preserve')


if __name__ == '__main__':
    unittest.main()
