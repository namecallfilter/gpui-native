package io.github.namecallfilter.gpui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A drag that the app has yet to answer shows its rows where the drag left them, and what the app tells of a row, or is
 * told of one, is of the row where the app has it.
 */
class DragTest {
	@Test
	fun eachRowIsShownWhereTheDragLeftItAndTheAppHasItWhereItWas() {
		for ((from, to) in listOf(1 to 4, 4 to 1)) {
			val drag = Drag(version = 7, from = from, to = to)
			val shown = (0 until 6).map(drag::shown)
			assertEquals("moved from $from to $to", if (from < to) listOf(0, 4, 1, 2, 3, 5) else listOf(0, 2, 3, 4, 1, 5), shown)
			for (row in 0 until 6) assertEquals("row $row from $from to $to", row, drag.ofApp(drag.shown(row)))
		}
	}

	@Test
	fun rowsThatTakeInSomeOfTheMovedOnesTakeInAllOfThem() {
		val drag = Drag(version = 7, from = 4, to = 1)
		assertEquals("rows among the moved ones", 1 to 5, drag.coverStart(2, 3) to drag.coverEnd(2, 3))
		assertEquals("rows before the moved ones", 0 to 1, drag.coverStart(0, 1) to drag.coverEnd(0, 1))
		assertEquals(0 to 5, drag.coverStart(0, 2) to drag.coverEnd(0, 2))
		assertEquals(1 to 6, drag.coverStart(3, 6) to drag.coverEnd(3, 6))
		assertEquals("rows after the moved ones", 5 to 8, drag.coverStart(5, 8) to drag.coverEnd(5, 8))
	}

	@Test
	fun onlyAMoveOfTheSameRowsAtTheNextVersionAnswersTheDrag() {
		val drag = Drag(version = 7, from = 4, to = 1)
		assertTrue(drag.answeredBy(8, 4, 1))
		assertFalse("a move the app made before it heard of the drag", drag.answeredBy(7, 4, 1))
		assertFalse("another move", drag.answeredBy(8, 1, 4))
	}
}
