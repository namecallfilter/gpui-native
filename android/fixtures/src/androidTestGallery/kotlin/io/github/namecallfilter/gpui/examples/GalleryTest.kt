package io.github.namecallfilter.gpui.examples

import android.os.Build
import android.os.SystemClock
import android.view.View
import android.view.WindowInsetsController
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.pow
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Compares each swatch with the color of its role. A row shows its swatch 24 dp square under 8 dp
 * of padding, followed by the role's name.
 *
 * The system's roles are those of Compose Material 3 1.5.0's `dynamicLightColorScheme31` and
 * `dynamicDarkColorScheme31`. A tone that Android names, `android.R.color.system_<palette>_<shade>`,
 * is that color. One that it does not name is computed from tone 40, which is checked here by its
 * lightness, L* within half a unit of the tone, and to the bit by the crate's own tests. The error
 * roles are Material's baseline's.
 */
@RunWith(AndroidJUnit4::class)
class GalleryTest {
	/** The device's night mode before the test, which it puts back after. */
	private lateinit var nightMode: NightMode

	@Before
	fun noteNightMode() {
		nightMode = NightMode()
	}

	@After
	fun restoreNightMode() {
		nightMode.restore()
	}

	@Test
	fun eachRoleIsItsToneOfTheSystemPaletteAndNightModeGivesTheDarkOnes() {
		assumeTrue("Android has a system palette from Android 12 on", Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
		shell("cmd uimode night no")
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose("Colors")
			awaitRoles(scenario, LIGHT)
			shell("cmd uimode night yes")
			awaitRoles(scenario, DARK)
			shell("cmd uimode night no")
			awaitRoles(scenario, LIGHT)
		}
	}

	@Test
	fun theAppsOwnSchemeWinsOverTheSystemPalette() {
		shell("cmd uimode night no")
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose("Colors")
			// The app outlives the activity, and keeps the theme it is given for the next test.
			try {
				scenario.onActivity { click(it, "Baseline colors") }
				awaitRoles(scenario, BASELINE.mapValues { (_, color) -> Baseline(color) })
			} finally {
				scenario.onActivity { click(it, "System colors") }
			}
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) awaitRoles(scenario, LIGHT)
		}
	}

	@Test
	fun theSystemBarsIconsAreDarkByDayAndLightByNight() {
		nightMode.set(false)
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			awaitDarkIcons(scenario, true)
			nightMode.set(true)
			awaitDarkIcons(scenario, false)
			nightMode.set(false)
			awaitDarkIcons(scenario, true)
		}
	}

	/** Waits until the status bar and the navigation bar both have dark icons, or both light ones if not [dark]. */
	private fun awaitDarkIcons(scenario: ActivityScenario<GpuiActivity>, dark: Boolean) {
		val deadline = SystemClock.uptimeMillis() + 10_000
		while (true) {
			val bars = onActivity(scenario) { darkIcons(it) }
			if (bars.all { it == dark }) return
			check(SystemClock.uptimeMillis() < deadline) {
				"the status bar's and the navigation bar's icons are dark: $bars, where the device has ${shell("cmd uimode night").trim()}"
			}
			SystemClock.sleep(50)
		}
	}

	/** Whether the status bar and the navigation bar of [activity] have dark icons, as its window tells Android. */
	@Suppress("DEPRECATION")
	private fun darkIcons(activity: GpuiActivity): List<Boolean> {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
			val appearance = activity.window.insetsController!!.systemBarsAppearance
			return listOf(
				WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS,
				WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
			).map { appearance and it != 0 }
		}
		val flags = activity.window.decorView.systemUiVisibility
		return listOf(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR, View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)
			.map { flags and it != 0 }
	}

	/** Waits until each role's swatch shows the color that [roles] gives it. */
	private fun awaitRoles(scenario: ActivityScenario<GpuiActivity>, roles: Map<String, Source>) {
		val deadline = SystemClock.uptimeMillis() + 10_000
		while (true) {
			val wrong = onActivity(scenario) { wrong(it, roles) }
			if (wrong?.isEmpty() == true) return
			check(SystemClock.uptimeMillis() < deadline) { "these swatches are not their roles' colors: ${wrong ?: "none laid out"}" }
			SystemClock.sleep(50)
		}
	}

	/** The roles whose swatches show other colors than [roles] gives them, or null until each swatch is laid out. */
	private fun wrong(activity: GpuiActivity, roles: Map<String, Source>): List<String>? = roles.mapNotNull { (role, source) ->
		if (elementOrNull(activity, role)?.isLaidOut != true) return null
		val swatch = Drawn(neighbor(activity, role, -1)).at(12, 12)
		val right = when (source) {
			is Baseline -> swatch == source.color
			is Tone -> if (source.tone in NAMED) {
				val shade = (100 - source.tone) * 10
				swatch == activity.getColor(activity.resources.getIdentifier("system_${source.palette}_$shade", "color", "android"))
			} else {
				abs(lstar(swatch) - source.tone) <= 0.5
			}
		}
		if (right) null else "$role is #${Integer.toHexString(swatch)}"
	}

	/** The CIE L* of [color], the lightness that a tone is, as Material computes it. */
	private fun lstar(color: Int): Double {
		val y = listOf(16 to 0.2126, 8 to 0.7152, 0 to 0.0722).sumOf { (shift, weight) ->
			val channel = (color shr shift and 0xff) / 255.0
			weight * if (channel <= 0.040449936) channel / 12.92 else ((channel + 0.055) / 1.055).pow(2.4)
		}
		return if (y <= 216.0 / 24389) y * 24389 / 27 else 116 * cbrt(y) - 16
	}

	/** Where a role's color comes from. */
	private sealed interface Source

	/** The [tone] of the system's palette that Android calls [palette]. */
	private data class Tone(val palette: String, val tone: Int) : Source

	/** A color of Material's baseline. */
	private data class Baseline(val color: Int) : Source

	private companion object {
		/** The tones that Android names, as its shades from 0 to 1000. */
		val NAMED = setOf(0, 10, 20, 30, 40, 50, 60, 70, 80, 90, 95, 99, 100)

		/** Where `dynamicLightColorScheme31` takes each role from. */
		val LIGHT: Map<String, Source> = linkedMapOf(
			"primary" to Tone("accent1", 40),
			"on_primary" to Tone("accent1", 100),
			"primary_container" to Tone("accent1", 90),
			"on_primary_container" to Tone("accent1", 10),
			"inverse_primary" to Tone("accent1", 80),
			"secondary" to Tone("accent2", 40),
			"on_secondary" to Tone("accent2", 100),
			"secondary_container" to Tone("accent2", 90),
			"on_secondary_container" to Tone("accent2", 10),
			"tertiary" to Tone("accent3", 40),
			"on_tertiary" to Tone("accent3", 100),
			"tertiary_container" to Tone("accent3", 90),
			"on_tertiary_container" to Tone("accent3", 10),
			"background" to Tone("neutral2", 98),
			"on_background" to Tone("neutral2", 10),
			"surface" to Tone("neutral2", 98),
			"on_surface" to Tone("neutral2", 10),
			"surface_variant" to Tone("neutral2", 90),
			"on_surface_variant" to Tone("neutral2", 30),
			"surface_tint" to Tone("accent1", 40),
			"inverse_surface" to Tone("neutral2", 20),
			"inverse_on_surface" to Tone("neutral2", 95),
			"error" to Baseline(0xFFB3261E.toInt()),
			"on_error" to Baseline(0xFFFFFFFF.toInt()),
			"error_container" to Baseline(0xFFF9DEDC.toInt()),
			"on_error_container" to Baseline(0xFF410E0B.toInt()),
			"outline" to Tone("neutral2", 50),
			"outline_variant" to Tone("neutral2", 80),
			"scrim" to Tone("neutral2", 0),
			"surface_bright" to Tone("neutral2", 98),
			"surface_container" to Tone("neutral2", 94),
			"surface_container_high" to Tone("neutral2", 92),
			"surface_container_highest" to Tone("neutral2", 90),
			"surface_container_low" to Tone("neutral2", 96),
			"surface_container_lowest" to Tone("neutral2", 100),
			"surface_dim" to Tone("neutral2", 87),
			"primary_fixed" to Tone("accent1", 90),
			"primary_fixed_dim" to Tone("accent1", 80),
			"on_primary_fixed" to Tone("accent1", 10),
			"on_primary_fixed_variant" to Tone("accent1", 30),
			"secondary_fixed" to Tone("accent2", 90),
			"secondary_fixed_dim" to Tone("accent2", 80),
			"on_secondary_fixed" to Tone("accent2", 10),
			"on_secondary_fixed_variant" to Tone("accent2", 30),
			"tertiary_fixed" to Tone("accent3", 90),
			"tertiary_fixed_dim" to Tone("accent3", 80),
			"on_tertiary_fixed" to Tone("accent3", 10),
			"on_tertiary_fixed_variant" to Tone("accent3", 30),
		)

		/** Where `dynamicDarkColorScheme31` takes each role from. */
		val DARK: Map<String, Source> = linkedMapOf(
			"primary" to Tone("accent1", 80),
			"on_primary" to Tone("accent1", 20),
			"primary_container" to Tone("accent1", 30),
			"on_primary_container" to Tone("accent1", 90),
			"inverse_primary" to Tone("accent1", 40),
			"secondary" to Tone("accent2", 80),
			"on_secondary" to Tone("accent2", 20),
			"secondary_container" to Tone("accent2", 30),
			"on_secondary_container" to Tone("accent2", 90),
			"tertiary" to Tone("accent3", 80),
			"on_tertiary" to Tone("accent3", 20),
			"tertiary_container" to Tone("accent3", 30),
			"on_tertiary_container" to Tone("accent3", 90),
			"background" to Tone("neutral2", 6),
			"on_background" to Tone("neutral2", 90),
			"surface" to Tone("neutral2", 6),
			"on_surface" to Tone("neutral2", 90),
			"surface_variant" to Tone("neutral2", 30),
			"on_surface_variant" to Tone("neutral2", 80),
			"surface_tint" to Tone("accent1", 80),
			"inverse_surface" to Tone("neutral2", 90),
			"inverse_on_surface" to Tone("neutral2", 20),
			"error" to Baseline(0xFFF2B8B5.toInt()),
			"on_error" to Baseline(0xFF601410.toInt()),
			"error_container" to Baseline(0xFF8C1D18.toInt()),
			"on_error_container" to Baseline(0xFFF9DEDC.toInt()),
			"outline" to Tone("neutral2", 60),
			"outline_variant" to Tone("neutral2", 30),
			"scrim" to Tone("neutral2", 0),
			"surface_bright" to Tone("neutral2", 24),
			"surface_container" to Tone("neutral2", 12),
			"surface_container_high" to Tone("neutral2", 17),
			"surface_container_highest" to Tone("neutral2", 22),
			"surface_container_low" to Tone("neutral2", 10),
			"surface_container_lowest" to Tone("neutral2", 4),
			"surface_dim" to Tone("neutral2", 6),
			"primary_fixed" to Tone("accent1", 90),
			"primary_fixed_dim" to Tone("accent1", 80),
			"on_primary_fixed" to Tone("accent1", 10),
			"on_primary_fixed_variant" to Tone("accent1", 30),
			"secondary_fixed" to Tone("accent2", 90),
			"secondary_fixed_dim" to Tone("accent2", 80),
			"on_secondary_fixed" to Tone("accent2", 10),
			"on_secondary_fixed_variant" to Tone("accent2", 30),
			"tertiary_fixed" to Tone("accent3", 90),
			"tertiary_fixed_dim" to Tone("accent3", 80),
			"on_tertiary_fixed" to Tone("accent3", 10),
			"on_tertiary_fixed_variant" to Tone("accent3", 30),
		)

		/** The colors of `lightColorScheme`, Material's baseline. */
		val BASELINE: Map<String, Int> = linkedMapOf(
			"primary" to 0xFF6750A4.toInt(),
			"on_primary" to 0xFFFFFFFF.toInt(),
			"primary_container" to 0xFFEADDFF.toInt(),
			"on_primary_container" to 0xFF21005D.toInt(),
			"inverse_primary" to 0xFFD0BCFF.toInt(),
			"secondary" to 0xFF625B71.toInt(),
			"on_secondary" to 0xFFFFFFFF.toInt(),
			"secondary_container" to 0xFFE8DEF8.toInt(),
			"on_secondary_container" to 0xFF1D192B.toInt(),
			"tertiary" to 0xFF7D5260.toInt(),
			"on_tertiary" to 0xFFFFFFFF.toInt(),
			"tertiary_container" to 0xFFFFD8E4.toInt(),
			"on_tertiary_container" to 0xFF31111D.toInt(),
			"background" to 0xFFFEF7FF.toInt(),
			"on_background" to 0xFF1D1B20.toInt(),
			"surface" to 0xFFFEF7FF.toInt(),
			"on_surface" to 0xFF1D1B20.toInt(),
			"surface_variant" to 0xFFE7E0EC.toInt(),
			"on_surface_variant" to 0xFF49454F.toInt(),
			"surface_tint" to 0xFF6750A4.toInt(),
			"inverse_surface" to 0xFF322F35.toInt(),
			"inverse_on_surface" to 0xFFF5EFF7.toInt(),
			"error" to 0xFFB3261E.toInt(),
			"on_error" to 0xFFFFFFFF.toInt(),
			"error_container" to 0xFFF9DEDC.toInt(),
			"on_error_container" to 0xFF410E0B.toInt(),
			"outline" to 0xFF79747E.toInt(),
			"outline_variant" to 0xFFCAC4D0.toInt(),
			"scrim" to 0xFF000000.toInt(),
			"surface_bright" to 0xFFFEF7FF.toInt(),
			"surface_container" to 0xFFF3EDF7.toInt(),
			"surface_container_high" to 0xFFECE6F0.toInt(),
			"surface_container_highest" to 0xFFE6E0E9.toInt(),
			"surface_container_low" to 0xFFF7F2FA.toInt(),
			"surface_container_lowest" to 0xFFFFFFFF.toInt(),
			"surface_dim" to 0xFFDED8E1.toInt(),
			"primary_fixed" to 0xFFEADDFF.toInt(),
			"primary_fixed_dim" to 0xFFD0BCFF.toInt(),
			"on_primary_fixed" to 0xFF21005D.toInt(),
			"on_primary_fixed_variant" to 0xFF4F378B.toInt(),
			"secondary_fixed" to 0xFFE8DEF8.toInt(),
			"secondary_fixed_dim" to 0xFFCCC2DC.toInt(),
			"on_secondary_fixed" to 0xFF1D192B.toInt(),
			"on_secondary_fixed_variant" to 0xFF4A4458.toInt(),
			"tertiary_fixed" to 0xFFFFD8E4.toInt(),
			"tertiary_fixed_dim" to 0xFFEFB8C8.toInt(),
			"on_tertiary_fixed" to 0xFF31111D.toInt(),
			"on_tertiary_fixed_variant" to 0xFF633B48.toInt(),
		)
	}
}
