//! A tab pager of an inbox, the messages archived from it and a page about them. A swipe from start
//! to end archives a message of the inbox, and one from end to start deletes it, over a background
//! that says which. A line above the pager counts the messages, and a button puts them all back in
//! the inbox and the pager on its first page.

use gpui::native::{Bound, DrivenElement, SafeAreaElement};
use gpui::prelude::*;
use gpui::{
	App, Application, Div, Entity, ReadGlobal, Result, SharedString, Stateful, Window,
	WindowHandle, WindowOptions, div, px,
};
use gpui_native_components::{
	Button, ListItem, PagerState, SwipeToDismissBox, SwipeToDismissBoxState,
	SwipeToDismissBoxValue, Tab, TabPager, Theme, TypeStyleExt,
};

/// How many messages the inbox has at first.
pub const MESSAGES: usize = 8;

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// The app's one screen.
#[derive(Debug)]
pub struct Mailbox {
	pager: Entity<PagerState>,
	/// The messages in the inbox, by number, each with the state of its row.
	inbox: Vec<(usize, Entity<SwipeToDismissBoxState>)>,
	/// The numbers of the archived messages, the last archived last.
	archived: Vec<usize>,
}

impl Mailbox {
	fn new(cx: &mut Context<Self>) -> Self {
		let mut mailbox = Self {
			pager: cx.new(|cx| PagerState::new(0, cx)),
			inbox: Vec::new(),
			archived: Vec::new(),
		};
		mailbox.reset(cx);
		mailbox
	}

	/// Puts every message back in the inbox, and the pager on its first page.
	fn reset(&mut self, cx: &mut Context<Self>) {
		self.inbox = (1..=MESSAGES)
			.map(|message| {
				let row =
					cx.new(|cx| SwipeToDismissBoxState::new(SwipeToDismissBoxValue::Settled, cx));
				(message, row)
			})
			.collect();
		self.archived.clear();
		self.pager
			.update(cx, |pager, cx| pager.scroll_to_page(0, cx));
		cx.notify();
	}

	/// Takes `message` out of the inbox, and archives it if it was swiped from start to end.
	fn dismissed(
		&mut self, message: usize, direction: SwipeToDismissBoxValue, cx: &mut Context<Self>,
	) {
		self.inbox.retain(|(kept, _)| *kept != message);
		if direction == SwipeToDismissBoxValue::StartToEnd {
			self.archived.push(message);
		}
		cx.notify();
	}
}

impl Render for Mailbox {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let theme = Theme::global(cx);
		let scheme = theme.colors.scheme(window);
		let typography = &theme.typography;
		let rows = self
			.inbox
			.iter()
			.map(|(message, state)| row(*message, state, window, cx));
		let archived = self
			.archived
			.iter()
			.map(|message| ListItem::new(("archived", *message), format!("Message {message}")));
		let reset = Button::text("reset", "Reset")
			.on_click(cx.listener(|mailbox, _, _, cx| mailbox.reset(cx)));
		div()
			.flex()
			.flex_col()
			.size_full()
			.safe_area_padding()
			.bg(scheme.surface)
			.text_color(scheme.on_surface)
			.type_style(typography.body_large)
			.child(
				div()
					.flex()
					.items_center()
					.justify_between()
					.px(px(16.))
					.child(format!(
						"{} in the inbox, {} archived",
						self.inbox.len(),
						self.archived.len()
					))
					.child(reset),
			)
			.child(
				TabPager::primary("pager", &self.pager)
					.flex_1()
					.min_h(px(0.))
					.tabs([
						Tab::new("inbox", "Inbox"),
						Tab::new("archived", "Archived"),
						Tab::new("about", "About"),
					])
					.child(page("inbox-page").children(rows))
					.child(
						page("archived-page")
							.children(archived)
							.when(self.archived.is_empty(), |page| {
								page.p(px(16.)).child("Nothing is archived.")
							}),
					)
					.child(page("about-page").p(px(16.)).child(SharedString::from(
						"Swipe along the pages, or click a tab, to go through them.",
					))),
			)
	}
}

/// The row of `message`, which a swipe dismisses.
fn row(
	message: usize, state: &Entity<SwipeToDismissBoxState>, window: &Window, cx: &Context<Mailbox>,
) -> SwipeToDismissBox {
	let scheme = Theme::global(cx).colors.scheme(window);
	let offset = state.read(cx).offset();
	// Each side's background shows only while the row is moved off that side.
	let archive = div()
		.absolute()
		.inset_0()
		.flex()
		.items_center()
		.px(px(16.))
		.bg(scheme.secondary_container)
		.text_color(scheme.on_secondary_container)
		.bind(offset, Bound::opacity([(0., 0.), (0.01, 1.)]))
		.child("Archive");
	let delete = div()
		.absolute()
		.inset_0()
		.flex()
		.items_center()
		.justify_end()
		.px(px(16.))
		.bg(scheme.error_container)
		.text_color(scheme.on_error_container)
		.bind(offset, Bound::opacity([(-0.01, 1.), (0., 0.)]))
		.child("Delete");
	SwipeToDismissBox::new(("message", message), state)
		.background_content(div().relative().flex_1().child(archive).child(delete))
		.on_dismiss(cx.listener(move |mailbox, direction, _, cx| {
			mailbox.dismissed(message, *direction, cx);
		}))
		.child(
			ListItem::new(("item", message), format!("Message {message}"))
				.supporting("Swipe right to archive, left to delete"),
		)
}

/// A page that scrolls up and down, as tall as the pager.
fn page(id: &'static str) -> Stateful<Div> {
	div().id(id).size_full().overflow_y_scroll()
}

/// Opens the app's window.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Mailbox>> {
	Theme::set(Theme::default(), cx);
	cx.open_window(WindowOptions::default(), |_, cx| cx.new(Mailbox::new))
}
