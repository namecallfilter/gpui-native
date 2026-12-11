package io.github.namecallfilter.gpui.gradle

import java.io.File
import java.util.zip.ZipFile
import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GpuiPluginTest {
	@get:Rule
	val project = TemporaryFolder()

	@Before
	fun writeApp() {
		project.newFile("settings.gradle.kts").writeText(
			"""
			dependencyResolutionManagement {
				repositories {
					google()
					mavenCentral()
				}
			}

			rootProject.name = "app"
			""".trimIndent(),
		)
		project.newFile("build.gradle.kts").writeText(
			"""
			plugins {
				id("com.android.application")
				id("io.github.namecallfilter.gpui")
			}

			android {
				namespace = "com.example.fixture"
				compileSdk = 37
				defaultConfig {
					minSdk = 29
					versionCode = 1
				}
				// The stand-in's libraries are no ELF files to strip.
				packaging.jniLibs.keepDebugSymbols += "**/*.so"
			}

			gpui {
				cargoPackage = "fixture-app"
			}
			""".trimIndent(),
		)
		project.newFolder("src", "main")
		project.newFile("src/main/AndroidManifest.xml").writeText("<manifest />")
	}

	@After
	fun forgetCargoRuns() {
		fakeCargo.resolveSibling("args.txt").delete()
	}

	@Test
	fun debugApkHasTheDevProfileLibraryOfEachAbiItIsBuiltFor() {
		build("assembleDebug", "-Pabis=x86_64")

		assertEquals(listOf("ndk --platform 29 -t x86_64 -o <out> build -p fixture-app"), cargoRuns())
		assertEquals(listOf("lib/x86_64/libfixture_app.so"), libraries("build/outputs/apk/debug/app-debug.apk"))
	}

	@Test
	fun releaseBundleHasTheReleaseProfileLibraryOfEachDefaultAbi() {
		build("bundleRelease")

		assertEquals(listOf("ndk --platform 29 -t arm64-v8a -t x86_64 -o <out> build -p fixture-app --release"), cargoRuns())
		assertEquals(
			listOf("base/lib/arm64-v8a/libfixture_app.so", "base/lib/x86_64/libfixture_app.so"),
			libraries("build/outputs/bundle/release/app-release.aab"),
		)
	}

	@Test
	fun anAbiThatTheNextBuildLeavesOutIsNotPackaged() {
		build("assembleDebug", "-Pabis=arm64-v8a,x86_64")
		build("assembleDebug", "-Pabis=x86_64")

		assertEquals(listOf("lib/x86_64/libfixture_app.so"), libraries("build/outputs/apk/debug/app-debug.apk"))
	}

	@Test
	fun aBuildFromTheConfigurationCacheStillRunsCargo() {
		build("assembleDebug", "-Pabis=x86_64", "--configuration-cache")
		val second = build("assembleDebug", "-Pabis=x86_64", "--configuration-cache")

		assertTrue(second.output, second.output.contains("Reusing configuration cache."))
		assertEquals(2, cargoRuns().size)
	}

	private fun build(vararg arguments: String): BuildResult {
		val environment = System.getenv().toMutableMap()
		val path = environment.keys.first { it.equals("PATH", ignoreCase = true) }
		environment[path] = fakeCargo.parent + File.pathSeparator + environment[path]
		return GradleRunner.create()
			.withProjectDir(project.root)
			.withPluginClasspath()
			.withEnvironment(environment)
			.withArguments(*arguments, "--stacktrace")
			.build()
	}

	/** Cargo's runs, each with the directory that `-o` names, which is under the build's, as `<out>`. */
	private fun cargoRuns(): List<String> {
		val out = Regex(" -o (\\S+) ")
		return fakeCargo.resolveSibling("args.txt").readLines().map { run ->
			val directory = checkNotNull(out.find(run)).groupValues[1]
			assertTrue(directory, File(directory).startsWith(project.root.resolve("build")))
			run.replace(directory, "<out>")
		}
	}

	private fun libraries(archive: String): List<String> = ZipFile(project.root.resolve(archive)).use { zip ->
		zip.entries().asSequence().map { it.name }.filter { it.endsWith(".so") }.sorted().toList()
	}

	companion object {
		@get:ClassRule
		@JvmStatic
		val tools = TemporaryFolder()

		/**
		 * The stand-in for Cargo, in a directory that each build finds first on its `PATH`. On Windows, Gradle runs the
		 * `cargo.exe` of the build's `PATH`, and elsewhere the `cargo` of the `PATH` that its daemon started with, the
		 * real Cargo, which runs `cargo ndk` as the `cargo-ndk` of the build's `PATH`. So the stand-in is a program of its
		 * own, under both names.
		 */
		private lateinit var fakeCargo: File

		@BeforeClass
		@JvmStatic
		fun compileFakeCargo() {
			val source = tools.newFile("fake-cargo.rs")
			source.writeText(checkNotNull(GpuiPluginTest::class.java.getResource("/fake-cargo.rs")).readText())
			val bin = tools.newFolder("bin")
			val executables = listOf("cargo", "cargo-ndk").map { bin.resolve(if (File.separatorChar == '\\') "$it.exe" else it) }
			for (executable in executables) {
				val rustc = ProcessBuilder("rustc", "--edition", "2024", "-o", executable.path, source.path).inheritIO().start()
				check(rustc.waitFor() == 0) { "rustc failed to compile the stand-in for Cargo" }
			}
			fakeCargo = executables.first()
		}
	}
}
