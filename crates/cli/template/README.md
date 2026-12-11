# {{name}}

A [gpui-native](https://github.com/namecallfilter/gpui-native) app. `src/lib.rs` is its Rust library and `app/` the
Android app that shows it, which builds the engine and the host from the checkout of gpui-native in `{{gpui}}`.

Building it needs the Rust targets `aarch64-linux-android` and `x86_64-linux-android`,
[`cargo-ndk`](https://github.com/bbqsrc/cargo-ndk), a JDK, and the Android SDK, which `ANDROID_HOME` or `sdk.dir` in
`local.properties` names, with an NDK of r28 or later.

```sh
cargo test                               # runs the app's headless tests
./gradlew installDebug                   # builds the library and the app and installs it on the connected device
./gradlew installDebug -Pabis=x86_64     # builds the library for an emulator alone
```

The count and the button have test tags, which the headless tests find them by. A device test finds the same element
by its view's tag, or by the resource name of its accessibility node, with UI Automator's `By.res("add-one")`.
