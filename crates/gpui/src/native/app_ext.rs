use crate::App;
use crate::element::seal::Sealed;
use crate::native::system_method::{
	HapticFeedback, OpenCustomTab, PerformHapticFeedback, ShowToast, ToastDuration,
};
use crate::native::{HostCall, HostItems, HostMethod, HostStream};

/// What this engine adds to [`App`]: the app's own Android code, Custom Tabs, haptic feedback and
/// toasts.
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
}
