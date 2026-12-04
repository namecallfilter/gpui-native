// Generated from the tables in crates/wire. Do not edit: see crates/wire/src/kotlin.rs.
package io.github.namecallfilter.gpui

import java.nio.ByteBuffer

internal object Wire {
	const val VERSION = 15
	const val PROP_END = 0
	const val PROP_RESET = 0x8000

	object OpCode {
		const val CREATE = 1
		const val DELETE = 2
		const val SET_PROPS = 3
		const val SET_CHILDREN = 4
		const val SET_ROOT = 5
		const val FOCUS = 6
		const val SCROLL_TO = 7
		const val LIST_SPLICE = 8
		const val LIST_ROWS = 9
		const val LIST_SCROLL_TO = 10
		const val BLUR = 11
	}

	object NodeKind {
		const val CONTAINER = 0
		const val TEXT = 1
		const val SCROLL_X = 2
		const val SCROLL_Y = 3
		const val LIST = 4
		const val IMAGE = 5
		const val SVG = 6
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
		const val CLICKABLE = 14
		const val PRESSED_BACKGROUND = 15
		const val POINTER_EVENTS = 16
		const val FLEX_SHRINK = 17
		const val LIST_ALIGNMENT = 18
		const val FONT_WEIGHT = 19
		const val FONT_ITALIC = 20
		const val FONT_FAMILY = 21
		const val LINE_HEIGHT = 22
		const val TEXT_ALIGN = 23
		const val TEXT_WRAP = 24
		const val TEXT_ELLIPSIS = 25
		const val LINE_CLAMP = 26
		const val UNDERLINE = 27
		const val STRIKETHROUGH = 28
		const val TEXT_BACKGROUND = 29
		const val TEXT_RUNS = 30
		const val IMAGE_SOURCE = 31
		const val OBJECT_FIT = 32
		const val GRAYSCALE = 33
		const val SVG_DOCUMENT = 34
		const val FOCUSABLE = 70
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

	object PointerEvents {
		const val NONE = 0
		const val EDGES = 1
		const val ALL = 2
	}

	object ListAlignment {
		const val TOP = 0
		const val BOTTOM = 1
	}

	object TextAlign {
		const val START = 0
		const val CENTER = 1
		const val END = 2
	}

	object ObjectFit {
		const val FILL = 0
		const val CONTAIN = 1
		const val COVER = 2
		const val SCALE_DOWN = 3
		const val NONE = 4
	}

	object ClickSource {
		const val TOUCH = 0
		const val KEYBOARD = 1
		const val ACCESSIBILITY = 2
	}

	object PointerPhase {
		const val DOWN = 0
		const val MOVE = 1
		const val UP = 2
		const val CANCEL = 3
	}

	/**
	 * A part of a text that is drawn in another style than the text's own, or as an image
	 * in its place, from [start] to [end] in UTF-16 code units. A field that is null leaves
	 * the run what the text's prop of that name gives it.
	 */
	class TextRun(
		val start: Int,
		val end: Int,
		val textColor: Int?,
		val textBackground: Int?,
		val fontWeight: Float?,
		val fontItalic: Boolean?,
		val fontFamily: String?,
		val underline: Boolean?,
		val strikethrough: Boolean?,
		val image: InlineImage?,
	)

	private fun readTextRun(buffer: ByteBuffer) =
		TextRun(
			buffer.getInt(),
			buffer.getInt(),
			if (buffer.get().toInt() != 0) buffer.getInt() else null,
			if (buffer.get().toInt() != 0) buffer.getInt() else null,
			if (buffer.get().toInt() != 0) buffer.getFloat() else null,
			if (buffer.get().toInt() != 0) buffer.get().toInt() != 0 else null,
			if (buffer.get().toInt() != 0) readString(buffer) else null,
			if (buffer.get().toInt() != 0) buffer.get().toInt() != 0 else null,
			if (buffer.get().toInt() != 0) buffer.get().toInt() != 0 else null,
			if (buffer.get().toInt() != 0) readInlineImage(buffer) else null,
		)

	/**
	 * An image that is drawn in the place of a part of a text, [width] by [height] dp.
	 */
	class InlineImage(
		val source: String,
		val width: Float,
		val height: Float,
	)

	private fun readInlineImage(buffer: ByteBuffer) =
		InlineImage(
			readString(buffer),
			buffer.getFloat(),
			buffer.getFloat(),
		)

	private fun readTextRuns(buffer: ByteBuffer): List<TextRun> =
		List(buffer.getInt()) { readTextRun(buffer) }

	/**
	 * Is given the value of each prop. A length is its [LengthTag] and its number, which is 0 for an
	 * automatic one. A color is its `0xRRGGBBAA` bits, or null where a prop can have none.
	 */
	abstract class PropReader {
		abstract fun display(value: Int)
		abstract fun flexDirection(value: Int)
		abstract fun flexGrow(value: Float)
		abstract fun width(tag: Int, value: Float)
		abstract fun height(tag: Int, value: Float)
		abstract fun paddingTop(tag: Int, value: Float)
		abstract fun paddingRight(tag: Int, value: Float)
		abstract fun paddingBottom(tag: Int, value: Float)
		abstract fun paddingLeft(tag: Int, value: Float)
		abstract fun background(rgba: Int)
		abstract fun text(value: String)
		abstract fun textColor(rgba: Int)
		abstract fun textSize(value: Float)
		abstract fun clickable(value: Boolean)
		abstract fun pressedBackground(rgba: Int?)
		abstract fun pointerEvents(value: Int)
		abstract fun flexShrink(value: Float)
		abstract fun listAlignment(value: Int)
		abstract fun fontWeight(value: Float)
		abstract fun fontItalic(value: Boolean)
		abstract fun fontFamily(value: String)
		abstract fun lineHeight(value: Float)
		abstract fun textAlign(value: Int)
		abstract fun textWrap(value: Boolean)
		abstract fun textEllipsis(value: Boolean)
		abstract fun lineClamp(value: Int?)
		abstract fun underline(value: Boolean)
		abstract fun strikethrough(value: Boolean)
		abstract fun textBackground(rgba: Int)
		abstract fun textRuns(value: List<TextRun>)
		abstract fun imageSource(value: String)
		abstract fun objectFit(value: Int)
		abstract fun grayscale(value: Boolean)
		abstract fun svgDocument(value: String)
		abstract fun focusable(value: Boolean)

		/** Reads the value of prop [id] from [buffer], which is little-endian, and passes it on. */
		fun read(id: Int, buffer: ByteBuffer) {
			when (id) {
				PropId.DISPLAY -> display(buffer.get().toInt())
				PropId.FLEX_DIRECTION -> flexDirection(buffer.get().toInt())
				PropId.FLEX_GROW -> flexGrow(buffer.getFloat())
				PropId.WIDTH -> readLength(buffer) { tag, value -> width(tag, value) }
				PropId.HEIGHT -> readLength(buffer) { tag, value -> height(tag, value) }
				PropId.PADDING_TOP -> readLength(buffer) { tag, value -> paddingTop(tag, value) }
				PropId.PADDING_RIGHT -> readLength(buffer) { tag, value -> paddingRight(tag, value) }
				PropId.PADDING_BOTTOM -> readLength(buffer) { tag, value -> paddingBottom(tag, value) }
				PropId.PADDING_LEFT -> readLength(buffer) { tag, value -> paddingLeft(tag, value) }
				PropId.BACKGROUND -> background(buffer.getInt())
				PropId.TEXT -> text(readString(buffer))
				PropId.TEXT_COLOR -> textColor(buffer.getInt())
				PropId.TEXT_SIZE -> textSize(buffer.getFloat())
				PropId.CLICKABLE -> clickable(buffer.get().toInt() != 0)
				PropId.PRESSED_BACKGROUND -> pressedBackground(if (buffer.get().toInt() != 0) buffer.getInt() else null)
				PropId.POINTER_EVENTS -> pointerEvents(buffer.get().toInt())
				PropId.FLEX_SHRINK -> flexShrink(buffer.getFloat())
				PropId.LIST_ALIGNMENT -> listAlignment(buffer.get().toInt())
				PropId.FONT_WEIGHT -> fontWeight(buffer.getFloat())
				PropId.FONT_ITALIC -> fontItalic(buffer.get().toInt() != 0)
				PropId.FONT_FAMILY -> fontFamily(readString(buffer))
				PropId.LINE_HEIGHT -> lineHeight(buffer.getFloat())
				PropId.TEXT_ALIGN -> textAlign(buffer.get().toInt())
				PropId.TEXT_WRAP -> textWrap(buffer.get().toInt() != 0)
				PropId.TEXT_ELLIPSIS -> textEllipsis(buffer.get().toInt() != 0)
				PropId.LINE_CLAMP -> lineClamp(if (buffer.get().toInt() != 0) buffer.getInt() else null)
				PropId.UNDERLINE -> underline(buffer.get().toInt() != 0)
				PropId.STRIKETHROUGH -> strikethrough(buffer.get().toInt() != 0)
				PropId.TEXT_BACKGROUND -> textBackground(buffer.getInt())
				PropId.TEXT_RUNS -> textRuns(readTextRuns(buffer))
				PropId.IMAGE_SOURCE -> imageSource(readString(buffer))
				PropId.OBJECT_FIT -> objectFit(buffer.get().toInt())
				PropId.GRAYSCALE -> grayscale(buffer.get().toInt() != 0)
				PropId.SVG_DOCUMENT -> svgDocument(readString(buffer))
				PropId.FOCUSABLE -> focusable(buffer.get().toInt() != 0)
				else -> throw IllegalArgumentException("unknown prop $id")
			}
		}

		/** Passes on the default of prop [id]. */
		fun reset(id: Int) {
			when (id) {
				PropId.DISPLAY -> display(0)
				PropId.FLEX_DIRECTION -> flexDirection(0)
				PropId.FLEX_GROW -> flexGrow(0.0f)
				PropId.WIDTH -> width(0, 0f)
				PropId.HEIGHT -> height(0, 0f)
				PropId.PADDING_TOP -> paddingTop(1, 0.0f)
				PropId.PADDING_RIGHT -> paddingRight(1, 0.0f)
				PropId.PADDING_BOTTOM -> paddingBottom(1, 0.0f)
				PropId.PADDING_LEFT -> paddingLeft(1, 0.0f)
				PropId.BACKGROUND -> background(0)
				PropId.TEXT -> text("")
				PropId.TEXT_COLOR -> textColor(255)
				PropId.TEXT_SIZE -> textSize(16.0f)
				PropId.CLICKABLE -> clickable(false)
				PropId.PRESSED_BACKGROUND -> pressedBackground(null)
				PropId.POINTER_EVENTS -> pointerEvents(0)
				PropId.FLEX_SHRINK -> flexShrink(1.0f)
				PropId.LIST_ALIGNMENT -> listAlignment(0)
				PropId.FONT_WEIGHT -> fontWeight(400.0f)
				PropId.FONT_ITALIC -> fontItalic(false)
				PropId.FONT_FAMILY -> fontFamily("sans-serif")
				PropId.LINE_HEIGHT -> lineHeight(1.618034f)
				PropId.TEXT_ALIGN -> textAlign(0)
				PropId.TEXT_WRAP -> textWrap(true)
				PropId.TEXT_ELLIPSIS -> textEllipsis(false)
				PropId.LINE_CLAMP -> lineClamp(null)
				PropId.UNDERLINE -> underline(false)
				PropId.STRIKETHROUGH -> strikethrough(false)
				PropId.TEXT_BACKGROUND -> textBackground(0)
				PropId.TEXT_RUNS -> textRuns(emptyList())
				PropId.IMAGE_SOURCE -> imageSource("")
				PropId.OBJECT_FIT -> objectFit(1)
				PropId.GRAYSCALE -> grayscale(false)
				PropId.SVG_DOCUMENT -> svgDocument("")
				PropId.FOCUSABLE -> focusable(false)
				else -> throw IllegalArgumentException("unknown prop $id")
			}
		}

		/** Passes on the default of every prop, which is what a new node has. */
		fun resetAll() {
			display(0)
			flexDirection(0)
			flexGrow(0.0f)
			width(0, 0f)
			height(0, 0f)
			paddingTop(1, 0.0f)
			paddingRight(1, 0.0f)
			paddingBottom(1, 0.0f)
			paddingLeft(1, 0.0f)
			background(0)
			text("")
			textColor(255)
			textSize(16.0f)
			clickable(false)
			pressedBackground(null)
			pointerEvents(0)
			flexShrink(1.0f)
			listAlignment(0)
			fontWeight(400.0f)
			fontItalic(false)
			fontFamily("sans-serif")
			lineHeight(1.618034f)
			textAlign(0)
			textWrap(true)
			textEllipsis(false)
			lineClamp(null)
			underline(false)
			strikethrough(false)
			textBackground(0)
			textRuns(emptyList())
			imageSource("")
			objectFit(1)
			grayscale(false)
			svgDocument("")
			focusable(false)
		}
	}

	private fun readString(buffer: ByteBuffer): String {
		val bytes = ByteArray(buffer.getInt())
		buffer.get(bytes)
		return String(bytes, Charsets.UTF_8)
	}

	private inline fun readLength(buffer: ByteBuffer, take: (Int, Float) -> Unit) {
		val tag = buffer.get().toInt()
		take(tag, if (tag == LengthTag.AUTO) 0f else buffer.getFloat())
	}
}
