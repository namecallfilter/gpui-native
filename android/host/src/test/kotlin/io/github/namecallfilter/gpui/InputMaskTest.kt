package io.github.namecallfilter.gpui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A mask takes what the user typed into its places, in order, and shows its own characters up to the last place the user
 * filled, with the cursor kept among what the user typed.
 */
class InputMaskTest {
	@Test
	fun theTypedCharactersFillThePlacesAndTheMaskSOwnCharactersAreShownUpToTheLastFilled() {
		assertEquals(Masked("(555) 12", 8), masked(PHONE, "55512", 5))
		assertEquals(Masked("(555) 123-4567", 14), masked(PHONE, "5551234567", 10))
		assertEquals(Masked("", 0), masked(PHONE, "", 0))
	}

	@Test
	fun theMaskSOwnCharactersInTheTextAreSkippedWhereTheMaskHasThem() {
		assertEquals(Masked("(555) 123", 9), masked(PHONE, "(555) 123", 9))
		assertEquals("a pasted dash where the mask has a space", Masked("(555) 1", 7), masked(PHONE, "555-1", 5))
	}

	@Test
	fun aCharacterThatFitsNoPlaceLeftIsDropped() {
		assertEquals(Masked("(555", 1), masked(PHONE, "x555", 0))
		assertEquals(Masked("(555) 123-4567", 14), masked(PHONE, "55512345678", 11))
		assertEquals(Masked("ab-2", 4), masked("AA-##", "a1b2", 4))
	}

	@Test
	fun theCursorStaysAfterTheCharacterTheUserTypedBeforeIt() {
		assertEquals(Masked("(555) 12", 3), masked(PHONE, "55512", 2))
		assertEquals("at the start", Masked("(555) 12", 1), masked(PHONE, "55512", 0))
		assertEquals("after a dropped character", Masked("(555) 12", 3), masked(PHONE, "55x512", 3))
	}

	private companion object {
		const val PHONE = "(###) ###-####"
	}
}
