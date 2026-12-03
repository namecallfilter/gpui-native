// Generated from the tables in crates/wire. Do not edit: see crates/wire/src/kotlin.rs.
package io.github.namecallfilter.gpui

internal object Wire {
	const val VERSION = 1
	const val PROP_END = 0
	const val PROP_RESET = 0x8000

	object OpCode {
		const val CREATE = 1
		const val DELETE = 2
		const val SET_PROPS = 3
		const val SET_CHILDREN = 4
		const val SET_ROOT = 5
		const val FOCUS = 6
	}

	object NodeKind {
		const val CONTAINER = 0
		const val TEXT = 1
	}

	object PropId {
		const val DISPLAY = 1
		const val FLEX_DIRECTION = 2
		const val FLEX_GROW = 3
		const val WIDTH = 4
		const val HEIGHT = 5
		const val PADDING_TOP = 6
		const val PADDING_RIGHT = 7
		const val PADDING_BOTTOM = 8
		const val PADDING_LEFT = 9
		const val BACKGROUND = 10
		const val TEXT = 11
		const val TEXT_COLOR = 12
		const val TEXT_SIZE = 13
	}

	object LengthTag {
		const val AUTO = 0
		const val DP = 1
		const val FRACTION = 2
	}

	object Display {
		const val BLOCK = 0
		const val FLEX = 1
		const val NONE = 2
	}

	object FlexDirection {
		const val ROW = 0
		const val COLUMN = 1
		const val ROW_REVERSE = 2
		const val COLUMN_REVERSE = 3
	}
}
