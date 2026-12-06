# The fonts example's fonts

`Ahem.ttf` is Ahem, the font for tests that the W3C keeps with its CSS tests, as
`AHEM____.TTF` at <https://www.w3.org/Style/CSS/Test/Fonts/Ahem/>, unchanged. It belongs to the
public domain, and `COPYING` is the W3C's text that says so.

`Ahem-Bold.ttf` is made from it: a face of the same family at weight 700, whose glyphs are twice
as wide. Its `usWeightClass` is 700, the bold bit of its `fsSelection` and of its `macStyle` is
set and the regular bit of its `fsSelection` cleared, its subfamily is Bold and its full name Ahem
Bold, and each glyph's advance is twice Ahem's. It is made by fontTools 4.55.3 on Python 3.12.14,
which uv 0.12.5 fetches into a folder of its own:

```sh
uv run --no-project --python 3.12 --with fonttools==4.55.3 python make_ahem_face.py Ahem.ttf Ahem-Bold.ttf Ahem Bold 700 2
```

with this as `make_ahem_face.py`, which makes the faces under `examples/fonts/fonts/` too:

```python
"""Makes a face from Ahem: of the family and style given, at the weight given, with each advance as many times as wide."""

import sys

from fontTools.ttLib import TTFont

source, target, family, style, weight, scale = sys.argv[1:]
weight, scale = int(weight), int(scale)
font = TTFont(source, recalcTimestamp=False)
metrics = font["hmtx"].metrics
for glyph, (advance, left_side_bearing) in metrics.items():
    metrics[glyph] = (advance * scale, left_side_bearing)
font["hhea"].advanceWidthMax = max(advance for advance, _ in metrics.values())
os2 = font["OS/2"]
os2.usWeightClass = weight
if weight >= 700:
    # fsSelection: BOLD (bit 5) set, REGULAR (bit 6) cleared.
    os2.fsSelection = (os2.fsSelection | 1 << 5) & ~(1 << 6)
    # macStyle: bold (bit 0).
    font["head"].macStyle |= 1
os2.recalcAvgCharWidth(font)
full = family if style == "Regular" else f"{family} {style}"
for record in font["name"].names:
    if record.nameID in (1, 16):
        record.string = family
    elif record.nameID in (2, 17):
        record.string = style
    elif record.nameID == 3:
        record.string = f"Version 1.50 {full}"
    elif record.nameID == 4:
        record.string = full
    elif record.nameID == 6:
        record.string = full.replace(" ", "-")
font.save(target)
```

The same command makes the same file each time, whose SHA-256 is
`5ba4648eeb10abfee9a995edc8649921889fb69687ce8c8052be2f2325e612b1`.
