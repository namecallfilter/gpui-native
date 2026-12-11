//! A gpui-native app of three tabs, the inbox, the contacts and the notes, each with a stack of
//! screens of its own that stays as it is while another tab is shown. A message in the inbox opens a
//! reply, whose text the message shows once it is sent. Links of the scheme `gpui-navigation` open a
//! message, a reply or a contact in its tab, with the screens under it that back goes down through.
//! The app keeps the selected tab and the stack of each tab for the process that Android starts
//! again after it killed this one, and puts them back there.

use anyhow::ensure;
use gpui::native::{
	AppExt, Intents, RestoredState, SafeAreaElement, SaveState, TextInputState, text_input,
};
use gpui::prelude::*;
use gpui::{
	AnyView, App, Application, Entity, Result, Subscription, Task, WeakEntity, Window,
	WindowHandle, WindowOptions, black, div, px, rgb, white,
};
use gpui_native_components::{
	Button, LinkParams, Links, Navigator, Route, Tab, TabNavigator, TabRow, Theme,
};
use serde::{Deserialize, Serialize};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// How many messages the inbox lists, more than fit on the screen.
const MESSAGES: u32 = 40;
/// How many contacts the contacts tab lists.
const CONTACTS: u32 = 5;

const FIELD: u32 = 0xdd_e4ee;

/// A screen of the app.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum Page {
	Inbox,
	Message(u32),
	/// The reply to a message, which returns its text to the message once it is sent.
	Reply(u32),
	Contacts,
	Contact(u32),
	Notes,
}

impl Page {
	/// What the screen shows at its top.
	fn title(self) -> String {
		match self {
			Self::Inbox => "Messages".to_owned(),
			Self::Message(id) => format!("Message {id}"),
			Self::Reply(id) => format!("Reply to message {id}"),
			Self::Contacts => "People".to_owned(),
			Self::Contact(id) => format!("Contact {id}"),
			Self::Notes => "Your notes".to_owned(),
		}
	}
}

impl Route for Page {
	fn parent(&self) -> Option<Self> {
		match *self {
			Self::Inbox | Self::Contacts | Self::Notes => None,
			Self::Message(_) => Some(Self::Inbox),
			Self::Reply(id) => Some(Self::Message(id)),
			Self::Contact(_) => Some(Self::Contacts),
		}
	}
}

/// The tabs, each with its name and the route at the bottom of its stack.
const TABS: [(&str, Page); 3] = [
	("Inbox", Page::Inbox),
	("Contacts", Page::Contacts),
	("Notes", Page::Notes),
];

/// The links that open the app: `gpui-navigation://inbox`, `gpui-navigation://contacts` and
/// `gpui-navigation://notes` open a tab at its first screen, and `gpui-navigation://inbox/7`,
/// `gpui-navigation://inbox/7/reply` and `gpui-navigation://contacts/3` a message, a reply and a
/// contact.
#[must_use]
pub fn links() -> Links<Page> {
	let id = |link: &LinkParams<'_>| link.get("id")?.parse().ok();
	Links::new()
		.link("gpui-navigation://inbox", |_| Some(Page::Inbox))
		.link("gpui-navigation://contacts", |_| Some(Page::Contacts))
		.link("gpui-navigation://notes", |_| Some(Page::Notes))
		.link("gpui-navigation://inbox/{id}", move |link| {
			Some(Page::Message(id(link)?))
		})
		.link("gpui-navigation://inbox/{id}/reply", move |link| {
			Some(Page::Reply(id(link)?))
		})
		.link("gpui-navigation://contacts/{id}", move |link| {
			Some(Page::Contact(id(link)?))
		})
}

/// What the app keeps for the process that Android starts again: the selected tab, and the routes
/// of each tab's stack from the first up.
#[derive(Debug, Serialize, Deserialize)]
struct Saved {
	tab: usize,
	stacks: Vec<Vec<Page>>,
}

impl Saved {
	fn of(tabs: &TabNavigator<Page>, cx: &App) -> Self {
		let stacks = tabs.tabs().iter();
		Self {
			tab: tabs.selected(),
			stacks: stacks
				.map(|tab| tab.read(cx).routes().copied().collect())
				.collect(),
		}
	}

	/// Puts `tabs` as they were kept.
	fn restore(self, tabs: &mut TabNavigator<Page>, cx: &mut Context<TabNavigator<Page>>) {
		for (tab, stack) in tabs.tabs().iter().zip(self.stacks) {
			tab.update(cx, |navigator, cx| navigator.set_stack(stack, cx));
		}
		tabs.select(self.tab, cx);
	}
}

/// The app's window: the tabs, with a row that selects them over them.
pub struct Navigation {
	tabs: Entity<TabNavigator<Page>>,
	_saving: Subscription,
}

impl Render for Navigation {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let selected = self.tabs.read(cx).selected();
		let row = TABS.iter().enumerate().map(|(index, &(name, _))| {
			let tabs = self.tabs.clone();
			Tab::new(name, name).on_click(move |_, _, cx| {
				tabs.update(cx, |tabs, cx| tabs.select(index, cx));
			})
		});
		div()
			.flex()
			.flex_col()
			.size_full()
			.safe_area_padding()
			.bg(white())
			.text_color(black())
			.child(TabRow::primary("tabs", selected).tabs(row))
			.child(div().flex_1().child(self.tabs.clone()))
	}
}

/// Opens the app's window, with the tabs as the app kept them before Android killed its process,
/// and follows the links that open the app.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Navigation>> {
	Theme::set(Theme::default(), cx);
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|cx| {
			let roots = TABS.map(|(_, root)| root);
			let tabs = cx.new(|cx| TabNavigator::new(roots, |&page, cx| screen(page, cx), cx));
			restore(tabs.downgrade(), cx).detach_and_log_err(cx);
			follow_links(tabs.downgrade(), cx).detach_and_log_err(cx);
			Navigation {
				_saving: cx.observe(&tabs, |_, tabs, cx| save(&tabs, cx)),
				tabs,
			}
		})
	})
}

/// Keeps the selected tab and the tabs' stacks, as they change, for the process that Android
/// starts again.
fn save(tabs: &Entity<TabNavigator<Page>>, cx: &mut App) {
	let saved = Saved::of(tabs.read(cx), cx);
	let state = serde_json::to_string(&saved).expect("routes are written as JSON");
	let save = cx.call_host(&SaveState {
		state: Some(&state),
	});
	cx.foreground_executor().spawn(save).detach_and_log_err(cx);
}

/// Puts the tabs back as the app kept them before Android killed its process.
fn restore(tabs: WeakEntity<TabNavigator<Page>>, cx: &mut App) -> Task<Result<()>> {
	let restored = cx.call_host(&RestoredState);
	cx.spawn(async move |cx| {
		let Some(state) = restored.await? else {
			return Ok(());
		};
		let saved: Saved = serde_json::from_str(&state)?;
		ensure!(
			saved.tab < TABS.len()
				&& saved.stacks.len() == TABS.len()
				&& saved.stacks.iter().all(|stack| !stack.is_empty()),
			"the app kept tabs of another shape: {state}"
		);
		tabs.update(cx, |tabs, cx| saved.restore(tabs, cx))
	})
}

/// Opens the route of each link that opens the app in its tab.
fn follow_links(tabs: WeakEntity<TabNavigator<Page>>, cx: &mut App) -> Task<Result<()>> {
	let links = links();
	let mut intents = cx.open_host_stream(&Intents);
	cx.spawn(async move |cx| {
		while let Some(intent) = intents.next().await {
			if let Some(route) = intent?.data.and_then(|link| links.route(&link)) {
				tabs.update(cx, |tabs, cx| tabs.open(route, cx))?;
			}
		}
		Ok(())
	})
}

/// The view of `page`, which pushes onto the stack of `cx`'s navigator.
fn screen(page: Page, cx: &mut Context<Navigator<Page>>) -> AnyView {
	let navigator = cx.weak_entity();
	match page {
		Page::Inbox => cx
			.new(|_| List {
				page,
				rows: (1..=MESSAGES).map(Page::Message).collect(),
				navigator,
			})
			.into(),
		Page::Contacts => cx
			.new(|_| List {
				page,
				rows: (1..=CONTACTS).map(Page::Contact).collect(),
				navigator,
			})
			.into(),
		Page::Message(id) => cx
			.new(|_| Message {
				id,
				navigator,
				reply: None,
			})
			.into(),
		Page::Reply(id) => cx
			.new(|cx| Reply {
				id,
				navigator,
				text: cx.new(TextInputState::new),
			})
			.into(),
		Page::Contact(_) => cx.new(|_| Titled(page)).into(),
		Page::Notes => cx
			.new(|cx| Notes {
				note: cx.new(TextInputState::new),
			})
			.into(),
	}
}

/// A screen of `page`, with its title at its top.
fn titled(page: Page) -> gpui::Div {
	div()
		.flex()
		.flex_col()
		.size_full()
		.gap_y(px(8.))
		.p_4()
		.bg(white())
		.child(page.title())
}

/// A screen that lists the screens that it opens, more than fit on the screen in the inbox.
struct List {
	page: Page,
	rows: Vec<Page>,
	navigator: WeakEntity<Navigator<Page>>,
}

impl Render for List {
	fn render(&mut self, _window: &mut Window, _cx: &mut Context<Self>) -> impl IntoElement {
		let rows = self.rows.iter().enumerate().map(|(index, &row)| {
			let navigator = self.navigator.clone();
			div()
				.id(("row", index))
				.p_4()
				.child(format!("Open {}", row.title().to_lowercase()))
				.on_click(move |_, _, cx| {
					// Nothing opens once the navigator is gone.
					let _ = navigator.update(cx, |navigator, cx| navigator.push(row, cx));
				})
		});
		titled(self.page).child(div().id("rows").flex_1().overflow_y_scroll().children(rows))
	}
}

/// A message, which shows the reply that was sent to it last.
struct Message {
	id: u32,
	navigator: WeakEntity<Navigator<Page>>,
	reply: Option<String>,
}

impl Message {
	/// Opens a reply, and shows its text once it is sent.
	fn reply(&mut self, cx: &mut Context<Self>) {
		let reply = Page::Reply(self.id);
		let Ok(sent) = self.navigator.update(cx, |navigator, cx| {
			navigator.push_for_result::<String>(reply, cx)
		}) else {
			return;
		};
		cx.spawn(async move |message, cx| {
			if let Some(text) = sent.await {
				// A message that has left the stack shows no reply.
				let _ = message.update(cx, |message, cx| {
					message.reply = Some(text);
					cx.notify();
				});
			}
		})
		.detach();
	}
}

impl Render for Message {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let reply = self.reply.as_ref().map_or_else(
			|| "No reply yet".to_owned(),
			|reply| format!("Replied: {reply}"),
		);
		titled(Page::Message(self.id)).child(reply).child(
			Button::filled("reply", "Reply")
				.on_click(cx.listener(|message, _, _, cx| message.reply(cx))),
		)
	}
}

/// A reply to a message, which returns its text to the message once it is sent.
struct Reply {
	id: u32,
	navigator: WeakEntity<Navigator<Page>>,
	text: Entity<TextInputState>,
}

impl Render for Reply {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		titled(Page::Reply(self.id))
			.child(text_input(&self.text).hint("Reply").p_2().bg(rgb(FIELD)))
			.child(
				Button::filled("send", "Send").on_click(cx.listener(|reply, _, _, cx| {
					let text = reply.text.read(cx).text().to_string();
					// Nothing is sent once the navigator is gone.
					let _ = reply.navigator.update(cx, |navigator, cx| {
						navigator.pop_with_result(text, cx);
					});
				})),
			)
	}
}

/// A screen that shows its title alone.
struct Titled(Page);

impl Render for Titled {
	fn render(&mut self, _window: &mut Window, _cx: &mut Context<Self>) -> impl IntoElement {
		titled(self.0)
	}
}

/// A note, which keeps its text while another tab is shown.
struct Notes {
	note: Entity<TextInputState>,
}

impl Render for Notes {
	fn render(&mut self, _window: &mut Window, _cx: &mut Context<Self>) -> impl IntoElement {
		titled(Page::Notes).child(text_input(&self.note).hint("Note").p_2().bg(rgb(FIELD)))
	}
}
