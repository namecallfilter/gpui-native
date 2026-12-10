# Benchmarks

Release builds of the examples, measured on a device against the same screens written in Jetpack Compose
(`android/compose`). `scripts/bench/bench.sh` builds and captures. `scripts/bench/analyze.py` turns a capture into
Markdown tables.

## Running

On a device that is unlocked, charging, and on Do Not Disturb. With more than one connected, name it in
`ANDROID_SERIAL`.

```sh
bash scripts/bench/bench.sh build            # arm64-v8a; `build x86_64` for an emulator
bash scripts/bench/bench.sh capture          # about 12 minutes; writes target/bench/<date and time>
uv run --no-project --with perfetto python scripts/bench/analyze.py target/bench/<date and time>
```

`capture` installs each app, compiles it ahead of time (`cmd package compile -m speed -f`) and drives it with
`input`, so leave the device alone until it ends. `STARTS` (default 10) sets how many cold and warm starts each app
gets. `FLINGS` (default 8) sets how many flings it makes each way on each pass. If a capture stops short, as when adb loses
the device, run it again with the same folder: it goes on with the app it stopped in. The folder holds the APKs that were
measured, the raw `am`, `dumpsys` and `/proc` output, and the traces. `analyze.py` writes `report.md` next to them. The
apps stay installed on the device.

## What is measured

- **Startup**: the `TotalTime` of `am start -W`, cold (after `am force-stop`) and warm (the process alive, the task
  cleared), for `hello`, `chat`, `feed` and `form`. It ends at the activity's first frame, which for gpui waits for the
  app's first batch, for up to a second. The `start-*` traces, each of `STARTS` cold starts, show whether it did: they
  give how long after `bindApplication` the first frame was drawn, and the first frame with the app's batch.
- **Scrolling**: `dumpsys gfxinfo`'s frame-time percentiles and janky frames over three passes of flings on `chat`,
  `feed` and `form`.
- **Memory**: after the flings, `dumpsys meminfo`'s PSS and how much of it is graphics buffers, the process's RSS and
  peak RSS (`VmRSS` and `VmHWM`, which leave those buffers out), and how many views its window has.
- **Size**: each APK, its dex, and its native libraries uncompressed, for the ABI built.
- **Traces**: a Perfetto trace of each of the following, with the analysis's frames, sections, layouts of the tree in
  each frame and, for the `tap-*` traces, frames from each input to the frame that applied what it changed:

  | Trace | For |
  | --- | --- |
  | `start-{gpui,compose}-{hello,chat}` | a cold start |
  | `scroll-{gpui,compose}-{chat,feed}` | frames while scrolling (#160) |
  | `move-gpui-transition`, `slide-gpui-values` | frames while animating (#160) |
  | `tap-gpui-counter` | a click from input to draw (#317) |
  | `tap-gpui-fields` | a tap that moves focus to a text input, from input to draw (#317) |
  | `keyboard-gpui-fields` | layouts in each frame of a keyboard slide (#442) |
  | `scroll-gpui-bars` | layouts in each frame while a page moves a bound layout length, and jumps to its top (#421, #442) |
  | `focus-gpui-focus` | the layout on each keyboard focus move (#436, #442) |

  The engine's sections are:
  - `gpui:event`, `gpui:task` and `gpui:turn`: an app-thread turn, named for what started it;
  - `gpui:render`: rendering, diffing and writing the batch, inside a turn;
  - `gpui:apply`: the host applying a batch on the main thread;
  - `gpui:decode`: parsing the batch, inside `gpui:apply`;
  - `gpui:layout`: laying out the tree, in `onMeasure`, and `gpui:layout again`, once more in `onLayout` after placing it
    moved a bound length;
  - `gpui:layout row` and `gpui:layout row again`: the same for one row of a list.

## Baseline

A Pixel 11 Pro on Android 17 (API 37) at 120 Hz, on 10 December 2026, with release builds of b8499e29. Where a number has
a range, it is the median, and the least and greatest, of 10. Compare a later run with this one only on the same model.

**Startup**, in ms. Content is the first frame with the app's views, from `bindApplication`, which comes later than the
start that `am` counts from:

| Screen | Cold, gpui | Cold, Compose | Warm, gpui | Warm, Compose | Content, gpui | Content, Compose |
| --- | --- | --- | --- | --- | --- | --- |
| `hello` | 80 (72–88) | 94 (87–122) | 32 (26–38) | 32 (24–41) | 62 (56–67) | 54 (49–58) |
| `chat` | 84 (73–102) | 92 (86–104) | 30 (18–42) | 36 (32–39) | 56 (50–63) | 52 (48–58) |
| `feed` | 76 (70–106) | 98 (89–105) | 34 (20–39) | 34 (27–55) | | |
| `form` | 82 (78–93) | 100 (96–149) | 38 (29–47) | 38 (30–49) | | |

gpui's cold starts end sooner by `am`'s count, but at an empty frame. Its content comes 4 to 8 ms after Compose's. From
#483 on, gpui's first frame waits for its content, so `am` counts a start up to the content.

**Scrolling**, in ms a frame:

| Screen | | p50 | p90 | p95 | p99 | Janky |
| --- | --- | --- | --- | --- | --- | --- |
| `chat` | gpui | 5 | 6 | 6 | 7 | 0.00% |
| | Compose | 5 | 5 | 5 | 6 | 0.00% |
| `feed` | gpui | 5 | 5 | 6 | 7 | 0.05% |
| | Compose | 5 | 5 | 5 | 5 | 0.05% |
| `form` | gpui | 5 | 6 | 7 | 8 | 0.00% |
| | Compose | 5 | 5 | 5 | 6 | 0.08% |

Both keep up with 120 Hz. gpui's main thread does more in each frame: `Choreographer#doFrame` takes 2.1 ms on average in
`chat` and 2.4 ms in `feed`, against Compose's 1.3 and 1.7 ms.

**Memory** after scrolling, in MB, and the APK's size:

| Screen | | PSS | Graphics in PSS | RSS | Peak RSS | Views | APK |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `chat` | gpui | 131.2 | 97.6 | 133.1 | 146.8 | 58 | 3.65 |
| | Compose | 136.2 | 99.5 | 130.8 | 141.0 | 8 | 1.62 |
| `feed` | gpui | 139.3 | 98.8 | 143.0 | 156.6 | 54 | 3.60 |
| | Compose | 141.5 | 99.8 | 140.7 | 150.3 | 8 | 1.62 |
| `form` | gpui | 125.7 | 93.2 | 145.7 | 174.5 | 92 | 3.63 |
| | Compose | 136.2 | 95.6 | 143.1 | 152.0 | 8 | 2.03 |

`hello`'s APK is 3.58 MB with gpui and 1.31 MB with Compose. About 2.6 MB of each gpui APK is its Rust library.

**Engine**, mean and longest in ms:

| Trace | `gpui:render` | `gpui:decode` | `gpui:apply` | `gpui:layout` |
| --- | --- | --- | --- | --- |
| `scroll-gpui-chat` | 1.40, 6.52 | 0.05, 0.15 | 0.45, 1.58 | 0.02, 0.22 |
| `scroll-gpui-feed` | 1.28, 6.28 | 0.06, 0.17 | 0.46, 1.68 | 0.02, 0.37 |
| `tap-gpui-counter` | 0.37, 0.85 | 0.04, 0.05 | 0.18, 0.27 | 0.65, 0.72 |
| `tap-gpui-fields` | 0.91, 1.46 | 0.03, 0.06 | 0.15, 0.38 | 0.38, 0.59 |
| `keyboard-gpui-fields` | 2.96, 20.52 | 0.04, 0.04 | 0.11, 0.11 | 0.12, 0.94 |
| `scroll-gpui-bars` | 1.49, 4.38 | 0.03, 0.07 | 0.12, 0.55 | 0.53, 1.14 |
| `focus-gpui-focus` | 2.41, 3.75 | 0.03, 0.04 | 0.16, 0.22 | 0.37, 0.52 |

The longest renders were mostly the app thread waiting for a CPU: the one of 20.52 ms ran for 0.72 ms. No frame was past
the app's deadline while scrolling, animating, tapping or sliding the keyboard. At a cold start, 5 of the 20 frames in
`start-gpui-hello` were. What a click changes is applied 2 frames after its input, and what a tap on a text input changes,
1 frame after.

## After giving layout-only elements no view

The same phone later on 10 December 2026, with the gpui apps built from 579636b4. Its only engine or host change since the
baseline is #159, which gives an element that only lays out no Android view. Each cell is the baseline, then this run:

| | `hello` | `chat` | `feed` | `form` |
| --- | --- | --- | --- | --- |
| Views | | 58, 56 | 54, 52 | 92, 91 |
| Cold start, ms | 80, 84 | 84, 82 | 76, 84 | 82, 82 |
| Warm start, ms | 32, 33 | 30, 36 | 34, 32 | 38, 38 |
| Content, ms | 62, 63 | 56, 58 | | |
| Scrolling p50, ms | | 5, 5 | 5, 5 | 5, 5 |
| Scrolling p99, ms | | 7, 7 | 7, 7 | 8, 8 |
| Janky | | 0.00%, 0.00% | 0.05%, 0.05% | 0.00%, 0.00% |
| `Choreographer#doFrame`, mean ms | | 2.12, 2.10 | 2.42, 2.45 | |
| PSS, MB | | 131.2, 133.9 | 139.3, 134.8 | 125.7, 122.7 |
| Peak RSS, MB | | 146.8, 145.4 | 156.6, 145.7 | 174.5, 165.3 |
| APK, MB | 3.58, 3.60 | 3.65, 3.66 | 3.60, 3.62 | 3.63, 3.65 |

These screens show no gain, as they have only one or two such elements each. The medians of the starts moved by less than
the starts of one run range over. Memory moved about as much as it does between two runs of one build: `chat`, captured
twice for the baseline, differed by 5 MB of PSS and 8 MB of peak RSS. #485 measured a gain of 4 to 5% of main-thread CPU in
the gallery, which has many more such elements, on an emulator. The gallery is not part of this benchmark.

The Compose apps were not measured again, so compare them with the baseline.
