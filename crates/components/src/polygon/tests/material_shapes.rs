use gpui::Size;

use crate::MaterialShape;

#[test]
fn each_shape_fills_the_unit_square_along_its_longer_side_and_is_centered_along_the_other() {
	for shape in MaterialShape::ALL {
		let bounds = shape.polygon().control_bounds();
		let Size { width, height } = bounds.size;
		let message = format!("{shape:?} is in {bounds:?}");
		assert!((width.max(height) - 1.).abs() < 1e-4, "{message}");
		assert!(
			((1. - width) / 2. - bounds.origin.x).abs() < 1e-4,
			"{message}"
		);
		assert!(
			((1. - height) / 2. - bounds.origin.y).abs() < 1e-4,
			"{message}"
		);
	}
}
