use crate::SharedString;

/// What UI that comes and goes says of itself to accessibility services where the app gives it no
/// words of its own, as Material's components have it, in the user's language. The host has each
/// as an Android string resource with Compose Material 3's translations.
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
		}
	}
}
