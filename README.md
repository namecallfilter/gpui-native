# gpui-native

A Rust UI engine for Android with [GPUI](https://www.gpui.rs)'s programming model and API shape, rendered with
real Android views instead of a GPU scene. App state, rendering and diffing run in Rust on their own thread;
Android creates, lays out and draws the views.

This is early work and nothing here is usable yet. [COMPAT.md](COMPAT.md) lists what GPUI code can expect
from it today.

## Guides

- [Developer guide](docs/guide.md): state, async work, lists, navigation, native views and plugins, the Android bridge
  and testing.
- [Coming from Jetpack Compose, Flutter or React Native](docs/migrating.md)
- [Networking on Android](docs/networking.md): TLS against Android's trust store, and Tokio beside the engine.
- [Release builds](docs/release.md): library size, symbols, R8 and ABIs.
- [Stability, versioning and upstream sync](docs/stability.md)

## Running the examples

`examples/hello` is one screen of text, `examples/counter` is a count with the buttons that change it,
`examples/queue` is a list with the buttons that add to it and take from it, `examples/touch` is a pad
that says what the finger on it does, `examples/scroll` is rows that scroll and say how far, with scrollbars in colors of its own,
`examples/list` is a list of ten thousand rows, `examples/chat` is a log of ten thousand messages that
starts at its last, gets more at either end and goes back to its last from wherever it is scrolled to,
`examples/feed` is a feed of posts that gets new ones at its top, also when it is pulled down from there,
and hides the one at the top of those in sight, `examples/sections` is a list in sections whose header
stays at its top while the section is in sight, in one lane or three, `examples/pager` is pages that a
swipe goes through one at a time, side by side or one above another, `examples/tasks` is a list of tasks
that fade in and out and slide as they are added, removed and moved, and that a long press drags to
another place, `examples/text` is text in each of the styles that it or
a part of it can be given and with images in the place of parts of it, `examples/images` is images at
their own sizes and at the sizes and
fits that their styles give them, an image with other elements in its place until it is loaded, an image
that the app has in memory, and animated images, `examples/icons` is SVG icons in the colors and at the sizes that their styles give
them, and one of the Material Symbols that `crates/material-symbols` builds into an app, `examples/layout` is boxes that margins, gaps, alignment, size
limits and positions place, `examples/focus` is fields that say which of them has focus, the buttons that
move it and one that locks the notes out of it, `examples/decoration` is boxes with borders, rounded
corners, shadows and opacity,
`examples/accessibility` is settings that tell accessibility services what they are, with a slider that
a service can set and sample text that scrolls in a box that is a slider of the text's size,
`examples/video` is a video that the `plugins/video` plugin plays in a Media3
`PlayerView` for a native view, at a size that the app changes, with a poster that
takes its place, a frame that goes around it when the app says, a caption that a keyboard can
focus, picture-in-picture, a media session and a button that opens another player of the video in
place of the first, `examples/webview` is a page in the `WebView` of the
`plugins/webview` plugin, which buttons above it change, `examples/measure` is a box and the rows of a list that say the frames they are laid out in,
with buttons that widen and narrow a sidebar beside the box and that stop and start its measuring,
`examples/visibility` is a box that a button hides and shows again,
`examples/input` is a message that the keyboard sends, a password whose action key moves on to the
notes and notes of several lines, above buttons that stay above the keyboard,
`examples/back` is pages that back closes, the last opened first, and a guard that asks before back
leaves the app, `examples/canvas` is canvases that draw paths: one of a fixed size, one as wide as a
box that buttons narrow and widen, one that strokes, clips, turns, scales and trims what it draws
and fills by both rules, one that paints a quad, and one that draws images and text, `examples/lifecycle` is a column of items, a
list and a note that a new Activity
finds where they were, under a line that says when the Activity is resumed and paused and lines that
say when it is started and stopped and what Android last asked the app to free of its memory, whose
note also comes back after Android kills the app's process,
`examples/environment` is what the host tells the app of its view and its screen, which its tests
also show under the system bars, `examples/fields` is a code in an input that buttons make one of
an email address, a number, a phone number or a web address, read only or disabled, either also as
they focus another input, disabled as they focus it again, or without its own colors, and hide at
once, with a value that the host moves, or as they focus another input,
`examples/transform` is boxes drawn moved, turned and grown away from where they are laid
out, `examples/ripple` is boxes that Android's ripple shows pressed: a round one, one with a round
corner, one that an active style also colors and one in a box that scrolls, `examples/palette` is
the system's tonal palettes, a row of swatches for each, `examples/transition` is boxes that the
host moves and recolors over time while the app is blocked, one by a tween and one by a spring,
with a third that it recolors and grows while it is pressed and a fourth whose background it fades
out and back in its own color, `examples/values` is a panel that
slides in and turns blue over a scrim that darkens, all following one value that buttons set with
no render or slide in over two seconds while the app is blocked, and that back closes, a spinner
that the host turns on a looping value while the app
is blocked, and a box that two buttons squeeze while either is held, `examples/bars` is a page with a header that fades and a tool bar that slides out as
it scrolls, and a list of messages with a bar that slides out as the user scrolls it down and back
as they scroll it up, while the app is blocked, `examples/reflow` is boxes whose size, padding,
margin and gap the host moves over time, in a row, in a list's row and in an overlay, with what is
laid out around them, `examples/gallery` is the components crate's Material theme and
components, a set at a time chosen in a row of the sets: a swatch of each color role, a line
in each style of the type scale, each of Material's shapes, three morphs between them, each at five
steps, each kind of button, with an icon and disabled, and a button whose label wraps, button
groups whose held button widens into its neighbors, one with a disabled button, split buttons
of each kind, one with an icon and one disabled, whose arrow turns over while open, toggle
buttons of each kind, one with an icon and one disabled, connected groups of toggle buttons to
choose one of and any of, each kind of icon button, and disabled,
a FAB and an extended FAB of each size, and an extended FAB whose text wraps, circular and
linear progress indicators, straight and wavy, of each kind from none
to all of the way, a quarter at a time, and an indeterminate one, loading indicators at none,
half and all of the way and indeterminate, bare and contained, a divider across a column and
one down a row, badges with no content, with a number and with a long one over icons and an icon
button, list items of one, two and three lines, selectable, toggleable and disabled,
each kind of chip, flat and elevated, selected or not and disabled, filled, elevated and
outlined cards, clicked or not, disabled and of a size that the app gives them, a multi-browse
and a centered hero carousel of ten items, which a fling moves on an item and a tap on an item
opens, with a line that says which was opened last, checkboxes,
checked or not and disabled, and one that a toggleable list item shows, radio buttons, a group
that the app selects from, disabled ones, and ones that selectable list items show,
switches, checked or not and disabled, and one that a toggleable list item shows, sliders, one
with stops, one that the app does not move and a disabled one, with a line that says what was
changed last and a button that blocks the app, filled text fields, one with only a label, one
with a placeholder, one whose supporting text becomes its error, a PIN in error while it is not four
digits, a password that a button shows and hides, a search with an icon and a button that clears it,
a disabled one and a read-only one, outlined text fields, one with only a label, a search with a
label and an icon, one whose supporting text becomes its error and a disabled one, a docked
search bar whose results are the fruits with what is typed in their names, which a tap on one or
the search key collapses, with lines that say whether it is expanded and what was searched, an alert
dialog, one with an icon and a basic dialog of the app's own content, which a tap outside or back
asks the app to close, with a line that says what closed the last, a modal bottom sheet taller
than half the window, which shows partially expanded, with a list that scrolls, a button that
hides it and one that blocks the app, and a short one, which a drag down, a tap outside, back or
the drag handle asks the app to close, with a line that says what closed the last, a toggleable
FAB that expands
and collapses a FAB menu of three items, which back and a click on an item collapse too, with a
line that says which item was clicked last, dropdown menus below the buttons that open them, one
with icons, a disabled item and an item too long for one line, one of more items than fit, which
scrolls, and one in a dialog, which back closes before the dialog, with lines that say which item
was picked last and what was closed last, a date picker that shows a calendar and one that shows
the field that a date is typed in, each with a line that says the date it has selected, a time
picker on the 12-hour clock with a button that swaps it for a time input and back, and one on the
24-hour clock, each under a line that says the time it picked, and a navigator of numbered screens
that push, replace
and pop one another and pop to the first, each with a count of its taps and a note, which a pop
shows as they were,
under buttons that give the app
Material's baseline colors or the system's,
`examples/presence` is a row of cards that rise and
fade in from red to blue as the app adds them and fall and fade out as it drops them, while the app is
blocked, each with a badge that goes at once as its card leaves, and a note that fades out,
`examples/animation` is a spinner that `with_animation` turns and a box that it fades in, rendered
for each frame the host draws and stood still while the app is blocked, `examples/shapes` is
canvases whose drawings the host moves: a bar that it turns from lying and red to standing and
blue, each cut short at one end, while the app is blocked, and by the transition the bar had in a
render that takes it away, a star that the bar changes into at once, and a box that buttons widen
and narrow, whose canvas is drawn again at each width, `examples/morph` is a ring whose stroke
sweeps around it and a shape that morphs from a circle into a square and on into a triangle, each on
a looping value while the app is blocked, with a star in place of the triangle that the square
changes into at once where the easing between them is halfway, and a canvas that follows the shape's
value and a shade that a button moves, `examples/targets` is boxes
24 dp square that take touches in boxes 48 dp square around them: one with room for its box, two
whose boxes overlap, one with a bar over part of its box, and one in a parent that cuts its box,
`examples/elevation` is white boxes raised above a gray area, which cast shadows under them: one
with rounded corners beside one that is not raised, one with a single rounded corner, one with a
blue box after it drawn over it, one that rises while it is pressed, and a button that raises one
box and moves another that is raised, `examples/form` is a hundred fields in the rows of a list,
which stays above the keyboard with the field that has the focus in sight, `examples/bridge` is an
app that reaches Android through its own Kotlin code: a stream of the battery's level, a call that
waits until the battery is charged, whichever Activity shows the app by then, and a call that asks a
question in a dialog, `examples/primitives` is buttons that copy and paste text, open a web page in the
browser and in a Custom Tab, give haptic feedback and show a toast, `examples/intents` is an app that
asks for a permission, has the user pick photos and a file in the system's pickers, reads the file
and keeps it across restarts, opens the share sheet and is opened by links, `examples/background` is an app that a `WorkManager` worker and a
broadcast receiver call with no Activity, and that posts a notification of each message they bring,
whose tap opens the app with a link, `examples/gestures` is cards in a page that scrolls, one of which
tells a click, a double tap and a long press apart, a puck that a finger drags both ways at once, and
a dial and a map that two fingers scale and turn,
`examples/locale` is an app that greets the user in their language and that Android mirrors where it is
written from right to left, `examples/desktop` is a mail that Tab and the arrow keys go through in an
order of its own, past the buttons that are no stop, that shortcuts send and discard and that a mouse
lightens what it hovers over in, `examples/storage` shows the app's directories and keeps a note in
its preferences and a secret that the Keystore encrypts, `examples/login` is a sign-in form whose
inputs a password manager can fill and whose buttons make a passkey and sign in with one,
`examples/navigation` is three tabs that each keep a stack of screens while another is shown, which links
open at a message, a reply or a contact with the screens under it, where a reply returns its text to its
message, and which the app puts back as they were after Android killed its process,
`examples/paragraphs` is paragraphs whose mentions, links and images a tap clicks, across lines and
from right to left, and whose words a long press selects to copy or share, `examples/overflow`
is children drawn past their parents
and parents that cut them off: a shadow and a moved box past a parent and a grandparent, a red
child cut off as GPUI's content mask cuts it, by parents whose overflow is hidden both ways, across
and down, and rows scrolled half out of an element that scrolls and of a list, whose raised boxes
cast their shadows on the next row, `examples/effects` is boxes filled with linear and radial gradients,
boxes cut to a diamond with a hole in it and boxes that are blurred, `examples/fonts` is text in a family of fonts that the app
brings in its APK, at four weights, in italic, in runs and in an input, and a line in a family that
neither the app nor the device has, `examples/scaffold` is a mail app in a scaffold, with a navigation bar on a
phone and a rail on a tablet, whose inbox is in a tab pager beside or in place of the message opened from it and
whose messages a swipe archives or deletes, and `examples/hybrid` is a Jetpack Compose view that the app's Android code makes for
a native view, as high as its content, between two texts of the app's, whose tests also show the app move between two
`GpuiView`s in one Activity.

Building them needs the Rust targets `aarch64-linux-android` and `x86_64-linux-android`,
[`cargo-ndk`](https://github.com/bbqsrc/cargo-ndk), a JDK, and the Android SDK with an NDK of r28 or later,
which is the first to link libraries for devices with 16 KB pages.

```sh
cd android
./gradlew :examples:installCounterDebug     # builds the Rust library, then the app, and installs it
./gradlew :examples:connectedAndroidTest    # runs every example's tests on the connected device
```

The Rust libraries are built for `arm64-v8a` and `x86_64`. `-Pabis=x86_64` builds them for an emulator
alone, and `-Pabis=arm64-v8a` for a phone alone.

`android/examples` builds each example as an app of its own. `android/host` is the Kotlin half of the engine. An app is a Rust `cdylib` that names its entry point with
`gpui::native::android_entry!`, and an activity that extends or is `GpuiActivity`. The library is linked for API level
23 or later, `cargo ndk --platform 23`, as the examples' build links it for their `minSdk`: the engine marks its
turns in the system trace with Android's `ATrace_*`, which earlier platform libraries do not have.

`android/gradle-plugin` is the Gradle plugin `io.github.namecallfilter.gpui`, which builds an app's library. Applied
with the Android application plugin, it gives each variant a `cargo<Variant>` task that runs `cargo ndk` in the
project's directory for the variant's `minSdk` and the ABIs of `-Pabis`, with Cargo's release profile for a variant
that is not debuggable and its dev profile for one that is, and the variant's APKs and bundles package what it built.
The app names its Cargo package, which is in the project's directory or a workspace above it:

```kotlin
gpui {
	cargoPackage = "app"
}
```

A build that applies the plugin gets the Android Gradle plugin that the host is built with, and the Kotlin Gradle
plugin that compiles the app's Kotlin against the host's dependencies.

## Starting an app

`gpui-native new <path>` makes an app in a directory of its own, a count and a button whose Rust library and Android app
are ready to build, test and run, named after the directory:

```sh
cargo run -p gpui-native-cli -- new ../my-app
cd ../my-app
cargo test                  # runs the app's headless tests
./gradlew installDebug      # builds the library with the Gradle plugin, then the app, and installs it
```

The app builds the engine and the host from the checkout that `gpui-native` is built from, and its build needs what the
examples' does. `cargo install --path crates/cli` installs `gpui-native`.

## Testing an app

An element's `test_tag` names it for tests. A headless Rust test runs the app in a `gpui::native::TestApp`, of the
`gpui-native` crate's `test-support` feature, and finds the element's node by its tag:

```rust
let mut app = TestApp::new();
app.update(counter::open).expect("the app has no window yet");
let add_one = app.find_tag("add-one").expect("a node is tagged add-one");
app.click(add_one);
```

The `gpui-native-preview` crate's `Preview` runs the app in a `TestApp` on a screen of a given size and draws the
screen as an SVG, without Android: each node's background, border, corners, opacity and text, laid out by the host's
layout, with the text measured roughly. `cargo run -p gpui-native-preview --example counter > counter.svg` draws the
counter after a click.

An instrumented test on Android finds the same element by its view's tag, with Espresso's `withTagValue(is("add-one"))`
or `View.findViewWithTag`, or by the resource name of its accessibility node, with UI Automator's `By.res("add-one")`.
`examples/counter`'s tests do both.

## Why a view rendered

The engine renders a view again only when something it depends on changed. `AppExt::last_renders` says which views
the window's last render rendered and why: the view was mounted, what it inherits or focus changed, or an entity it
read was notified, with the line that called `notify` and the observer, subscriber or global that called it. A test
reads it from a `TestApp`, and an app that calls `cx.log_renders(true)` logs a line for each render, which logcat
shows under the tag `gpui`:

```text
chat::Composer (entity 12) rendered: entity 7 notified at src/lib.rs:88:17 by an observer of global chat::Theme
```

## Inspecting the views

Android Studio's Layout Inspector shows an app's Android views: a class for each kind of node, such as `ContainerView` and
`TextNodeView`, and, in a debug build, a `gpuiName` attribute on each that names the type of the view that rendered it and
its element's id, such as `counter::Counter #add-one`, beside `gpuiNode`, the node's id.

## Crash reports

A panic of an app's Rust code is, by default, the uncaught exception of the thread that panicked: a `RustPanic`
whose message is Rust's and whose stack trace is the Rust stack, which Crashlytics, Sentry and other crash reporters
that wrap Android's handler report as a crash of the app. An app that handles it otherwise sets `GpuiHost.onPanic`.
Each frame of a release build is an offset in the app's library, which the NDK's `llvm-symbolizer` names with the
library that Cargo built:

```sh
llvm-symbolizer --obj=target/aarch64-linux-android/release/libapp.so 0x1a2b
```

## Plugins

A plugin brings an Android view or service to apps as a Rust crate and an Android library that ship together, as
`plugins/webview` brings a `WebView` and `plugins/video` a Media3 player. [PLUGINS.md](PLUGINS.md) describes how one
is made and used.

[COMPAT.md](COMPAT.md) has the rest.

## Icons

`gpui-native-material-symbols`, in `crates/material-symbols`, builds the Material Symbols that apps use most into the
app's library, so that the app bundles no SVGs for them. `ARROW_BACK.svg()` is an `svg` element that shows that symbol,
outlined, and `ARROW_BACK.filled()` one that shows it filled. The app gives `MaterialSymbols` to
`Application::with_assets`, or serves `MaterialSymbols::get` from its own `AssetSource`, as `examples/icons` does.
`crates/material-symbols/generate.sh` adds a symbol that `symbols.txt` names.

## License

Apache-2.0. Parts of the API surface are adapted from GPUI, which is also Apache-2.0. The components crate
adapts parts of Compose Material 3 and of graphics-shapes, both of which are Apache-2.0 too, and the Material Symbols
crate has Google's Material Symbols, which are Apache-2.0 as well. [UPSTREAM.md](UPSTREAM.md) lists the adapted files.
