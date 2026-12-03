//! GPUI's API shape for Android, rendered with real Android views.
//!
//! The value types (geometry, colors, styles and the [`Styled`] helper methods) are adapted from
//! GPUI; `UPSTREAM.md` at the repository root lists each file and what was changed.

extern crate self as gpui;

mod arc_cow;
mod color;
mod geometry;
mod platform;
pub mod prelude;
mod scene;
mod shared_string;
mod style;
mod styled;
mod text_system;
mod util;

pub use arc_cow::ArcCow;
pub use color::*;
pub use geometry::*;
pub use platform::*;
pub use refineable::*;
pub use scene::*;
pub use shared_string::*;
pub use style::*;
pub use styled::*;
pub use text_system::*;
