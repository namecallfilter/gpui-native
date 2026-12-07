//! An element tells the host which frame it tracks, and another which of its props take their
//! lengths from that frame and how.

mod batches;

use batches::batches;
use gpui::native::{FrameElement, FrameHandle, TestApp};
use gpui::prelude::*;
use gpui::{AnyElement, Window, WindowOptions, div, px};

/// Two tabs that track `first` and `second`, then the element that `indicator` makes.
struct Tabs {
	first: FrameHandle,
	second: FrameHandle,
	indicator: fn(&Tabs) -> AnyElement,
}

impl Render for Tabs {
	fn render(&mut self, _window: &mut Window, _cx: &mut Context<Self>) -> impl IntoElement {
		div()
			.child(div().track_frame(&self.first))
			.child(div().track_frame(&self.second))
			.child((self.indicator)(self))
	}
}

/// What the host is sent for the first render of [`Tabs`].
fn sent(indicator: fn(&Tabs) -> AnyElement) -> Vec<String> {
	let mut app = TestApp::new();
	app.update(|cx| {
		let tabs = cx.new(|cx| Tabs {
			first: FrameHandle::new(cx),
			second: FrameHandle::new(cx),
			indicator,
		});
		cx.open_window(WindowOptions::default(), |_, _| tabs)
			.expect("the app has no window yet");
	});
	batches(&mut app).concat()
}

#[test]
fn each_handle_names_its_own_frame_and_each_length_is_its_prop_quantity_scale_and_offset() {
	let sent = sent(|tabs| {
		div()
			.translate_x_frame(tabs.first.left())
			.border_gap_length_frame((tabs.second.width() + px(4.)).times(0.5))
			.into_any_element()
	});
	for tracked in [
		"SetProps { node: NodeId(1), props: [Set(TrackedFrame(Some(FrameId(0))))] }",
		"SetProps { node: NodeId(2), props: [Set(TrackedFrame(Some(FrameId(1))))] }",
		"SetProps { node: NodeId(3), props: [Set(FrameLengths([FrameLength { prop: TranslateX, \
		 frame: FrameId(0), quantity: Left, scale: 1.0, offset: 0.0 }, FrameLength { prop: \
		 BorderGapLength, frame: FrameId(1), quantity: Width, scale: 0.5, offset: 2.0 }]))] }",
	] {
		assert!(
			sent.iter().any(|line| line == tracked),
			"{tracked} in {sent:#?}"
		);
	}
}

#[test]
fn a_later_length_for_a_prop_replaces_the_earlier_one() {
	let sent = sent(|tabs| {
		div()
			.w_frame(tabs.first.width())
			.w_frame(tabs.second.left())
			.into_any_element()
	});
	let followed = "SetProps { node: NodeId(3), props: [Set(FrameLengths([FrameLength { prop: \
	                Width, frame: FrameId(1), quantity: Left, scale: 1.0, offset: 0.0 }]))] }";
	assert!(
		sent.iter().any(|line| line == followed),
		"{followed} in {sent:#?}"
	);
}
