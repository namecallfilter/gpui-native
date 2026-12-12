import org.gradle.api.tasks.testing.logging.TestExceptionFormat

plugins {
	`kotlin-dsl`
}

dependencies {
	// Bundle AGP and a newer Kotlin Gradle plugin (required by Coil in the host API); keep KGP runtimeOnly
	// so this plugin does not compile against a newer Kotlin version than Gradle's embedded Kotlin.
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
