"""Deterministic derivatives: same font glyphs/metrics and existing logo, original files retained."""
from pathlib import Path
from PIL import Image
from fontTools.ttLib import TTFont
root = Path(__file__).resolve().parents[1] / "backend/web/assets"
for name in ("iransans", "iransans-bold", "digits"):
    source = root / (name + ".ttf")
    target = root / (name + ".woff2")
    font = TTFont(source, recalcTimestamp=False)
    font.flavor = "woff2"
    font.save(target)
    decoded = TTFont(target, recalcTimestamp=False)
    original = TTFont(source, recalcTimestamp=False)
    assert original.getBestCmap() == decoded.getBestCmap()
    assert original["hmtx"].metrics == decoded["hmtx"].metrics
    assert original.getGlyphOrder() == decoded.getGlyphOrder()
    for glyph in original.getGlyphOrder():
        assert original["glyf"][glyph].getCoordinates(original["glyf"])[0] == decoded["glyf"][glyph].getCoordinates(decoded["glyf"])[0]
    print(name, source.stat().st_size, target.stat().st_size)
logo = Image.open(root / "jahan_orbit.webp")
logo.thumbnail((192, 192), Image.Resampling.LANCZOS)
logo.save(root / "jahan_orbit_header.webp", lossless=True, method=6)
print("header logo", (root / "jahan_orbit.webp").stat().st_size, (root / "jahan_orbit_header.webp").stat().st_size)
