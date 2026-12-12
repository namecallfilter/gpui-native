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

	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose("FAB menus")
			texts(scenario) { texts -> texts.any { it.text == "Clicked: nothing yet" } }
			check(scenario)
		}
	}

	private fun expanded(scenario: ActivityScenario<GpuiActivity>) {
		texts(scenario, { activity -> ITEMS.all { item -> settled(activity, item) } }) { texts ->
			ITEMS.all { item -> texts.any { it.text == item } }
		}
	}

	private fun collapsed(scenario: ActivityScenario<GpuiActivity>) {
		texts(scenario, { activity -> ITEMS.none { elementOrNull(activity, it)?.isShown == true } }) { true }
	}

	private fun settled(activity: GpuiActivity, item: String): Boolean {
		val content = elementOrNull(activity, item)?.takeIf(View::isShown) ?: return false
		return generateSequence(content) { it.parent as? View }.take(3).all { it.translationX == 0f && it.alpha == 1f }
	}

	private fun pill(activity: GpuiActivity, item: String): View = element(activity, item).parent as View

	private companion object {
		const val FAB = "Menu"

		val ITEMS = listOf("New", "Download", "Add to list")

		const val PRIMARY = 0xff6750a4.toInt()

		const val PRIMARY_CONTAINER = 0xffeaddff.toInt()

		const val ON_PRIMARY = 0xffffffff.toInt()

		const val ON_PRIMARY_CONTAINER = 0xff21005d.toInt()

		const val ICON_MIDDLE = 28
	}
}
