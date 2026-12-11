plugins {
	`kotlin-dsl`
}

dependencies {
	// A build that applies this plugin gets the Android Gradle plugin that the host is built with.
	implementation("com.android.tools.build:gradle:9.2.0")
	testImplementation("junit:junit:4.13.2")
}

gradlePlugin {
	plugins {
		create("gpui") {
			id = "io.github.namecallfilter.gpui"
			implementationClass = "io.github.namecallfilter.gpui.gradle.GpuiPlugin"
		}
	}
}
