//! The live demos of each component.

mod badges;
mod bottom_sheets;
mod button_groups;
mod buttons;
mod cards;
mod carousels;
mod checkboxes;
mod chips;
mod colors;
mod date_pickers;
mod dialogs;
mod dividers;
mod exposed_dropdowns;
mod fabs;
mod icon_buttons;
mod lists;
mod loading;
mod menus;
mod navigation_bar;
mod navigation_drawer;
mod navigation_rail;
mod progress;
mod radio_buttons;
mod range_sliders;
mod search;
mod shapes;
mod side_sheets;
mod sliders;
mod snackbars;
mod split_buttons;
mod switches;
mod tabs;
mod text_fields;
mod time_pickers;
mod toggle_buttons;
mod toolbars;
mod tooltips;
mod top_app_bars;
mod typography;

use gpui::{AnyView, App, Window};

use crate::component::Component;

/// The demos of `component`.
pub(crate) fn view(component: Component, window: &mut Window, cx: &mut App) -> AnyView {
	match component {
		Component::Buttons => buttons::view(window, cx),
		Component::SplitButtons => split_buttons::view(window, cx),
		Component::ToggleButtons => toggle_buttons::view(window, cx),
		Component::ButtonGroups => button_groups::view(window, cx),
		Component::Fabs => fabs::view(window, cx),
		Component::IconButtons => icon_buttons::view(window, cx),
		Component::Cards => cards::view(window, cx),
		Component::Dialogs => dialogs::view(window, cx),
		Component::BottomSheets => bottom_sheets::view(window, cx),
		Component::SideSheets => side_sheets::view(window, cx),
		Component::Dividers => dividers::view(window, cx),
		Component::Lists => lists::view(window, cx),
		Component::Carousels => carousels::view(window, cx),
		Component::Checkboxes => checkboxes::view(window, cx),
		Component::RadioButtons => radio_buttons::view(window, cx),
		Component::Switches => switches::view(window, cx),
		Component::Chips => chips::view(window, cx),
		Component::Sliders => sliders::view(window, cx),
		Component::RangeSliders => range_sliders::view(window, cx),
		Component::DatePickers => date_pickers::view(window, cx),
		Component::TimePickers => time_pickers::view(window, cx),
		Component::Menus => menus::view(window, cx),
		Component::ExposedDropdowns => exposed_dropdowns::view(window, cx),
		Component::Badges => badges::view(window, cx),
		Component::Progress => progress::view(window, cx),
		Component::Loading => loading::view(window, cx),
		Component::Snackbars => snackbars::view(window, cx),
		Component::Tooltips => tooltips::view(window, cx),
		Component::TopAppBars => top_app_bars::view(window, cx),
		Component::Toolbars => toolbars::view(window, cx),
		Component::NavigationBar => navigation_bar::view(window, cx),
		Component::NavigationRail => navigation_rail::view(window, cx),
		Component::NavigationDrawer => navigation_drawer::view(window, cx),
		Component::Tabs => tabs::view(window, cx),
		Component::Search => search::view(window, cx),
		Component::TextFields => text_fields::view(window, cx),
		Component::Color => colors::view(window, cx),
		Component::Typography => typography::view(window, cx),
		Component::Shapes => shapes::view(window, cx),
	}
}
