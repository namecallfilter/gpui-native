package io.github.namecallfilter.gpui.examples

import android.view.KeyEvent
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Taps the gallery's toggleable FAB, which expands and collapses a FAB menu of the items "New", "Download" and "Add to
 * list", and its items, under a line that says which item was clicked last.
 */
@RunWith(AndroidJUnit4::class)
class FabMenusTest {
	private val instrumentation = InstrumentationRegistry.getInstrumentation()

	@Test
	fun aTapOnTheFabExpandsTheMenuAndATapOnAnItemClicksItAndCollapsesIt() {
		show { scenario ->
			for (item in ITEMS) {
				tap(onScreen(scenario, FAB))
				expanded(scenario)
				tap(texts(scenario) { true }.first { it.text == item })
				texts(scenario) { texts -> texts.any { it.text == "Clicked: $item" } }
				collapsed(scenario)
			}
		}
	}

	@Test
	fun aTapOnTheCheckedFabOrBackCollapsesTheMenu() {
		show { scenario ->
			tap(onScreen(scenario, FAB))
			expanded(scenario)
			tap(onScreen(scenario, FAB))
			collapsed(scenario)
			tap(onScreen(scenario, FAB))
			expanded(scenario)
			instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
			collapsed(scenario)
		}
	}

	@Test
	fun theFabTurnsFromPrimaryContainerToPrimaryAndItsIconFromOnPrimaryContainerToOnPrimaryWhileTheItemsAreInPrimaryContainer() {
		inBaseline(::show) { scenario ->
			awaitShown(scenario, PRIMARY_CONTAINER, 8, 28) { described(it, FAB) }
			awaitShown(scenario, ON_PRIMARY_CONTAINER, ICON_MIDDLE, ICON_MIDDLE) { described(it, FAB) }
			tap(onScreen(scenario, FAB))
			expanded(scenario)
			awaitShown(scenario, PRIMARY, 8, 28) { described(it, FAB) }
			awaitShown(scenario, ON_PRIMARY, ICON_MIDDLE, ICON_MIDDLE) { described(it, FAB) }
			for (item in ITEMS) awaitShown(scenario, PRIMARY_CONTAINER, 12, 28) { pill(it, item) }
			tap(onScreen(scenario, FAB))
			collapsed(scenario)
			awaitShown(scenario, PRIMARY_CONTAINER, 8, 28) { described(it, FAB) }
			awaitShown(scenario, ON_PRIMARY_CONTAINER, ICON_MIDDLE, ICON_MIDDLE) { described(it, FAB) }
		}
	}

	@Test
	fun accessibilityServicesAreToldTheFabIsCheckedWhileTheMenuIsExpanded() {
		show { scenario ->
			val info = onActivity(scenario) { described(it, FAB).createAccessibilityNodeInfo() }
			assertEquals(FAB, info.contentDescription?.toString())
			assertTrue("the FAB is checkable and not checked", info.isCheckable && !info.isChecked)
			assertTrue(info.isEnabled && info.isClickable)
			tap(onScreen(scenario, FAB))
			expanded(scenario)
			assertTrue(onActivity(scenario) { described(it, FAB).createAccessibilityNodeInfo().isChecked })
		}
	}

	/** Shows the gallery's FAB menus, chosen anew, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose(scenario, "FAB menus")
			texts(scenario) { texts -> texts.any { it.text == "Clicked: nothing yet" } }
			check(scenario)
		}
	}

	/** Waits until each item is shown where it is laid out, wholly and opaque. */
	private fun expanded(scenario: ActivityScenario<GpuiActivity>) {
		texts(scenario, { activity -> ITEMS.all { item -> settled(activity, item) } }) { texts ->
			ITEMS.all { item -> texts.any { it.text == item } }
		}
	}

	/** Waits until no item is shown, where the menu still lays them out. */
	private fun collapsed(scenario: ActivityScenario<GpuiActivity>) {
		texts(scenario, { activity -> ITEMS.none { elementOrNull(activity, it)?.isShown == true } }) { true }
	}

	/** Whether the item [item] is shown, and it, its pill and the layer that cuts the pill to the part shown are moved by nothing and opaque. */
	private fun settled(activity: GpuiActivity, item: String): Boolean {
		val content = elementOrNull(activity, item)?.takeIf(View::isShown) ?: return false
		return generateSequence(content) { it.parent as? View }.take(3).all { it.translationX == 0f && it.alpha == 1f }
	}

	/** The pill of the item [item], which holds its icon and its text. */
	private fun pill(activity: GpuiActivity, item: String): View = element(activity, item).parent as View

	private companion object {
		/** The toggleable FAB's label. */
		const val FAB = "Menu"

		/** The menu's items, from the top. */
		val ITEMS = listOf("New", "Download", "Add to list")

		/** Material's baseline light `primary`, the checked FAB's container. */
		const val PRIMARY = 0xff6750a4.toInt()

		/** Material's baseline light `primaryContainer`, the unchecked FAB's container and each item's. */
		const val PRIMARY_CONTAINER = 0xffeaddff.toInt()

		/** Material's baseline light `onPrimary`, the checked FAB's icon. */
		const val ON_PRIMARY = 0xffffffff.toInt()

		/** Material's baseline light `onPrimaryContainer`, the unchecked FAB's icon. */
		const val ON_PRIMARY_CONTAINER = 0xff21005d.toInt()

		/**
		 * The dp across and down the 56 dp FAB at its middle, which is in a stroke of both the plus it shows unchecked and the
		 * cross it shows checked.
		 */
		const val ICON_MIDDLE = 28
	}
}
