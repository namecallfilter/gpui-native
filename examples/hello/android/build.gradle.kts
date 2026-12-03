import javax.inject.Inject
import org.gradle.process.ExecOperations

plugins {
	id("com.android.application")
}

android {
	namespace = "io.github.namecallfilter.gpui.hello"
	compileSdk = 37

	defaultConfig {
		applicationId = "io.github.namecallfilter.gpui.hello"
		minSdk = 26
		targetSdk = 37
		versionCode = 1
		versionName = "0.0.0"
		testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
	}

	buildTypes {
		release {
			isMinifyEnabled = true
		}
	}
}

dependencies {
	implementation(project(":host"))
	androidTestImplementation("androidx.test:core:1.7.0")
	androidTestImplementation("androidx.test:runner:1.7.0")
	androidTestImplementation("androidx.test.ext:junit:1.3.0")
}

/** Builds the app's Rust library for each ABI with `cargo ndk`, which finds the NDK itself. */
abstract class CargoNdk : DefaultTask() {
	@get:Input
	abstract val release: Property<Boolean>

	@get:Internal
	abstract val workspace: DirectoryProperty

	@get:OutputDirectory
	abstract val jniLibs: DirectoryProperty

	@get:Inject
	abstract val exec: ExecOperations

	@TaskAction
	fun build() {
		val profile = if (release.get()) listOf("--release") else emptyList()
		exec.exec {
			workingDir = workspace.get().asFile
			commandLine(
				listOf("cargo", "ndk", "-t", "arm64-v8a", "-t", "x86_64", "-o", jniLibs.get().asFile.path) +
					listOf("build", "-p", "hello") + profile,
			)
		}
	}
}

androidComponents {
	onVariants { variant ->
		val cargo = tasks.register<CargoNdk>("cargo${variant.name.replaceFirstChar(Char::uppercase)}") {
			release = variant.buildType == "release"
			workspace = rootDir.resolve("..")
			// Cargo decides what is out of date.
			outputs.upToDateWhen { false }
		}
		variant.sources.jniLibs?.addGeneratedSourceDirectory(cargo, CargoNdk::jniLibs)
	}
}
