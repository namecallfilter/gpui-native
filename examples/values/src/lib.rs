//! A panel that slides in over a stage as one driven value goes from 0 to 1, turning from red to
//! blue, with a scrim over the stage that darkens as the panel goes from a quarter in to three
//! quarters in. The panel is hidden while the value is at 0, and back closes it while it is shown.
//! A bar along the bottom of the stage grows with the value from nothing to the stage's whole
//! width, laid out again on each frame the value moves.
//! Buttons set the value to 0, 0.5 and 1, and a line says how many times the app has rendered,
//! which the buttons leave as it is.
//!
//! "Slide in" animates the value to 1 over two seconds at an even speed, and a line counts the
//! animations that have ended and says how the last one did: completed, or interrupted by a later
//! command, at the value's number then.
//!
//! Below them, a spinner that "Spin" shows and "Stop" hides turns on a looping value, which a line
//! reads, and "Block" blocks the app thread for two seconds, through which the spinner turns on. The
//! value also hides the spinner while it is at 0, as it is before the spinner first turns, so the
//! value runs while it hides the only node bound to it.
//!
//! At the bottom, "Left" and "Right" press one value, which squeezes a box beside them to half its
//! width and moves it further from them on a spring while either is held, and puts it back on a
//! slower one once neither is, whether or not the app thread is free. A line reads the value. The
//! value fades "Right" to half its opacity as it goes to 1 while "Right" presses it. "Unhook" has
//! "Right" stop pressing the value, which no longer fades it, rounds its corners, and moves the box
//! over two seconds to half as far further from the buttons, where the value no longer moves it.
//! While it is unhooked, "Further" moves the box over two seconds to three quarters as far, and
//! "Nearer" moves it back.
//! "Hook" has "Right" press it again, and "Hide" and "Show" take "Right" away and bring it back.
//! "Right" takes touches in a box wider than it, which reaches into the gaps beside it.
//! "Follow press" has the bar grow with the value that the buttons press in place of the panel's,
//! and "Follow panel" has it grow with the panel's again.
//!
//! Last, a text and two icons change color as the panel comes in: the text and the first icon from
//! red to blue, and the second icon from blue to red.
//!
//! The scrim, the panel, the bar, the spinner and the squeezed box each have a label, by which the
//! example's tests find them, in a color that cannot be seen.

use std::borrow::Cow;
use std::thread;
use std::time::Duration;

use gpui::native::{
	Animated, BackHandlingElement, Bound, CubicBezier, DrivenElement, DrivenValue, Edge, Repeat,
	Settled, Timing, TouchTargetElement, TransitionElement,
};
use gpui::prelude::*;
use gpui::{
	App, Application, AssetSource, DefiniteLength, Div, Entity, FontWeight, Result, SharedString,
	Stateful, Window, WindowHandle, WindowOptions, black, div, px, relative, rgb, svg,
	transparent_black, white,
};

/// An icon that is covered all over.
const SQUARE: &str = "icons/square.svg";

/// The example's assets: its icon.
#[derive(Debug)]
pub struct Icons;

impl AssetSource for Icons {
	fn load(&self, path: &str) -> Result<Option<Cow<'static, [u8]>>> {
		let square = r#"<svg xmlns="http://www.w3.org/2000/svg" width="10" height="10"><rect width="10" height="10"/></svg>"#;
		Ok((path == SQUARE).then_some(Cow::Borrowed(square.as_bytes())))
	}

	fn list(&self, _path: &str) -> Result<Vec<SharedString>> {
		Ok(vec![SQUARE.into()])
	}
}

fn main() {
	Application::new().with_assets(Icons).run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

const GRAY: u32 = 0xdd_dddd;
const RED: u32 = 0xc0_3030;
const BLUE: u32 = 0x3b_6ea5;

/// How wide and tall the box is that "Right" takes touches in, in dp: wider than it, so it reaches
/// into the gaps beside it.
const TARGET: f32 = 96.;

/// How wide and tall the stage is, in dp.
const STAGE: f32 = 300.;

/// How wide and tall the panel is, in dp.
const PANEL: f32 = 200.;

/// How tall the bar is, in dp.
const BAR: f32 = 8.;

/// How wide and tall the spinner is, in dp.
const SPINNER: f32 = 48.;

/// How wide and tall each icon is, and how large the text beside them, in dp.
const TINT: f32 = 32.;

/// How much further from the buttons the squeezed box is while they are held, in dp.
const PUSH: f32 = 16.;

/// How long the panel takes to slide in.
const SLIDE: Duration = Duration::from_secs(2);

/// The app's one screen.
#[derive(Debug)]
pub struct Values {
	/// How far the panel is in, from 0 for out to 1 for in.
	shown: Entity<DrivenValue>,
	/// How far the spinner has turned, from 0 to 1 for a whole turn.
	turned: Entity<DrivenValue>,
	/// How far "Left" or "Right" is pressed in, from 0 for up to 1 for held.
	pressed: Entity<DrivenValue>,
	/// A view of its own, which the renders of each turn of the spinner keep as it is.
	tints: Entity<Tints>,
	right_presses: bool,
	rest: Rest,
	right_shown: bool,
	bar: Bar,
	spinning: bool,
	renders: u32,
	/// How many slides of the panel have ended, and how the last one did.
	slides: u32,
	slid: Option<Settled>,
}

/// How far further from the buttons the box rests while "Right" does not press it.
#[derive(Clone, Copy, Debug)]
enum Rest {
	/// Half the push.
	Near,
	/// Three quarters of the push.
	Far,
}

/// The value that the bar grows with.
#[derive(Clone, Copy, Debug)]
enum Bar {
	/// How far the panel is in.
	Panel,
	/// How far the buttons are pressed in.
	Press,
}

impl Values {
	fn show(&mut self, number: f32, cx: &mut Context<Self>) {
		self.shown.update(cx, |shown, cx| shown.set(number, cx));
	}

	fn slide_in(&mut self, cx: &mut Context<Self>) {
		let timing = Timing::tween(SLIDE, CubicBezier::LINEAR);
		let slid = self
			.shown
			.update(cx, |shown, cx| shown.animate_to(1., timing, cx));
		cx.spawn(async move |values, cx| {
			let slid = slid.await;
			// Nothing is changed once the window is gone.
			values
				.update(cx, |values, cx| {
					values.slides += 1;
					values.slid = Some(slid);
					cx.notify();
				})
				.ok();
		})
		.detach();
	}

	fn squeeze(&self, cx: &mut Context<Self>) -> Div {
		let pressed = &self.pressed;
		div()
			.flex()
			.flex_col()
			.gap_y(px(16.))
			.child(
				div()
					.flex()
					.gap_x(px(16.))
					.child(button("Left").presses(pressed))
					.when(self.right_shown, |row| {
						row.child(button("Right").touch_target(px(TARGET)).when_else(
							self.right_presses,
							|right| {
								right
									.presses(pressed)
									.bind(pressed, Bound::opacity([(0., 1.), (1., 0.5)]))
							},
							|right| right.rounded(px(8.)),
						))
					})
					.child(
						labelled("Squeezed")
							.size(px(SPINNER))
							.bg(rgb(RED))
							.bind(pressed, Bound::scale_x([(0., 1.), (1., 0.5)]))
							.when_else(
								self.right_presses,
								|squeezed| {
									squeezed.bind(
										pressed,
										Bound::margin(Edge::Left, [(0., px(0.)), (1., px(PUSH))]),
									)
								},
								|squeezed| {
									squeezed
										.ml(px(match self.rest {
											Rest::Near => PUSH / 2.,
											Rest::Far => PUSH * 0.75,
										}))
										.transition(
											Animated::Margin,
											Timing::tween(SLIDE, CubicBezier::LINEAR),
										)
								},
							),
					),
			)
			.child(format!("Pressed: {:.2}", pressed.read(cx).number()))
			.child(self.controls(cx))
	}

	/// The buttons that hook "Right", move the box, hide "Right", and pick the value that the bar follows.
	fn controls(&self, cx: &mut Context<Self>) -> Div {
		div()
			.flex()
			.gap_x(px(16.))
			.child(
				div()
					.id("hook")
					.child(if self.right_presses { "Unhook" } else { "Hook" })
					.on_click(cx.listener(|values: &mut Self, _, _, cx| {
						values.right_presses = !values.right_presses;
						cx.notify();
					})),
			)
			.child(
				div()
					.id("further")
					.child(match self.rest {
						Rest::Near => "Further",
						Rest::Far => "Nearer",
					})
					.on_click(cx.listener(|values: &mut Self, _, _, cx| {
						values.rest = match values.rest {
							Rest::Near => Rest::Far,
							Rest::Far => Rest::Near,
						};
						cx.notify();
					})),
			)
			.child(
				div()
					.id("hide")
					.child(if self.right_shown { "Hide" } else { "Show" })
					.on_click(cx.listener(|values: &mut Self, _, _, cx| {
						values.right_shown = !values.right_shown;
						cx.notify();
					})),
			)
			.child(
				div()
					.id("follow")
					.child(match self.bar {
						Bar::Panel => "Follow press",
						Bar::Press => "Follow panel",
					})
					.on_click(cx.listener(|values: &mut Self, _, _, cx| {
						values.bar = match values.bar {
							Bar::Panel => Bar::Press,
							Bar::Press => Bar::Panel,
						};
						cx.notify();
					})),
			)
	}

	/// The stage, with the scrim and the panel that follow how far the panel is in, and the bar.
	fn stage(&self, cx: &mut Context<Self>) -> Div {
		let shown = &self.shown;
		let grown = match self.bar {
			Bar::Panel => shown,
			Bar::Press => &self.pressed,
		};
		let scrim = labelled("Scrim")
			.absolute()
			.top_0()
			.left_0()
			.size_full()
			.bg(black())
			.bind(shown, Bound::opacity([(0.25, 0.), (0.75, 0.5)]));
		let out: DefiniteLength = relative(1.);
		let panel = labelled("Panel")
			.absolute()
			.top_0()
			.left_0()
			.size(px(PANEL))
			.bind(shown, Bound::translate_x([(0., out), (1., px(0.).into())]))
			.bind(shown, Bound::background([(0., rgb(RED)), (1., rgb(BLUE))]))
			.bind(shown, Bound::hidden_at(0.))
			.on_back(cx.listener(|values: &mut Self, _, _, cx| values.show(0., cx)));
		let bar = labelled("Bar")
			.absolute()
			.bottom_0()
			.left_0()
			.h(px(BAR))
			.bg(rgb(BLUE))
			.bind(
				grown,
				Bound::width([(0., px(0.).into()), (1., relative(1.))]),
			);
		div()
			.relative()
			.size(px(STAGE))
			.bg(rgb(GRAY))
			.child(scrim)
			.child(panel)
			.child(bar)
	}
}

impl Render for Values {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		self.renders += 1;
		let turned = &self.turned;
		let spinner = div().when(!self.spinning, Styled::invisible).child(
			labelled("Spinner")
				.size(px(SPINNER))
				.bg(rgb(BLUE))
				.bind(turned, Bound::rotate([(0., 0.), (1., 360.)]))
				.bind(turned, Bound::hidden_at(0.)),
		);
		div()
			.flex()
			.flex_col()
			.gap_y(px(16.))
			.size_full()
			.p(px(16.))
			.bg(white())
			.text_xs()
			.child(self.stage(cx))
			.child(format!("Renders: {}", self.renders))
			.children(
				[
					("open", "Open", 1.),
					("half", "Half", 0.5),
					("close", "Close", 0.),
				]
				.map(|(id, label, number)| {
					div().id(id).child(label).on_click(cx.listener(
						move |values: &mut Self, _, _, cx| {
							values.show(number, cx);
						},
					))
				}),
			)
			.child(
				div()
					.id("slide")
					.child("Slide in")
					.on_click(cx.listener(|values: &mut Self, _, _, cx| values.slide_in(cx))),
			)
			.child(match self.slid {
				None => format!("Slides: {}", self.slides),
				Some(Settled::Completed(number)) => {
					format!("Slides: {}, completed at {number:.2}", self.slides)
				}
				Some(Settled::Interrupted(number)) => {
					format!("Slides: {}, interrupted at {number:.2}", self.slides)
				}
			})
			.child(spinner)
			.child(format!("Turned: {:.2}", turned.read(cx).number()))
			.child(
				div()
					.id("spin")
					.child(if self.spinning { "Stop" } else { "Spin" })
					.on_click(cx.listener(|values: &mut Self, _, _, cx| {
						values.spinning = !values.spinning;
						cx.notify();
					})),
			)
			.child(
				div()
					.id("block")
					.child("Block")
					.on_click(|_, _, _| thread::sleep(Duration::from_secs(2))),
			)
			.child(self.squeeze(cx))
			.child(self.tints.clone())
	}
}

/// A text and two icons in colors that follow how far the panel is in.
#[derive(Debug)]
struct Tints {
	shown: Entity<DrivenValue>,
}

impl Render for Tints {
	fn render(&mut self, _window: &mut Window, _cx: &mut Context<Self>) -> impl IntoElement {
		let shown = &self.shown;
		let icon = |label, from, to| {
			labelled(label).relative().size(px(TINT)).child(
				svg()
					.path(SQUARE)
					.absolute()
					.top_0()
					.left_0()
					.size_full()
					.bind(shown, Bound::text_color([(0., rgb(from)), (1., rgb(to))])),
			)
		};
		div()
			.flex()
			.gap_x(px(16.))
			.child(
				div()
					.text_size(px(TINT))
					.font_weight(FontWeight::BOLD)
					.bind(shown, Bound::text_color([(0., rgb(RED)), (1., rgb(BLUE))]))
					.child("Tinted"),
			)
			.child(icon("Bluing", RED, BLUE))
			.child(icon("Reddening", BLUE, RED))
	}
}

fn button(label: &'static str) -> Stateful<Div> {
	div().id(label).p(px(16.)).bg(rgb(GRAY)).child(label)
}

/// An element with the text `label` in it, drawn in no color.
fn labelled(label: &'static str) -> Div {
	div().text_color(transparent_black()).child(label)
}

/// Opens the app's window, with the panel out and the spinner hidden.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Values>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|cx| {
			let shown = cx.new(|cx| DrivenValue::free(0., cx));
			let tints = cx.new(|_| Tints {
				shown: shown.clone(),
			});
			Values {
				shown,
				tints,
				turned: cx
					.new(|cx| DrivenValue::looping(Duration::from_secs(1), Repeat::Restart, cx)),
				pressed: cx.new(|cx| {
					DrivenValue::pressed(Timing::spring(800., 1.), Timing::spring(200., 1.), cx)
				}),
				right_presses: true,
				rest: Rest::Near,
				right_shown: true,
				bar: Bar::Panel,
				spinning: false,
				renders: 0,
				slides: 0,
				slid: None,
			}
		})
	})
}
