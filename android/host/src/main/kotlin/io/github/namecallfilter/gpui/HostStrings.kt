package io.github.namecallfilter.gpui

import android.content.res.Resources

/** The strings that the app is given in the user's language, in the order of the fields of its `HostStrings`. */
internal fun hostStrings(resources: Resources): List<String> = HOST_STRINGS.map(resources::getString)

private val HOST_STRINGS = intArrayOf(
	R.string.gpui_bottom_sheet,
	R.string.gpui_drag_handle,
	R.string.gpui_dialog,
	R.string.gpui_alert,
	R.string.gpui_dismiss,
	R.string.gpui_navigation_rail,
	R.string.gpui_navigation_menu,
	R.string.gpui_tooltip,
	R.string.gpui_range_start,
	R.string.gpui_range_end,
	R.string.gpui_side_sheet,
	R.string.gpui_menu_expanded,
	R.string.gpui_menu_collapsed,
	R.string.gpui_toggle_dropdown_menu,
	R.string.gpui_search,
	R.string.gpui_suggestions_available,
	R.string.gpui_date_picker_title,
	R.string.gpui_date_picker_headline,
	R.string.gpui_date_picker_switch_to_year_selection,
	R.string.gpui_date_picker_switch_to_day_selection,
	R.string.gpui_date_picker_switch_to_next_month,
	R.string.gpui_date_picker_switch_to_previous_month,
	R.string.gpui_date_picker_navigate_to_year_description,
	R.string.gpui_date_picker_headline_description,
	R.string.gpui_date_picker_no_selection_description,
	R.string.gpui_date_picker_today_description,
	R.string.gpui_date_picker_year_picker_pane_title,
	R.string.gpui_date_input_title,
	R.string.gpui_date_input_headline,
	R.string.gpui_date_input_label,
	R.string.gpui_date_input_headline_description,
	R.string.gpui_date_input_no_input_description,
	R.string.gpui_date_input_invalid_not_allowed,
	R.string.gpui_date_input_invalid_for_pattern,
	R.string.gpui_date_input_invalid_year_range,
	R.string.gpui_date_picker_switch_to_calendar_mode,
	R.string.gpui_date_picker_switch_to_input_mode,
)
