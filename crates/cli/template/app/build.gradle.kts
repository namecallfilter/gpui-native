plugins {
	id("com.android.application")
	id("io.github.namecallfilter.gpui")
}

android {
	namespace = "com.example.{{library}}"
	compileSdk = 37

	defaultConfig {
		applicationId = "com.example.{{library}}"
		minSdk = 29
		targetSdk = 37
		versionCode = 1
		versionName = "0.1.0"
	}
}

gpui {
	cargoPackage = "{{name}}"
}

dependencies {
	implementation("io.github.namecallfilter.gpui:host")
}
