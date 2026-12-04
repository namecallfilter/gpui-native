# The app's library finds these by name.
-keep class io.github.namecallfilter.gpui.Bridge { *; }
-keepclassmembers class io.github.namecallfilter.gpui.GpuiView {
	long measureNode(int, int, float, int, float);
	void scrollContent(int, float, float);
	void nativeViewInsets(int, float, float, float, float);
}
