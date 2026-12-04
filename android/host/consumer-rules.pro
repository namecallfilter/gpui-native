# The app's library finds these by name.
-keep class io.github.namecallfilter.gpui.Bridge { *; }
-keepclassmembers class io.github.namecallfilter.gpui.GpuiView {
	long measureText(int, float);
	void scrollContent(int, float, float);
}
