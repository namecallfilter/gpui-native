plugins {
	id("com.android.library")
}

// The Android half of the `gpui-native-webview` crate, which the app's Android build depends on.
android {
	namespace = "io.github.namecallfilter.gpui.webview"
	compileSdk = 37

	defaultConfig {
		minSdk = 29
	}

	lint {
		checkOnly += "NewApi"
	}
}

dependencies {
	implementation(project(":host"))
}
