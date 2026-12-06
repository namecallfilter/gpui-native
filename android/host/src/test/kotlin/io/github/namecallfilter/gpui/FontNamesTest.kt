package io.github.namecallfilter.gpui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer

/**
 * A font file names the family of each of its faces in the face's `name` table, and the host reads that table and the
 * directories that lead to it, nothing else, checking each offset and length against what holds it.
 */
class FontNamesTest {
	@Test
	fun aFaceIsOfTheTypographicFamilyItNamesAndElseOfItsFamily() {
		val black = face(name(windows(FAMILY, "Lato Black"), windows(TYPOGRAPHIC_FAMILY, "Lato")))
		assertEquals(listOf("Lato"), families(fontFile(black)))
		assertEquals(listOf("Ahem"), families(fontFile(face(name(windows(FAMILY, "Ahem"))))))
	}

	@Test
	fun aWindowsRecordInUsEnglishNamesTheFamilyBeforeAWindowsRecordInAnotherLanguageAUnicodeOneAndAMacintoshOne() {
		val mac = mac(FAMILY, "Mac")
		val unicode = unicode(FAMILY, "Unicode")
		val german = windows(FAMILY, "Deutsch", language = 0x0407)
		val english = windows(FAMILY, "English")
		assertEquals(listOf("English"), families(fontFile(face(name(mac, unicode, german, english)))))
		assertEquals(listOf("Deutsch"), families(fontFile(face(name(mac, unicode, german)))))
		assertEquals(listOf("Unicode"), families(fontFile(face(name(mac, unicode)))))
		assertEquals(listOf("Mac"), families(fontFile(face(name(mac)))))
	}

	@Test
	fun aMacintoshRecordIsReadOnlyWhereItIsAscii() {
		val yen = Name(MACINTOSH, 0, 0, FAMILY, byteArrayOf(0x41, 0xb4.toByte()))
		assertThrows(UnreadableFont::class.java) { families(fontFile(face(name(yen)))) }
		assertEquals(listOf("Ahem"), families(fontFile(face(name(yen, mac(TYPOGRAPHIC_FAMILY, "Ahem"))))))
	}

	@Test
	fun eachFaceOfACollectionIsOfTheFamilyItNames() {
		val collection = fontFile(face(name(windows(FAMILY, "One"))), face(name(windows(FAMILY, "Two"))))
		assertEquals(listOf("One", "Two"), families(collection))

		// The second face's directory points at the first face's name table, as a collection's faces may share tables.
		val shared = ByteBuffer.wrap(collection.copyOf())
		shared.putInt(nameRecord(collection, 1) + 8, shared.getInt(nameRecord(collection, 0) + 8))
		assertEquals(listOf("One", "One"), families(shared.array()))
	}

	@Test
	fun onlyTheHeaderTheTableDirectoryAndTheNameTableAreRead() {
		val name = name(windows(FAMILY, "Ahem"))
		val file = fontFile(face(name, glyphs = ByteArray(100_000)))
		val reads = mutableListOf<Pair<Long, Int>>()
		val bytes = fontBytes(ByteBuffer.wrap(file))
		val names = familyNames { offset, length ->
			reads += offset to length
			bytes.read(offset, length)
		}
		assertEquals(listOf("Ahem"), names)
		val nameAt = ByteBuffer.wrap(file).getInt(nameRecord(file, 0) + 8).toLong()
		assertEquals(listOf(0L to 12, 12L to 2 * 16, nameAt to name.size), reads)
	}

	@Test
	fun aStreamIsReadOnceFromItsStartToItsEnd() {
		val collection = fontFile(face(name(windows(FAMILY, "One"))), face(name(windows(FAMILY, "Two"))))
		var opened = 0
		val names = StreamFontBytes {
			opened++
			ByteArrayInputStream(collection)
		}.use { familyNames(it) }
		assertEquals(listOf("One", "Two"), names)
		assertEquals("the file is opened once", 1, opened)
	}

	@Test
	fun aFileThatEndsBeforeWhatItSaysIsInItIsUnreadable() {
		val file = fontFile(face(name(windows(FAMILY, "Ahem"))))
		val record = nameRecord(file, 0)
		val nameEnd = ByteBuffer.wrap(file).run { getInt(record + 8) + getInt(record + 12) }
		for (end in listOf(0, 8, 20, nameEnd - 1)) {
			assertThrows("a file cut at byte $end", UnreadableFont::class.java) { families(file.copyOf(end)) }
		}
		val collection = fontFile(face(name(windows(FAMILY, "One"))), face(name(windows(FAMILY, "Two"))))
		assertThrows(UnreadableFont::class.java) { families(collection.copyOf(16)) }
	}

	@Test
	fun aNameTableWhoseRecordsReachPastItsEndIsUnreadable() {
		val file = fontFile(face(name(windows(FAMILY, "Ahem"))))
		val record = nameRecord(file, 0)
		val buffer = ByteBuffer.wrap(file)
		val table = buffer.getInt(record + 8)

		// The table says it is shorter than the name it holds.
		val short = ByteBuffer.wrap(file.copyOf())
		short.putInt(record + 12, short.getInt(record + 12) - 1)
		assertThrows(UnreadableFont::class.java) { families(short.array()) }

		// The name's record puts it past the table's end.
		val past = ByteBuffer.wrap(file.copyOf())
		past.putShort(table + 6 + 10, 2)
		assertThrows(UnreadableFont::class.java) { families(past.array()) }

		// The table says it has more records than it holds.
		val more = ByteBuffer.wrap(file.copyOf())
		more.putShort(table + 2, 9)
		assertThrows(UnreadableFont::class.java) { families(more.array()) }
	}

	@Test
	fun aFileThatHasNoFaceWithAFamilyIsUnreadable() {
		val unnamed = ByteBuffer.wrap(fontFile(face(name(windows(FAMILY, "Ahem")))))
		unnamed.putInt(nameRecord(unnamed.array(), 0), 0x6e616d66)
		val files = mapOf(
			"an image" to byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 0, 0, 0, 0x0d),
			"a collection of no fonts" to fontFile(collection = true),
			"a font with no name table" to unnamed.array(),
			"a font that names only its style" to fontFile(face(name(windows(STYLE, "Regular")))),
		)
		for ((what, file) in files) {
			assertThrows(what, UnreadableFont::class.java) { families(file) }
		}
	}

	/** A name record: its platform, encoding, language and id, and its text in that platform's encoding. */
	private class Name(val platform: Int, val encoding: Int, val language: Int, val id: Int, val text: ByteArray)

	private fun windows(id: Int, text: String, language: Int = 0x0409) =
		Name(WINDOWS, 1, language, id, text.toByteArray(Charsets.UTF_16BE))

	private fun unicode(id: Int, text: String) = Name(0, 3, 0, id, text.toByteArray(Charsets.UTF_16BE))

	private fun mac(id: Int, text: String) = Name(MACINTOSH, 0, 0, id, text.toByteArray(Charsets.US_ASCII))

	/** A `name` table of [names]. */
	private fun name(vararg names: Name): ByteArray {
		val storage = 6 + names.size * 12
		val table = ByteBuffer.allocate(storage + names.sumOf { it.text.size })
		table.putShort(0).putShort(names.size.toShort()).putShort(storage.toShort())
		var offset = 0
		for (name in names) {
			for (field in intArrayOf(name.platform, name.encoding, name.language, name.id, name.text.size, offset)) {
				table.putShort(field.toShort())
			}
			offset += name.text.size
		}
		names.forEach { table.put(it.text) }
		return table.array()
	}

	/** A face's tables by tag: a `glyf` table of [glyphs], if any, before its `name` table, [name]. */
	private fun face(name: ByteArray, glyphs: ByteArray? = null) =
		listOfNotNull(glyphs?.let { "glyf" to it }, "name" to name)

	/** A font file of [faces], each a list of its tables, which is a collection if [collection]. */
	private fun fontFile(vararg faces: List<Pair<String, ByteArray>>, collection: Boolean = faces.size > 1): ByteArray {
		val header = if (collection) 12 + 4 * faces.size else 0
		val directories = faces.map { 12 + 16 * it.size }
		var data = header + directories.sum()
		val file = ByteBuffer.allocate(data + faces.sumOf { face -> face.sumOf { padded(it.second.size) } })
		if (collection) {
			file.putInt(0x74746366).putInt(0x00010000).putInt(faces.size)
			directories.runningFold(header) { at, directory -> at + directory }.dropLast(1).forEach { file.putInt(it) }
		}
		for (face in faces) {
			file.putInt(0x00010000).putShort(face.size.toShort()).putShort(0).putShort(0).putShort(0)
			for ((tag, bytes) in face) {
				file.put(tag.toByteArray(Charsets.US_ASCII)).putInt(0).putInt(data).putInt(bytes.size)
				data += padded(bytes.size)
			}
		}
		for ((_, bytes) in faces.flatMap { it }) file.put(bytes.copyOf(padded(bytes.size)))
		return file.array()
	}

	private fun padded(size: Int) = (size + 3) / 4 * 4

	/** Where the directory record of the `name` table of [face] is in [file], as [fontFile] lays it out. */
	private fun nameRecord(file: ByteArray, face: Int): Int {
		val buffer = ByteBuffer.wrap(file)
		val at = if (buffer.getInt(0) == 0x74746366) buffer.getInt(12 + 4 * face) else 0
		val records = (0 until buffer.getShort(at + 4).toInt()).map { at + 12 + 16 * it }
		return records.first { buffer.getInt(it) == 0x6e616d65 }
	}

	private fun families(file: ByteArray) = familyNames(fontBytes(ByteBuffer.wrap(file)))

	private companion object {
		const val FAMILY = 1
		const val STYLE = 2
		const val TYPOGRAPHIC_FAMILY = 16
		const val MACINTOSH = 1
		const val WINDOWS = 3
	}
}
