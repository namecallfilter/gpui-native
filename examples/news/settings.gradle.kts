pluginManagement {
	includeBuild("../../android/gradle-plugin")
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

rootProject.name = "news"

// The host is built from this checkout, so that it speaks the same wire format as the app's library.
includeBuild("../../android") {
	dependencySubstitution {
		substitute(module("io.github.namecallfilter.gpui:host")).using(project(":host"))
	}
}
include(":app")
