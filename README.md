# gpui-native

A Rust UI engine for Android with [GPUI](https://www.gpui.rs)'s programming model and API, rendered with real Android
`View`s. Your app's state, rendering and diffing run in Rust on a thread of their own. Android's main thread applies the
changes to its views, lays them out and draws them.

gpui-native is early work: every crate is version `0.0.0` and unpublished, and there is no semver promise yet
([docs/stability.md](docs/stability.md)). [COMPAT.md](COMPAT.md) lists what GPUI code can expect from it today.

## How it works

```text
 gpui-app thread (Rust)                         Android main thread
┌───────────────────────────────┐    batch    ┌────────────────────────────────────────┐
│ your entities and views       │ ──────────▶ │ host (Kotlin) applies it to Views      │
│ render → diff → write a batch │             │ layout (Rust, Taffy) runs in onMeasure │
│ effects, tasks, timers        │ ◀────────── │ Android draws the Views                │
└───────────────────────────────┘    events   └────────────────────────────────────────┘
```

- **Two threads that never wait for each other.** Your code runs on the `gpui-app` thread. A slow render costs that
  thread time, not frames: lists keep scrolling, and transitions, driven values, sticky headers and the predictive back
  gesture keep running on the main thread while the app is busy.
- **A binary wire protocol.** Each render's changes to the view tree cross to the main thread as one batch of ops
  (`gpui-native-wire`), so the host only ever shows a complete tree. The batch carries a version, and the host refuses
  a library built for another one.
- **Real Android views, no renderer of its own.** Elements become `View`s, apart from those that only lay out their
  children. There is no bundled Skia or Impeller and no JavaScript runtime: accessibility services, autofill, the IME,
  ripples and Android Studio's Layout Inspector work through Android's own view machinery.
- **GPUI's API.** Entities, `Render`, `div()` and Tailwind-style styling, `list` and `uniform_list` (each an Android
  `RecyclerView`), focus, actions and animations follow GPUI 0.2.2. An API that isn't implemented is absent, a compile
  error rather than a silent no-op.

| Supported | |
| --- | --- |
| Android | API 29 (Android 10) and later. Nightly CI runs the device tests on API 29 and API 37 |
| ABIs | `arm64-v8a` and `x86_64` |
| Rust | stable, edition 2024 |
| NDK | r28 or later, the first that links for 16 KB pages |

## Quickstart

You need the Rust targets `aarch64-linux-android` and `x86_64-linux-android`,
[`cargo-ndk`](https://github.com/bbqsrc/cargo-ndk), JDK 17 or later, and the Android SDK with an NDK of r28 or later,
named by `ANDROID_HOME` or by `sdk.dir` in `local.properties`.

```sh
rustup target add aarch64-linux-android x86_64-linux-android
cargo install cargo-ndk

git clone https://github.com/namecallfilter/gpui-native
cd gpui-native
cargo run -p gpui-native-cli -- new ../my-app   # or `cargo install --path crates/cli`, then `gpui-native new ../my-app`
cd ../my-app
cargo test                                      # the app's headless tests
./gradlew installDebug                          # builds the library and the app, and installs it on the connected device
./gradlew installDebug -Pabis=x86_64            # the same, building the library for an emulator alone
./gradlew connectedDebugAndroidTest             # the app's device tests
```

Then open `my-app` from the launcher: a count and a button that adds one to it. `gpui-native new <path>` names the app
after the directory and builds the engine and the host from the checkout it was run from, so keep that checkout next to
your app and move it to a new commit on purpose.

### What the app is made of

`src/lib.rs` is a Rust `cdylib`. It depends on the `gpui-native` crate under the name `gpui`, so GPUI's `use` lines and
macros work. Turn on Material 3 components and Material Symbols with the crate's features, on the line that
`gpui-native new` wrote with the checkout's path:

```toml
[dependencies]
gpui = { package = "gpui-native", path = "../gpui-native/crates/gpui-native", features = ["components", "material-symbols"] }

[dev-dependencies]
gpui = { package = "gpui-native", path = "../gpui-native/crates/gpui-native", features = ["test-support"] }
```

`components` adds `gpui::components`, `material-symbols` adds `gpui::material_symbols`, and `test-support` adds
`gpui::native::TestApp` for headless tests. The library's `main` runs `Application::new().run(...)`, and
`gpui::native::android_entry!(main)` names it as the entry point.

`app/` is the Android app. The Gradle plugin `io.github.namecallfilter.gpui` builds the library with `cargo ndk` for
the variant's `minSdk` and the ABIs of `-Pabis` (default `arm64-v8a,x86_64`), with Cargo's release profile for a
variant that isn't debuggable, and packages it into the APK:

```kotlin
// app/build.gradle.kts
plugins {
	id("com.android.application")
	id("io.github.namecallfilter.gpui")
}

gpui {
	cargoPackage = "my-app"
}

dependencies {
	implementation("io.github.namecallfilter.gpui:host")
}
```

`settings.gradle.kts` includes the checkout's `android/gradle-plugin` and `android/` builds, so the host comes from the
same commit as the library. The manifest's `io.github.namecallfilter.gpui.library` meta-data names the library that
`GpuiActivity` loads. [docs/guide.md](docs/guide.md) takes it from there.

## Trade-offs

- **Against Jetpack Compose.** Compose is Kotlin on the main thread, and draws its own UI tree inside one Android view.
  gpui-native is Rust on its own thread, with a real view for each element that needs one. On the benchmark below it
  holds 120 Hz like Compose, but its APK carries a Rust library of about 2.6 MB and its main thread does more in each
  frame.
  Compose is the platform's toolkit, published and stable. gpui-native is neither yet.
- **Against React Native.** The closest model: native views driven from a thread other than the main one. gpui-native
  ships no JavaScript engine. The app is one Rust library, and the API is GPUI's. React Native also targets iOS.
- **Against Flutter.** Flutter brings its own engine and renderer and draws every pixel. gpui-native draws nothing
  itself: what Android does for its views, such as accessibility, autofill and the IME, it does for gpui-native's.
  Flutter also targets iOS, the web and desktops.
- **What it costs.** Android only. GPUI's API is implemented in part ([COMPAT.md](COMPAT.md)). No published releases: an
  app depends on a checkout ([docs/stability.md](docs/stability.md)).

[docs/migrating.md](docs/migrating.md) maps Compose, Flutter and React Native concepts onto gpui-native's.

## Benchmarks

Release builds of the same four screens in gpui-native and Jetpack Compose, on a Pixel 11 Pro on Android 17 (API 37) at
120 Hz, built from `b8499e29` on 10 December 2026. Ranges are over the screens measured, and start times are medians
of 10 starts. [BENCHMARKS.md](BENCHMARKS.md) has the per-screen tables and the engine's own timings.
[benchmarks/](benchmarks/README.md) is the Jetpack Macrobenchmark suite that replaces the scripts behind them, and has
how to run it.

| | gpui-native | Compose |
| --- | --- | --- |
| Cold start, `am start -W` (`hello`, `chat`, `feed`, `form`) | 76–84 ms* | 92–100 ms |
| Warm start | 30–38 ms | 32–38 ms |
| First frame with content, from `bindApplication` (`hello`, `chat`) | 62, 56 ms | 54, 52 ms |
| Frame time while scrolling, p99 (`chat`, `feed`, `form`) | 7–8 ms | 5–6 ms |
| Janky frames while scrolling | 0.00–0.05% | 0.00–0.08% |
| `Choreographer#doFrame` on the main thread, mean (`chat`, `feed`) | 2.1, 2.4 ms | 1.3, 1.7 ms |
| PSS after scrolling | 125.7–139.3 MB | 136.2–141.5 MB |
| Peak RSS after scrolling | 146.8–174.5 MB | 141.0–152.0 MB |
| Views in the window | 54–92 | 8 |
| APK, `arm64-v8a` | 3.58–3.65 MB | 1.31–2.03 MB |

\* In this run gpui-native's cold start ended at an empty frame, and its content came 4 to 8 ms after Compose's.
Since [#483](https://github.com/namecallfilter/gpui-native/issues/483), its first frame waits for its content, so `am`
counts the start up to the content. BENCHMARKS.md has no run since that change.

Both keep up with 120 Hz while scrolling. No frame missed the app's deadline while scrolling, animating, tapping or
sliding the keyboard; in a cold start of `hello`, 5 of 20 frames did. About 2.6 MB of each gpui-native APK is its Rust
library.

## Documentation

| | |
| --- | --- |
| [docs/guide.md](docs/guide.md) | Developer guide: state, async work, lists, navigation, native views and plugins, calling Android code, testing |
| [docs/migrating.md](docs/migrating.md) | Coming from Jetpack Compose, Flutter or React Native |
| [docs/networking.md](docs/networking.md) | HTTP from Kotlin or from Rust, TLS against Android's trust store, Tokio beside the engine |
| [docs/release.md](docs/release.md) | Release builds: library size, Cargo profile, symbolizing crashes, R8, ABIs |
| [docs/stability.md](docs/stability.md) | Versioning, depending on a checkout, upgrading, upstream GPUI sync |
| [COMPAT.md](COMPAT.md) | Which GPUI 0.2.2 APIs are the same, which differ, and which are absent |
| [PLUGINS.md](PLUGINS.md) | Writing and using a plugin: a Rust crate and an Android library that ship together |
| [benchmarks/README.md](benchmarks/README.md) | The Macrobenchmark suite against Compose, and how to run it |
| [BENCHMARKS.md](BENCHMARKS.md) | Earlier release benchmark results against Compose |
| [UPSTREAM.md](UPSTREAM.md) | The files adapted from GPUI, and what changed in each |

## Crates and directories

| Crate | Path | |
| --- | --- | --- |
| `gpui-native` | `crates/gpui-native` | What an app depends on, as `gpui`. Features `components`, `material-symbols`, `test-support` |
| `gpui-native-core` | `crates/gpui` | The engine: GPUI's API, the app thread, rendering and diffing, the JNI bridge |
| `gpui-native-components` | `crates/components` | Material 3 Expressive components, theme and navigator |
| `gpui-native-material-symbols` | `crates/material-symbols` | Material Symbols built into the app's library |
| `gpui-native-wire` | `crates/wire` | The binary protocol between the engine and the host |
| `gpui-native-layout` | `crates/layout` | The Taffy layout that the host runs on the main thread |
| `gpui-native-preview` | `crates/preview` | Draws an app's screen as an SVG on a desktop |
| `gpui-native-cli` | `crates/cli` | `gpui-native new` and the app template |
| `gpui-native-webview`, `gpui-native-video` | `plugins/` | First-party plugins: a `WebView` and a Media3 player |

`android/host` is the Kotlin host (`GpuiActivity`, `GpuiView`, `GpuiHost`), `android/gradle-plugin` the Gradle
plugin, `android/fixtures` builds each fixture as an app with its device tests, and `benchmarks/` has the gpui-native
and Compose apps that the benchmarks compare, and the benchmarks.

## Fixtures

Each directory in `fixtures/` is a test app whose `src/lib.rs` opens with what it shows. `android/fixtures` builds each
as a flavor of its own:

```sh
cd android
./gradlew :fixtures:installCounterDebug                # builds the counter's library and app, and installs it
./gradlew :fixtures:installCounterDebug -Pabis=x86_64  # the same, for an emulator alone
./gradlew :fixtures:connectedAndroidTest               # every fixture's device tests on the connected device
```

| Topic | Fixtures |
| --- | --- |
| Start here | `hello`, `counter`, `queue`, `touch` |
| Lists and scrolling | `list`, `chat`, `feed`, `sections`, `lanes`, `pager`, `tasks`, `scroll`, `form`, `bars` |
| Text, images and drawing | `text`, `paragraphs`, `fonts`, `images`, `icons`, `canvas`, `shapes`, `morph`, `effects`, `decoration`, `elevation`, `palette` |
| Layout | `layout`, `measure`, `visibility`, `overflow`, `transform`, `reflow`, `environment`, `targets` |
| Input and focus | `input`, `fields`, `focus`, `gestures`, `drag`, `ripple`, `desktop`, `login`, `accessibility` |
| Animation | `animation`, `transition`, `values`, `presence` |
| Material components and navigation | `gallery`, `scaffold`, `navigation`, `back`, `overlay` |
| Android integration | `bridge`, `primitives`, `intents`, `background`, `storage`, `lifecycle`, `locale`, `hybrid` |
| Plugins | `webview`, `video` |

## Testing and debugging

- **Headless tests.** `test_tag("add-one")` names an element. With the `test-support` feature, `gpui::native::TestApp`
  runs the app without Android, finds nodes by tag and sends them clicks, text and scrolls.
- **Device tests.** The tag is also the view's tag and its accessibility node's resource name, so UI Automator's
  `By.res("add-one")` and `View.findViewWithTag("add-one")` find the same element.
- **Desktop preview.** `gpui-native-preview` draws the app's screen as an SVG, laid out by the host's own layout:
  `cargo run -p gpui-native-preview --example counter > counter.svg`.
- **Why a view rendered.** `cx.log_renders(true)` logs each render and what caused it to logcat under the tag `gpui`,
  and a test reads the same from `AppExt::last_renders`.
- **Layout Inspector.** In a debug build each view has a `gpuiName` attribute, such as `counter::Counter #add-one`, and
  `gpuiNode`, its node's id.
- **Crash reports.** A Rust panic reaches `GpuiHost.onPanic` as a `RustPanic`, which by default goes to the thread's
  uncaught-exception handler, so Crashlytics and Sentry report it as a crash.
  [docs/release.md](docs/release.md#symbolizing-a-rustpanic) shows how to symbolize a release build's frames.

[docs/guide.md](docs/guide.md#testing) has the details.

## Contributing

[AGENTS.md](AGENTS.md) has the repository's layout, branching and review rules. Before a pull request, run the checks CI
runs:

```sh
bash .github/scripts/rust-checks.sh   # rustfmt, clippy for the host and for Android, rustdoc, cargo test
bash .github/scripts/host-checks.sh   # the host's and the Gradle plugin's unit tests, Android lint
cd android && ./gradlew :fixtures:connectedAndroidTest -Pabis=x86_64   # device tests, on an emulator
```

## License

Apache-2.0. Parts of the API surface are adapted from GPUI, which is also Apache-2.0. The components crate
adapts parts of Compose Material 3 and of graphics-shapes, both of which are Apache-2.0 too, and the Material Symbols
crate has Google's Material Symbols, which are Apache-2.0 as well. [UPSTREAM.md](UPSTREAM.md) lists the adapted files.
