//! What the host tells of its view and its screen reaches the window, and renders every view again.

mod batches;
mod support;

use std::mem;

use batches::batches;
use gpui::native::{Environment, NodeId, SafeAreaElement, TestApp, WindowExt};
use gpui::prelude::*;
use gpui::{
	AnyView, Edges, Entity, Subscription, Window, WindowAppearance, WindowOptions, div, px, size,
};

const TEXT: NodeId = NodeId(1);
/// What [`Screen`] shows in [`phone`].
const ON_THE_PHONE: &str =
	"400px by 800px at 2.5 with text at 1.3, Dark, 24px/0px/48px/0px with the keyboard at 300px";

/// A phone in portrait, in dark mode, drawn under its system bars with the keyboard up.
fn phone() -> Environment {
	Environment {
		viewport_size: size(px(400.), px(800.)),
		scale_factor: 2.5,
		font_scale: 1.3,
		safe_area: Edges {
			top: px(24.),
			right: px(0.),
			bottom: px(48.),
			left: px(0.),
		},
		keyboard_inset: px(300.),
		appearance: WindowAppearance::Dark,
	}
}

/// Shows what the window says of its environment, and holds a view that shows nothing of it.
struct Screen {
	inner: AnyView,
	renders: usize,
	appearances: Vec<WindowAppearance>,
	_appearance: Subscription,
}

impl Render for Screen {
	fn render(&mut self, window: &mut Window, _: &mut Context<Self>) -> impl IntoElement {
		self.renders += 1;
		let viewport = window.viewport_size();
		let safe_area = window.safe_area_insets();
		let text = format!(
			"{} by {} at {} with text at {}, {:?}, {}/{}/{}/{} with the keyboard at {}",
			viewport.width,
			viewport.height,
			window.scale_factor(),
			window.font_scale(),
			window.appearance(),
			safe_area.top,
			safe_area.right,
			safe_area.bottom,
			safe_area.left,
			window.keyboard_inset(),
		);
		div().child(text).child(self.inner.clone())
	}
}

struct Inner {
	renders: usize,
}

impl Render for Inner {
	fn render(&mut self, _: &mut Window, _: &mut Context<Self>) -> impl IntoElement {
		self.renders += 1;
		div()
	}
}

fn open(app: &mut TestApp) -> (Entity<Screen>, Entity<Inner>) {
	app.update(|cx| {
		let inner = cx.new(|_| Inner { renders: 0 });
		let mut screen = None;
		cx.open_window(WindowOptions::default(), |window, cx| {
			let entity = cx.new(|cx: &mut Context<Screen>| {
				let appearance = cx.observe_window_appearance(window, |screen, window, _| {
					screen.appearances.push(window.appearance());
				});
				Screen {
					inner: inner.clone().into(),
					renders: 0,
					appearances: Vec::new(),
					_appearance: appearance,
				}
			});
			screen = Some(entity.clone());
			entity
		})
		.expect("the app has no window yet");
		(screen.expect("`open_window` builds the root view"), inner)
	})
}

fn text(text: &str) -> String {
	format!("SetProps {{ node: {TEXT:?}, props: [Set(Text({text:?}))] }}")
}

fn renders(app: &mut TestApp, screen: &Entity<Screen>, inner: &Entity<Inner>) -> [usize; 2] {
	app.update(|cx| [screen.read(cx).renders, inner.read(cx).renders])
}

fn appearances(app: &mut TestApp, screen: &Entity<Screen>) -> Vec<WindowAppearance> {
	app.update(|cx| screen.update(cx, |screen, _| mem::take(&mut screen.appearances)))
}

#[test]
fn a_window_opened_after_the_host_told_of_its_environment_starts_in_it() {
	let mut app = TestApp::new();
	app.environment_changed(phone());
	open(&mut app);
	let shown = batches(&mut app).concat();
	let text = format!("Set(Text({ON_THE_PHONE:?}))");
	assert!(
		shown.iter().any(|op| op.contains(&text)),
		"the first render reads the environment: {shown:#?}"
	);
}

#[test]
fn a_new_environment_renders_every_view_again_and_the_same_one_renders_nothing() {
	let mut app = TestApp::new();
	let (screen, inner) = open(&mut app);
	app.take_batches();
	assert_eq!(renders(&mut app, &screen, &inner), [1, 1]);

	app.environment_changed(phone());
	assert_eq!(batches(&mut app), [[text(ON_THE_PHONE)]]);
	assert_eq!(
		renders(&mut app, &screen, &inner),
		[2, 2],
		"a view that reads nothing of the environment is rendered again too"
	);

	app.environment_changed(phone());
	assert_eq!(renders(&mut app, &screen, &inner), [2, 2]);
	assert_eq!(batches(&mut app), Vec::<Vec<String>>::new());
}

#[test]
fn appearance_observers_hear_only_of_a_change_of_appearance() {
	let mut app = TestApp::new();
	let (screen, _) = open(&mut app);

	app.environment_changed(Environment {
		font_scale: 2.,
		..Environment::default()
	});
	assert_eq!(appearances(&mut app, &screen), []);

	app.environment_changed(Environment {
		appearance: WindowAppearance::Dark,
		..Environment::default()
	});
	assert_eq!(appearances(&mut app, &screen), [WindowAppearance::Dark]);

	app.environment_changed(Environment::default());
	assert_eq!(appearances(&mut app, &screen), [WindowAppearance::Light]);
}

#[test]
fn an_element_padded_by_the_safe_area_tells_the_host_so() {
	let mut app = TestApp::new();
	let screen = support::open(&mut app, || {
		div().child(div().safe_area_padding()).into_any_element()
	});
	assert!(
		batches(&mut app).concat().contains(
			&"SetProps { node: NodeId(1), props: [Set(SafeAreaPadding(true))] }".to_owned()
		),
		"the host pads the element itself"
	);

	support::show(&mut app, &screen, || div().child(div()).into_any_element());
	assert_eq!(batches(&mut app).concat(), [
		"SetProps { node: NodeId(1), props: [Reset(SafeAreaPadding)] }"
	]);
}
