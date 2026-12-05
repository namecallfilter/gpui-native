//! Material 3 Expressive components for gpui-native apps, which take their style from the app's
//! [`Theme`].

mod color;
mod motion;
mod shape;
mod theme;
mod typography;

pub use color::ColorScheme;
pub use motion::MotionScheme;
pub use shape::Shapes;
pub use theme::{Colors, Theme};
pub use typography::{TypeStyle, TypeStyleExt, Typography};
