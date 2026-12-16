"""Reassemble the release JSONL byte-for-byte from the Git-sized source parts."""
import argparse
import hashlib
import json
import re
import shutil
from pathlib import Path


def materialize(catalog, output):
    catalog, output = catalog.resolve(), output.resolve()
    if output.exists():
        raise ValueError('Output must be a new directory')
    manifest = json.loads((catalog / 'manifest.json').read_text(encoding='utf8'))
    entries = {r['file']: r for r in manifest['files']}
    groups = manifest['runtimeFiles']
    used = []
    for group in groups:
        if group['file'] not in ('complete.jsonl', 'hardcoded.jsonl'):
            raise ValueError('Unexpected runtime filename')
        for name in group['parts']:
            if not re.fullmatch(r'(?:complete-\d{3}|hardcoded)\.jsonl', name) or name not in entries:
                raise ValueError('Invalid source part')
            data = (catalog / name).read_bytes()
            if len(data) != entries[name]['bytes'] or hashlib.sha256(data).hexdigest() != entries[name]['sha256']:
                raise ValueError('Source part identity mismatch: ' + name)
            used.append(name)
    if len(used) != len(set(used)) or set(used) != set(entries):
        raise ValueError('Each source part must occur exactly once')
    output.mkdir(parents=True)
    try:
        for group in groups:
            target = output / group['file']
            with target.open('xb') as dest:
                for name in group['parts']:
                    with (catalog / name).open('rb') as source:
                        shutil.copyfileobj(source, dest)
            data = target.read_bytes()
            if len(data) != group['bytes'] or hashlib.sha256(data).hexdigest() != group['sha256']:
                raise ValueError('Reassembled release identity mismatch: ' + group['file'])
    except BaseException:
        # Keep the failed output for inspection; never replace or delete user data.
        raise
    return {'files': len(groups), 'byte_identical': True}


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--catalog', type=Path, default=Path(__file__).resolve().parents[1] / 'catalog')
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    print(json.dumps(materialize(args.catalog, args.output)))
