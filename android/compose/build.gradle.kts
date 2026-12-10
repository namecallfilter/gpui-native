plugins {
	id("com.android.application")
	id("org.jetbrains.kotlin.plugin.compose")
}

// Four of the examples written in Jetpack Compose, which gpui-native is benchmarked against.
android {
	namespace = "io.github.namecallfilter.gpui.compose"
	// Compose 1.13 compiles against 37.1.
	compileSdk {
		version = release(37) { minorApiLevel = 1 }
	}

	defaultConfig {
		minSdk = 29
		targetSdk = 37
		versionCode = 1
		versionName = "0.0.0"
	}

	// Each screen is an app of its own, as each example is, so that R8 keeps only what that screen uses.
	flavorDimensions += "screen"
	productFlavors {
		for (screen in listOf("hello", "chat", "feed", "form")) {
			create(screen) {
				applicationId = "io.github.namecallfilter.gpui.compose.$screen"
				manifestPlaceholders["label"] = "Compose " + screen.replaceFirstChar(Char::uppercase)
				manifestPlaceholders["theme"] = if (screen == "form") "@style/LightBars" else "@android:style/Theme.DeviceDefault.NoActionBar"
			}
		}
	}

	buildTypes {
		release {
			isMinifyEnabled = true
			// Signed with the debug key so that the benchmarks can install it.
			signingConfig = signingConfigs.getByName("debug")
		}
	}

	buildFeatures {
		compose = true
	}
}

dependencies {
	implementation(platform("androidx.compose:compose-bom:2026.11.01"))
	implementation("androidx.compose.foundation:foundation")
	implementation("androidx.activity:activity-compose:1.13.0")
}
