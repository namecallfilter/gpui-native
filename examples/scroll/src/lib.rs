//! A gpui-native app that scrolls: chips that scroll sideways, rows that scroll up and down, how
//! far the rows are scrolled, which chip or row a finger last went down on, and the buttons that
//! scroll the rows to their ends and past them and that make them taller. After the last row is a
//! box that scrolls, and at its top an inner box that scrolls what is in it, a row that fits, which
//! a click names and a drag on scrolls the box around it. The rows lighten while a keyboard
//! focuses them, where Alt and the arrows scroll them.

use gpui::native::{GroupFocusElement, SafeAreaElement};
use gpui::prelude::*;
use gpui::{
	App, Application, ClickEvent, Div, MouseButton, Result, ScrollHandle, SharedString, Stateful,
	Window, WindowHandle, WindowOptions, div, point, px, rgb, white,
};

/// How many chips the app shows.
pub const CHIPS: usize = 8;
/// How many rows the app shows.
pub const ROWS: usize = 30;

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// The app's one screen.
#[derive(Debug)]
pub struct Scroll {
	rows: ScrollHandle,
	/// What the finger did last on the chips or the rows.
	last: SharedString,
	tall: bool,
}

impl Render for Scroll {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let scrolled = f32::from(self.rows.offset().y).abs();
		let to_the_end = cx.listener(|scroll: &mut Self, _, _, _| scroll.rows.scroll_to_bottom());
		let to_the_top = cx.listener(|scroll: &mut Self, _, _, cx| {
			scroll.rows.set_offset(point(px(0.), px(0.)));
			cx.notify();
		});
		let past_the_end = cx.listener(|scroll: &mut Self, _, _, cx| {
			scroll.rows.set_offset(point(px(0.), px(-1_000_000.)));
			cx.notify();
		});
		let resize = cx.listener(|scroll: &mut Self, _, _, cx| {
			scroll.tall ^= true;
			cx.notify();
		});
		let tall = self.tall;
		let chip = |chip| {
			let down = cx.listener(move |scroll: &mut Self, _, _, cx| {
				scroll.last = format!("Down on chip {chip}").into();
				cx.notify();
			});
			div()
				.flex_shrink_0()
				.w(px(120.))
				.p_4()
				.on_mouse_down(MouseButton::Left, down)
				.child(format!("Chip {chip}"))
		};
		let row = |row| {
			let down = cx.listener(move |scroll: &mut Self, _, _, cx| {
				scroll.last = format!("Down on row {row}").into();
				cx.notify();
			});
			div()
				.p_4()
				.when(tall, Styled::py_8)
				.group_focus("rows", |style| style.bg(rgb(0x2b_2d31)))
				.on_mouse_down(MouseButton::Left, down)
				.child(format!("Row {row}"))
		};
		let clicked_inner = cx.listener(|scroll: &mut Self, _, _, cx| {
			scroll.last = "Clicked the inner row".into();
			cx.notify();
		});
		let up_out = cx.listener(|scroll: &mut Self, _, _, cx| {
			scroll.last = "Up outside the rows".into();
			cx.notify();
		});
		div()
			.flex()
			.flex_col()
			.size_full()
			.safe_area_padding()
			.bg(rgb(0x1e_1f22))
			.text_color(white())
			.child(div().p_4().child(format!("Scrolled {scrolled:.0}")))
			.child(div().px_4().child(self.last.clone()))
			.child(
				div()
					.flex()
					.p_4()
					.child(button("end", "To the end").on_click(to_the_end))
					.child(div().w_4())
					.child(button("top", "To the top").on_click(to_the_top))
					.child(div().w_4())
					.child(button("past", "Past the end").on_click(past_the_end)),
			)
			.child(
				div()
					.flex()
					.px_4()
					.pb_4()
					.child(button("resize", "Resize the rows").on_click(resize)),
			)
			.child(
				div()
					.id("chips")
					.flex()
					.overflow_x_scroll()
					.children((1..=CHIPS).map(chip)),
			)
			.child(
				div()
					.id("rows")
					.group("rows")
					.flex_grow()
					.overflow_y_scroll()
					.track_scroll(&self.rows)
					.on_mouse_up_out(MouseButton::Left, up_out)
					.children((1..=ROWS).map(row))
					.child(nested_box(clicked_inner)),
			)
	}
}

/// A box that scrolls, with an inner box at its top that scrolls a row that fits in it.
fn nested_box(
	clicked_inner: impl Fn(&ClickEvent, &mut Window, &mut App) + 'static,
) -> Stateful<Div> {
	div()
		.id("box")
		.h(px(120.))
		.overflow_y_scroll()
		.child(
			div().id("inner box").h(px(100.)).overflow_y_scroll().child(
				div()
					.id("inner row")
					.p_4()
					.on_click(clicked_inner)
					.child("Inner row"),
			),
		)
		.child(div().h(px(200.)))
}

fn button(id: &'static str, label: &'static str) -> Stateful<Div> {
	div()
		.id(id)
		.p_4()
		.bg(rgb(0x58_65f2))
		.active(|style| style.bg(rgb(0x47_52c4)))
		.child(label)
}

/// Opens the app's window, with the rows short and at their top and no touch made.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Scroll>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|_| Scroll {
			rows: ScrollHandle::new(),
			last: "No touch yet".into(),
			tall: false,
		})
	})
}
