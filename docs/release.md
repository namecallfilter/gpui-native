# Release builds: size, symbols and ABIs

For a variant that isn't debuggable, the Gradle plugin `io.github.namecallfilter.gpui` runs
`cargo ndk --platform <minSdk> -t <abi>… build -p <cargoPackage> --release`. The library is built with your Cargo
release profile, for the ABIs in `-Pabis` (default `arm64-v8a,x86_64`). Neither this repository nor the template sets a
`[profile.release]`, so out of the box you get Cargo's defaults: `opt-level = 3`, `lto = false`, 16 codegen units,
unwinding panics and no debug info.

## Where the size goes

`fixtures/hello`'s release APK, built for `arm64-v8a` alone (`./gradlew -Pabis=arm64-v8a :fixtures:assembleHelloRelease`)
at commit `0e7d419e`:

| Entry | Size |
| --- | --- |
| APK | 5.69 MiB |
| `lib/arm64-v8a/libfixture_hello.so` | 3.57 MiB |
| `classes.dex` (after R8) | 1.28 MiB |
| `resources.arsc` | 0.58 MiB |

All three are stored uncompressed in this APK. For the library, that is Android Gradle plugin's default when `minSdk` is
23 or later, so that Android can map it straight from the APK. The APK therefore carries the library at its full
stripped size, and only the download is compressed. [BENCHMARKS.md](../BENCHMARKS.md) measured `hello` at 3.58 MiB, about 2.6 MiB of
it the library, at `b8499e29`. The library has grown since, so measure your own app rather than relying on either number.

The library in the APK is stripped. When it has the NDK, Android Gradle plugin strips each library it packages,
`llvm-strip --strip-unneeded` style: the APK's `libfixture_hello.so` is byte for byte the size of that command's
output for Cargo's library, which is 5.12 MiB before stripping. You don't need `strip = true` in Cargo, and you want
the unstripped copy to symbolize crashes.

## Cargo profile settings

`fixtures/hello`, built for `aarch64-linux-android` with each setting in turn through `CARGO_PROFILE_RELEASE_*`, then
stripped like the APK's copy. "gzip -9" is a rough stand-in for download size.

| Release profile | Stripped `libfixture_hello.so` | Change | gzip -9 |
| --- | --- | --- | --- |
| Default | 3.57 MiB | | 1.53 MiB |
| `lto = "thin"` | 3.57 MiB | 0% | 1.53 MiB |
| `lto = "fat"`, `codegen-units = 1` | 3.12 MiB | −13% | 1.43 MiB |
| `lto = "fat"`, `codegen-units = 1`, `opt-level = "s"` | 2.90 MiB | −19% | 1.24 MiB |
| `lto = "fat"`, `codegen-units = 1`, `panic = "abort"` | 2.67 MiB | −25% | 1.26 MiB |
| `lto = "fat"`, `codegen-units = 1`, `opt-level = "s"`, `panic = "abort"` | 2.41 MiB | −32% | 1.07 MiB |
| Default and `debug = "line-tables-only"` | 3.57 MiB | 0% | 1.53 MiB |

Each was a clean build of 55–74 s with `CARGO_BUILD_JOBS=6`, so fat LTO didn't cost much build time here. Put the
settings in the app's own `Cargo.toml`, the root of the build that the Gradle plugin runs:

```toml
[profile.release]
lto = "fat"
codegen-units = 1
panic = "abort"
debug = "line-tables-only"
```

- **`panic = "abort"`** doesn't change what a panic does in a gpui-native app. The engine's panic hook already reports
  the panic as a `RustPanic` and aborts the process before anything unwinds. The library still has its `.eh_frame`
  unwind tables (199 KB in the measured build), which the `RustPanic` stack trace walks. Before relying on it, check
  that a release build's panic still shows its frames on a device; that wasn't tried for this guide.
- **`opt-level = "s"`** trades speed for size. Its effect on render and layout times wasn't measured. Compare
  `gpui:render` in a [benchmark](../benchmarks/README.md#running) run before adopting it.
- **`debug = "line-tables-only"`** costs nothing in the APK, because the strip removes it, and gives `llvm-symbolizer`
  file and line numbers. The unstripped library grows to about 109 MiB.
- Dependencies count. The Tokio, `reqwest` and rustls stack in [networking.md](networking.md) adds about 4.8 MiB in the
  default profile.

## Symbolizing a `RustPanic`

A `RustPanic`'s stack trace has one element per Rust frame: the class is the library's file name, such as `libapp.so`,
and the method is the call's offset in it, in hex. A release library has no symbols, so turn the offsets into names
with the NDK's `llvm-symbolizer` (`$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/<host>/bin/`) and the unstripped library
that Cargo built:

```sh
llvm-symbolizer --obj=target/aarch64-linux-android/release/libapp.so 0x1a2b
```

With the default profile it prints the function's name and `??:0:0`. With `debug = "line-tables-only"` it also prints
the source file and line. The next build overwrites `target/`, so save the unstripped library of every build you ship,
per ABI, alongside its `versionCode`.

## R8

The fixtures' release build type sets `isMinifyEnabled = true` with no rules files of its own. The engine needs none:
the host's consumer rules (`android/host/consumer-rules.pro`) keep `Bridge`, the `GpuiView` members that the library
calls through JNI, `ResultFragment` and every class that implements `GpuiPlugin`. Add rules only for your own code that
JNI or reflection reaches, such as a class with `external fun`s or the rustls verifier
([networking.md](networking.md#initialize-the-verifier)). The template's `app/build.gradle.kts` has no release
configuration, so turn R8 on there yourself:

```kotlin
android {
	buildTypes {
		release {
			isMinifyEnabled = true
			proguardFiles("proguard-rules.pro") // only if your own code needs rules
		}
	}
}
```

## ABIs

Every APK holds the library for each ABI in `-Pabis`, and `-Pabis` applies to every variant. For a release:

- **Ship an App Bundle** (`./gradlew bundleRelease`). Google Play gives each device only its own ABI's library, so
  building for `arm64-v8a,x86_64` costs users nothing.
- **For APKs outside Play**, either build one ABI per APK with Android Gradle plugin's ABI splits, or build for phones
  alone with `-Pabis=arm64-v8a`, as `benchmarks/footprint.py` and CI's release build do. `x86_64` is for emulators and
  x86 Chromebooks.

  ```kotlin
  android {
  	splits {
  		abi {
  			isEnable = true
  			reset()
  			include("arm64-v8a", "x86_64")
  			isUniversalApk = false
  		}
  	}
  }
  ```

The NDK must be r28 or later, which links libraries for devices with 16 KB pages.

## 32-bit `armeabi-v7a`

Not built by default, not built in CI, and not run on a device by anyone so far. To try it, run
`rustup target add armv7-linux-androideabi` and build with `-Pabis=arm64-v8a,armeabi-v7a`. At `0e7d419e`,
`fixtures/hello`'s library builds for it: 2.66 MiB stripped in the default profile, and 2.12 MiB with fat LTO, one
codegen unit and `panic = "abort"`.

- **It adds to 64-bit, never replaces it.** Google Play requires a 64-bit library for every app with native code
  ([64-bit requirement](https://developer.android.com/google/play/requirements/64-bit)), so 32-bit is only for
  devices that can't run 64-bit code.
- **Few devices need it.** Those are mostly low-end devices with a 32-bit-only OS. The host's `minSdk` of 29 already
  limits the app to Android 10 and later.
- **It costs on every release.** There's another Cargo build per release, and a universal APK carries a third library.
  With an App Bundle, 64-bit devices never download it.
- **It's untested.** Run the app's device tests on a 32-bit emulator or device before shipping it.
