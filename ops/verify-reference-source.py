"""Inventory every original source file against the release source manifest."""
import hashlib
import json
from pathlib import Path

root = Path(__file__).resolve().parents[1]
inventory = []
for line in (root / "SHA256SUMS").read_text(encoding="utf-8-sig").splitlines():
    if not line.strip():
        continue
    original, name = line.split(None, 1)
    path = root / name.strip()
    exists = path.is_file()
    digest = hashlib.sha256(path.read_bytes()).hexdigest() if exists else None
    inventory.append({"path": name.strip(), "exists": exists, "changed": digest != original, "original_sha256": original, "current_sha256": digest})
dest = root / "docs/redesign/source-inventory.json"
dest.write_text(json.dumps(inventory, indent=2), encoding="utf-8")
changes = [f["path"] for f in inventory if f["changed"]]
print(f"Inspected {len(inventory)} manifest entries; {len(changes)} changed")
for name in changes:
    print(name)
protected = [f for f in inventory if f["changed"] and (f["path"].startswith("supabase/") or "/data/" in f["path"] or "/domain/" in f["path"])]
assert not protected, "Backend/domain release files changed"
