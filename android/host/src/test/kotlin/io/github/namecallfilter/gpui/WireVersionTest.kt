package io.github.namecallfilter.gpui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** The host loads only an app's library that speaks its version of the wire format. */
class WireVersionTest {
	@Test
	fun aLibraryOfTheHostsVersionLoads() {
		checkWireVersion("libapp.so", Wire.VERSION)
	}

	@Test
	fun aLibraryOfAnotherVersionFailsNamingBothVersions() {
		val failure = assertThrows(IllegalStateException::class.java) { checkWireVersion("libapp.so", 18) }
		assertEquals(
			"libapp.so speaks version 18 of the wire format and this host speaks version 19: " +
				"build both from the same release of gpui-native",
			failure.message,
		)
	}
}
