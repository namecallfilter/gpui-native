# Networking on Android

The engine has no HTTP client of its own. `img` loads network images on the host with Coil, and the host's manifest
already gives every app the `INTERNET` permission. For your own requests, choose one of two routes:

- **[Make requests in Kotlin](#requests-in-kotlin)** behind a `HostMethod`. Android's HTTP stack then handles TLS, the
  trust store, proxies and the network security config, and your Rust library doesn't grow.
- **[Make requests in Rust](#requests-in-rust)** with `reqwest` on Tokio. TLS goes through rustls, which checks
  certificates against Android's trust store via `rustls-platform-verifier`. Choose this when you share a Rust client
  with other platforms.

Either way, the request runs off the app thread and off Android's main thread. Only the result comes back to the app.

## Requests in Kotlin

```rust
use gpui::native::HostMethod;

#[derive(serde::Serialize)]
struct Fetch<'a> {
	url: &'a str,
}

impl HostMethod for Fetch<'_> {
	type Output = String;

	const NAME: &'static str = "com.example.fetch";
}
```

```kotlin
// In Application.onCreate.
GpuiHost.registerMethod("com.example.fetch") { arguments ->
	withContext(Dispatchers.IO) {
		URL(arguments.getString("url")).openConnection().inputStream.bufferedReader().use { it.readText() }
	}
}
```

`cx.call_host(&Fetch { url })` returns a future of the body. The method starts on the main thread, so it moves to
`Dispatchers.IO` before blocking. A thrown exception reaches Rust as `HostError::Failed`, and dropping the call cancels the
coroutine. The same approach works with OkHttp, Ktor or Cronet. In a headless test, answer the request with
`TestApp::take_host_requests` and `HostEvent::Reply`, so tests never touch the network.

## Requests in Rust

These steps were checked by building for `aarch64-linux-android` with `cargo-ndk` 4.1.2 and NDK r30, against
`reqwest` 0.13.5, `tokio` 1.54.1, `rustls-platform-verifier` 0.7.1 and `jni` 0.22.4. In the default release profile,
this stack adds about 4.8 MiB to the stripped arm64 library: an app with it measured 8.33 MiB against 3.57 MiB for
`examples/hello`. See [release.md](release.md) for how to shrink it.

### Dependencies

```toml
[dependencies]
reqwest = "0.13"
tokio = { version = "1", features = ["rt-multi-thread"] }

[target.'cfg(target_os = "android")'.dependencies]
jni = "0.22"
rustls-platform-verifier = "0.7"
```

`reqwest` 0.13 uses rustls by default, with `rustls-platform-verifier` for the roots and `aws-lc-rs` for the crypto;
`aws-lc-sys` cross-compiles under `cargo ndk` with no extra setup. Keep your `rustls-platform-verifier` on the same
version as reqwest's, so that `cargo tree -i rustls-platform-verifier --target aarch64-linux-android` lists one crate. If
Cargo resolves two copies, you initialize yours and reqwest still uses the other.

### Initialize the verifier

On Android, the verifier asks Android's `TrustManager` through Kotlin classes in the `org.rustls:rustls-platform-verifier`
AAR, so it needs the JVM and a `Context` before the first handshake. The engine doesn't hand Rust code a JNI env, so
export a JNI function from your library and call it once from `Application.onCreate`:

```rust
#[cfg(target_os = "android")]
mod tls {
	use jni::errors::ThrowRuntimeExAndDefault;
	use jni::objects::{JClass, JObject};
	use jni::{EnvUnowned, jni_mangle};

	#[jni_mangle("com.example.app.Tls")]
	pub fn init<'local>(mut env: EnvUnowned<'local>, _class: JClass<'local>, context: JObject<'local>) {
		env.with_env(|env| rustls_platform_verifier::android::init_with_env(env, context))
			.resolve::<ThrowRuntimeExAndDefault>();
	}
}
```

```kotlin
package com.example.app

object Tls {
	@JvmStatic
	external fun init(context: Context)
}

class App : Application() {
	override fun onCreate() {
		super.onCreate()
		GpuiView.load(this) // loads lib<name>.so, the library that the manifest's meta-data names
		Tls.init(this)
	}
}
```

Name `App` in the manifest's `<application android:name=".App">`. `GpuiView.load` is the call `GpuiActivity` makes
anyway, and it is safe to make twice. Add the AAR from rustls' Maven repository, using the version of
`rustls-platform-verifier-android` in your `Cargo.lock` (0.2.0 for verifier 0.7.1):

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
	repositories {
		google()
		mavenCentral()
		maven("https://github.com/rustls/rustls-platform-verifier/raw/maven-archive/android-release-support/maven/")
	}
}

// app/build.gradle.kts
dependencies {
	implementation("org.rustls:rustls-platform-verifier:0.2.0")
}
```

[rustls-platform-verifier's README](https://github.com/rustls/rustls-platform-verifier#android) has a Gradle snippet
that reads the version from `Cargo.lock` instead. Two more things come with the AAR:

- **R8**: the AAR has no consumer rules. With `isMinifyEnabled = true`, add its keep rule and one for your JNI class to
  `proguard-rules.pro`, and list that file in `proguardFiles`:

  ```
  -keep, includedescriptorclasses class org.rustls.platformverifier.** { *; }
  -keep class com.example.app.Tls { native <methods>; }
  ```

- **Network security config**: the AAR's manifest sets `android:networkSecurityConfig` on `<application>`. Its config
  allows cleartext HTTP only to the certificate revocation list hosts that revocation checking downloads from. If your
  app has its own config, the manifest merger fails: use `tools:replace="android:networkSecurityConfig"` and copy those
  domains into your config if you want revocation checks to keep working. Revocation checks need API 24 or later.

### Run Tokio beside the engine

The engine has two executors: the app thread (`cx.spawn`) and a pool with one thread per core (`cx.background_spawn`).
Neither is a Tokio runtime, and Tokio's I/O types only work inside one. So give Tokio its own few threads, spawn network
work there, and await the `JoinHandle` from the app thread. A `JoinHandle` is an ordinary future. Awaiting it in
`cx.spawn` blocks nothing, and when the request finishes Tokio wakes the app thread, which updates the entity and renders
at the end of that turn.

```rust
use std::sync::LazyLock;

use gpui::prelude::*;
use gpui::{SharedString, Task, Window, div};
use tokio::runtime::Runtime;

static IO: LazyLock<Runtime> = LazyLock::new(|| {
	tokio::runtime::Builder::new_multi_thread()
		.worker_threads(2)
		.thread_name("io")
		.enable_all()
		.build()
		.expect("the process can start the I/O threads")
});

static HTTP: LazyLock<reqwest::Client> = LazyLock::new(reqwest::Client::new);

struct Status {
	text: SharedString,
	fetch: Option<Task<()>>,
}

impl Status {
	fn refresh(&mut self, cx: &mut Context<Self>) {
		let request = IO.spawn(async {
			HTTP.get("https://example.com").send().await?.error_for_status()?.text().await
		});
		self.fetch = Some(cx.spawn(async move |this, cx| {
			let text = match request.await {
				Ok(Ok(body)) => format!("{} bytes", body.len()),
				Ok(Err(error)) => error.to_string(),
				Err(error) => error.to_string(),
			};
			this.update(cx, |status, cx| {
				status.text = text.into();
				cx.notify();
			})
			.ok();
		}));
	}
}

impl Render for Status {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		div()
			.id("refresh")
			.child(self.text.clone())
			.on_click(cx.listener(|status, _, _, cx| status.refresh(cx)))
	}
}
```

- **Never block the app thread.** `IO.block_on(...)` there freezes rendering, input and every other task until the
  request ends. Don't block the background executor's threads on I/O either: they are the engine's CPU pool.
- **One runtime for the process.** A `static` creates it on first use and never drops it, which matches the app thread:
  both live as long as the process. Two worker threads are plenty for I/O, since the background executor already has a
  thread per core.
- **Cancellation.** Dropping the engine's `Task` stops the waiting, but the Tokio task runs to the end. Call
  `JoinHandle::abort`, or keep its `abort_handle()`, for requests that should stop with the screen.
- **Streams.** For a WebSocket or server-sent events, read in a Tokio task and send each message over a
  `tokio::sync::mpsc` channel. Loop on `recv().await` inside `cx.spawn`: Tokio's sync types work from any executor.
- **Panics.** A panic on a Tokio thread aborts the process like a panic anywhere else in the app (see
  [guide.md](guide.md#crashes)), so Tokio's `JoinError` never reports one.
- **Background work without an Activity.** Run requests from a `WorkManager` worker by registering an `AppMethod`
  whose task awaits the runtime's `JoinHandle`, and calling it with `GpuiHost.callApp` ([guide.md](guide.md#calling-android-code)).
