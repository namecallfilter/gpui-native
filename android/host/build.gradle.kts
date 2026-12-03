plugins {
	id("com.android.library")
}

android {
	namespace = "io.github.namecallfilter.gpui"
	compileSdk = 37

	defaultConfig {
		minSdk = 26
		consumerProguardFiles("consumer-rules.pro")
	}
}
