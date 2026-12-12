plugins {
	id("com.android.test")
}

// Measures `:gpui` and `:compose` on a device. `benchmark` runs the benchmarks against both apps' release builds,
// minified with R8 and installed with their baseline profiles. `nonMinified` runs `BaselineProfileGenerator` against
// their builds without R8, and `copyBaselineProfiles` then checks what it recorded into each app.
android {
	namespace = "io.github.namecallfilter.gpui.bench.macrobenchmark"
	compileSdk = 37

	defaultConfig {
		minSdk = 29
		targetSdk = 37
		testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
	}

	buildTypes {
		for (name in listOf("benchmark", "nonMinified")) {
			create(name) {
				isDebuggable = true
				signingConfig = signingConfigs.getByName("debug")
				matchingFallbacks += "release"
			}
		}
	}

	// AGP installs this app with the tests. The tests start `:gpui` too, which each run installs below.
	targetProjectPath = ":compose"
	experimentalProperties["android.experimental.self-instrumenting"] = true
}

androidComponents {
	beforeVariants(selector().withBuildType("debug")) { it.enable = false }
	onVariants { variant ->
		val rules = if (variant.buildType == "nonMinified") "BaselineProfile" else "Macrobenchmark"
		variant.instrumentationRunnerArguments.put("androidx.benchmark.enabledRules", rules)
	}
}

dependencies {
	implementation("androidx.benchmark:benchmark-macro-junit4:1.5.0")
	implementation("androidx.test.ext:junit:1.3.0")
	implementation("androidx.test.uiautomator:uiautomator:2.4.1")
}

tasks.matching { it.name == "connectedBenchmarkAndroidTest" }.configureEach { dependsOn(":gpui:installRelease") }
tasks.matching { it.name == "connectedNonMinifiedAndroidTest" }.configureEach { dependsOn(":gpui:installNonMinified") }

tasks.register("copyBaselineProfiles") {
	description = "Copies the baseline profiles that the last connectedNonMinifiedAndroidTest recorded into each app."
	mustRunAfter(tasks.matching { it.name == "connectedNonMinifiedAndroidTest" })
	val outputs = layout.buildDirectory.dir("outputs/connected_android_test_additional_output/nonMinified")
	val apps = mapOf("Gpui" to rootDir.resolve("gpui/app"), "Compose" to rootDir.resolve("compose"))
	doLast {
		for ((app, module) in apps) {
			val recorded = outputs.get().asFileTree.filter { it.name.endsWith("generate_${app}_-baseline-prof.txt") }
			recorded.singleFile.copyTo(module.resolve("src/main/baseline-prof.txt"), overwrite = true)
		}
	}
}
