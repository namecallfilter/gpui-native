//! A filled text field's label rests in the middle of a single-line field's container and half a
//! minimized line below a multi-line one's top padding, between its icons, and floats up to the
//! minimized line. A disabled field is drawn disabled even when it is in error.

use std::collections::HashMap;

use gpui::native::{Environment, NodeId, TestApp, TextInputState};
use gpui::prelude::*;
use gpui::{Entity, div};
use gpui_native_components::TextField;
use gpui_native_wire::{Batch, DefiniteLength, Length, Prop, Rgba};

use crate::support;

/// `on_surface` at 38%.
const DISABLED: Rgba = Rgba(0x1d1b_2061);

/// What a text field labelled "Name" sends the host when it is first shown at a font scale of
/// 0.75, which makes its content shorter than its least height, with `text` in it, after `field`
/// changes it.
fn shown(text: &'static str, field: impl Fn(TextField) -> TextField + 'static) -> Vec<u8> {
	let mut app = TestApp::new();
	app.environment_changed(Environment {
		font_scale: 0.75,
		..Environment::default()
	});
	let state: Entity<TextInputState> = app.update(|cx| {
		cx.new(|cx| {
			let mut state = TextInputState::new(cx);
			state.set_text(text, cx);
			state
		})
	});
	support::open(&mut app, move || {
		field(TextField::filled("name", &state).label("Name")).into_any_element()
	});
	support::batch(&mut app)
}

/// The props of the node in `bytes` that holds the text node that shows `text`.
fn holding<'bytes>(bytes: &'bytes [u8], text: &str) -> Vec<Prop<'bytes>> {
	let mut nodes = support::props(bytes);
	let shown = *nodes
		.iter()
		.find(|(_, props)| props.contains(&Prop::Text(text)))
		.unwrap_or_else(|| panic!("no node shows {text}"))
		.0;
	let batch = Batch::parse(bytes).expect("the engine writes well-formed batches");
	let children: HashMap<NodeId, Vec<NodeId>> = support::children(batch.ops());
	let (parent, _) = children
		.iter()
		.find(|(_, children)| children.contains(&shown))
		.unwrap_or_else(|| panic!("no node holds {text}"));
	nodes
		.remove(parent)
		.unwrap_or_else(|| panic!("the node that holds {text} is set no props"))
}

#[test]
fn the_label_rests_where_compose_lays_it_out_between_the_icons_and_floats_to_the_minimized_line() {
	// At a font scale of 0.75, a line of body large is 18 dp and one of body small 12 dp, so the
	// minimized label's middle is 8 + 6 dp below the top. A single-line field's container is
	// 56 dp, its least height, and a multi-line one's label rests 8 + 6 dp below its top.
	for (single_line, rest) in [(true, 19.), (false, 14.)] {
		let icons = move |field: TextField| {
			field
				.when(single_line, TextField::single_line)
				.leading_icon(div())
				.trailing_icon(div())
		};
		let bytes = shown("", icons);
		let label = holding(&bytes, "Name");
		for prop in [
			Prop::InsetTop(Length::Dp(rest)),
			Prop::InsetLeft(Length::Dp(52.)),
			Prop::InsetRight(Length::Dp(52.)),
		] {
			assert!(
				label.contains(&prop),
				"single line {single_line}: {prop:?} is not in {label:?}"
			);
		}
		let bytes = shown("Ada", icons);
		let label = holding(&bytes, "Name");
		let rise = rest + 9. - 14.;
		assert!(
			label.contains(&Prop::TranslateY(DefiniteLength::Dp(-rise))),
			"single line {single_line}: the label rises {rise} dp: {label:?}"
		);
	}
}

#[test]
fn a_disabled_field_in_error_is_drawn_disabled() {
	let bytes = shown("", |field| {
		field
			.supporting_text("Letters and digits only")
			.error(true)
			.disabled(true)
	});
	let nodes = support::props(&bytes);
	for text in ["Name", "Letters and digits only"] {
		let props = nodes
			.values()
			.find(|props| props.contains(&Prop::Text(text)))
			.unwrap_or_else(|| panic!("no node shows {text}"));
		assert!(
			props.contains(&Prop::TextColor(DISABLED)),
			"{text} is on surface at 38%: {props:?}"
		);
	}
	assert!(
		nodes
			.values()
			.any(|props| props.contains(&Prop::Background(DISABLED))),
		"the indicator is on surface at 38%: {nodes:?}"
	);
}
