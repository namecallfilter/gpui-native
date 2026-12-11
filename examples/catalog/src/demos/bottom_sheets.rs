//! Modal bottom sheets: a share sheet that fits, and a long one that opens partially expanded.

use gpui::components::{
	Button, DismissRequest, ListItem, MaterialShape, ModalBottomSheet, SheetState, TypeStyleExt,
};
use gpui::material_symbols::{self as symbols, Symbol};
use gpui::prelude::*;
use gpui::{AnyView, App, ClickEvent, Div, Entity, SharedString, Window, div, px};

use crate::component::Category;
use crate::ui::{Ui, emblem};

/// The share sheet's targets.
const TARGETS: [(&str, Symbol, MaterialShape); 4] = [
	("Messages", symbols::CHAT, MaterialShape::Cookie9Sided),
	("Mail", symbols::MAIL, MaterialShape::Clover4Leaf),
	("Nearby", symbols::GROUP, MaterialShape::Sunny),
	("Drive", symbols::CLOUD, MaterialShape::Pentagon),
];

/// The share sheet's actions.
const ACTIONS: [(&str, Symbol); 3] = [
	("Copy link", symbols::LINK),
	("Edit", symbols::EDIT),
	("Delete", symbols::DELETE),
];

pub(crate) fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|cx| BottomSheets {
		state: cx.new(SheetState::new),
		shown: None,
		picked: None,
	})
	.into()
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Sheet {
	Share,
	Playlist,
}

struct BottomSheets {
	state: Entity<SheetState>,
	shown: Option<Sheet>,
	picked: Option<SharedString>,
}

impl BottomSheets {
	/// Hides the sheet, and closes it once it is hidden, with `picked` as what was picked.
	fn pick(
		picked: &'static str, cx: &Context<Self>,
	) -> impl Fn(&ClickEvent, &mut Window, &mut App) + 'static {
		cx.listener(move |sheets, _, _, cx| {
			sheets.picked = Some(picked.into());
			let hidden = sheets.state.update(cx, SheetState::hide);
			cx.spawn(async move |sheets, cx| {
				hidden.await;
				// Nothing is closed once the demo is gone.
				let _ = sheets.update(cx, |sheets, cx| {
					sheets.shown = None;
					cx.notify();
				});
			})
			.detach();
		})
	}

	fn share(ui: &Ui, cx: &Context<Self>) -> Div {
		let accent = ui.accent(Category::Containment);
		let targets = TARGETS.map(|(name, icon, shape)| {
			div()
				.id(name)
				.flex()
				.flex_col()
				.items_center()
				.gap_y(px(8.))
				.w(px(76.))
				.on_click(Self::pick(name, cx))
				.child(emblem(
					shape,
					icon,
					accent.container,
					accent.on_container,
					px(56.),
				))
				.child(div().type_style(ui.type_scale.label_medium).child(name))
		});
		let actions = ACTIONS.map(|(name, icon)| {
			ListItem::new(name, name)
				.leading(ui.icon(icon))
				.on_click(Self::pick(name, cx))
		});
		div()
			.flex()
			.flex_col()
			.pb(px(8.))
			.child(
				div()
					.px(px(24.))
					.pb(px(16.))
					.type_style(ui.type_scale.title_medium)
					.child("Share"),
			)
			.child(
				div()
					.flex()
					.justify_around()
					.px(px(12.))
					.pb(px(8.))
					.children(targets),
			)
			.children(actions)
	}

	fn playlist(ui: &Ui, cx: &Context<Self>) -> Div {
		let rows = ui.rows(24);
		div()
			.flex()
			.flex_col()
			.min_h(px(0.))
			.child(
				div()
					.flex()
					.items_center()
					.justify_between()
					.px(px(24.))
					.pb(px(8.))
					.child(div().type_style(ui.type_scale.title_large).child("Inbox"))
					.child(Button::tonal("done", "Done").on_click(Self::pick("Done", cx))),
			)
			.child(
				div()
					.id("playlist")
					.flex()
					.flex_col()
					.min_h(px(0.))
					.overflow_y_scroll()
					.children(rows),
			)
	}
}

impl Render for BottomSheets {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let ui = Ui::of(window, cx);
		let show = |sheet: Sheet| {
			cx.listener(move |sheets: &mut Self, _: &ClickEvent, _, cx| {
				sheets.shown = Some(sheet);
				cx.notify();
			})
		};
		let dismiss = cx.listener(|sheets, _: &DismissRequest, _, cx| {
			sheets.shown = None;
			cx.notify();
		});
		let sheet = self.shown.map(|shown| {
			let sheet = ModalBottomSheet::new(&self.state, dismiss);
			match shown {
				Sheet::Share => sheet.child(Self::share(&ui, cx)),
				Sheet::Playlist => sheet.child(Self::playlist(&ui, cx)),
			}
		});
		let picked = match &self.picked {
			Some(picked) => format!("Picked {picked}"),
			None => "Nothing picked yet".to_owned(),
		};
		div().child(ui.sample(
			"Modal bottom sheets",
			"Rise over a scrim from the bottom. Drag the handle, tap outside, or go back to dismiss; the long sheet opens halfway and expands as it is dragged up.",
			div()
				.flex()
				.flex_col()
				.items_start()
				.gap_y(px(12.))
				.child(
					div()
						.flex()
						.flex_wrap()
						.gap(px(8.))
						.child(Button::filled("show-share", "Share sheet").icon(symbols::SHARE.svg()).on_click(show(Sheet::Share)))
						.child(Button::tonal("show-long", "Long sheet").icon(symbols::INBOX.svg()).on_click(show(Sheet::Playlist))),
				)
				.child(ui.status(picked)),
		))
		.children(sheet)
	}
}
