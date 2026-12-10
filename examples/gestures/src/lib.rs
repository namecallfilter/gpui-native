//! Cards in a page that scrolls, under a line that names each gesture made on them, in order, which
//! a click on it clears.
//! "Photo" is opened by a click, liked by a double tap and held by a long press. The line
//! says where the finger was, in dp, for the last two, and what made a long press. "Note" is opened by a click and takes neither of the others.

use gpui::native::{
	AccessibleElement, DoubleTapEvent, GestureElement, LongPressEvent, SafeAreaElement,
};
use gpui::prelude::*;
use gpui::{
	App, Application, Div, Pixels, Point, Result, SharedString, Stateful, Window, WindowHandle,
	WindowOptions, div, px, rgb, white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// The app's one screen.
#[derive(Debug, Default)]
pub struct Gestures {
	/// What each gesture did, the first first.
	made: Vec<SharedString>,
}

impl Gestures {
	/// A listener that shows that a gesture did `what`.
	fn show<E: 'static>(
		what: &'static str, cx: &Context<Self>,
	) -> impl Fn(&E, &mut Window, &mut App) + 'static {
		cx.listener(move |gestures, _: &E, _, cx| {
			gestures.made.push(what.into());
			cx.notify();
		})
	}

	fn photo(cx: &Context<Self>) -> Stateful<Div> {
		let like = cx.listener(|gestures: &mut Self, event: &DoubleTapEvent, _, cx| {
			let liked = format!("Photo liked{}", at(event.position));
			gestures.made.push(liked.into());
			cx.notify();
		});
		let hold = cx.listener(|gestures: &mut Self, event: &LongPressEvent, _, cx| {
			let at = event.position.map_or_default(at);
			let held = format!("Photo held by {:?}{at}", event.source);
			gestures.made.push(held.into());
			cx.notify();
		});
		card("Photo")
			.on_click(Self::show("Photo opened", cx))
			.on_double_tap(like)
			.on_long_press(hold)
	}
}

/// What the line says of where a gesture was.
fn at(position: Point<Pixels>) -> String {
	format!(
		" at {:.0} {:.0}",
		f32::from(position.x),
		f32::from(position.y)
	)
}

/// A card that shows `name`.
fn card(name: &'static str) -> Stateful<Div> {
	div()
		.id(name)
		.flex_none()
		.h(px(160.))
		.p_4()
		.bg(rgb(0xe0_e0e0))
		.accessibility(|a| a.label(name))
		.child(name)
}

impl Render for Gestures {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let made = if self.made.is_empty() {
			"No gesture yet".into()
		} else {
			self.made.join(", ")
		};
		let clear = cx.listener(|gestures: &mut Self, _, _, cx| {
			gestures.made.clear();
			cx.notify();
		});
		div()
			.flex()
			.flex_col()
			.size_full()
			.safe_area_padding()
			.bg(white())
			.child(div().id("made").p_4().on_click(clear).child(made))
			.child(
				div()
					.id("page")
					.flex()
					.flex_col()
					.flex_1()
					.gap_4()
					.p_4()
					.overflow_y_scroll()
					.child(Self::photo(cx))
					.child(card("Note").on_click(Self::show("Note opened", cx)))
					.child(div().flex_none().h(px(800.))),
			)
	}
}

/// Opens the app's window, with no gesture made.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Gestures>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|_| Gestures::default())
	})
}
