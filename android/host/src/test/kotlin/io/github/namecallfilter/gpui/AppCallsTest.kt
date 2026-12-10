package io.github.namecallfilter.gpui

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The app's Android code calls the app's methods, and is given each call's own answer until it gives the call up. */
@OptIn(ExperimentalCoroutinesApi::class)
class AppCallsTest {
	private val told = ArrayList<String>()
	private val calls = AppCalls(
		start = { call, name, arguments -> told += "$call calls $name with $arguments" },
		cancel = { call -> told += "$call is cancelled" },
	)

	private fun TestScope.call(name: String, arguments: JSONObject? = null): Deferred<Result<Any?>> =
		backgroundScope.async(start = CoroutineStart.UNDISPATCHED) { runCatching { calls.call(name, arguments) } }

	@Test
	fun aCallReturnsTheValueOfItsOwnReply() = runTest {
		val first = call("a", JSONObject(mapOf("b" to 1)))
		val second = call("c")
		assertEquals(listOf("""1 calls a with {"b":1}""", "2 calls c with null"), told)

		calls.reply(2, "null")
		calls.reply(1, """"d"""")
		assertEquals("d", first.await().getOrThrow())
		assertNull(second.await().getOrThrow())
		assertEquals("an answered call is not cancelled", 2, told.size)
	}

	@Test
	fun aReplyIsReadAsJson() = runTest {
		val values = listOf("true" to true, "5" to 5, """{"a":1}""" to JSONObject(mapOf("a" to 1)), "[1]" to JSONArray(listOf(1)))
		for ((index, value) in values.withIndex()) {
			val call = call("a")
			calls.reply(index + 1L, value.first)
			assertEquals(value.second.toString(), call.await().getOrThrow().toString())
		}
	}

	@Test
	fun aCallFailsWithWhatTheAppSays() = runTest {
		val call = call("a")
		calls.fail(1, "no network")
		val error = call.await().exceptionOrNull()
		assertTrue(error is AppCallException)
		assertEquals("no network", error?.message)
	}

	@Test
	fun aCallThatIsGivenUpIsCancelledOnceAndItsAnswerGoesNowhere() = runTest {
		val call = call("a")
		told.clear()
		call.cancel()
		runCurrent()
		assertEquals(listOf("1 is cancelled"), told)

		calls.reply(1, "1")
		calls.fail(1, "no")
		assertEquals(listOf("1 is cancelled"), told)
	}
}
