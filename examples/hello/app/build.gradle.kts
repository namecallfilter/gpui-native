plugins {
	id("com.android.application")
	id("io.github.namecallfilter.gpui")
}

android {
	namespace = "io.github.namecallfilter.gpui.example.hello"
	compileSdk = 37

	defaultConfig {
		applicationId = "io.github.namecallfilter.gpui.example.hello"
		minSdk = 29
		targetSdk = 37
		versionCode = 1
		versionName = "0.1.0"
	}

	// Lint finds the host's call that posts a notification in every app, but the host posts one only for an app that
	// asks it to, which then holds POST_NOTIFICATIONS itself.
	lint {
		disable += "NotificationPermission"
	}
}

gpui {
	cargoPackage = "hello"
}

dependencies {
	implementation("io.github.namecallfilter.gpui:host")
}
