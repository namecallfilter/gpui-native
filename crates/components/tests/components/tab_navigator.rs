//! Tabs show the navigator of the selected tab and keep the others mounted, invisible. They take
//! back, which selects the first tab, while another tab is selected with one screen on its stack,
//! and a deep link selects the tab whose stack starts with the bottom of the link's stack.

use std::cell::Cell;
use std::rc::Rc;

use gpui::native::{NodeId, TestApp};
use gpui::prelude::*;
use gpui::{AnyView, Entity, Window, WindowOptions, div};
use gpui_native_components::{Navigator, Route, TabNavigator};

use crate::support;

#[derive(Debug, Clone, Copy, PartialEq)]
enum Page {
	Inbox,
	Message(u32),
	Contacts,
	Contact(u32),
	Notes,
	Settings,
}

impl Route for Page {
	fn parent(&self) -> Option<Self> {
		match self {
			Self::Inbox | Self::Contacts | Self::Notes | Self::Settings => None,
			Self::Message(_) => Some(Self::Inbox),
			Self::Contact(_) => Some(Self::Contacts),
		}
	}
}

/// A screen that shows its route.
struct Shows(Page);

impl Render for Shows {
	fn render(&mut self, _window: &mut Window, _cx: &mut Context<Self>) -> impl IntoElement {
		div().size_full().child(format!("{:?}", self.0))
	}
}

type Tabs = TabNavigator<Page>;

/// The tabs that a window shows, with the nodes of the inbox, the contacts and the notes tabs, and
/// the ops that the window sent the host as it opened.
struct Opened {
	tabs: Entity<Tabs>,
	inbox: NodeId,
	contacts: NodeId,
	notes: NodeId,
	ops: Vec<String>,
}

/// Opens a window that shows tabs of the inbox, the contacts and the notes.
fn open(app: &mut TestApp) -> Opened {
	let tabs = app.update(|cx| {
		let tabs = cx.new(|cx| {
			TabNavigator::new(
				[Page::Inbox, Page::Contacts, Page::Notes],
				|&page, cx| -> AnyView { cx.new(|_| Shows(page)).into() },
				cx,
			)
		});
		let root = tabs.clone();
		cx.open_window(WindowOptions::default(), |_, _| root)
			.expect("the app has no window yet");
		tabs
	});
	let ops = support::ops(app);
	let children = ops
		.iter()
		.find_map(|op| op.strip_prefix("SetChildren { node: NodeId(0), children: ["))
		.unwrap_or_else(|| panic!("the tabs are in the root: {ops:#?}"));
	let mounted: Vec<NodeId> = children
		.split("NodeId(")
		.filter_map(|id| id.split(')').next()?.parse().ok())
		.map(NodeId)
		.collect();
	let [inbox, contacts, notes] = mounted[..] else {
		panic!("three tabs are mounted: {ops:#?}");
	};
	Opened {
		tabs,
		inbox,
		contacts,
		notes,
		ops,
	}
}

/// Changes the tabs with `change`, and returns the ops that they send the host.
fn change(
	app: &mut TestApp, tabs: &Entity<Tabs>, change: impl FnOnce(&mut Tabs, &mut Context<Tabs>),
) -> Vec<String> {
	app.update(|cx| tabs.update(cx, change));
	support::ops(app)
}

/// Pushes `page` on the stack of the tab at `index`, and returns the ops that the push sends.
fn push(app: &mut TestApp, tabs: &Entity<Tabs>, index: usize, page: Page) -> Vec<String> {
	app.update(|cx| {
		let tab = tabs.read(cx).tabs()[index].clone();
		tab.update(cx, |navigator, cx| navigator.push(page, cx));
	});
	support::ops(app)
}

fn routes(app: &mut TestApp, tabs: &Entity<Tabs>, index: usize) -> Vec<Page> {
	app.update(|cx| {
		tabs.read(cx).tabs()[index]
			.read(cx)
			.routes()
			.copied()
			.collect()
	})
}

/// What `ops` set or reset on `node`, as text.
fn props_of(ops: &[String], node: NodeId) -> String {
	let prefix = format!("SetProps {{ node: {node:?}, props: [");
	ops.iter()
		.filter_map(|op| op.strip_prefix(&prefix))
		.collect::<Vec<_>>()
		.join(", ")
}

fn takes_back(ops: &[String]) -> bool {
	props_of(ops, NodeId(0)).contains("Set(BackHandler(Some(")
}

fn gives_up_back(ops: &[String]) -> bool {
	props_of(ops, NodeId(0)).contains("Reset(BackHandler)")
}

fn shows(ops: &[String], text: &str) -> bool {
	ops.iter()
		.any(|op| op.contains(&format!("Set(Text({text:?}))")))
}

#[test]
fn the_first_tab_is_shown_and_the_others_are_mounted_invisible() {
	let mut app = TestApp::new();
	let Opened {
		inbox,
		contacts,
		notes,
		ops,
		..
	} = open(&mut app);
	for page in ["Inbox", "Contacts", "Notes"] {
		assert!(shows(&ops, page), "{ops:#?}");
	}
	assert!(!props_of(&ops, inbox).contains("Hidden"), "{ops:#?}");
	for hidden in [contacts, notes] {
		assert!(
			props_of(&ops, hidden).contains("Set(Hidden(true))"),
			"{ops:#?}"
		);
	}
	assert!(!takes_back(&ops), "back is left to the system: {ops:#?}");
}

#[test]
fn selecting_a_tab_shows_it_and_hides_the_one_shown_without_unmounting_either() {
	let mut app = TestApp::new();
	let Opened {
		tabs,
		inbox,
		contacts,
		..
	} = open(&mut app);
	let ops = change(&mut app, &tabs, |tabs, cx| tabs.select(1, cx));
	assert_eq!(app.update(|cx| tabs.read(cx).selected()), 1);
	assert!(
		props_of(&ops, inbox).contains("Set(Hidden(true))"),
		"{ops:#?}"
	);
	assert!(
		props_of(&ops, contacts).contains("Reset(Hidden)"),
		"{ops:#?}"
	);
	assert!(!ops.iter().any(|op| op.starts_with("Delete")), "{ops:#?}");
}

#[test]
fn back_at_the_root_of_another_tab_than_the_first_selects_the_first() {
	let mut app = TestApp::new();
	let Opened {
		tabs, inbox, notes, ..
	} = open(&mut app);
	let ops = change(&mut app, &tabs, |tabs, cx| tabs.select(2, cx));
	assert!(takes_back(&ops), "{ops:#?}");

	app.back(NodeId(0), false);
	let ops = support::ops(&mut app);
	assert_eq!(app.update(|cx| tabs.read(cx).selected()), 0);
	assert!(props_of(&ops, inbox).contains("Reset(Hidden)"), "{ops:#?}");
	assert!(
		props_of(&ops, notes).contains("Set(Hidden(true))"),
		"{ops:#?}"
	);
	assert!(gives_up_back(&ops), "{ops:#?}");
}

#[test]
fn the_tabs_leave_back_to_the_selected_tabs_navigator_while_its_stack_has_more_than_one_screen() {
	let mut app = TestApp::new();
	let Opened { tabs, .. } = open(&mut app);
	change(&mut app, &tabs, |tabs, cx| tabs.select(1, cx));

	let ops = push(&mut app, &tabs, 1, Page::Contact(3));
	assert!(gives_up_back(&ops), "{ops:#?}");
	assert!(
		ops.iter().any(|op| op.contains("Set(BackHandler(Some(")),
		"the contact takes back: {ops:#?}"
	);

	app.update(|cx| {
		let tab = tabs.read(cx).tabs()[1].clone();
		tab.update(cx, Navigator::pop);
	});
	assert!(takes_back(&support::ops(&mut app)));
}

#[test]
fn a_change_to_the_stack_of_any_tab_notifies_the_tabs() {
	let mut app = TestApp::new();
	let Opened { tabs, .. } = open(&mut app);
	let notified = Rc::new(Cell::new(0));
	let _observation = app.update(|cx| {
		let notified = Rc::clone(&notified);
		cx.observe(&tabs, move |_, _| notified.set(notified.get() + 1))
	});
	push(&mut app, &tabs, 2, Page::Settings);
	assert_eq!(notified.get(), 1);
}

#[test]
fn a_deep_link_selects_the_tab_whose_stack_starts_with_the_bottom_of_its_stack_and_sets_that_stack()
{
	let mut app = TestApp::new();
	let Opened {
		tabs,
		inbox,
		contacts,
		..
	} = open(&mut app);
	let mut opened = false;
	let ops = change(&mut app, &tabs, |tabs, cx| {
		opened = tabs.open(Page::Contact(3), cx);
	});
	assert!(opened);
	assert_eq!(app.update(|cx| tabs.read(cx).selected()), 1);
	assert_eq!(routes(&mut app, &tabs, 1), [
		Page::Contacts,
		Page::Contact(3)
	]);
	assert!(shows(&ops, "Contact(3)"), "{ops:#?}");
	assert!(
		props_of(&ops, contacts).contains("Reset(Hidden)"),
		"{ops:#?}"
	);
	assert!(
		props_of(&ops, inbox).contains("Set(Hidden(true))"),
		"{ops:#?}"
	);
	assert_eq!(routes(&mut app, &tabs, 0), [Page::Inbox]);
}

#[test]
fn a_deep_link_whose_stack_starts_with_no_tabs_root_changes_nothing() {
	let mut app = TestApp::new();
	let Opened { tabs, .. } = open(&mut app);
	let mut opened = true;
	let ops = change(&mut app, &tabs, |tabs, cx| {
		opened = tabs.open(Page::Settings, cx);
	});
	assert!(!opened);
	assert_eq!(ops, Vec::<String>::new());
	assert_eq!(app.update(|cx| tabs.read(cx).selected()), 0);
}

#[test]
fn each_tab_keeps_its_stack_and_its_screens_while_another_is_shown() {
	let mut app = TestApp::new();
	let Opened { tabs, inbox, .. } = open(&mut app);
	let mut ops = push(&mut app, &tabs, 0, Page::Message(7));
	ops.extend(change(&mut app, &tabs, |tabs, cx| tabs.select(1, cx)));
	ops.extend(push(&mut app, &tabs, 1, Page::Contact(3)));
	ops.extend(change(&mut app, &tabs, |tabs, cx| tabs.select(0, cx)));

	assert!(!ops.iter().any(|op| op.starts_with("Delete")), "{ops:#?}");
	let inbox_props = format!("SetProps {{ node: {inbox:?}, ");
	let shown = ops
		.iter()
		.rfind(|op| op.starts_with(&inbox_props))
		.is_some_and(|op| op.contains("Reset(Hidden)"));
	assert!(shown, "the inbox is shown again: {ops:#?}");
	assert_eq!(routes(&mut app, &tabs, 0), [Page::Inbox, Page::Message(7)]);
	assert_eq!(routes(&mut app, &tabs, 1), [
		Page::Contacts,
		Page::Contact(3)
	]);
}
