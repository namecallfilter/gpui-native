//! A Material 3 messaging app. The inbox lists the conversations, the latest first, and a search
//! narrows them down. A conversation's thread shows its messages in a list that starts at the
//! latest, under a header for each day, in bubbles grouped by author, with photos and an animated
//! sticker. The composer under it grows with its lines, highlights mentions of the conversation's
//! people and suggests them, attaches photos from the photo picker and sends with a haptic tick,
//! after which someone answers. A long press on a message opens a sheet that reacts to it, copies
//! it or shares it. The bell in the inbox has someone message the user a moment later, with a
//! notification whose tap opens their conversation.

mod composer;
mod conversation;
mod inbox;
mod mention;
mod notification;
mod people;
mod sample;
mod sent;
mod thread;

use gpui::components::{Navigator, Route, Theme};
use gpui::material_symbols::MaterialSymbols;
use gpui::native::{SystemBarIcons, WindowExt};
use gpui::prelude::*;
use gpui::{
	AnyView, App, Application, Entity, ReadGlobal, Result, Subscription, Task, Window,
	WindowAppearance, WindowHandle, WindowOptions, div,
};

use crate::conversation::Conversation;
use crate::inbox::Inbox;
use crate::thread::Thread;

fn main() {
	Application::new().with_assets(MaterialSymbols).run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// A screen of the app.
#[derive(Debug, Clone, PartialEq)]
pub enum Screen {
	Inbox,
	Thread(Entity<Conversation>),
}

impl Route for Screen {
	fn parent(&self) -> Option<Self> {
		match self {
			Self::Inbox => None,
			Self::Thread(_) => Some(Self::Inbox),
		}
	}
}

/// The app's window: the inbox, and the thread opened over it.
pub struct Chat {
	navigator: Entity<Navigator<Screen>>,
	_links: Task<Result<()>>,
	_appearance: Subscription,
}

impl Chat {
	fn new(window: &mut Window, cx: &mut Context<Self>) -> Self {
		let conversations = sample::conversations(cx);
		let screens = conversations.clone();
		let navigator = cx.new(|cx| {
			Navigator::new(
				Screen::Inbox,
				move |screen, cx| view(screen, &screens, cx),
				cx,
			)
		});
		Self {
			_links: notification::follow_links(navigator.downgrade(), &conversations, cx),
			navigator,
			_appearance: cx.observe_window_appearance(window, |_, window, _| {
				follow_appearance(window);
			}),
		}
	}
}

impl Render for Chat {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let scheme = Theme::global(cx).colors.scheme(window);
		div()
			.size_full()
			.bg(scheme.surface)
			.child(self.navigator.clone())
	}
}

/// The view of `screen`, which pushes onto the stack of `cx`'s navigator.
fn view(
	screen: &Screen, conversations: &[Entity<Conversation>], cx: &mut Context<Navigator<Screen>>,
) -> AnyView {
	let navigator = cx.weak_entity();
	match screen {
		Screen::Inbox => cx
			.new(|cx| Inbox::new(conversations.to_vec(), navigator, cx))
			.into(),
		Screen::Thread(conversation) => cx
			.new(|cx| Thread::new(conversation.clone(), navigator, cx))
			.into(),
	}
}

/// Gives the system bars the icons that show on the app's surface, which is light or dark as the
/// system's mode is.
fn follow_appearance(window: &mut Window) {
	let icons = match window.appearance() {
		WindowAppearance::Light | WindowAppearance::VibrantLight => SystemBarIcons::Dark,
		WindowAppearance::Dark | WindowAppearance::VibrantDark => SystemBarIcons::Light,
	};
	window.set_status_bar_icons(icons);
	window.set_navigation_bar_icons(icons);
}

/// Gives the app Material's theme with the system's colors, creates the channel of its
/// notifications, and opens its window on the inbox.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Chat>> {
	Theme::set(Theme::default(), cx);
	notification::create_channel(cx);
	cx.open_window(WindowOptions::default(), |window, cx| {
		follow_appearance(window);
		cx.new(|cx| Chat::new(window, cx))
	})
}
