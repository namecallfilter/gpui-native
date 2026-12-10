package io.github.namecallfilter.gpui

import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** The app gets back the state of the first Activity of its process, which Activities save until the app keeps another. */
class SavedStateTest {
	private val state = SavedState()

	@Test
	fun theAppIsGivenWhatTheFirstActivityRestoredOnceItIsMade() = runTest {
		val restored = async { state.restored() }
		testScheduler.advanceUntilIdle()
		assertFalse("no Activity is made yet", restored.isCompleted)

		state.restore("a")
		state.restore("b")
		assertEquals("a", restored.await())
		assertEquals("a", state.restored())
	}

	@Test
	fun anActivitySavesWhatWasRestoredUntilTheAppKeepsAnotherStateOrNone() {
		state.restore("a")
		assertEquals("a", state.kept)

		state.keep(null)
		assertNull(state.kept)
		state.keep("b")
		assertEquals("b", state.kept)
	}

	@Test
	fun whatTheAppKeptBeforeTheFirstActivityIsMadeIsNotReplacedByWhatItRestores() = runTest {
		state.keep(null)
		state.restore("a")

		assertNull(state.kept)
		assertEquals("a", state.restored())
	}
}
