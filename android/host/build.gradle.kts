plugins {
	id("com.android.library")
}

android {
	namespace = "io.github.namecallfilter.gpui"
	compileSdk = 37

	defaultConfig {
		minSdk = 29
		consumerProguardFiles("consumer-rules.pro")
	}

	lint {
		checkOnly += "NewApi"
	}
}

dependencies {
	implementation("androidx.core:core:1.16.0")
	implementation("androidx.recyclerview:recyclerview:1.4.0")
	// An app sets up the image loader that the host uses through Coil's own API.
	api("io.coil-kt.coil3:coil:3.6.3")
	implementation("io.coil-kt.coil3:coil-network-okhttp:3.6.3")
	testImplementation("junit:junit:4.13.2")
}
