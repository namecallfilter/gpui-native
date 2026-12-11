package io.github.namecallfilter.gpui.gradle

import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.provider.Property
import org.gradle.kotlin.dsl.assign
import org.gradle.kotlin.dsl.create
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.register

/**
 * Builds an Android app's Rust library with `cargo ndk` and packages it in each of the app's APKs and bundles.
 *
 * Each variant has a task, `cargo<Variant>`, that builds the library with Cargo's release profile for a variant that
 * is not debuggable and its dev profile for one that is. It builds for the ABIs of the Gradle property `abis`,
 * `arm64-v8a,x86_64` by default, so `-Pabis=x86_64` builds for an emulator alone.
 */
class GpuiPlugin : Plugin<Project> {
	override fun apply(project: Project) {
		val gpui = project.extensions.create<GpuiExtension>("gpui")
		project.pluginManager.withPlugin("com.android.application") {
			project.extensions.getByType<ApplicationAndroidComponentsExtension>().onVariants { variant ->
				val cargo = project.tasks.register<CargoNdk>("cargo${variant.name.replaceFirstChar(Char::uppercase)}") {
					cargoPackage.convention(gpui.cargoPackage)
					release = !variant.debuggable
					platform = variant.minSdk.apiLevel
					abis = project.providers.gradleProperty("abis").orElse("arm64-v8a,x86_64").map { it.split(',') }
					workingDir = project.layout.projectDirectory
				}
				variant.sources.jniLibs?.addGeneratedSourceDirectory(cargo, CargoNdk::jniLibs)
			}
		}
	}
}

/** The `gpui` extension of an app's project. */
interface GpuiExtension {
	/**
	 * The Cargo package whose `cdylib` is the app's library. Cargo runs in the app's project directory, so the package
	 * is there or in the workspace of a directory above it.
	 */
	val cargoPackage: Property<String>
}
