//! A gpui-native app for a tablet with a keyboard: a mail whose buttons are drawn first and come
//! last as Tab goes through it, with a button for help that no key moves focus to, a list of its
//! files, and drafts that scroll, the second of which is locked and is passed over too. Two more
//! buttons move focus as the app does, to the next stop and to the one before. What a keyboard
//! focuses lightens.

use gpui::native::SafeAreaElement;
use gpui::prelude::*;
use gpui::{
	App, Application, Div, Result, Stateful, Window, WindowHandle, WindowOptions, div, px, rgb,
	uniform_list, white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

const FILES: [&str; 2] = ["File 1", "File 2"];
const DRAFTS: [&str; 5] = ["Draft 1", "Draft 2", "Draft 3", "Draft 4", "Draft 5"];
const LOCKED_DRAFT: usize = 1;

/// The app's one screen.
#[derive(Debug)]
pub struct Mail;

impl Render for Mail {
	fn render(&mut self, _: &mut Window, _: &mut Context<Self>) -> impl IntoElement {
		let buttons = row()
			.tab_group()
			.tab_index(1)
			.tab_stop(false)
			.child(item("Send").tab_index(0))
			.child(item("Discard").tab_index(0))
			.child(item("Help").on_click(|_, _, _| {}).tab_stop(false));
		let fields = row()
			.child(item("To").tab_index(0))
			.child(item("Subject").tab_index(0));
		let files = uniform_list("files", FILES.len(), |range, _, _| {
			let file = |name: &&'static str| row().child(item(name).tab_index(0));
			FILES[range].iter().map(file).collect()
		});
		let drafts = DRAFTS.iter().enumerate().map(|(at, name)| {
			let draft = item(name).tab_index(0);
			draft.when(at == LOCKED_DRAFT, |draft| draft.tab_stop(false))
		});
		let drafts = div()
			.id("drafts")
			.flex()
			.flex_col()
			.items_start()
			.gap_2()
			.h(px(160.))
			.overflow_y_scroll()
			.children(drafts);
		let moves = row()
			.child(
				item("Next stop")
					.tab_stop(false)
					.on_click(|_, window, _| window.focus_next()),
			)
			.child(
				item("Previous stop")
					.tab_stop(false)
					.on_click(|_, window, _| window.focus_prev()),
			);
		div()
			.flex()
			.flex_col()
			.gap_4()
			.size_full()
			.safe_area_padding()
			.p_4()
			.bg(rgb(0x1e_1f22))
			.text_color(white())
			.child(buttons)
			.child(fields)
			.child(files.flex_none().h(px(112.)))
			.child(drafts)
			.child(moves)
	}
}

fn row() -> Div {
	div().flex().gap_2()
}

fn item(label: &'static str) -> Stateful<Div> {
	div()
		.id(label)
		.flex_none()
		.p_3()
		.bg(rgb(0x3b_3d44))
		.focus_visible(|style| style.bg(rgb(0x6d_6f78)))
		.child(label)
}

/// Opens the app's window, with nothing focused.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Mail>> {
	cx.open_window(WindowOptions::default(), |_, cx| cx.new(|_| Mail))
}
