package io.github.namecallfilter.gpui

import java.io.Closeable
import java.io.InputStream
import java.nio.ByteBuffer

internal fun interface FontBytes {
	fun read(offset: Long, length: Int): ByteBuffer
}

internal class UnreadableFont(message: String) : Exception(message)

internal fun fontBytes(buffer: ByteBuffer) = FontBytes { offset, length ->
	val file = buffer.slice()
	val start = minOf(offset, file.limit().toLong()).toInt()
	file.position(start)
	file.limit(start + minOf(length, file.remaining()))
	file.slice()
}

// Reuses one stream for forward reads and reopens only on backward seeks.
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

// width is the OS/2 usWidthClass (1..9, default 5); weights is the fvar `wght` range if present.
internal data class FontFace(val family: String, val width: Int, val weights: ClosedFloatingPointRange<Float>?)

// Reads tables in file offset order so StreamFontBytes can parse sequentially without reopening.
internal fun fontFaces(file: FontBytes, warn: (String) -> Unit): List<FontFace> {
	val header = exactly(file, 0, 12)
	val faces = if (header.getInt(0) == COLLECTION) {
		val count = header.getInt(8)
		if (count !in 1..MAX_FACES) throw UnreadableFont("the file is a collection of $count fonts")
		val offsets = exactly(file, 12, count * 4)
		LongArray(count) { offsets.getInt(it * 4).toUInt().toLong() }
	} else {
		longArrayOf(0)
	}
	val directories = faces.indices.sortedBy { faces[it] }.associateWith { face ->
		val at = faces[face]
		directory(file, at, if (at == 0L) header else exactly(file, at, 12))
	}
	val families = HashMap<Table, String>()
	val widths = HashMap<Table, Int>()
	val weights = HashMap<Table, ClosedFloatingPointRange<Float>?>()
	val tables = directories.values.flatMap { listOfNotNull(it.name, it.os2, it.fvar) }.distinct().sortedBy { it.offset }
	for (table in tables) {
		when (table.tag) {
			NAME -> families[table] = family(exactly(file, table.offset, table.length))
			OS2 -> widths[table] =
				u16(exactly(file, table.offset, table.length), WIDTH_CLASS).takeIf { it in 1..9 } ?: NORMAL_WIDTH
			else -> weights[table] = try {
				weights(file, table)
			} catch (e: UnreadableFont) {
				warn("the fvar table at byte ${table.offset} does not read, so it gives no weight axis: ${e.message}")
				null
			}
		}
	}
	return faces.indices.map { face ->
		val directory = directories.getValue(face)
		FontFace(
			families.getValue(directory.name),
			directory.os2?.let(widths::getValue) ?: NORMAL_WIDTH,
			directory.fvar?.let(weights::getValue),
		)
	}
}

private data class Table(val tag: Int, val offset: Long, val length: Int)

private class Directory(val name: Table, val os2: Table?, val fvar: Table?)

private fun directory(file: FontBytes, at: Long, offsetTable: ByteBuffer): Directory {
	if (offsetTable.getInt(0) !in FACE_VERSIONS) throw UnreadableFont("there is no font at byte $at")
	val count = u16(offsetTable, 4)
	val directory = exactly(file, at + 12, count * 16)
	val records = (0 until count).map { it * 16 }
	val name = records.firstOrNull { directory.getInt(it) == NAME }
		?: throw UnreadableFont("the font at byte $at has no name table")
	val length = directory.getInt(name + 12).toUInt().toLong()
	if (length > MAX_NAME_TABLE) throw UnreadableFont("the font at byte $at has a name table of $length bytes")
	val os2 = records.firstOrNull { directory.getInt(it) == OS2 && directory.getInt(it + 12).toUInt() >= WIDTH_END.toUInt() }
		?.let { Table(OS2, directory.getInt(it + 8).toUInt().toLong(), WIDTH_END) }
	val fvar = records.firstOrNull { directory.getInt(it) == FVAR }?.let {
		val whole = minOf(directory.getInt(it + 12).toUInt(), Int.MAX_VALUE.toUInt()).toInt()
		Table(FVAR, directory.getInt(it + 8).toUInt().toLong(), whole)
	}
	return Directory(Table(NAME, directory.getInt(name + 8).toUInt().toLong(), length.toInt()), os2, fvar)
}

private fun weights(file: FontBytes, fvar: Table): ClosedFloatingPointRange<Float>? {
	if (fvar.length < FVAR_HEADER) throw UnreadableFont("it is ${fvar.length} bytes")
	val header = exactly(file, fvar.offset, FVAR_HEADER)
	val axes = u16(header, 4)
	val count = u16(header, 8)
	val size = u16(header, 10)
	if (size < AXIS_RANGE_END) throw UnreadableFont("its axes' records are $size bytes each")
	if (axes + count.toLong() * size > fvar.length) throw UnreadableFont("its $count axes reach past its end")
	for (axis in 0 until count) {
		val record = exactly(file, fvar.offset + axes + axis.toLong() * size, AXIS_RANGE_END)
		if (record.getInt(0) != WGHT) continue
		val start = fixed(record, 4)
		val end = fixed(record, 12)
		if (start < 1 || end > 1000 || start > end) throw UnreadableFont("its wght axis runs from $start to $end")
		return start..end
	}
	return null
}

private fun fixed(buffer: ByteBuffer, at: Int) = buffer.getInt(at) / 65536f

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

// Lower rank wins: typographic family > family; Windows US English > other Windows > Unicode > Mac Roman.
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

private const val COLLECTION = 0x74746366 // 'ttcf'
private const val NAME = 0x6e616d65 // 'name'
private const val OS2 = 0x4f532f32 // 'OS/2'
private const val WIDTH_CLASS = 6 // OS/2 usWidthClass offset
private const val WIDTH_END = WIDTH_CLASS + 2
internal const val NORMAL_WIDTH = 5
private const val FVAR = 0x66766172 // 'fvar'
private const val WGHT = 0x77676874 // 'wght'
private const val FVAR_HEADER = 16
private const val AXIS_RANGE_END = 16
// TrueType (0x00010000), CFF ('OTTO'), and Apple TrueType ('true').
private val FACE_VERSIONS = intArrayOf(0x00010000, 0x4f54544f, 0x74727565)
private const val MAX_FACES = 1024
// Maximum span addressable by three 16-bit offsets/lengths in OpenType name table.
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
