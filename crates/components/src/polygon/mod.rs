//! Polygons with rounded corners, and Material's shapes, ported from the `graphics-shapes` library
//! of Android Jetpack and from Compose Material 3.

mod corner;
mod cubic;
mod feature;
mod material_shapes;
mod point;
mod rounded_polygon;
#[cfg(test)]
mod tests;

pub use corner::CornerRounding;
pub use material_shapes::MaterialShape;
pub use rounded_polygon::{RoundedPolygon, Rounding};
