pluginManagement {
	includeBuild("gradle-plugin")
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

rootProject.name = "gpui-native"

include(":host")
include(":examples")
include(":compose")
// The Android halves of the plugins in `plugins/`.
include(":webview")
project(":webview").projectDir = file("../plugins/webview/android")
