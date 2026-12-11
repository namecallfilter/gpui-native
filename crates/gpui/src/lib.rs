//! GPUI's API shape for Android, rendered with real Android views.
//!
//! The value types (geometry, colors, styles and the [`Styled`] helper methods) and parts of the
//! entity and element API are adapted from GPUI; `UPSTREAM.md` at the repository root lists each
//! file and what was changed. What GPUI does not have is in [`native`].
//!
//! This is the engine of gpui-native. An app takes it through the `gpui-native` crate, which
//! re-exports it whole and adds, with features, the crates that are built on it.

extern crate self as gpui;

mod action;
mod app;
mod application;
mod arc_cow;
mod asset_cache;
mod assets;
mod color;
mod deferred;
mod element;
mod element_id;
mod elements;
mod event_targets;
mod executor;
mod focus;
mod geometry;
mod global;
mod image_location;
mod interactive;
mod key_dispatch;
mod keymap;
mod listeners;
pub mod native;
mod node_props;
mod path_builder;
mod platform;
pub mod prelude;
mod scene;
mod shared_string;
mod shared_uri;
mod style;
mod styled;
mod subscription;
mod svg_renderer;
mod tab_order;
mod text_system;
mod tree;
pub mod util;
mod view;
mod window;

/// What the macros name in the code that they write in other crates.
#[doc(hidden)]
pub mod private {
	pub use anyhow;
	pub use inventory;
	pub use schemars;
	pub use serde_json;
}

pub use action::*;
pub use anyhow::Result;
pub use app::*;
pub use application::Application;
pub use arc_cow::ArcCow;
pub use asset_cache::Resource;
pub use assets::{AssetSource, ImageId, RenderImage};
pub use color::*;
pub use element::*;
pub use element_id::ElementId;
pub use elements::*;
pub use executor::{BackgroundExecutor, ForegroundExecutor, Task};
pub use focus::{FocusHandle, WeakFocusHandle};
pub use geometry::*;
pub use global::*;
pub use gpui_macros::{IntoElement, Render};
pub use interactive::*;
pub use keymap::{ContextEntry, KeyBinding, KeyBindingContextPredicate, KeyContext};
pub use path_builder::*;
pub use platform::*;
pub use refineable::*;
pub use scene::*;
pub use shared_string::*;
pub use shared_uri::SharedUri;
pub use style::*;
pub use styled::*;
pub use subscription::Subscription;
pub use text_system::*;
pub use view::AnyView;
pub use window::*;
