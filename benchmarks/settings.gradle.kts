pluginManagement {
	includeBuild("../android/gradle-plugin")
	repositories {
		google()
		mavenCentral()
		gradlePluginPortal()
	}
}

dependencyResolutionManagement {
	repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
	repositories {
		google()
		mavenCentral()
	}
}

rootProject.name = "benchmarks"

// The host is built from this checkout, so that it speaks the same wire format as the app's library.
includeBuild("../android") {
	dependencySubstitution {
		substitute(module("io.github.namecallfilter.gpui:host")).using(project(":host"))
	}
}

include(":gpui", ":compose", ":macrobenchmark")
// The Cargo package is `gpui/`, and its Android app is in it, as an example's is.
project(":gpui").projectDir = file("gpui/app")
