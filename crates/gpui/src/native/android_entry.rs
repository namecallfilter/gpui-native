/// Makes a function the app's entry point on Android: the host runs it once per process, on the
/// app thread.
///
/// The function creates the [`Application`](crate::Application) and runs it, as `main` does on
/// desktop, so it does not return. The app's crate is built as a `cdylib`, which the host's
/// `Activity` loads by name. A library without an entry point fails to load, with an
/// `UnsatisfiedLinkError` that names `gpui_native_android_main`.
///
/// # Examples
///
/// ```
/// use gpui::Application;
///
/// fn app() {
/// 	Application::new().run(|_cx| {
/// 		// Open the app's window.
/// 	});
/// }
///
/// gpui::native::android_entry!(app);
/// ```
#[doc(hidden)]
#[macro_export]
macro_rules! __android_entry {
	($main:path) => {
		#[unsafe(no_mangle)]
		fn gpui_native_android_main() {
			$main();
		}
	};
}
