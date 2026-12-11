package io.github.namecallfilter.gpui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The app is told of a pull that the user lets go of far enough down a list that can be pulled and does not show that
 * it refreshes. The list shows it from then until the app answers, and while the app says it refreshes.
 */
class RefreshTest {
	@Test
	fun aPullFarEnoughDownIsToldOfAndShownUntilTheAppAnswersIt() {
		val refresh = Refresh().apply { refreshable = true }

		assertFalse(refresh.letGo(far = false))
		assertFalse(refresh.shown)
		assertTrue(refresh.letGo(far = true))
		assertTrue(refresh.shown)
		assertFalse("a list that shows it is not pulled again", refresh.letGo(far = true))
		refresh.answered()
		assertFalse(refresh.shown)
		assertTrue(refresh.letGo(far = true))
	}

	@Test
	fun aListShowsThatItRefreshesWhileTheAppSaysSoAndAnAnswerLeavesItSo() {
		val refresh = Refresh().apply {
			refreshable = true
			refreshing = true
		}

		assertTrue(refresh.shown)
		assertFalse(refresh.letGo(far = true))
		refresh.refreshing = false
		assertTrue(refresh.letGo(far = true))
		refresh.refreshing = true
		refresh.answered()
		assertTrue(refresh.shown)
	}

	@Test
	fun aPullOfAListThatCannotBePulledIsNotToldOf() {
		assertFalse(Refresh().letGo(far = true))
	}
}
