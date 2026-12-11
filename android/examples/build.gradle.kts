import javax.inject.Inject
import org.gradle.process.ExecOperations

plugins {
	id("com.android.application")
}

android {
	namespace = "io.github.namecallfilter.gpui.examples"
	compileSdk = 37

	defaultConfig {
		minSdk = 29
		targetSdk = 37
		versionCode = 1
		versionName = "0.0.0"
		testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
		// A test whose body does not end fails by name after this long. A test that waits longer says so
		// with `@Test(timeout = ...)`.
		testInstrumentationRunnerArguments["timeout_msec"] = "120000"
	}

	// Each example is an app of its own, whose library is the Cargo package of the same name in
	// `examples/`. Android draws the theme's window background before an example's first frame, and
	// its scrollbars and, before Android 12, the glow at the end of a scroll in the theme's colors.
	// The window is drawn under the system bars. So an example whose root is white takes a light
	// theme with dark icons on the status bar, and `environment` and `gallery`, whose roots are light
	// in light mode, one that is light, with dark icons, in light mode.
	val white = setOf("animation", "back", "background", "bars", "bridge", "canvas", "decoration", "drag", "effects", "elevation", "form", "fonts", "gestures", "icons", "images", "intents", "layout", "lifecycle", "locale", "measure", "morph", "navigation", "overflow", "overlay", "palette", "paragraphs", "presence", "primitives", "reflow", "ripple", "login", "shapes", "storage", "targets", "text", "transform", "values", "visibility")
	flavorDimensions += "example"
	productFlavors {
		for (example in listOf("hello", "counter", "queue", "touch", "scroll", "list", "lanes", "chat", "feed", "text", "images", "icons", "layout", "focus", "decoration", "accessibility", "video", "measure", "visibility", "input", "back", "canvas", "lifecycle", "environment", "transform", "fields", "ripple", "palette", "transition", "values", "overlay", "bars", "reflow", "gallery", "presence", "animation", "shapes", "morph", "drag", "targets", "elevation", "overflow", "form", "fonts", "bridge", "primitives", "intents", "background", "locale", "gestures", "effects", "desktop", "storage", "login", "navigation", "paragraphs")) {
			create(example) {
				applicationId = "io.github.namecallfilter.gpui.$example"
				manifestPlaceholders["library"] = example
				manifestPlaceholders["label"] = example.replaceFirstChar(Char::uppercase)
				manifestPlaceholders["theme"] = when (example) {
					in white -> "@style/LightBars"
					"environment", "gallery" -> "@style/LightBarsByDay"
					else -> "@android:style/Theme.DeviceDefault.NoActionBar"
				}
			}
		}
	}

	buildTypes {
		release {
			isMinifyEnabled = true
			// Signed with the debug key so that the benchmarks can install it.
			signingConfig = signingConfigs.getByName("debug")
		}
	}

	// The tests run on Android 10 as well as the newest, so lint checks their calls to the platform against minSdk. It
	// checks nothing else, in any of the examples' sources, as the video example's own fails media3's opt-in check.
	lint {
		checkOnly += "NewApi"
		checkTestSources = true
	}
}

dependencies {
	implementation(project(":host"))
	androidTestImplementation("androidx.core:core:1.16.0")
	androidTestImplementation("androidx.recyclerview:recyclerview:1.4.0")
	androidTestImplementation("androidx.test:core:1.7.0")
	androidTestImplementation("androidx.test:runner:1.7.0")
	androidTestImplementation("androidx.test.ext:junit:1.3.0")
	androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
	"backgroundImplementation"("androidx.work:work-runtime:2.11.2")
	// The Credential Manager before Android 14.
	"loginImplementation"("androidx.credentials:credentials-play-services-auth:1.6.0")
	"videoImplementation"("androidx.media3:media3-exoplayer:1.11.1")
	"videoImplementation"("androidx.media3:media3-ui:1.11.1")
}

/** Builds a package's Rust library for each of `abis` with `cargo ndk`, which finds the NDK itself. */
abstract class CargoNdk : DefaultTask() {
	@get:Input
	abstract val cargoPackage: Property<String>

	@get:Input
	abstract val release: Property<Boolean>

	// The app's minSdk. The engine's library calls Android's `ATrace_*`, which no platform library before 23 has.
	@get:Input
	abstract val platform: Property<Int>

	@get:Input
	abstract val abis: ListProperty<String>

	@get:Internal
	abstract val workspace: DirectoryProperty

	@get:OutputDirectory
	abstract val jniLibs: DirectoryProperty

	@get:Inject
	abstract val exec: ExecOperations

	@TaskAction
	fun build() {
		val profile = if (release.get()) listOf("--release") else emptyList()
		// A library left from a build for other ABIs would be packaged as it was.
		jniLibs.get().asFile.deleteRecursively()
		exec.exec {
			workingDir = workspace.get().asFile
			commandLine(
				listOf("cargo", "ndk", "--platform", platform.get().toString()) + abis.get().flatMap { listOf("-t", it) } + listOf("-o", jniLibs.get().asFile.path) +
					listOf("build", "-p", cargoPackage.get()) + profile,
			)
		}
	}
}

// AGP's `lint` runs on one variant, and each example's tests are in its own variant alone.
val lintDebug = tasks.register("lintDebug") {
	group = "verification"
	description = "Runs lint on every example's debug variant."
}

val compileDebugAndroidTestKotlin = tasks.register("compileDebugAndroidTestKotlin") {
	group = "verification"
	description = "Compiles every example's device tests."
}

androidComponents {
	onVariants { variant ->
		val variantName = variant.name.replaceFirstChar(Char::uppercase)
		if (variant.buildType == "debug") {
			lintDebug.configure { dependsOn("lint$variantName") }
			compileDebugAndroidTestKotlin.configure { dependsOn("compile${variantName}AndroidTestKotlin") }
		}
		val cargo = tasks.register<CargoNdk>("cargo$variantName") {
			cargoPackage = variant.flavorName
			release = variant.buildType == "release"
			platform = variant.minSdk.apiLevel
			abis = providers.gradleProperty("abis").orElse("arm64-v8a,x86_64").map { it.split(',') }
			workspace = rootDir.resolve("..")
			// Cargo decides what is out of date.
			outputs.upToDateWhen { false }
		}
		variant.sources.jniLibs?.addGeneratedSourceDirectory(cargo, CargoNdk::jniLibs)
	}
}
