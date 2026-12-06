# The fonts that the fonts example adds

Each is a regular face, at weight 400, made from Ahem (`Ahem.ttf` under
`android/examples/src/fonts/assets/fonts/`, which belongs to the public domain, as `COPYING`
says) with each glyph's advance three times Ahem's. Each is made by the script, tools and
versions that the `README.md` there gives, run where `Ahem.ttf` is:

```sh
uv run --no-project --python 3.12 --with fonttools==4.55.3 python make_ahem_face.py Ahem.ttf AhemEarly.ttf "Ahem Early" Regular 400 3
uv run --no-project --python 3.12 --with fonttools==4.55.3 python make_ahem_face.py Ahem.ttf AhemLate.ttf "Ahem Late" Regular 400 3
uv run --no-project --python 3.12 --with fonttools==4.55.3 python make_ahem_face.py Ahem.ttf AhemNever.ttf "Ahem Never" Regular 400 3
uv run --no-project --python 3.12 --with fonttools==4.55.3 python make_ahem_face.py Ahem.ttf AhemWide.ttf Ahem Regular 400 3
```

`AhemNeverBroken.ttf` is `AhemNever.ttf` with its `maxp` table, which every font has, renamed
`maxq`, so that its `name` table still reads and Android cannot build it. It is made by the same
Python, where `AhemNever.ttf` is:

```sh
uv run --no-project --python 3.12 python break_face.py AhemNever.ttf AhemNeverBroken.ttf
```

with this as `break_face.py`:

```python
"""Renames a font's maxp table, which a font must have, so that its name table still reads and the font does not."""

import sys

source, target = sys.argv[1:]
font = bytearray(open(source, "rb").read())
tables = int.from_bytes(font[4:6], "big")
entry = next(12 + 16 * index for index in range(tables) if font[12 + 16 * index : 16 + 16 * index] == b"maxp")
font[entry : entry + 4] = b"maxq"
open(target, "wb").write(font)
```

The same commands make the same files each time, whose SHA-256s are:

| File | SHA-256 |
| --- | --- |
| `AhemEarly.ttf` | `385a1718c1c7a3bcf600ecda6ee22e60d39ebca217b1c0f525be16e91c43eed8` |
| `AhemLate.ttf` | `47a80378b46c1f671a4f9b69ad066e4e62e69f1bc5cf232cbcb701da226c9120` |
| `AhemNever.ttf` | `8a57f6435f40f017ce54e823d4d683a21e5f3b7d8a75beaf351dd691193f93b2` |
| `AhemNeverBroken.ttf` | `9f1740664f6f9e537160acb5abb29d74b5ec3f7a3bf3a6ed7822557e933233ee` |
| `AhemWide.ttf` | `4c4b7e184222f0b41aec30b57d1598da43fcca4d6737c4180e11f6b89b5feace` |
