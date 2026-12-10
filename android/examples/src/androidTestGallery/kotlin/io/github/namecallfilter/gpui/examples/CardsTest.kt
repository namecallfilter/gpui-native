package io.github.namecallfilter.gpui.examples

import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.ceil

/**
 * Taps and reads the gallery's cards: a filled, an elevated and an outlined card that are not clicked, one of each kind
 * that is, a disabled card of each kind, a card 180 dp wide and 100 dp tall that a box in the primary container color
 * fills, and a line that counts the clicks and names the card clicked last.
 */
@RunWith(AndroidJUnit4::class)
class CardsTest {
	@Test
	fun eachCardIsInItsContainerColorAndAnOutlinedOneHasAnOutline() {
		inBaseline(::show) { scenario ->
			awaitShown(scenario, SURFACE_CONTAINER_HIGHEST, INSIDE, INSIDE) { container(it, "Filled") }
			awaitShown(scenario, SURFACE_CONTAINER_LOW, INSIDE, INSIDE) { container(it, "Elevated") }
			awaitShown(scenario, SURFACE, INSIDE, INSIDE) { container(it, "Outlined") }
			awaitShown(scenario, OUTLINE_VARIANT, 0, EDGE) { container(it, "Outlined") }
			awaitShown(scenario, DISABLED_FILLED, INSIDE, INSIDE) { container(it, "Disabled filled") }
			awaitShown(scenario, SURFACE, INSIDE, INSIDE) { container(it, "Disabled elevated") }
			awaitShown(scenario, DISABLED_OUTLINE, 0, EDGE) { container(it, "Disabled outlined") }
		}
	}

	@Test
	fun anElevatedCardCastsAShadowUnderItsContainerEvenDisabledAndAFilledOneDoesNot() {
		inBaseline(::show) { scenario ->
			awaitShown(scenario, SURFACE, ACROSS, under(scenario, "Filled"), tolerance = 2) { container(it, "Filled") }
			for (card in listOf("Elevated", "Disabled elevated")) {
				val wanted = "a shadow on $card's surface"
				awaitScreen(scenario, ACROSS, under(scenario, card), wanted, { container(it, card) }) { shown ->
					(0 until 24 step 8).all { (shown shr it and 0xff) <= (SURFACE shr it and 0xff) - SHADED }
				}
			}
		}
	}

	@Test
	fun anOutlinedCardsContentStartsAtItsEdgesUnderItsOutlineAsAFilledCardsDoes() {
		show { scenario ->
			onActivity(scenario) { activity ->
				val density = activity.resources.displayMetrics.density
				for (card in listOf("Filled", "Outlined")) {
					val container = onScreen(container(activity, card))
					val title = onScreen(textView(activity, card))
					// The content, which starts with the title, has 16 dp of padding.
					val offset = listOf(title.left - container.left, title.top - container.top).map { it - 16 * density }
					assertTrue("$card's content is at its container's top left: its title is $title in $container", offset.all { abs(it) <= 1 })
				}
			}
		}
	}

	@Test
	fun aCardCutsWhatIsInItToItsCorners() {
		inBaseline(::show) { scenario ->
			awaitShown(scenario, PRIMARY_CONTAINER, INSIDE, INSIDE) { container(it, "Sized") }
			awaitShown(scenario, SURFACE, 0, 0) { container(it, "Sized") }
		}
	}

	@Test
	fun theSizeTheAppGivesACardIsItsContainers() {
		show { scenario ->
			onActivity(scenario) { activity ->
				val density = activity.resources.displayMetrics.density
				val container = container(activity, "Sized")
				// Each view's bounds are whole pixels, so a length is to within a pixel of its dp.
				assertEquals(180 * density, container.width.toFloat(), 1f)
				assertEquals(100 * density, container.height.toFloat(), 1f)
			}
		}
	}

	@Test
	fun aTapOnACardClicksItIfItIsClickedAndNotDisabled() {
		show { scenario ->
			tap(text(scenario, "Filled"))
			tap(text(scenario, "Elevated"))
			tap(text(scenario, "Disabled filled"))
			tap(text(scenario, "Disabled elevated"))
			tap(text(scenario, "Disabled outlined"))
			tap(text(scenario, "Clickable outlined"))
			tap(text(scenario, "Clickable elevated"))
			texts(scenario) { texts -> texts.any { it.text == "Clicks: 2, the last on Clickable elevated" } }
		}
	}

	@Test
	fun accessibilityServicesAreToldACardIsClickedOrDisabled() {
		show { scenario ->
			val (filled, clickable, disabled) = onActivity(scenario) { activity ->
				listOf("Filled", "Clickable filled", "Disabled filled").map {
					container(activity, it).createAccessibilityNodeInfo()
				}
			}
			assertFalse("a card with no listener is not clicked", filled.isClickable)
			assertTrue("a card with a listener is", clickable.isClickable && clickable.isEnabled)
			assertFalse("a disabled card is neither", disabled.isClickable || disabled.isEnabled)
		}
	}

	/** Shows the gallery's cards, chosen anew, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose("Cards")
			texts(scenario) { texts -> texts.any { it.text == "Clicks: 0" } }
			check(scenario)
		}
	}

	private fun text(scenario: ActivityScenario<GpuiActivity>, label: String): Text =
		texts(scenario) { texts -> texts.any { it.text == label } }.first { it.text == label }

	/** The container of the card titled [card], whose content fills it in a color of its own if it is the sized one. */
	private fun container(activity: GpuiActivity, card: String): View =
		element(activity, card).let { if (card == "Sized") it.parent as View else it }

	/**
	 * The fewest dp down from the top of the container of the card titled [card] to a dp whose middle, where the screen
	 * is read, is under the container: within a dp of its bottom edge.
	 */
	private fun under(scenario: ActivityScenario<GpuiActivity>, card: String): Int = onActivity(scenario) { activity ->
		ceil(container(activity, card).height / activity.resources.displayMetrics.density - 0.5f).toInt()
	}

	private companion object {
		/** Material's baseline light `surfaceContainerHighest`, a filled card's container. */
		const val SURFACE_CONTAINER_HIGHEST = 0xffe6e0e9.toInt()

		/** Material's baseline light `surfaceContainerLow`, an elevated card's container. */
		const val SURFACE_CONTAINER_LOW = 0xfff7f2fa.toInt()

		/**
		 * Material's baseline light `surface`, which the gallery, an outlined card and a disabled elevated card are drawn
		 * on.
		 */
		const val SURFACE = 0xfffef7ff.toInt()

		/** Material's baseline light `outlineVariant`, an outlined card's outline. */
		const val OUTLINE_VARIANT = 0xffcac4d0.toInt()

		/** `surfaceVariant` at 0.38 over `surfaceContainerHighest`, a disabled filled card's container. */
		const val DISABLED_FILLED = 0xffe6e0ea.toInt()

		/** Material's baseline light `primaryContainer`, the color of the box in the sized card. */
		const val PRIMARY_CONTAINER = 0xffeaddff.toInt()

		/** `outline` at 0.12 over `surfaceContainerLow`, a disabled outlined card's outline. */
		const val DISABLED_OUTLINE = 0xffe8e3eb.toInt()

		/** The dp across and down from a card's top left to a point in its container, past its round corner. */
		const val INSIDE = 8

		/** The dp down from a card's top to a point on the straight part of its left edge. */
		const val EDGE = 24

		/** The dp across from a card's left to a point under the straight part of its bottom edge. */
		const val ACROSS = 24

		/** How much darker than the surface each channel of a shadow cast on it is, at the least. */
		const val SHADED = 4
	}
}
