"""Deterministic extraction of the approved reference; never reads app secrets."""
import base64
import hashlib
import json
from pathlib import Path
import sys

reference = Path(sys.argv[1])
text = reference.read_text(encoding="utf-8")
target = Path(__file__).resolve().parents[1] / "app/src/main/res/drawable-nodpi"
target.mkdir(parents=True, exist_ok=True)
manifest = []
for group in ("A", "SOFT"):
    marker = f"const {group}="
    assets, _ = json.JSONDecoder().raw_decode(text[text.index(marker) + len(marker):])
    for key, value in assets.items():
        header, encoded = value.split(",", 1)
        mime = header[5:].split(";")[0]
        extension = {"image/png": "png", "image/webp": "webp", "image/jpeg": "jpg", "image/svg+xml": "svg"}[mime]
        data = base64.b64decode(encoded)
        name = f"ref_{key.lower()}.{extension}"
        # SVG source retained in documentation; Android raster generated at 3x.
        output = target if extension != "svg" else target.parents[4] / "docs/redesign/svg"
        output.mkdir(parents=True, exist_ok=True)
        (output / name).write_bytes(data)
        manifest.append({"key": key, "file": name, "mime": mime, "bytes": len(data), "sha256": hashlib.sha256(data).hexdigest()})
report = target.parents[4] / "docs/redesign"
report.mkdir(parents=True, exist_ok=True)
(report / "assets.json").write_text(json.dumps({"reference_sha256": hashlib.sha256(reference.read_bytes()).hexdigest(), "assets": manifest}, indent=2), encoding="utf-8")
print(f"Extracted {len(manifest)} approved assets")
