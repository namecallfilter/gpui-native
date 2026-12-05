//! Each of Material's shapes, filled in the theme's primary color on a canvas 56 dp square, above
//! its name.

use gpui::prelude::*;
use gpui::{AnyView, App, PathBuilder, ReadGlobal, Window, canvas, div, px};
use gpui_native_components::{MaterialShape, Theme, TypeStyleExt};

use crate::Section;

pub(crate) const SECTION: Section = Section {
	name: "Shapes",
	view,
};

/// The side of each shape's canvas, in dp.
const SIDE: f32 = 56.;

fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| Shapes).into()
}

struct Shapes;

impl Render for Shapes {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let theme = Theme::global(cx);
		let color = theme.colors.scheme(window).primary;
		let cells = MaterialShape::ALL.map(|shape| {
			let polygon = shape.polygon();
			let drawing = canvas(
				|_, _, _| (),
				move |bounds, (), window, _| {
					let mut builder = PathBuilder::fill();
					polygon.add_to(&mut builder, bounds);
					let path = builder
						.build()
						.expect("Material's shapes have finite points");
					window.paint_path(path, color);
				},
			);
			div()
				.flex()
				.flex_col()
				.items_center()
				.w(px(88.))
				.child(drawing.size(px(SIDE)))
				.child(
					div()
						.w_full()
						.text_center()
						.type_style(theme.typography.label_small)
						.child(format!("{shape:?}")),
				)
		});
		div().flex().flex_wrap().gap(px(8.)).children(cells)
	}
}
