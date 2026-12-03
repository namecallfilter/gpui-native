# gpui-native

A Rust UI engine for Android with [GPUI](https://www.gpui.rs)'s programming model and API shape, rendered with
real Android views instead of a GPU scene. App state, rendering and diffing run in Rust on their own thread;
Android creates, lays out and draws the views.

This is early work and nothing here is usable yet. [COMPAT.md](COMPAT.md) lists what GPUI code can expect
from it today.

## Running the example

`examples/hello` is one screen of text. Building it needs the Rust targets `aarch64-linux-android` and
`x86_64-linux-android`, [`cargo-ndk`](https://github.com/bbqsrc/cargo-ndk), a JDK, and the Android SDK with an
NDK of r28 or later, which is the first to link libraries for devices with 16 KB pages.

```sh
cd android
./gradlew :hello:installDebug                 # builds the Rust library, then the app, and installs it
./gradlew :hello:connectedDebugAndroidTest    # runs the app's tests on the connected device
```

`android/host` is the Kotlin half of the engine. An app is a Rust `cdylib` that names its entry point with
`gpui::native::android_entry!`, and an activity that extends or is `GpuiActivity`.

## License

Apache-2.0. Parts of the API surface are adapted from GPUI, which is also Apache-2.0.
