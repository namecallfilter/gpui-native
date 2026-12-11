//! Material's expressive shapes: a morph from one to the next that a tap starts and a slider
//! scrubs, the library of all 35, and the theme's corner sizes.

use std::rc::Rc;
use std::time::Duration;

use gpui::components::{MaterialShape, Morph, Slider, TypeStyleExt};
use gpui::prelude::*;
use gpui::{AnyView, App, PathBuilder, Pixels, Task, Window, canvas, div, px};

use crate::ui::{Ui, filled};

/// How often a morph moves on as it plays, and how far each time.
const FRAME: Duration = Duration::from_millis(16);
const STEP: f32 = 0.04;

/// How many shapes the library shows to a row.
const PER_ROW: usize = 4;

pub(crate) fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| Shapes::new(MaterialShape::Circle, MaterialShape::Cookie9Sided))
		.into()
}

struct Shapes {
	from: MaterialShape,
	to: MaterialShape,
	morph: Rc<Morph>,
	/// How far the morph is from `from` to `to`, from 0 to 1.
	progress: f32,
	/// The morph that is playing.
	playing: Option<Task<()>>,
}

impl Shapes {
	fn new(from: MaterialShape, to: MaterialShape) -> Self {
		Self {
			from,
			to,
			morph: Rc::new(Morph::new(from.polygon(), to.polygon())),
			progress: 1.,
			playing: None,
		}
	}

	/// Morphs from the shape shown now to `to`.
	fn morph_to(&mut self, to: MaterialShape, cx: &mut Context<Self>) {
		let from = if self.progress < 0.5 {
			self.from
		} else {
			self.to
		};
		*self = Self {
			progress: 0.,
			..Self::new(from, to)
		};
		self.playing = Some(cx.spawn(async move |shapes, cx| {
			loop {
				cx.background_executor().timer(FRAME).await;
				let Ok(done) = shapes.update(cx, |shapes, cx| {
					shapes.progress = (shapes.progress + STEP).min(1.);
					cx.notify();
					shapes.progress >= 1.
				}) else {
					return;
				};
				if done {
					break;
				}
			}
		}));
		cx.notify();
	}

	fn morph(&self, ui: &Ui, size: Pixels) -> impl IntoElement {
		let morph = Rc::clone(&self.morph);
		let progress = self.progress;
		let color = ui.scheme.primary;
		canvas(
			|_, _, _| (),
			move |bounds, (), window, _| {
				let mut builder = PathBuilder::fill();
				morph.add_to(progress, &mut builder, bounds);
				let path = builder
					.build()
					.expect("a morph of Material's shapes has finite points");
				window.paint_path(path, color);
			},
		)
		.size(size)
	}

	fn library(&self, ui: &Ui, cx: &Context<Self>) -> impl IntoElement {
		let colors = [ui.scheme.primary, ui.scheme.secondary, ui.scheme.tertiary];
		let tile = |index: usize, shape: MaterialShape| {
			div()
				.id(("shape", index))
				.flex_1()
				.min_w_0()
				.flex()
				.flex_col()
				.items_center()
				.gap_y(px(6.))
				.py(px(8.))
				.rounded(ui.shapes.medium)
				.when(shape == self.to, |tile| {
					tile.bg(ui.scheme.secondary_container)
				})
				.on_click(cx.listener(move |shapes, _, _, cx| shapes.morph_to(shape, cx)))
				.child(filled(shape, colors[index % colors.len()]).size(px(56.)))
				.child(
					div()
						.text_color(ui.scheme.on_surface_variant)
						.type_style(ui.type_scale.label_small)
						.child(format!("{shape:?}")),
				)
		};
		let rows = MaterialShape::ALL
			.chunks(PER_ROW)
			.enumerate()
			.map(|(row, shapes)| {
				div()
					.flex()
					.gap_x(px(4.))
					.children(
						shapes
							.iter()
							.enumerate()
							.map(|(column, &shape)| tile(row * PER_ROW + column, shape)),
					)
					.children((shapes.len()..PER_ROW).map(|_| div().flex_1()))
			});
		div()
			.flex()
			.flex_col()
			.gap_y(px(4.))
			.mx(px(-12.))
			.children(rows)
	}

	fn corners(ui: &Ui) -> impl IntoElement {
		let corners = [
			("None", px(0.)),
			("Extra small", ui.shapes.extra_small),
			("Small", ui.shapes.small),
			("Medium", ui.shapes.medium),
			("Large", ui.shapes.large),
			("Extra large", ui.shapes.extra_large),
			("Extra extra large", ui.shapes.extra_extra_large),
		];
		div()
			.flex()
			.flex_wrap()
			.gap(px(12.))
			.children(corners.map(|(name, radius)| {
				div()
					.flex()
					.flex_col()
					.items_center()
					.gap_y(px(6.))
					.w(px(88.))
					.child(
						div()
							.size(px(72.))
							.rounded(radius)
							.bg(ui.scheme.secondary_container),
					)
					.child(
						div()
							.text_color(ui.scheme.on_surface_variant)
							.type_style(ui.type_scale.label_small)
							.child(format!("{name} · {:.0}", f32::from(radius))),
					)
			}))
	}
}

impl Render for Shapes {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let ui = Ui::of(window, cx);
		div()
			.flex()
			.flex_col()
			.gap_y(px(28.))
			.child(
				ui.sample(
					"Morph",
					"Tap a shape below to morph to it, or drag the slider to scrub the morph.",
					div()
						.flex()
						.flex_col()
						.items_center()
						.gap_y(px(16.))
						.child(self.morph(&ui, px(160.)))
						.child(
							div()
								.type_style(ui.type_scale.title_medium)
								.child(format!("{:?} → {:?}", self.from, self.to)),
						)
						.child(div().w_full().child(
							Slider::new("progress", "Morph", self.progress).on_change(cx.listener(
								|shapes, value: &f32, _, cx| {
									shapes.playing = None;
									shapes.progress = *value;
									cx.notify();
								},
							)),
						)),
				),
			)
			.child(ui.sample(
				"Shape library",
				"All 35 of Material's expressive shapes.",
				self.library(&ui, cx),
			))
			.child(ui.sample(
				"Corners",
				"The theme's corner sizes, in dp, which round its components.",
				Self::corners(&ui),
			))
	}
}
