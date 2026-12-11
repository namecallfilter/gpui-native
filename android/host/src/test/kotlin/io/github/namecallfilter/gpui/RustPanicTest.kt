package io.github.namecallfilter.gpui

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Rust gives a panic's frames a line each, with the library, the offset, the function, the file and the line between tabs,
 * the last three empty where the library's symbols name none.
 */
class RustPanicTest {
	@Test
	fun eachFrameIsAnElementOfItsLibraryAndItsFunctionWhereSymbolsNameItAndElseItsOffset() {
		val message = "thread 'worker' panicked at src/lib.rs:3:5:\nthe worker gave up"
		val panic = RustPanic(message, "libapp.so\t0x1a2b\tapp::work\tsrc/lib.rs\t3\nlibc.so\t0x3c4d\t\t\t")
		assertEquals(message, panic.message)
		assertArrayEquals(
			arrayOf(StackTraceElement("libapp.so", "app::work", "src/lib.rs", 3), StackTraceElement("libc.so", "0x3c4d", null, -1)),
			panic.stackTrace,
		)
	}
}
