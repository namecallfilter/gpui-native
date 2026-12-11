package io.github.namecallfilter.gpui.examples

import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * Taps and reads the gallery's switches: one that starts unchecked and one that starts checked, which the app checks
 * and unchecks, a disabled one unchecked and checked, a toggleable list item whose switch is only drawn, and a line
 * that counts the changes and says what was changed last, and to what.
 */
@RunWith(AndroidJUnit4::class)
class SwitchesTest {
	@Test
	fun aTapOnASwitchChecksOrUnchecksItUnlessItIsDisabled() {
		show { scenario ->
			tap(onScreen(scenario, "Disabled switch"))
			tap(onScreen(scenario, "Switch"))
			changed(scenario, 1, "checked", "Switch")
			tap(onScreen(scenario, "Checked switch"))
			changed(scenario, 2, "unchecked", "Checked switch")
			tap(onScreen(scenario, "Switch"))
			changed(scenario, 3, "unchecked", "Switch")
		}
	}

	@Test
	fun aTouchInTheBox48DpTallAroundASwitchTogglesItAndOneBesideItDoesNot() {
		show { scenario ->
			val track = onScreen(scenario, "Switch").bounds
			val outside = onActivity(scenario) { (2 * it.resources.displayMetrics.density).toInt() }
			tap(track.left - outside, track.centerY())
			tap(onScreen(scenario, "Checked switch"))
			changed(scenario, 1, "unchecked", "Checked switch")
			tap(track.centerX(), track.top - outside)
			changed(scenario, 2, "checked", "Switch")
			tap(track.centerX(), track.bottom + outside)
			changed(scenario, 3, "unchecked", "Switch")
		}
	}

	@Test
	fun accessibilityServicesAreToldEachSwitchIsASwitchWithItsLabelAndStateInItsBox() {
		show { scenario ->
			val density = onActivity(scenario) { it.resources.displayMetrics.density }
			for ((label, checked) in CHECKED) {
				val info = onActivity(scenario) { described(it, label).createAccessibilityNodeInfo() }
				assertEquals("android.widget.Switch", info.className)
				assertEquals(label, info.contentDescription?.toString())
				assertTrue("$label is checkable", info.isCheckable)
				assertEquals("$label is told checked if it is", checked, info.isChecked)
				assertEquals("$label's state", if (checked) "On" else "Off", stateDescription(info))
				val enabled = !label.startsWith("Disabled")
				assertEquals("$label is enabled and clickable unless disabled", enabled to enabled, info.isEnabled to info.isClickable)
				val bounds = Rect().also { info.getBoundsInScreen(it) }
				assertTrue("$label's bounds are 52 by 48 dp: $bounds", abs(bounds.width() - 52 * density) <= 1 && abs(bounds.height() - 48 * density) <= 1)
			}
			tap(onScreen(scenario, "Switch"))
			val deadline = SystemClock.uptimeMillis() + 10_000
			while (!onActivity(scenario) { described(it, "Switch").createAccessibilityNodeInfo().isChecked }) {
				check(SystemClock.uptimeMillis() < deadline) { "the switch is not told checked once it is tapped" }
				SystemClock.sleep(50)
			}
		}
	}

	@Test
	fun aCheckedSwitchIsAPrimaryTrackWithItsThumbAtTheEndAndAnUncheckedOneAnOutlinedTrackWithItsThumbAtTheStart() {
		inBaseline(::show) { scenario ->
			awaitShown(scenario, PRIMARY, BEFORE_END, MIDDLE) { track(it, "Checked switch") }
			awaitShown(scenario, PRIMARY, EDGE, 0) { track(it, "Checked switch") }
			awaitShown(scenario, ON_PRIMARY, END, MIDDLE) { track(it, "Checked switch") }
			awaitShown(scenario, ON_PRIMARY, CHECKED_EDGE, MIDDLE) { track(it, "Checked switch") }
			awaitShown(scenario, SURFACE_CONTAINER_HIGHEST, AFTER_START, MIDDLE) { track(it, "Switch") }
			awaitShown(scenario, OUTLINE, EDGE, 0) { track(it, "Switch") }
			awaitShown(scenario, OUTLINE, START, MIDDLE) { track(it, "Switch") }
			awaitShown(scenario, DISABLED_TRACK, BEFORE_END, MIDDLE, tolerance = 2) { track(it, "Disabled checked switch") }
			awaitShown(scenario, SURFACE, END, MIDDLE) { track(it, "Disabled checked switch") }
			awaitShown(scenario, DISABLED_UNCHECKED_TRACK, AFTER_START, MIDDLE, tolerance = 2) { track(it, "Disabled switch") }
			awaitShown(scenario, DISABLED_TRACK, EDGE, 0, tolerance = 2) { track(it, "Disabled switch") }
			awaitShown(scenario, DISABLED_UNCHECKED_THUMB, START, MIDDLE, tolerance = 2) { track(it, "Disabled switch") }
			tap(onScreen(scenario, "Switch"))
			awaitShown(scenario, ON_PRIMARY, END, MIDDLE) { track(it, "Switch") }
			awaitShown(scenario, PRIMARY, BEFORE_END, MIDDLE) { track(it, "Switch") }
			tap(onScreen(scenario, "Checked switch"))
			awaitShown(scenario, OUTLINE, START, MIDDLE) { track(it, "Checked switch") }
			awaitShown(scenario, SURFACE_CONTAINER_HIGHEST, AFTER_START, MIDDLE) { track(it, "Checked switch") }
		}
	}

	@Test
	fun aHeldSwitchGrowsItsThumbInALayerThatGoesOnceItIsLetGo() {
		inBaseline(::show) { scenario ->
			awaitShown(scenario, SURFACE_CONTAINER_HIGHEST, PRESSED_EDGE, MIDDLE) { track(it, "Switch") }
			awaitShown(scenario, SURFACE, START, ABOVE) { track(it, "Switch") }
			val track = onScreen(scenario, "Switch")
			val down = SystemClock.uptimeMillis()
			touch(track, MotionEvent.ACTION_DOWN, down)
			awaitShown(scenario, PRESSED_THUMB, PRESSED_EDGE, MIDDLE, tolerance = 2) { track(it, "Switch") }
			awaitShown(scenario, LAYER, START, ABOVE, tolerance = 2) { track(it, "Switch") }
			touch(track, MotionEvent.ACTION_UP, down)
			changed(scenario, 1, "checked", "Switch")
			awaitShown(scenario, SURFACE, END, ABOVE) { track(it, "Switch") }
			awaitShown(scenario, ON_PRIMARY, END, MIDDLE) { track(it, "Switch") }
			awaitShown(scenario, PRIMARY, HELD_CHECKED_EDGE, MIDDLE) { track(it, "Switch") }
		}
	}

	@Test
	fun aTapOnTheListItemChecksTheSwitchThatItShows() {
		inBaseline(::show) { scenario ->
			awaitShown(scenario, OUTLINE, START, MIDDLE) { item(it) }
			tap(texts(scenario) { texts -> texts.any { it.text == ITEM } }.first { it.text == ITEM })
			changed(scenario, 1, "checked", ITEM)
			awaitShown(scenario, PRIMARY, BEFORE_END, MIDDLE) { item(it) }
			awaitShown(scenario, ON_PRIMARY, END, MIDDLE) { item(it) }
		}
	}

	/** Shows the gallery's switches, chosen anew, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose("Switches")
			texts(scenario) { texts -> texts.any { it.text == "Changes: 0" } }
			check(scenario)
		}
	}

	/** The view where the track of the switch labelled [label] is, which accessibility services are told is the switch. */
	private fun track(activity: GpuiActivity, label: String): View = described(activity, label)

	/** The track of the switch that the list item shows, the set's last view 52 by 32 dp. */
	private fun item(activity: GpuiActivity): View = views(activity.findViewById(android.R.id.content)).last { Size(it).isDp(52, 32) }

	/** Waits for the line that says the switches were changed [changes] times, the last to [state] on [label]. */
	private fun changed(scenario: ActivityScenario<GpuiActivity>, changes: Int, state: String, label: String) {
		texts(scenario) { texts -> texts.any { it.text == "Changes: $changes, the last to $state on $label" } }
	}

	private companion object {
		/** Whether each switch starts checked, by its label. */
		val CHECKED = linkedMapOf(
			"Switch" to false,
			"Checked switch" to true,
			"Disabled switch" to false,
			"Disabled checked switch" to true,
		)

		/** The toggleable list item's headline. */
		const val ITEM = "Item with a switch"

		/** Material's baseline light `surface`, which the gallery is drawn on, and a disabled checked switch's thumb. */
		const val SURFACE = 0xfffef7ff.toInt()

		/** Material's baseline light `primary`, a checked switch's track. */
		const val PRIMARY = 0xff6750a4.toInt()

		/** Material's baseline light `onPrimary`, a checked switch's thumb. */
		const val ON_PRIMARY = 0xffffffff.toInt()

		/** Material's baseline light `surfaceContainerHighest`, an unchecked switch's track. */
		const val SURFACE_CONTAINER_HIGHEST = 0xffe6e0e9.toInt()

		/** Material's baseline light `outline`, an unchecked switch's outline and thumb. */
		const val OUTLINE = 0xff79747e.toInt()

		/** `onSurface` at 12% over `surface`, a disabled checked switch's track and a disabled unchecked one's outline. */
		const val DISABLED_TRACK = 0xffe3dde4.toInt()

		/** `surfaceContainerHighest` at 12% over `surface`, a disabled unchecked switch's track. */
		const val DISABLED_UNCHECKED_TRACK = 0xfffbf4fc.toInt()

		/** `onSurface` at 38% over `surface`, a disabled unchecked switch's thumb. */
		const val DISABLED_UNCHECKED_THUMB = 0xffa9a3aa.toInt()

		/** `onSurface` at 10% over `outline`, a held unchecked switch's thumb under the layer it is held in. */
		const val PRESSED_THUMB = 0xff706b74.toInt()

		/** `onSurface` at 10% over `surface`, the layer that a held switch's thumb is in. */
		const val LAYER = 0xffe7e1e8.toInt()

		/** The dp across from a track's left to the middle of an unchecked switch's thumb. */
		const val START = 16

		/** The dp across from a track's left to the middle of a checked switch's thumb. */
		const val END = 36

		/** The dp across from a track's left to a point between its start and a checked switch's thumb. */
		const val BEFORE_END = 8

		/** The dp across from a track's left to a point between an unchecked switch's thumb and its end. */
		const val AFTER_START = 40

		/** The dp across from a track's left to a point inside a held unchecked thumb and outside one not held. */
		const val PRESSED_EDGE = 26

		/** The dp across from a track's left to a point inside a held checked thumb and outside one not held. */
		const val HELD_CHECKED_EDGE = 23

		/** The dp across from a track's left to a point inside a checked thumb and outside an unchecked one in its place. */
		const val CHECKED_EDGE = 27

		/** The dp across from a track's left to a point where its top edge is straight. */
		const val EDGE = 26

		/** The dp down from a track's top to its middle. */
		const val MIDDLE = 16

		/** The dp down from a track's top to a point above it, inside the layer that a held thumb is in. */
		const val ABOVE = -2
	}
}
