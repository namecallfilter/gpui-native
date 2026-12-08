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

`AhemNeverBroken.ttf` and `AhemNeverNoCmap.ttf` are `AhemNever.ttf` with one table renamed, so that
its `name` table still reads, as `Ahem-Broken.ttf` and `Ahem-NoCmap.ttf` there are `Ahem.ttf`:
Android cannot build the first, and cannot make a family of the second. They are made by the
`break_face.py` that the `README.md` there gives, run where `AhemNever.ttf` is:

```sh
uv run --no-project --python 3.12 python break_face.py AhemNever.ttf AhemNeverBroken.ttf head hexd
uv run --no-project --python 3.12 python break_face.py AhemNever.ttf AhemNeverNoCmap.ttf cmap cmaq
```

`AhemQuietBold.ttf` is a bold face, at weight 700, of "Ahem Quiet", whose regular face the APK
brings, with each glyph's advance three times Ahem's. It is made by the same script, tools and
versions:

```sh
uv run --no-project --python 3.12 --with fonttools==4.55.3 python make_ahem_face.py Ahem.ttf AhemQuietBold.ttf "Ahem Quiet" Bold 700 3
```

The same commands make the same files each time, whose SHA-256s are:

| File | SHA-256 |
| --- | --- |
| `AhemEarly.ttf` | `385a1718c1c7a3bcf600ecda6ee22e60d39ebca217b1c0f525be16e91c43eed8` |
| `AhemLate.ttf` | `47a80378b46c1f671a4f9b69ad066e4e62e69f1bc5cf232cbcb701da226c9120` |
| `AhemNever.ttf` | `8a57f6435f40f017ce54e823d4d683a21e5f3b7d8a75beaf351dd691193f93b2` |
| `AhemNeverBroken.ttf` | `8f8ee470e1c7151a4e345e6de3ea066d4b298326fa37f0e19a54794c6a8d28aa` |
| `AhemNeverNoCmap.ttf` | `a7fde12435145912a71ec09de61d4679dda5a5a44ae5b4da5198ae58f06c4141` |
| `AhemQuietBold.ttf` | `9c4f9b23aad9b0e0657d43ef2053ec9b61e1695ef7c98e6eb5c74be845a584f3` |
| `AhemWide.ttf` | `4c4b7e184222f0b41aec30b57d1598da43fcca4d6737c4180e11f6b89b5feace` |
