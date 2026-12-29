"""Audit the consolidated release snapshot; semantic review is a separate task."""
import collections
import hashlib
import json
import re
import unicodedata
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


# Use the same explicit source-bound original-retention registry as the runtime.
# The manifest cannot authorize arbitrary missing translations.
VALIDATOR = ROOT / "src/BD2PTBR.Plugin/BD2PTBR/CatalogEntryValidation.cs"
ORIGINAL_SOURCE_HASHES = dict(re.findall(
    r'\["([^"\n]+)"\]\s*=\s*"([a-f0-9]{64})"', VALIDATOR.read_text(encoding="utf-8-sig")))
if not ORIGINAL_SOURCE_HASHES:
    raise ValueError("Missing runtime original-retention registry")


def original_pending(row):
    key = row.get('key')
    expected = ORIGINAL_SOURCE_HASHES.get(key)
    if not expected or not isinstance(key, str):
        return False
    scope, table, identifier = key.split('|')
    return (row.get('scope') == scope and row.get('table') == table
            and row.get('id') == int(identifier)
            and isinstance(row.get('source'), str)
            and row.get('sourceHash') == expected
            and hashlib.sha256(row['source'].encode('utf-8')).hexdigest() == expected
            and row.get('translation') is None and row.get('status') == 'original_pending'
            and row.get('applicationMode') == 'keep_original_pending')


def main():
    catalog = ROOT / "catalog"
    manifest = json.loads((catalog / "manifest.json").read_text(encoding="utf-8"))
    expected_names = {item["file"] for item in manifest["files"]}
    if expected_names != {p.name for p in catalog.glob("*.jsonl")}:
        raise ValueError("Catalog files differ from the manifest")
    records = {}
    statuses = collections.Counter()
    for item in manifest["files"]:
        path = catalog / item["file"]
        if path.parent != catalog or not path.is_file():
            raise ValueError("Invalid catalog file")
        data = path.read_bytes()
        if len(data) != item["bytes"] or hashlib.sha256(data).hexdigest() != item["sha256"]:
            raise ValueError("Catalog hash or size mismatch: " + item["file"])
        for number, line in enumerate(data.decode("utf-8").splitlines(), 1):
            row = json.loads(line)
            key, source, target = (row.get(name) for name in ("key", "source", "translation"))
            if not isinstance(key, str) or not key.strip() or key in records:
                raise ValueError(f"Missing or duplicate key: {path.name}:{number}")
            retained = original_pending(row)
            if row.get('applicationMode') and not retained:
                raise ValueError('Unknown original operation: ' + key)
            if not isinstance(source, str) or (not retained and (not isinstance(target, str) or (source.strip() and not target.strip()))):
                raise ValueError("Missing source or translation: " + key)
            if not retained and unicodedata.normalize("NFC", target) != target:
                raise ValueError("Translation is not NFC: " + key)
            if hashlib.sha256(source.encode("utf-8")).hexdigest() != row["sourceHash"]:
                raise ValueError("Source identity mismatch: " + key)
            records[key] = row
            statuses[row.get("status", "unspecified")] += 1
    music = {r["source"] for r in records.values() if r["scope"] == "common"
             and r["table"] == "NameTextTable" and 4310000 <= r["id"] <= 4339999}
    protected = [r for r in records.values() if r["scope"] == "common" and (
        (r["table"] == "NameTextTable" and 4310000 <= r["id"] <= 4339999)
        or (r["table"] in ("NameTextTable", "LocalTextTable")
            and 4000000 <= r["id"] <= 4399999 and r["source"] in music))]
    if len(records) != manifest["expectedEffectiveEntries"]:
        raise ValueError("Effective entry count mismatch")
    retained = sum(original_pending(r) for r in records.values())
    if retained != manifest.get('retainedOriginalPending', 0):
        raise ValueError('Original-retention count mismatch')
    if len(protected) != manifest["protectedMusicKeys"] or any(r["source"] != r["translation"] for r in protected):
        raise ValueError("Protected music identity mismatch")
    if len(music) != manifest["protectedMusicSources"]:
        raise ValueError("Protected music source count mismatch")
    if manifest.get('editoriallyCompletedEntries', statuses['reviewed']) != statuses['reviewed']:
        raise ValueError('Editorial completion count mismatch')
    if 'contextPendingEntries' in manifest and statuses['machine'] + retained != manifest['contextPendingEntries']:
        raise ValueError('Context-pending count mismatch')
    report = dict(schemaVersion=1, modVersion=manifest["modVersion"],
                  effectiveEntries=len(records), statuses=dict(sorted(statuses.items())),
                  protectedMusicKeys=len(protected), duplicateKeys=0, invalidRecords=0,
                  unicodeFailures=0, hashFailures=0, retainedOriginalPending=retained, ready=True,
                  semanticReview="Not certified by this structural audit",
                  runtimeMarkers="Source content and refusal gates checked by CatalogSourceAudit; physical runtime proof is separate")
    text = json.dumps(report, ensure_ascii=False, indent=2) + "\n"
    (catalog / "audit-report.json").write_text(text, encoding="utf-8")
    print(text, end="")


if __name__ == "__main__":
    main()
