//! A component that the app gives no name tells accessibility services the host's, which is in the
//! user's language.

use gpui::native::{Environment, HostStrings, TestApp, TextInputState};
use gpui::prelude::*;
use gpui::{div, px, size, svg};
use gpui_native_components::{
	AlertDialog, DrawerSheet, ModalBottomSheet, ModalWideNavigationRail, PermanentNavigationDrawer,
	SearchBar, SheetState, SnackbarHost, SnackbarHostState, SnackbarVisuals,
};
use gpui_native_wire::Prop;

use crate::support::{self, Icons};

#[test]
fn what_the_app_does_not_name_has_the_hosts_name() {
	let mut app = TestApp::with_assets(Icons);
	app.environment_changed(Environment {
		viewport_size: size(px(400.), px(800.)),
		host_strings: Box::new(HostStrings {
			bottom_sheet: "Bottensida".into(),
			drag_handle: "Handtag".into(),
			dialog: "Dialogruta".into(),
			alert: "Varning".into(),
			dismiss: "Stäng".into(),
			navigation_rail: "Navigeringsskena".into(),
			navigation_menu: "Navigeringsmeny".into(),
			tooltip: "Beskrivning".into(),
			range_start: "Intervallets början".into(),
			range_end: "Intervallets slut".into(),
			side_sheet: "Ark på sidan av skärmen".into(),
			menu_expanded: "Utökad".into(),
			menu_collapsed: "Komprimerad".into(),
			toggle_dropdown_menu: "Utöka/komprimera rullgardinsmeny".into(),
			search: "Sök".into(),
			suggestions_available: "Se förslag nedan".into(),
		}),
		..Environment::default()
	});
	let (sheet, snackbars, query) = app.update(|cx| {
		let snackbars = cx.new(|_| SnackbarHostState::default());
		let visuals = SnackbarVisuals::new("Meddelande").with_dismiss_action(true);
		snackbars
			.update(cx, |snackbars, cx| snackbars.show(visuals, cx))
			.detach();
		(
			cx.new(SheetState::new),
			snackbars,
			cx.new(TextInputState::new),
		)
	});
	support::open(&mut app, move || {
		div()
			.child(ModalBottomSheet::new(&sheet, |_, _, _| {}))
			.child(AlertDialog::new(|_, _, _| {}, "OK"))
			.child(SnackbarHost::new(
				"snackbars",
				snackbars.clone(),
				svg().path("add.svg"),
			))
			.child(ModalWideNavigationRail::new("rail", |_, _, _| {}).expanded(true))
			.child(PermanentNavigationDrawer::new(DrawerSheet::new()))
			.child(SearchBar::docked("search", &query, false, |_, _, _| {}))
			.into_any_element()
	});
	let batches = app.take_batches();
	let mut names: Vec<&str> = batches
		.iter()
		.flat_map(|bytes| support::props(bytes).into_values().flatten())
		.filter_map(|prop| match prop {
			Prop::PaneTitle(name) | Prop::AccessibilityLabel(name) => Some(name),
			_ => None,
		})
		.collect();
	names.sort_unstable();
	assert_eq!(names, [
		"Bottensida",
		"Dialogruta",
		"Handtag",
		"Navigeringsmeny",
		"Navigeringsskena",
		"Stäng",
		"Sök",
		"Varning",
	]);
}
