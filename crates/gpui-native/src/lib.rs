//! [GPUI](https://www.gpui.rs)'s API shape for Android, rendered with real Android views: the
//! crate that an app depends on.
//!
//! The app names it `gpui`, as GPUI's own crate is named, so that GPUI's `use` lines work, and so
//! does the code that the derive macros and [`actions!`] write, which names `gpui`:
//!
//! ```toml
//! [dependencies]
//! gpui = { package = "gpui-native", path = "../gpui-native/crates/gpui-native", features = ["components"] }
//!
//! [dev-dependencies]
//! gpui = { package = "gpui-native", path = "../gpui-native/crates/gpui-native", features = ["test-support"] }
//! ```
//!
//! # Features
//!
//! The crate re-exports the engine, the `gpui-native-core` crate, whole. Its features add the
//! crates that are built on the engine's public API alone, each as a module:
//!
//! - `components`: `gpui::components`, the Material 3 Expressive components of
//!   `gpui-native-components`.
//! - `material-symbols`: `gpui::material_symbols`, the Material Symbols of
//!   `gpui-native-material-symbols`.
//! - `test-support`: `gpui::native::TestApp`, a headless app whose batches a test reads back.
//!
//! # Other crates
//!
//! - A plugin, such as `gpui-native-webview` or `gpui-native-video`, is a crate that the app
//!   depends on beside this one, with an Android library that the app's Android build depends on,
//!   as `PLUGINS.md` describes.
//! - `gpui-native-wire` is the protocol between the engine and the Android host, with which a test
//!   reads the batches of a `TestApp`, and `gpui-native-layout` is the layout that the host runs.
//! - `gpui-native-cli` is `gpui-native new`, which makes an app, and `gpui-native-preview` draws an
//!   app's screen as an SVG on a desktop. Both are used from a checkout of gpui-native.

pub use gpui::*;
#[cfg(feature = "components")]
pub use gpui_native_components as components;
#[cfg(feature = "material-symbols")]
pub use gpui_native_material_symbols as material_symbols;
