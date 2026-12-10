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
  cleared), for `hello`, `chat`, `feed` and `form`. It ends at the activity's first frame, which for gpui can be drawn
  before the app's first batch, with none of the app's views. So the `start-*` traces give both: how long after
  `bindApplication` the first frame was drawn, and the first frame with the app's batch.
- **Scrolling**: `dumpsys gfxinfo`'s frame-time percentiles and janky frames over three passes of flings on `chat`,
  `feed` and `form`.
- **Memory**: `dumpsys meminfo`'s PSS and RSS after the flings, the process's peak RSS (`VmHWM`), and how many views its
  window has.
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
