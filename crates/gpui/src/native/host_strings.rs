use crate::SharedString;

/// What UI that comes and goes says of itself to accessibility services where the app gives it no
/// words of its own, as Material's components have it, in the user's language. The host has each
/// as an Android string resource with Compose's or Material Components for Android's
/// translations.
///
/// See [`WindowExt::host_strings`](super::WindowExt::host_strings).
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct HostStrings {
	/// The title of a bottom sheet's pane, "Bottom Sheet" in English.
	pub bottom_sheet: SharedString,
	/// The label of a bottom sheet's drag handle, "Drag handle" in English.
	pub drag_handle: SharedString,
	/// The title of a dialog's pane, "Dialog" in English.
	pub dialog: SharedString,
	/// The title of a snackbar's pane, "Alert" in English.
	pub alert: SharedString,
	/// The label of the button that dismisses a snackbar, "Dismiss" in English.
	pub dismiss: SharedString,
	/// The title of an expanded navigation rail's pane, "Navigation rail" in English.
	pub navigation_rail: SharedString,
	/// The title of a navigation drawer's pane, "Navigation menu" in English.
	pub navigation_menu: SharedString,
	/// The title of a tooltip's pane, "Tooltip" in English.
	pub tooltip: SharedString,
	/// The label of the thumb at the start of a range slider, "Range start" in English.
	pub range_start: SharedString,
	/// The label of the thumb at the end of a range slider, "Range end" in English.
	pub range_end: SharedString,
	/// The title of a side sheet's pane, "Side Sheet" in English.
	pub side_sheet: SharedString,
	/// What an exposed dropdown menu's toggle says while its menu is shown, "Expanded" in
	/// English.
	pub menu_expanded: SharedString,
	/// What an exposed dropdown menu's toggle says while its menu is hidden, "Collapsed" in
	/// English.
	pub menu_collapsed: SharedString,
	/// The label of an exposed dropdown menu's toggle, "Toggle dropdown menu" in English.
	pub toggle_dropdown_menu: SharedString,
	/// The label of a search bar's field, "Search" in English.
	pub search: SharedString,
	/// What a search bar's field says while its suggestions are shown, "Suggestions below" in
	/// English.
	pub suggestions_available: SharedString,
	/// The title of a date picker, "Select date" in English.
	pub date_picker_title: SharedString,
	/// A date picker's headline while no date is selected, "Selected date" in English.
	pub date_picker_headline: SharedString,
	/// What a date picker's year menu button says while the days are shown, "Activate to change the
	/// year" in English.
	pub date_picker_switch_to_year_selection: SharedString,
	/// What a date picker's year menu button says while the years are shown, "Activate to change
	/// month and date" in English.
	pub date_picker_switch_to_day_selection: SharedString,
	/// The label of a date picker's button to the next month, "Change to next month" in English.
	pub date_picker_switch_to_next_month: SharedString,
	/// The label of a date picker's button to the previous month, "Change to previous month" in
	/// English.
	pub date_picker_switch_to_previous_month: SharedString,
	/// The label of a year in a date picker's years, "Navigate to year %1$s" in English, where
	/// `%1$s` is the year.
	pub date_picker_navigate_to_year_description: SharedString,
	/// What a date picker's headline says, "Current selection: %1$s" in English, where `%1$s` is
	/// the selected date.
	pub date_picker_headline_description: SharedString,
	/// What a date picker's headline says is selected while no date is, "None" in English.
	pub date_picker_no_selection_description: SharedString,
	/// What a date picker says before today's date, "Today" in English.
	pub date_picker_today_description: SharedString,
	/// The title of a date picker's pane of years, "Year picker visible" in English.
	pub date_picker_year_picker_pane_title: SharedString,
	/// The title of a date input, "Select date" in English.
	pub date_input_title: SharedString,
	/// A date input's headline while no date is entered, "Entered date" in English.
	pub date_input_headline: SharedString,
	/// The label of a date input's field, "Date" in English.
	pub date_input_label: SharedString,
	/// What a date input's headline says, "Entered date: %1$s" in English, where `%1$s` is the
	/// entered date.
	pub date_input_headline_description: SharedString,
	/// What a date input's headline says is entered while no date is, "None" in English.
	pub date_input_no_input_description: SharedString,
	/// The error of a date that cannot be selected, "Date not allowed: %1$s" in English, where
	/// `%1$s` is the date.
	pub date_input_invalid_not_allowed: SharedString,
	/// The error of a date that does not parse, "Date does not match expected pattern: %1$s" in
	/// English, where `%1$s` is the pattern.
	pub date_input_invalid_for_pattern: SharedString,
	/// The error of a date out of the years that can be selected, "Date out of expected year range
	/// %1$s - %2$s" in English, where `%1$s` and `%2$s` are the first year and the last.
	pub date_input_invalid_year_range: SharedString,
	/// The label of a date input's button to a date picker, "Switch to calendar input mode" in
	/// English.
	pub date_picker_switch_to_calendar_mode: SharedString,
	/// The label of a date picker's button to a date input, "Switch to text input mode" in English.
	pub date_picker_switch_to_input_mode: SharedString,
}

impl Default for HostStrings {
	/// The strings in English, which a window has until a host gives it others.
	fn default() -> Self {
		Self {
			bottom_sheet: "Bottom Sheet".into(),
			drag_handle: "Drag handle".into(),
			dialog: "Dialog".into(),
			alert: "Alert".into(),
			dismiss: "Dismiss".into(),
			navigation_rail: "Navigation rail".into(),
			navigation_menu: "Navigation menu".into(),
			tooltip: "Tooltip".into(),
			range_start: "Range start".into(),
			range_end: "Range end".into(),
			side_sheet: "Side Sheet".into(),
			menu_expanded: "Expanded".into(),
			menu_collapsed: "Collapsed".into(),
			toggle_dropdown_menu: "Toggle dropdown menu".into(),
			search: "Search".into(),
			suggestions_available: "Suggestions below".into(),
			date_picker_title: "Select date".into(),
			date_picker_headline: "Selected date".into(),
			date_picker_switch_to_year_selection: "Activate to change the year".into(),
			date_picker_switch_to_day_selection: "Activate to change month and date".into(),
			date_picker_switch_to_next_month: "Change to next month".into(),
			date_picker_switch_to_previous_month: "Change to previous month".into(),
			date_picker_navigate_to_year_description: "Navigate to year %1$s".into(),
			date_picker_headline_description: "Current selection: %1$s".into(),
			date_picker_no_selection_description: "None".into(),
			date_picker_today_description: "Today".into(),
			date_picker_year_picker_pane_title: "Year picker visible".into(),
			date_input_title: "Select date".into(),
			date_input_headline: "Entered date".into(),
			date_input_label: "Date".into(),
			date_input_headline_description: "Entered date: %1$s".into(),
			date_input_no_input_description: "None".into(),
			date_input_invalid_not_allowed: "Date not allowed: %1$s".into(),
			date_input_invalid_for_pattern: "Date does not match expected pattern: %1$s".into(),
			date_input_invalid_year_range: "Date out of expected year range %1$s - %2$s".into(),
			date_picker_switch_to_calendar_mode: "Switch to calendar input mode".into(),
			date_picker_switch_to_input_mode: "Switch to text input mode".into(),
		}
	}
}
