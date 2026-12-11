buildscript {
	repositories {
		mavenCentral()
	}
	dependencies {
		// Coil is built with a newer Kotlin than the one the Android plugin compiles with unless it
		// is given another.
		classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.10")
	}
}

plugins {
	// Brings the Android Gradle plugin, of the version that it is built against.
	id("io.github.namecallfilter.gpui") apply false
	id("org.jetbrains.kotlin.plugin.compose") version "2.4.10" apply false
}
