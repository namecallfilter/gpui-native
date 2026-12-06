package io.github.namecallfilter.gpui

import java.io.Closeable
import java.io.InputStream
import java.nio.ByteBuffer

/** Where the bytes of a font file are read from. */
internal fun interface FontBytes {
	/** The [length] bytes of the file from [offset], or fewer where the file ends first. */
	fun read(offset: Long, length: Int): ByteBuffer
}

/** Why a font file is not one that the host can read. */
internal class UnreadableFont(message: String) : Exception(message)

/** The font file that [buffer] holds from its position to its limit. */
internal fun fontBytes(buffer: ByteBuffer) = FontBytes { offset, length ->
	val file = buffer.slice()
	val start = minOf(offset, file.limit().toLong()).toInt()
	file.position(start)
	file.limit(start + minOf(length, file.remaining()))
	file.slice()
}

/**
 * The font file that each stream [open] opens holds from its start. It is read from one stream while each read starts
 * at or after where the one before it ended, and from a new one otherwise.
 */
internal class StreamFontBytes(private val open: () -> InputStream) :
	FontBytes,
	Closeable {
	private var stream: InputStream? = null
	private var position = 0L

	override fun read(offset: Long, length: Int): ByteBuffer {
		val stream = stream?.takeIf { offset >= position } ?: reopen()
		while (position < offset) {
			val skipped = stream.skip(offset - position)
			if (skipped > 0) {
				position += skipped
			} else {
				if (stream.read() < 0) return ByteBuffer.allocate(0)
				position++
			}
		}
		val bytes = ByteArray(length)
		var read = 0
		while (read < length) {
			val count = stream.read(bytes, read, length - read)
			if (count < 0) break
			read += count
		}
		position += read
		return ByteBuffer.wrap(bytes, 0, read).slice()
	}

	override fun close() {
		stream?.close()
	}

	private fun reopen(): InputStream {
		stream?.close()
		position = 0
		return open().also { stream = it }
	}
}

/**
 * The family of each face in a font file, as its `name` table names it: the typographic family where it names one, and
 * its family otherwise. A collection has a face for each of its fonts, and any other file one. Only the file's header,
 * each face's table directory and each face's `name` table are read, in the order they are in the file.
 *
 * @throws UnreadableFont if the file is not a font, a face has no `name` table or one that names no family, or anything
 * that the file says is in it is not.
 */
internal fun familyNames(file: FontBytes): List<String> {
	val header = exactly(file, 0, 12)
	val faces = if (header.getInt(0) == COLLECTION) {
		val count = header.getInt(8)
		if (count !in 1..MAX_FACES) throw UnreadableFont("the file is a collection of $count fonts")
		val offsets = exactly(file, 12, count * 4)
		LongArray(count) { offsets.getInt(it * 4).toUInt().toLong() }
	} else {
		longArrayOf(0)
	}
	val tables = faces.indices.sortedBy { faces[it] }.associateWith { face ->
		val at = faces[face]
		nameTable(file, at, if (at == 0L) header else exactly(file, at, 12))
	}
	val families = tables.values.distinct().sortedBy { it.offset }.associateWith {
		family(exactly(file, it.offset, it.length))
	}
	return faces.indices.map { families.getValue(tables.getValue(it)) }
}

/** Where a face's `name` table is in the file. */
private data class NameTable(val offset: Long, val length: Int)

/** The `name` table of the face whose offset table, [offsetTable], is at [at]. */
private fun nameTable(file: FontBytes, at: Long, offsetTable: ByteBuffer): NameTable {
	if (offsetTable.getInt(0) !in FACE_VERSIONS) throw UnreadableFont("there is no font at byte $at")
	val count = u16(offsetTable, 4)
	val directory = exactly(file, at + 12, count * 16)
	val record = (0 until count).map { it * 16 }.firstOrNull { directory.getInt(it) == NAME }
		?: throw UnreadableFont("the font at byte $at has no name table")
	val length = directory.getInt(record + 12).toUInt().toLong()
	if (length > MAX_NAME_TABLE) throw UnreadableFont("the font at byte $at has a name table of $length bytes")
	return NameTable(directory.getInt(record + 8).toUInt().toLong(), length.toInt())
}

/** The family that the `name` table [table] names, from the record that [rank] puts first. */
private fun family(table: ByteBuffer): String {
	need(table, 6)
	val count = u16(table, 2)
	val storage = u16(table, 4)
	need(table, 6 + count * 12)
	var family: String? = null
	var familyRank = Int.MAX_VALUE
	for (record in (0 until count).map { 6 + it * 12 }) {
		val platform = u16(table, record)
		val rank = rank(platform, u16(table, record + 2), u16(table, record + 4), u16(table, record + 6))
		if (rank == null || rank >= familyRank) continue
		val start = storage + u16(table, record + 10)
		val length = u16(table, record + 8)
		need(table, start + length)
		val bytes = ByteArray(length)
		table.duplicate().apply { position(start) }.get(bytes)
		val text = text(platform, bytes)?.takeIf { it.isNotBlank() } ?: continue
		family = text
		familyRank = rank
	}
	return family ?: throw UnreadableFont("the name table names no family")
}

/**
 * Where a name record of [platform], [encoding], [language] and [id] comes among those that name the family, the first
 * first, or null if it names none: the typographic family before the family, and of each, a Windows record in US
 * English, a Windows record in another language, a Unicode record, then a Macintosh record in Roman.
 */
private fun rank(platform: Int, encoding: Int, language: Int, id: Int): Int? {
	val name = when (id) {
		TYPOGRAPHIC_FAMILY -> 0
		FAMILY -> 1
		else -> return null
	}
	val windows = platform == WINDOWS && (encoding == WINDOWS_BMP || encoding == WINDOWS_FULL)
	val record = when {
		windows -> if (language == US_ENGLISH) 0 else 1
		platform == UNICODE -> 2
		platform == MACINTOSH && encoding == MACINTOSH_ROMAN -> 3
		else -> return null
	}
	return name * 4 + record
}

/**
 * The text of a record of [platform]: UTF-16BE on Windows and Unicode, and Mac Roman on Macintosh, of which only ASCII
 * is read. Null if [bytes] are not text of that encoding.
 */
private fun text(platform: Int, bytes: ByteArray): String? = when {
	platform != MACINTOSH -> if (bytes.size % 2 == 0) String(bytes, Charsets.UTF_16BE) else null
	bytes.all { it >= 0 } -> String(bytes, Charsets.US_ASCII)
	else -> null
}

private fun exactly(file: FontBytes, offset: Long, length: Int): ByteBuffer {
	val bytes = file.read(offset, length)
	if (bytes.remaining() < length) throw UnreadableFont("the file ends before byte ${offset + length}")
	return bytes
}

private fun need(table: ByteBuffer, end: Int) {
	if (end > table.limit()) throw UnreadableFont("the name table ends before byte $end")
}

private fun u16(buffer: ByteBuffer, at: Int) = buffer.getShort(at).toInt() and 0xffff

/** `ttcf`. */
private const val COLLECTION = 0x74746366

/** `name`. */
private const val NAME = 0x6e616d65

/** The versions of a face's offset table: TrueType outlines, CFF outlines (`OTTO`), and Apple's TrueType (`true`). */
private val FACE_VERSIONS = intArrayOf(0x00010000, 0x4f54544f, 0x74727565)

private const val MAX_FACES = 1024

/** As far as a name record reaches: its storage's offset, its own offset and its length are each 16 bits. */
private const val MAX_NAME_TABLE = 3L * 0xffff

private const val FAMILY = 1
private const val TYPOGRAPHIC_FAMILY = 16

private const val UNICODE = 0
private const val MACINTOSH = 1
private const val WINDOWS = 3

private const val MACINTOSH_ROMAN = 0
private const val WINDOWS_BMP = 1
private const val WINDOWS_FULL = 10
private const val US_ENGLISH = 0x0409
