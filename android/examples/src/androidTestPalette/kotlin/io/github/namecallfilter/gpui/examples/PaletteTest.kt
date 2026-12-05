package io.github.namecallfilter.gpui.examples

import android.os.Build
import android.os.SystemClock
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Compares each swatch with the system's color of its shade, which Android names
 * `android.R.color.system_<palette>_<shade>`. A swatch is 16 dp square, and a row has one for each
 * shade from 0 to 1000 in turn, followed by the palette's name.
 */
@RunWith(AndroidJUnit4::class)
class PaletteTest {
	@Test
	fun eachSwatchIsTheSystemColorOfItsShade() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
				texts(scenario) { texts -> texts.any { it.text == "No system palette" } }
				return
			}
			// The palette that the other test puts back can come while this one runs.
			awaitPalette(scenario) { true }
		}
	}

	/** A view attached again keeps its size, so what it is told of its screen as it attaches is all it is told. */
	@Test
	fun aViewAttachedAgainGivesTheAppTheSystemPalette() {
		assumeTrue("Android has a system palette from Android 12 on", Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			awaitPalette(scenario) { true }
			scenario.onActivity { activity ->
				val content = activity.findViewById<ViewGroup>(android.R.id.content)
				val view = content.getChildAt(0)
				content.removeView(view)
				content.addView(view)
			}
			awaitPalette(scenario) { true }
		}
	}

	/**
	 * Sets the seed color that SystemUI makes the system palette from, as the system's style picker
	 * does, and puts the setting back after. Android creates the Activity again for a new palette. The
	 * test does not fail if SystemUI is slow to put the palette back, which a busy emulator has taken
	 * more than half a minute over.
	 */
	@Test
	fun aNewSystemPaletteReachesTheApp() {
		assumeTrue("Android has a system palette from Android 12 on", Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			texts(scenario) { it.size == palettes().size }
			val before = onActivity(scenario) { system(it) }
			val original = shell("settings get secure $THEME").trim()
			val seed = if (original.contains("FF0000", ignoreCase = true)) "0000FF" else "FF0000"
			try {
				shell("settings put secure $THEME {\"android.theme.customization.system_palette\":\"$seed\",\"android.theme.customization.theme_style\":\"TONAL_SPOT\"}")
				awaitPalette(scenario) { it != before }
			} finally {
				shell(if (original == "null") "settings delete secure $THEME" else "settings put secure $THEME $original")
			}
			// Gives SystemUI time to put the palette back, which creates the Activity of whatever runs then
			// again.
			val deadline = SystemClock.uptimeMillis() + 120_000
			while (onActivity(scenario) { system(it) } != before && SystemClock.uptimeMillis() < deadline) {
				SystemClock.sleep(50)
			}
		}
	}

	/** Waits until the app shows the system's palette, once [expected] accepts the system's. */
	private fun awaitPalette(scenario: ActivityScenario<GpuiActivity>, expected: (List<Int>) -> Boolean) {
		// SystemUI makes the new palette's overlays before Android creates the Activity again, which a busy
		// emulator has taken more than half a minute over.
		val deadline = SystemClock.uptimeMillis() + 120_000
		while (true) {
			val (system, shown) = onActivity(scenario) { system(it) to shown(it) }
			if (expected(system) && shown == system) return
			check(SystemClock.uptimeMillis() < deadline) { "the app shows $shown where the system has $system" }
			SystemClock.sleep(50)
		}
	}

	/** The colors of the system's palettes, from Android's resources. */
	private fun system(activity: GpuiActivity): List<Int> = palettes().flatMap { palette ->
		SHADES.map { shade ->
			activity.getColor(activity.resources.getIdentifier("system_${palette}_$shade", "color", "android"))
		}
	}

	/** The colors of the app's swatches, in the order of [system]'s, once it has laid out a row for each palette. */
	private fun shown(activity: GpuiActivity): List<Int>? = palettes().flatMap { palette ->
		val drawn = Drawn(elementOrNull(activity, palette)?.takeIf { it.isLaidOut } ?: return null)
		SHADES.indices.map { drawn.at(16 * it + 8, 8) }
	}

	private fun palettes(): List<String> =
		listOf("accent1", "accent2", "accent3", "neutral1", "neutral2") +
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) listOf("error") else emptyList()

	private companion object {
		val SHADES = listOf(0, 10, 50, 100, 200, 300, 400, 500, 600, 700, 800, 900, 1000)

		/** The secure setting that SystemUI makes the system palette from. */
		const val THEME = "theme_customization_overlay_packages"
	}
}
