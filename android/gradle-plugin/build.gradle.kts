import org.gradle.api.tasks.testing.logging.TestExceptionFormat

plugins {
	`kotlin-dsl`
}

dependencies {
	// A build that applies this plugin gets the Android Gradle plugin that the host is built with.
	implementation("com.android.tools.build:gradle:9.2.0")
	testImplementation("junit:junit:4.13.2")
}

tasks.test {
	// A failed build's message has its output, which CI keeps only in its log.
	testLogging.exceptionFormat = TestExceptionFormat.FULL
}

gradlePlugin {
	plugins {
		create("gpui") {
			id = "io.github.namecallfilter.gpui"
			implementationClass = "io.github.namecallfilter.gpui.gradle.GpuiPlugin"
		}
	}
}
