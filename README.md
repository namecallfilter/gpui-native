# gpui-native

A Rust UI engine for Android with [GPUI](https://www.gpui.rs)'s programming model and API shape, rendered with
real Android views instead of a GPU scene. App state, rendering and diffing run in Rust on their own thread;
Android creates, lays out and draws the views.

This is early work and nothing here is usable yet. [COMPAT.md](COMPAT.md) lists what GPUI code can expect
from it today.

## License

Apache-2.0. Parts of the API surface are adapted from GPUI, which is also Apache-2.0.
