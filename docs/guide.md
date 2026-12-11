# Developer guide

How to build an app with gpui-native, one task at a time. [README.md](../README.md) covers building the examples and
starting an app, [COMPAT.md](../COMPAT.md) lists where the engine behaves differently from GPUI, and each section below
names the fixture that shows the whole thing working.

## How an app runs

`gpui-native new <path>` makes an app from [`crates/cli/template`](../crates/cli/template): a Rust `cdylib` in `src/lib.rs`
and an Android app in `app/`.

- The library depends on the `gpui-native` crate under the name `gpui`, which GPUI's macros expect. Its `components`
  and `material-symbols` features add `gpui::components` and `gpui::material_symbols`, and `test-support` adds
  `gpui::native::TestApp` for tests.
- The library's `main` calls `Application::new().run(...)` and opens one window. `gpui::native::android_entry!(main)`
  names it as the entry point.
- The manifest's `io.github.namecallfilter.gpui.library` meta-data names the library that `GpuiActivity` loads.
- The Gradle plugin `io.github.namecallfilter.gpui` builds the library with `cargo ndk` for the package that
  `gpui { cargoPackage = "..." }` names.

Rust runs on its own thread, `gpui-app`. Rendering, diffing, effects and foreground tasks all run there. Android's main
thread applies each batch, then lays out and draws the real Android views. Neither thread waits for the other, so a slow
render costs the app thread time, not frames: a list keeps scrolling while the app is busy.

## State

### Entities and views

State lives in entities. A view is an entity whose type implements `Render`. Change an entity in `update` and call
`cx.notify()`. A view whose `render` read that entity renders again at the end of the turn. You don't need an observer
for that, because the engine tracks what each render read.

```rust
use gpui::prelude::*;
use gpui::{Entity, Window, div};

struct Cart {
	items: Vec<String>,
}

struct CartBadge {
	cart: Entity<Cart>,
}

impl Render for CartBadge {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		div().child(format!("{} items", self.cart.read(cx).items.len()))
	}
}

fn add(cart: &Entity<Cart>, item: String, cx: &mut gpui::App) {
	cart.update(cx, |cart, cx| {
		cart.items.push(item);
		cx.notify();
	});
}
```

To find out why a view rendered, call `cx.log_renders(true)` (it logs to logcat under the tag `gpui`) or read
`AppExt::last_renders` in a test. Each line names the view, the entity that was notified, the line that called `notify`,
and the observer, subscriber or global that called it:

```text
chat::Composer (entity 12) rendered: entity 7 notified at src/lib.rs:88:17 by an observer of global chat::Theme
```

### Observers and events

Use `cx.observe(&entity, ...)` for side effects of a change, such as saving. Use events when the change has a meaning of
its own: implement `EventEmitter<E>` for the entity, `cx.emit(event)` in its update, and `cx.subscribe(&entity, ...)` where
you need it. Both return a `Subscription`, which stops when dropped, so keep it in a field.

```rust
use gpui::{Context, EventEmitter, Subscription};

enum CartEvent {
	CheckedOut,
}

impl EventEmitter<CartEvent> for Cart {}

struct Receipt {
	_checkouts: Subscription,
}

impl Receipt {
	fn new(cart: &Entity<Cart>, cx: &mut Context<Self>) -> Self {
		Self {
			_checkouts: cx.subscribe(cart, |_receipt, _cart, event: &CartEvent, cx| match event {
				CartEvent::CheckedOut => cx.notify(),
			}),
		}
	}
}
```

Observers and subscribers run after the code that started the turn returns and before the window renders. At most
100,000 effects run in one turn; the rest run in the following turns (COMPAT, *When effects run*).

### Globals

A global is app-wide state keyed by type: `impl Global for T {}`, `cx.set_global(value)`, `cx.global::<T>()`,
`cx.update_global::<T, _>(...)`. Changing a global tells its observers, but unlike an entity it **does not** re-render
the views that read it. A view that shows a global observes it:

```rust
struct Header {
	_theme: Subscription,
}

impl Header {
	fn new(cx: &mut Context<Self>) -> Self {
		Self {
			_theme: cx.observe_global::<Theme>(|_, cx| cx.notify()),
		}
	}
}
```

`gpui_native_components::Theme` is a global like this: `Theme::set(Theme::default(), cx)` installs Material's theme for
the components crate.

### Async work

- `cx.spawn(async move |this, cx| ...)` runs a future on the app thread. The `WeakEntity` and `AsyncApp` it gets let it
  update state between awaits. What the future changes is flushed and rendered when it next waits or returns.
- `cx.background_spawn(future)` runs a `Send` future on the background executor. That is a pool with one thread per
  core, plus one thread for timers. Use it for CPU work and await the `Task` it returns from `cx.spawn`.
- Dropping a `Task` cancels it. Keep it in a field, or `detach()` / `detach_and_log_err(cx)` it.
- Don't block the pool or the app thread on I/O. [networking.md](networking.md) shows how to run Tokio beside the engine.

## Lists

`list` and `uniform_list` each become an Android `RecyclerView`. It scrolls without the app taking part and asks the app
only for the rows in sight and a few around them. Rows can differ in height in either kind. `gpui::native::ListElement`
adds the Android-specific behavior.

| You want | Call | Fixture |
| --- | --- | --- |
| Rows of any height, with a state you splice | `list(state, render_item)` with `ListState::new(count, ListAlignment::Top, px(0.))` | `fixtures/feed` |
| A log that starts at its last row | `ListAlignment::Bottom` | `fixtures/chat` |
| Rows rendered from a range, with no state to keep in step | `uniform_list(id, count, \|range, window, cx\| ...)` | `fixtures/list` |
| A sideways list | `.horizontal()` | `fixtures/lanes` |
| A grid | `.lanes(n)` | `fixtures/lanes` |
| A staggered grid | `.lanes(n).staggered()` | `fixtures/lanes` |
| Sticky section headers | `.sticky_headers(items)` | `fixtures/sections` |
| Pull to refresh | `.on_refresh(listener)`, `.refreshing(bool)` | `fixtures/feed` |
| A pager | `.paged()` | `fixtures/pager` |
| Rows that fade and slide as they change | `.animated()` | `fixtures/tasks` |
| Drag to reorder | `.on_reorder(listener)` | `fixtures/tasks` |

Tell a `ListState` about each change to the data so the list keeps its views and scroll position: `splice(range, count)`
for inserts and removes, `ListStateExt::move_item(from, to)` for a move, and `reset(count)` for anything else.
`scroll_to_reveal_item(ix)` and `logical_scroll_top()` cover scrolling.

```rust
use gpui::native::{ListElement, ListStateExt, RefreshEvent, ReorderEvent};
use gpui::{ListAlignment, ListState, list, px};

struct Feed {
	posts: Vec<String>,
	list: ListState,
}

impl Render for Feed {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let posts = cx.processor(|feed: &mut Self, item: usize, _, _| {
			div().p_4().child(feed.posts[item].clone()).into_any_element()
		});
		list(self.list.clone(), posts)
			.animated()
			.on_refresh(cx.listener(|feed, _: &RefreshEvent, _, cx| {
				feed.posts.insert(0, "New post".into());
				feed.list.splice(0..0, 1);
				cx.notify();
			}))
			.on_reorder(cx.listener(|feed, event: &ReorderEvent, _, _| {
				let post = feed.posts.remove(event.from);
				feed.posts.insert(event.to, post);
			}))
			.flex_grow()
	}
}
```

By the time `on_reorder`'s listener runs, the `ListState` has already moved the item. The listener only moves the app's
own data to match. These combinations panic when the list renders, because Android can't lay them out:

- `.lanes(n)` with more than one lane on a `ListAlignment::Bottom` state.
- `.sticky_headers(...)` on a horizontal or staggered list.
- `.paged()` with lanes or sticky headers.
- `.on_refresh(...)` or `.refreshing(true)` on a horizontal list.
- `.on_reorder(...)` on a `uniform_list`, which has no state to move items in.

For tabs whose pages swipe, `gpui_native_components::TabPager` with a `PagerState` builds on the pager (see
`fixtures/scaffold`).

## Navigation

`gpui-native-components` has a navigator modelled on Navigation 3. A route is your own type, usually an enum:

- **`Navigator<R>`**: a stack of screens. `Navigator::new(root, |route, cx| -> AnyView, cx)` makes each screen's view,
  and you change the stack with `push`, `pop`, `replace`, `pop_to_root` and `set_stack`. `push_for_result::<T>` returns a
  `Task<Option<T>>` that `pop_with_result` completes. Screens under the top stay mounted, so a pop shows a screen as it
  was left. While the stack has more than one screen, the navigator takes the system's back, including the predictive
  back gesture.
- **`TabNavigator<R>`**: one `Navigator` per tab, each keeping its stack while another tab is shown. Call `select(index)`
  from your own bar, such as a `ShortNavigationBar` or a `WideNavigationRail`. Back on a tab other than the first
  selects the first.
- **Deep links**: implement `Route::parent` so `Route::stack` can build the screens under a route. `Links::new().link(
  "myapp://inbox/{id}", |link| ...)` maps a URL to a route, and `LinkParams::get("id")` reads a segment. Listen to the
  `Intents` stream and open each link's route with `TabNavigator::open` or `Navigator::set_stack(route.stack(), cx)`. Add
  the URL scheme to `GpuiActivity`'s intent filter, as `android/fixtures/src/navigation/AndroidManifest.xml` does.
- **Process death**: Android can kill a backgrounded app and start it again later. Save the routes with
  `cx.call_host(&SaveState { state: Some(&json) })` as they change, and read them back with `cx.call_host(&RestoredState)`
  at start. Android keeps this state in its own memory, so keep it to a few kilobytes: routes and drafts, not data.

```rust
use gpui::native::{AppExt, Intents};
use gpui::{App, Result, Task, WeakEntity};
use gpui_native_components::{Links, TabNavigator};

fn follow_links(tabs: WeakEntity<TabNavigator<Page>>, links: Links<Page>, cx: &mut App) -> Task<Result<()>> {
	let mut intents = cx.open_host_stream(&Intents);
	cx.spawn(async move |cx| {
		while let Some(intent) = intents.next().await {
			if let Some(route) = intent?.data.and_then(|link| links.route(&link)) {
				tabs.update(cx, |tabs, cx| tabs.open(route, cx))?;
			}
		}
		Ok(())
	})
}
```

[`fixtures/navigation`](../fixtures/navigation/src/lib.rs) does all of this, including saving the stacks with an
observer on the `TabNavigator` and checking a restored state before using it. Any app can send your app a link, so check
a route built from one as you would user input.

## Native views and plugins

`native_view(name)` puts a view that your Android code makes into the layout. Give it arguments with
`.arguments(&value)`; they must serialize to a JSON object. The host passes them to the view when it creates it and again
whenever they change.

```rust
use gpui::native::native_view;

#[derive(serde::Serialize)]
struct Rating {
	stars: f32,
}

let rating = native_view("com.example.rating").arguments(&Rating { stars: 3.5 }).w_full();
```

```kotlin
// In Application.onCreate, before the app shows the element:
GpuiView.registerNativeView("com.example.rating", object : NativeViewFactory<RatingBar> {
	override fun create(context: Context) = RatingBar(context)

	override fun update(view: RatingBar, arguments: JSONObject) {
		view.rating = arguments.getDouble("stars").toFloat()
	}
})
```

- The host creates the view again for each new Activity, and for a list row that comes back after being recycled. Keep
  anything that has to outlive a view, such as a player or a camera, outside it, and name it in the arguments.
- The element is as large as its style makes it. Along a length its style and parent leave open, it takes the size the
  view measures.
- **Compose interop**: `GpuiView.registerNativeView("compose") { context -> ComposeView(context).apply { setContent { ... } } }`
  embeds a composable. `GpuiActivity` gives it the lifecycle Compose needs. See `fixtures/hybrid` and
  `android/fixtures/src/hybrid`, which also show moving the app between two `GpuiView`s in one Activity.
- **Plugins** package a native view, plus the methods and streams behind it, as a Rust crate with a matching Android
  library. [PLUGINS.md](../PLUGINS.md) covers writing one. The first-party ones are `gpui-native-webview`
  (`web_view(url)`) and `gpui-native-video` (`Player::open(cx, &Media { uri, looping, playing })`, then `player.view()`,
  `set_playing`, `seek_to` and `set_speed`). Use names prefixed with your package; names starting `gpui.` belong to the
  host.

## Calling Android code

The bridge is async in both directions and carries JSON. The Rust app thread never waits for Android's main thread, and
Android's main thread never waits for Rust.

| Direction | Rust | Kotlin |
| --- | --- | --- |
| Rust calls Android, gets one value | `impl HostMethod`, `cx.call_host(&args)` → `HostCall<Output>` | `GpuiHost.registerMethod(name) { arguments -> value }` |
| Rust listens to Android | `impl HostStream`, `cx.open_host_stream(&args)` → `HostItems<Item>` | `GpuiHost.registerStream(name) { arguments -> flow }` |
| Android calls Rust | `impl AppMethod`, `cx.register_method(\|args, cx\| task)` | `GpuiHost.callApp(context, name, arguments)` |

```rust
use gpui::native::{AppExt, HostMethod};

#[derive(serde::Serialize)]
struct Confirm<'a> {
	question: &'a str,
}

impl HostMethod for Confirm<'_> {
	type Output = bool;

	const NAME: &'static str = "com.example.confirm";
}

fn delete(cx: &App) {
	let confirmed = cx.call_host(&Confirm { question: "Delete it?" });
	cx.spawn(async move |cx| {
		if confirmed.await? {
			cx.update(|_cx| { /* delete it */ })?;
		}
		anyhow::Ok(())
	})
	.detach_and_log_err(cx);
}
```

```kotlin
class App : Application() {
	override fun onCreate() {
		super.onCreate()
		GpuiHost.registerMethod("com.example.confirm") { arguments ->
			GpuiHost.withActivity { activity -> confirm(activity, arguments.getString("question")) }
		}
	}
}
```

- Register Kotlin methods and streams before the app asks for them, in `Application.onCreate`. Register `AppMethod`s
  inside the callback you pass to `Application::run`, since a call from a `WorkManager` worker or a push message can be
  what starts the app.
- Kotlin handlers run on the main thread. Move blocking work off it yourself, with `withContext(Dispatchers.IO)`.
- A request belongs to the app, not to an Activity, so it survives rotation. Code that needs the Activity uses
  `GpuiHost.withActivity { }`, and the call fails with `HostError::NoActivity` if there is none.
- Dropping a `HostCall` or `HostItems` cancels the Kotlin coroutine. Errors arrive as `HostError::NotRegistered`,
  `Failed` (the Kotlin exception), `Arguments` or `Value`.
- `HostItems::next().await` reads a stream. No item is skipped, however far behind the app is.

[`fixtures/bridge`](../fixtures/bridge/src/lib.rs) has a method, a stream and a call that needs the Activity, and
`fixtures/background` is called from a worker and a broadcast receiver.

## Testing

### Headless tests

`test_tag` names an element for tests. With the `test-support` feature, `gpui::native::TestApp` runs the app without
Android. You find nodes by tag, send them input, and read the batches the app sends the host:

```rust
let mut app = TestApp::new();
app.update(counter::open).expect("the app has no window yet");
let add_one = app.find_tag("add-one").expect("a node is tagged add-one");
app.click(add_one);
```

`TestApp` can also drive lists, text inputs, back and gestures (`refresh_list`, `reorder_list`, `edit_text`, `back` and
others). For bridge calls, read what the app asked with `take_host_requests()`, then answer with
`send(HostEvent::Reply { request, value })` or `HostEvent::StreamItem`. `fixtures/bridge/tests` shows both. The
template's `src/lib.rs` decodes text out of the batches with `gpui_native_wire::Batch::parse`.

### Desktop preview

`gpui-native-preview` runs the app in a `TestApp` and draws the screen as an SVG, laid out by the host's own layout code:

```rust
let mut preview = Preview::new(412., 915.);
preview.app().update(counter::open).expect("the app has no window yet");
std::fs::write("counter.svg", preview.svg())?;
```

It draws backgrounds, borders, corners, opacity and roughly measured text. It doesn't draw images, canvases, native
views, list rows or overlays. `cargo run -p gpui-native-preview --example counter > counter.svg` runs the example.

### On a device

The tag is also the view's tag and its accessibility node's resource name, so instrumented tests find the same element
with UI Automator's `By.res("add-one")` or `View.findViewWithTag("add-one")`. The template's `app/src/androidTest` uses
`By.res`, and `fixtures/counter`'s tests use both. Run them with `./gradlew connectedDebugAndroidTest`.

### Crashes

A Rust panic on any thread is logged, passed to `GpuiHost.onPanic` as a `RustPanic`, and then aborts the process. By
default `onPanic` hands the panic to the thread's uncaught-exception handler, so Crashlytics, Sentry and similar
reporters record it as a crash. Set `GpuiHost.onPanic` in `Application.onCreate` to report it some other way. In a
release build, each frame is an offset into your library. [release.md](release.md#symbolizing-a-rustpanic) shows how to
turn offsets back into names.
