plugins {
	id("com.android.application")
	id("org.jetbrains.kotlin.plugin.compose")
}

// The screens of `benchmarks/gpui` in Jetpack Compose. The root project builds it as it builds `:gpui`.
android {
	namespace = "io.github.namecallfilter.gpui.bench.compose"
	// Compose 1.13 compiles against 37.1.
	compileSdk {
		version = release(37) { minorApiLevel = 1 }
	}

	defaultConfig {
		applicationId = "io.github.namecallfilter.gpui.bench.compose"
		minSdk = 29
		targetSdk = 37
		versionCode = 1
		versionName = "0.0.0"
	}

	buildFeatures {
		compose = true
	}
}

dependencies {
	implementation(platform("androidx.compose:compose-bom:2026.11.01"))
	implementation("androidx.compose.material3:material3")
	implementation("androidx.activity:activity-compose:1.13.0")
	// The image loader that the gpui host loads images with, at the version it does.
	implementation("io.coil-kt.coil3:coil-compose:3.6.3")
	implementation("androidx.profileinstaller:profileinstaller:1.4.1")
}
