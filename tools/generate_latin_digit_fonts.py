"""Build JahanNet fonts with visibly Latin digits, retaining all IranSans letter outlines.

Uses only fonts already bundled in this repository. Requires fonttools.
Original FaNum resources remain untouched; generated resources are selected by Type.kt.
Inter is the same Latin-digit font used by latinDigitText and by the web UI.
"""
from pathlib import Path
from hashlib import sha256
from io import BytesIO
import json
from fontTools.ttLib import TTFont
from fontTools.pens.recordingPen import DecomposingRecordingPen
from fontTools.pens.transformPen import TransformPen
from fontTools.pens.ttGlyphPen import TTGlyphPen

ROOT = Path(__file__).resolve().parents[1]
FONTS = ROOT / 'app/src/main/res/font'
DIGIT_STARTS = (0x30, 0x660, 0x6F0)


def build(weight):
    source = FONTS / f'iransansx_fanum_{weight}.ttf'
    target = FONTS / f'iransansx_latin_{weight}.ttf'
    original = TTFont(source, recalcTimestamp=False)
    result = TTFont(source, recalcTimestamp=False)
    donor = TTFont(FONTS / 'inter.ttf', recalcTimestamp=False)
    glyph_set = donor.getGlyphSet()
    cmap = donor.getBestCmap()
    scale = original['head'].unitsPerEm / donor['head'].unitsPerEm
    glyph_order = list(result.getGlyphOrder())
    for number in range(10):
        name = f'jahanLatinDigit{number}'
        recording = DecomposingRecordingPen(glyph_set)
        glyph_set[cmap[0x30 + number]].draw(recording)
        pen = TTGlyphPen(None)
        recording.replay(TransformPen(pen, (scale, 0, 0, scale, 0, 0)))
        result['glyf'][name] = pen.glyph()
        advance, bearing = donor['hmtx'][cmap[0x30 + number]]
        result['hmtx'][name] = (round(advance * scale), round(bearing * scale))
        glyph_order.append(name)
        for table in result['cmap'].tables:
            if table.isUnicode():
                for start in DIGIT_STARTS:
                    table.cmap[start + number] = name
    result.setGlyphOrder(glyph_order)
    result['maxp'].numGlyphs = len(glyph_order)
    output = BytesIO()
    result.save(output)
    data = output.getvalue()
    checked = TTFont(BytesIO(data), recalcTimestamp=False)
    numeric_points = {start + number for start in DIGIT_STARTS for number in range(10)}
    # Verify the generated binary after serialization, not only the in-memory edit.
    for point, name in original.getBestCmap().items():
        if point not in numeric_points:
            assert checked.getBestCmap()[point] == name, f'Non-digit character changed: {point}'
    for name in original.getGlyphOrder():
        assert original['glyf'][name].compile(original['glyf']) == checked['glyf'][name].compile(checked['glyf']), name
        assert original['hmtx'][name] == checked['hmtx'][name], name
    for table_name, fields in {
        'hhea': ('ascent', 'descent', 'lineGap'),
        'OS/2': ('sTypoAscender', 'sTypoDescender', 'sTypoLineGap', 'usWeightClass'),
        'head': ('unitsPerEm',),
    }.items():
        for field in fields:
            assert getattr(original[table_name], field) == getattr(checked[table_name], field)
    for start in DIGIT_STARTS:
        for number in range(10):
            assert checked.getBestCmap()[start + number] == f'jahanLatinDigit{number}'
    target.write_bytes(data)
    return {'file': target.name, 'sha256': sha256(data).hexdigest(),
            'original_glyphs_preserved': len(original.getGlyphOrder()),
            'non_digit_mappings_and_line_metrics_preserved': True, 'latin_digit_codepoints': 30}


if __name__ == '__main__':
    print(json.dumps([build(weight) for weight in ('regular', 'medium', 'bold')], indent=2))
