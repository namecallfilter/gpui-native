//! The gpui-native app of the benchmarks in `benchmarks/`: a greeting, a news feed and a chat, which
//! the Jetpack Compose app in `benchmarks/compose` draws the same way, for
//! `benchmarks/macrobenchmark` to measure both.
//!
//! The link `bench://news` opens the feed, `bench://chat` the chat, and any other intent, such as
//! the launcher's, the greeting. Each Activity that shows the app is reported fully drawn, for the
//! time to full display, once its screen shows all of its content.

mod avatar;
mod chat;
mod content;
mod hello;
mod news;
mod picture;
#[cfg(test)]
mod tests;

use gpui::components::{ColorScheme, Colors, Theme};
use gpui::material_symbols::MaterialSymbols;
use gpui::native::{AppExt, HostMethod, Intents, SystemBarIcons, WindowExt};
use gpui::prelude::*;
use gpui::{
	AnyView, App, Application, Entity, Result, Subscription, Task, WeakEntity, Window,
	WindowAppearance, WindowOptions,
};
use serde::Serialize;

use crate::chat::Chat;
use crate::hello::Hello;
use crate::news::News;

fn main() {
	Application::new()
		.with_assets(MaterialSymbols)
		.run(follow_intents);
}

gpui::native::android_entry!(main);

/// A screen of the app.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Screen {
	Hello,
	News,
	Chat,
}

impl Screen {
	/// The screen that `link` opens: `bench://news` the feed, `bench://chat` the chat, and any other
	/// link, or none, the greeting.
	fn of_link(link: Option<&str>) -> Self {
		match link {
			Some("bench://news") => Self::News,
			Some("bench://chat") => Self::Chat,
			_ => Self::Hello,
		}
	}
}

/// The view of a screen.
enum Shown {
	Hello(Entity<Hello>),
	News {
		news: Entity<News>,
		_loaded: Subscription,
	},
	Chat(Entity<Chat>),
}

/// The app's window, which shows one screen.
struct Bench {
	screen: Screen,
	shown: Shown,
	/// Whether the Activity that shows the app waits to hear that its screen is fully drawn.
	reporting: bool,
	_appearance: Subscription,
}

impl Bench {
	fn new(screen: Screen, window: &mut Window, cx: &mut Context<Self>) -> Self {
		follow_appearance(window);
		let mut bench = Self {
			screen,
			shown: Self::make(screen, cx),
			reporting: true,
			_appearance: cx.observe_window_appearance(window, |_, window, _| {
				follow_appearance(window);
			}),
		};
		bench.report_if_drawn(cx);
		bench
	}

	fn make(screen: Screen, cx: &mut Context<Self>) -> Shown {
		match screen {
			Screen::Hello => Shown::Hello(cx.new(|_| Hello::default())),
			Screen::News => {
				let news = cx.new(News::new);
				let loaded = cx.observe(&news, |bench, _, cx| bench.report_if_drawn(cx));
				Shown::News {
					news,
					_loaded: loaded,
				}
			}
			Screen::Chat => Shown::Chat(cx.new(Chat::new)),
		}
	}

	/// Shows `screen` in a new Activity, in place of the screen shown unless it is that one.
	fn show(&mut self, screen: Screen, cx: &mut Context<Self>) {
		if screen != self.screen {
			self.screen = screen;
			self.shown = Self::make(screen, cx);
			cx.notify();
		}
		self.reporting = true;
		self.report_if_drawn(cx);
	}

	/// Tells the Activity that shows the app that its screen is fully drawn, once it shows all of
	/// its content: the feed's stories have loaded.
	fn report_if_drawn(&mut self, cx: &mut Context<Self>) {
		let drawn = match &self.shown {
			Shown::Hello(_) | Shown::Chat(_) => true,
			Shown::News { news, .. } => news.read(cx).has_loaded(),
		};
		if !(self.reporting && drawn) {
			return;
		}
		self.reporting = false;
		// A task of its own, so that the host hears of it after the batch that draws the content.
		let report = cx.call_host(&ReportFullyDrawn);
		cx.foreground_executor()
			.spawn(report)
			.detach_and_log_err(cx);
	}
}

impl Render for Bench {
	fn render(&mut self, _: &mut Window, _: &mut Context<Self>) -> impl IntoElement {
		let view: AnyView = match &self.shown {
			Shown::Hello(hello) => hello.clone().into(),
			Shown::News { news, .. } => news.clone().into(),
			Shown::Chat(chat) => chat.clone().into(),
		};
		view
	}
}

/// Has the Activity that shows the app report itself fully drawn with the next frame, which
/// `benchmarks/gpui/app` registers.
#[derive(Debug, Serialize)]
struct ReportFullyDrawn;

impl HostMethod for ReportFullyDrawn {
	type Output = ();

	const NAME: &'static str = "bench.report_fully_drawn";
}

/// Opens the window on the screen of the intent that started the app, and shows the screen of
/// each intent after it, which a new Activity is started with.
fn follow_intents(cx: &mut App) {
	let mut intents = cx.open_host_stream(&Intents);
	let follow: Task<Result<()>> = cx.spawn(async move |cx| {
		let mut bench: Option<WeakEntity<Bench>> = None;
		while let Some(intent) = intents.next().await {
			let screen = Screen::of_link(intent?.data.as_deref());
			match &bench {
				Some(bench) => bench.update(cx, |bench, cx| bench.show(screen, cx))?,
				None => bench = Some(cx.update(|cx| open(screen, cx))??.downgrade()),
			}
		}
		Ok(())
	});
	follow.detach_and_log_err(cx);
}

/// Gives the system bars the icons that show on the screens' surface, which is light or dark as
/// the system's mode is.
fn follow_appearance(window: &mut Window) {
	let icons = match window.appearance() {
		WindowAppearance::Light | WindowAppearance::VibrantLight => SystemBarIcons::Dark,
		WindowAppearance::Dark | WindowAppearance::VibrantDark => SystemBarIcons::Light,
	};
	window.set_status_bar_icons(icons);
	window.set_navigation_bar_icons(icons);
}

/// Gives the app Material's expressive theme in Material's baseline colors, and opens its window
/// on `screen`. The colors are not the system's, which the components derive as Compose does only
/// on Android 12 and 13, so that both apps draw the same colors on every version.
///
/// # Errors
///
/// Returns an error if the app already has a window.
fn open(screen: Screen, cx: &mut App) -> Result<Entity<Bench>> {
	let colors = Colors::custom(ColorScheme::expressive_light(), ColorScheme::dark());
	Theme::set(
		Theme {
			colors,
			..Theme::default()
		},
		cx,
	);
	let mut opened = None;
	cx.open_window(WindowOptions::default(), |window, cx| {
		let bench = cx.new(|cx| Bench::new(screen, window, cx));
		opened = Some(bench.clone());
		bench
	})?;
	Ok(opened.expect("a window that opened was given its root"))
}
