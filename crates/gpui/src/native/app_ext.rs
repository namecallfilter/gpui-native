use crate::element::seal::Sealed;
use crate::image_location::ImageLocation;
use crate::native::system_method::{
	HapticFeedback, OpenCustomTab, PerformHapticFeedback, PrefetchImage, ShowToast, ToastDuration,
};
use crate::native::window_controls::{ScreenOrientation, SetKeepScreenOn, SetScreenOrientation};
use crate::native::{HostCall, HostItems, HostMethod, HostStream};
use crate::{App, ImageSource};

/// What this engine adds to [`App`]: the app's own Android code, Custom Tabs, haptic feedback,
/// toasts, images that are loaded ahead, whether the screen stays on and which way up it is.
pub trait AppExt: Sealed {
	/// Calls `method` on Android's main thread, once the turn that this is called in ends. The
	/// methods that an app calls are started in the order it called them.
	///
	/// The call goes on while no Activity shows the app and while one is made in place of
	/// another, unless the method itself needs the Activity. Dropping what this returns cancels the
	/// call.
	fn call_host<M: HostMethod>(&self, method: &M) -> HostCall<M::Output>;

	/// Opens `stream` on Android's main thread, once the turn that this is called in ends.
	///
	/// It stays open as a call goes on, and is closed by dropping what this returns.
	fn open_host_stream<S: HostStream>(&self, stream: &S) -> HostItems<S::Item>;

	/// Opens the web page at `url` in a Custom Tab of the user's browser, which is shown over the
	/// Activity that shows the app and goes back to it. A browser that has no Custom Tabs opens the
	/// page as [`App::open_url`] has it do, and a page that does not open is logged.
	#[track_caller]
	fn open_custom_tab(&self, url: &str);

	/// Has the device give `feedback`, once the turn that this is called in ends.
	///
	/// A device that has no vibrator and one whose user has turned touch feedback off give none.
	#[track_caller]
	fn perform_haptic_feedback(&self, feedback: HapticFeedback);

	/// Shows `text` in a toast of Android's for `duration`, after the toasts that are shown or waiting.
	///
	/// It needs no Activity, but Android drops the toast of an app in the background that may not post
	/// notifications.
	#[track_caller]
	fn show_toast(&self, text: &str, duration: ToastDuration);

	/// Has the host load the image at `source` and keep it, for an element that shows it later, once
	/// the turn that this is called in ends. An image that cannot be loaded is logged, and loaded
	/// again for an element that shows it.
	///
	/// The image is kept in memory and, if it comes from the network, on disk, until there are too
	/// many that were used since. An [`img`](crate::img) shows one that is in memory at once. An
	/// animated image is kept on disk only, and nothing is loaded for an image that the app has in
	/// memory itself.
	#[track_caller]
	fn prefetch_image(&self, source: impl Into<ImageSource>);

	/// Keeps the screen on while an Activity that shows the app is in sight, if `keep_on`, or lets
	/// it turn off as the user's settings have it. It holds until the app sets it again, in each
	/// Activity that shows the app.
	#[track_caller]
	fn set_keep_screen_on(&self, keep_on: bool);

	/// Locks the screen to `orientation` while an Activity that shows the app is in front, or
	/// unlocks it with `None`, which leaves it as the `android:screenOrientation` of the Activity's
	/// manifest entry has it. It holds until the app sets it again, in each Activity that shows
	/// the app.
	///
	/// Android ignores it in split screen and, from Android 16 on for an app that targets that
	/// version or later, on a screen at least 600 dp across. The window's
	/// [`viewport_size`](crate::Window::viewport_size) says which way up it is.
	#[track_caller]
	fn set_screen_orientation(&self, orientation: Option<ScreenOrientation>);
}

impl Sealed for App {}

impl AppExt for App {
	fn call_host<M: HostMethod>(&self, method: &M) -> HostCall<M::Output> {
		self.host_requests.call(method)
	}

	fn open_host_stream<S: HostStream>(&self, stream: &S) -> HostItems<S::Item> {
		self.host_requests.open_stream(stream)
	}

	fn open_custom_tab(&self, url: &str) {
		self.tell_host(&OpenCustomTab { url });
	}

	fn perform_haptic_feedback(&self, feedback: HapticFeedback) {
		self.tell_host(&PerformHapticFeedback {
			feedback: feedback as i32,
		});
	}

	fn show_toast(&self, text: &str, duration: ToastDuration) {
		self.tell_host(&ShowToast {
			text,
			duration: duration as i32,
		});
	}

	fn prefetch_image(&self, source: impl Into<ImageSource>) {
		if let ImageLocation::Uri(uri) = source.into().location()
			&& !uri.is_empty()
		{
			self.tell_host(&PrefetchImage { uri: &uri });
		}
	}

	fn set_keep_screen_on(&self, keep_on: bool) {
		self.tell_host(&SetKeepScreenOn { keep_on });
	}

	fn set_screen_orientation(&self, orientation: Option<ScreenOrientation>) {
		self.tell_host(&SetScreenOrientation { orientation });
	}
}
