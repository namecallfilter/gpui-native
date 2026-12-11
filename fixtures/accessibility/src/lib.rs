//! A gpui-native app that tells accessibility services what its elements are: a heading, tabs, a
//! checkbox, a checkbox for notifications that is checked when all of them are on and in part when
//! some are, a slider that a service can set and step and that is told as muted or full at its
//! ends, sample text that scrolls in a box that is a slider of the text's size unless a checkbox
//! makes it a box that only scrolls, a choice of units, a storage line that tells its state, a
//! section that expands into a pane that services tell of as it appears and goes, by a button whose
//! click services are told shows or hides the developer options, with a tip in it that services can
//! dismiss, a button that would expand a confirmation but is disabled for now, an input of a name
//! that services know by its label unless a checkbox takes it away, and that a checkbox focuses,
//! which is in error while a name is required and there is none, not valid while it is too long and
//! can be hidden as a password is, a backup line that is red and tells services why, a sync line
//! that is in progress and tells services how far it is in its own words, a preview of a card that
//! services do not see, and a status line that services read out when it changes.

use std::ops::RangeInclusive;

use gpui::native::{
	Accessibility, AccessibleElement, DismissAction, InputType, LiveRegion, RangeAction, Role,
	SafeAreaElement, TextInputState, Toggled, text_input,
};
use gpui::prelude::*;
use gpui::{
	App, Application, ClickEvent, Div, Entity, Result, SharedString, Stateful, Window,
	WindowHandle, WindowOptions, div, px, relative, rgb, white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

const VOLUMES: RangeInclusive<f32> = 0.0..=100.0;

/// How far a step that a service asks for moves the volume.
const VOLUME_STEP: f32 = 5.;

/// In pixels.
const TEXT_SIZES: RangeInclusive<f32> = 12.0..=24.0;

/// The most letters a name can have.
const NAME_LIMIT: usize = 20;

/// How far a step that a service asks for moves the text size.
const TEXT_SIZE_STEP: f32 = 1.;

/// What a tab shows.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
enum Page {
	General,
	Privacy,
}

/// Whether the advanced section is expanded, and if it is, whether it shows its tip, which a
/// service can dismiss until the section is shown again.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
enum Advanced {
	Collapsed,
	Expanded { tip: bool },
}

/// The app's one screen.
#[derive(Debug)]
pub struct Settings {
	remember: bool,
	/// Whether email and push notifications are on.
	notifications: [bool; 2],
	/// In [`VOLUMES`].
	volume: f32,
	/// In [`TEXT_SIZES`].
	text_size: f32,
	/// Whether the sample is a slider of the text size.
	size_slider: bool,
	imperial: bool,
	/// The chosen tab.
	page: Page,
	advanced: Advanced,
	/// What was last changed.
	status: SharedString,
	name: Name,
}

/// A name, whether one is required and whether it is hidden as a password is.
#[derive(Debug)]
struct Name {
	state: Entity<TextInputState>,
	required: bool,
	hidden: bool,
	labelled: bool,
}

impl Render for Settings {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let toggle_remember = cx.listener(|settings: &mut Self, _: &ClickEvent, _, cx| {
			settings.remember = !settings.remember;
			let remember = if settings.remember { "on" } else { "off" };
			settings.status = format!("Remember me {remember}").into();
			cx.notify();
		});

		let remember = button("remember", "Remember me")
			.when(self.remember, |checkbox| checkbox.bg(rgb(0x23_a55a)))
			.accessibility(|a| a.role(Role::Checkbox).checked(self.remember))
			.on_click(toggle_remember);
		let delete = div()
			.p_4()
			.text_color(rgb(0x80_8080))
			.accessibility(|a| a.role(Role::Button).expanded(false).disabled(true))
			.child("Delete account");
		div()
			.flex()
			.flex_col()
			.size_full()
			.safe_area_padding()
			.p_4()
			.bg(rgb(0x1e_1f22))
			.text_color(white())
			.child(
				div()
					.pb_4()
					.text_xl()
					.accessibility(|a| a.role(Role::Heading))
					.child("Settings"),
			)
			.child(
				div()
					.flex()
					.gap_2()
					.child(self.tab("general", "General", Page::General, cx))
					.child(self.tab("privacy", "Privacy", Page::Privacy, cx)),
			)
			.child(remember)
			.child(self.notifications(cx))
			.child(self.volume(cx))
			.child(self.sample(cx))
			.child(
				div()
					.flex()
					.gap_2()
					.child(self.unit("metric", "Metric", false, cx))
					.child(self.unit("imperial", "Imperial", true, cx))
					.child(self.size_slider(cx)),
			)
			.child(
				div()
					.p_4()
					.accessibility(|a| a.state_description("Almost full"))
					.child("Storage"),
			)
			.child(self.advanced(cx))
			.child(
				div()
					.flex()
					.gap_2()
					.child(delete)
					.child(self.edit_name(window, cx))
					.child(self.label_name(cx)),
			)
			.child(self.name(cx))
			.child(
				div()
					.flex()
					.gap_2()
					.child(backup())
					.child(sync())
					.child(card_preview()),
			)
			.child(
				div()
					.pt_4()
					.accessibility(|a| a.live_region(LiveRegion::Polite))
					.child(format!("Status: {}", self.status)),
			)
	}
}

impl Settings {
	/// The button that expands the advanced section, whose click services are told shows or hides
	/// the developer options, and the section's pane while it is expanded.
	fn advanced(&self, cx: &mut Context<Self>) -> Div {
		let toggle = cx.listener(|settings: &mut Self, _: &ClickEvent, _, cx| {
			let (advanced, shown) = match settings.advanced {
				Advanced::Collapsed => (Advanced::Expanded { tip: true }, "shown"),
				Advanced::Expanded { .. } => (Advanced::Collapsed, "hidden"),
			};
			settings.advanced = advanced;
			settings.status = format!("Advanced {shown}").into();
			cx.notify();
		});
		let dismiss_tip = cx.listener(|settings: &mut Self, _: &DismissAction, _, cx| {
			settings.advanced = Advanced::Expanded { tip: false };
			settings.status = "Tip dismissed".into();
			cx.notify();
		});
		let tip = match self.advanced {
			Advanced::Collapsed => None,
			Advanced::Expanded { tip } => Some(tip),
		};
		let click = if tip.is_some() {
			"Hide developer options"
		} else {
			"Show developer options"
		};
		let button = button("advanced", "Advanced")
			.accessibility(|a| a.expanded(tip.is_some()).click_label(click))
			.on_click(toggle);
		div().pt_2().child(button).when_some(tip, |section, tip| {
			section.child(
				div()
					.p_4()
					.accessibility(|a| a.pane_title("Advanced settings"))
					.child("Developer options")
					.when(tip, |pane| {
						pane.child(
							div()
								.pt_2()
								.on_dismiss_action(dismiss_tip)
								.child("Tip: a service steps the volume by 5"),
						)
					}),
			)
		})
	}

	/// The checkbox that is checked while the name input has focus, and that focuses or blurs it.
	fn edit_name(&self, window: &Window, cx: &mut Context<Self>) -> Stateful<Div> {
		let toggle_editing = cx.listener(|settings: &mut Self, _: &ClickEvent, window, cx| {
			let input = settings.name.state.read(cx).focus_handle().clone();
			let editing = !input.is_focused(window);
			if editing {
				input.focus(window);
			} else {
				window.blur();
			}
			let editing = if editing { "on" } else { "off" };
			settings.status = format!("Editing name {editing}").into();
			cx.notify();
		});
		let editing = self.name.state.read(cx).focus_handle().is_focused(window);
		button("edit-name", "Edit name")
			.when(editing, |checkbox| checkbox.bg(rgb(0x23_a55a)))
			.accessibility(|a| a.role(Role::Checkbox).checked(editing))
			.on_click(toggle_editing)
	}

	/// The checkbox that gives the name input its label, or takes it away.
	fn label_name(&self, cx: &mut Context<Self>) -> Stateful<Div> {
		let labelled = self.name.labelled;
		button("label-name", "Label name")
			.when(labelled, |checkbox| checkbox.bg(rgb(0x23_a55a)))
			.accessibility(|a| a.role(Role::Checkbox).checked(labelled))
			.on_click(cx.listener(|settings: &mut Self, _: &ClickEvent, _, cx| {
				settings.name.labelled = !settings.name.labelled;
				let labelled = if settings.name.labelled { "on" } else { "off" };
				settings.status = format!("Name label {labelled}").into();
				cx.notify();
			}))
	}

	/// The input of a name, beside the checkboxes that require one and hide it.
	fn name(&self, cx: &mut Context<Self>) -> Div {
		let toggle_required = cx.listener(|settings: &mut Self, _: &ClickEvent, _, cx| {
			settings.name.required = !settings.name.required;
			let required = if settings.name.required { "on" } else { "off" };
			settings.status = format!("Name required {required}").into();
			cx.notify();
		});
		let toggle_hidden = cx.listener(|settings: &mut Self, _: &ClickEvent, _, cx| {
			settings.name.hidden = !settings.name.hidden;
			let hidden = if settings.name.hidden { "on" } else { "off" };
			settings.status = format!("Name hidden {hidden}").into();
			cx.notify();
		});
		let required = self.name.required;
		let hidden = self.name.hidden;
		let name = self.name.state.read(cx).text();
		let error = if required && name.is_empty() {
			Some("Enter a name")
		} else if name.chars().count() > NAME_LIMIT {
			Some("")
		} else {
			None
		};
		let label = match (self.name.labelled, required) {
			(false, _) => None,
			(true, true) => Some("Name (required)"),
			(true, false) => Some("Name"),
		};
		div()
			.flex()
			.gap_2()
			.child(
				text_input(&self.name.state)
					.flex_1()
					.p_4()
					.bg(rgb(0x2b_2d31))
					.hint("First and last")
					.when(hidden, |input| input.input_type(InputType::Password))
					.accessibility(|a| {
						let a = match label {
							Some(label) => a.label(label),
							None => a,
						};
						match error {
							Some(error) => a.error(error),
							None => a,
						}
					}),
			)
			.child(
				button("require-name", "Require name")
					.when(required, |checkbox| checkbox.bg(rgb(0x23_a55a)))
					.accessibility(|a| a.role(Role::Checkbox).checked(required))
					.on_click(toggle_required),
			)
			.child(
				button("hide-name", "Hide name")
					.when(hidden, |checkbox| checkbox.bg(rgb(0x23_a55a)))
					.accessibility(|a| a.role(Role::Checkbox).checked(hidden))
					.on_click(toggle_hidden),
			)
	}

	/// The slider of the volume, which a service sets and steps, and which is told as muted or
	/// full at its ends.
	fn volume(&self, cx: &mut Context<Self>) -> Div {
		let adjust = cx.listener(|settings: &mut Self, action: &RangeAction, _, cx| {
			let Some(volume) = adjusted(settings.volume, *action, &VOLUMES, VOLUME_STEP) else {
				return;
			};
			settings.volume = volume;
			settings.status = format!("Volume {volume}").into();
			cx.notify();
		});
		let volume = self.volume;
		let level = if volume <= *VOLUMES.start() {
			"Muted"
		} else if volume >= *VOLUMES.end() {
			"Full"
		} else {
			""
		};
		div()
			.p_4()
			.accessibility(|a| {
				a.role(Role::Slider)
					.label("Volume")
					.range(VOLUMES, volume)
					.state_description(level)
			})
			.on_range_action(adjust)
			.child(format!("Volume: {volume}"))
			.child(
				div()
					.mt_2()
					.h_2()
					.w(relative(volume / VOLUMES.end()))
					.bg(rgb(0x58_65f2)),
			)
	}

	/// Sample text in the text size, in a box that scrolls it and that a service adjusts the size of
	/// as it does the volume while it is a slider.
	fn sample(&self, cx: &mut Context<Self>) -> Stateful<Div> {
		let adjust = cx.listener(|settings: &mut Self, action: &RangeAction, _, cx| {
			let Some(size) = adjusted(settings.text_size, *action, &TEXT_SIZES, TEXT_SIZE_STEP)
			else {
				return;
			};
			settings.text_size = size;
			settings.status = format!("Text size {size}").into();
			cx.notify();
		});
		let size = self.text_size;
		// The box is shorter than the sample at every size, so that it scrolls.
		div()
			.id("text-size")
			.overflow_y_scroll()
			.h(px(64.))
			.px_4()
			.bg(rgb(0x2b_2d31))
			.text_size(px(size))
			.when(self.size_slider, |sample| {
				sample
					.accessibility(|a| {
						a.role(Role::Slider)
							.label("Text size")
							.range(TEXT_SIZES, size)
					})
					.on_range_action(adjust)
			})
			.child(format!("Text size: {size}"))
			.children((1..=5).map(|line| format!("Sample line {line}")))
	}

	/// The checkbox that makes the sample a slider of the text size, or a box that only scrolls.
	fn size_slider(&self, cx: &mut Context<Self>) -> Stateful<Div> {
		let slider = self.size_slider;
		button("size-slider", "Size slider")
			.when(slider, |checkbox| checkbox.bg(rgb(0x23_a55a)))
			.accessibility(|a| a.role(Role::Checkbox).checked(slider))
			.on_click(cx.listener(|settings: &mut Self, _: &ClickEvent, _, cx| {
				settings.size_slider = !settings.size_slider;
				let slider = if settings.size_slider { "on" } else { "off" };
				settings.status = format!("Size slider {slider}").into();
				cx.notify();
			}))
	}

	/// The checkbox for all the notifications, over a checkbox for each of them.
	fn notifications(&self, cx: &mut Context<Self>) -> Div {
		let toggle_all = cx.listener(|settings: &mut Self, _: &ClickEvent, _, cx| {
			let on = settings.all_notifications() != Toggled::True;
			settings.notifications = [on; 2];
			let on = if on { "on" } else { "off" };
			settings.status = format!("Notifications {on}").into();
			cx.notify();
		});
		let all = self.all_notifications();
		let checkbox = button("notifications", "Notifications")
			.when(all == Toggled::True, |checkbox| checkbox.bg(rgb(0x23_a55a)))
			.accessibility(|a| a.role(Role::Checkbox).checked(all))
			.on_click(toggle_all);
		let each = div()
			.flex()
			.gap_2()
			.pl_4()
			.child(self.channel(0, "Email", cx))
			.child(self.channel(1, "Push", cx));
		div().child(checkbox).child(each)
	}

	/// Whether the notifications are on: all, some or none of them.
	fn all_notifications(&self) -> Toggled {
		match self.notifications {
			[true, true] => Toggled::True,
			[false, false] => Toggled::False,
			_ => Toggled::Mixed,
		}
	}

	/// The checkbox for the notifications `label`, which are at `index` in `notifications`.
	fn channel(&self, index: usize, label: &'static str, cx: &mut Context<Self>) -> Stateful<Div> {
		let toggle = cx.listener(move |settings: &mut Self, _: &ClickEvent, _, cx| {
			let on = !settings.notifications[index];
			settings.notifications[index] = on;
			let on = if on { "on" } else { "off" };
			settings.status = format!("{label} {on}").into();
			cx.notify();
		});
		let on = self.notifications[index];
		button(label, label)
			.when(on, |checkbox| checkbox.bg(rgb(0x23_a55a)))
			.accessibility(|a| a.role(Role::Checkbox).checked(on))
			.on_click(toggle)
	}

	/// The tab `label`, which shows `page`.
	fn tab(
		&self, id: &'static str, label: &'static str, page: Page, cx: &mut Context<Self>,
	) -> Stateful<Div> {
		let choose = cx.listener(move |settings: &mut Self, _: &ClickEvent, _, cx| {
			settings.page = page;
			settings.status = format!("Tab {label}").into();
			cx.notify();
		});
		let chosen = self.page == page;
		button(id, label)
			.when(chosen, |tab| tab.bg(rgb(0x58_65f2)))
			.accessibility(|a| a.role(Role::Tab).selected(chosen))
			.on_click(choose)
	}

	/// The button that chooses the units `label`, which are imperial if `imperial`.
	fn unit(
		&self, id: &'static str, label: &'static str, imperial: bool, cx: &mut Context<Self>,
	) -> Stateful<Div> {
		let choose = cx.listener(move |settings: &mut Self, _: &ClickEvent, _, cx| {
			settings.imperial = imperial;
			settings.status = format!("Units {label}").into();
			cx.notify();
		});
		let chosen = self.imperial == imperial;
		button(id, label)
			.when(chosen, |unit| unit.bg(rgb(0x58_65f2)))
			.accessibility(|a| a.selected(chosen))
			.on_click(choose)
	}
}

/// The backup line, which is red, and which tells services why.
fn backup() -> Div {
	div()
		.p_4()
		.bg(rgb(0x5c_2b2b))
		.accessibility(|a| a.error("Last backup failed"))
		.child("Backup")
}

/// The sync line, which is in progress and tells services in its own words how far it is.
fn sync() -> Div {
	div()
		.p_4()
		.accessibility(|a| {
			a.role(Role::ProgressIndicator)
				.state_description("Syncing photos")
		})
		.child("Sync")
}

/// A preview of a card with a button in it, which services do not see.
fn card_preview() -> Div {
	div()
		.flex()
		.gap_2()
		.items_center()
		.p_4()
		.bg(rgb(0x2b_2d31))
		.accessibility(Accessibility::hidden)
		.child("Card preview")
		.child(
			div()
				.p_2()
				.bg(rgb(0x3b_3d44))
				.accessibility(|a| a.role(Role::Button).label("Try the card").hidden())
				.child("Try it"),
		)
}

fn button(id: &'static str, label: &'static str) -> Stateful<Div> {
	div()
		.id(id)
		.p_4()
		.bg(rgb(0x3b_3d44))
		.active(|style| style.bg(rgb(0x47_52c4)))
		.child(label)
}

/// Where `action` takes `value` in `range`, a whole number set or a step of `step`, or `None` if
/// the app does not know the action.
fn adjusted(
	value: f32, action: RangeAction, range: &RangeInclusive<f32>, step: f32,
) -> Option<f32> {
	match action {
		RangeAction::Set(to) => Some(to.round()),
		RangeAction::Increment => Some((value + step).min(*range.end())),
		RangeAction::Decrement => Some((value - step).max(*range.start())),
		_ => None,
	}
}

/// Opens the app's window, with the volume at half and nothing changed yet.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Settings>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|cx| Settings {
			remember: false,
			notifications: [false; 2],
			volume: 50.,
			text_size: 16.,
			size_slider: true,
			imperial: false,
			page: Page::General,
			advanced: Advanced::Collapsed,
			status: "nothing changed yet".into(),
			name: Name {
				state: cx.new(TextInputState::new),
				required: false,
				hidden: false,
				labelled: true,
			},
		})
	})
}
