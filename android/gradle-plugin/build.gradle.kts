import org.gradle.api.tasks.testing.logging.TestExceptionFormat

plugins {
	`kotlin-dsl`
}

dependencies {
	// A build that applies this plugin gets the Android Gradle plugin that the host is built with, and the Kotlin
	// Gradle plugin that the Android plugin compiles Kotlin with: Coil, which the host's API has, is built with a newer
	// Kotlin than the Android plugin's own. The Kotlin plugin is not compiled against, as it is newer than the Kotlin
	// that compiles this one.
	implementation("com.android.tools.build:gradle:9.2.0")
	runtimeOnly("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.10")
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
