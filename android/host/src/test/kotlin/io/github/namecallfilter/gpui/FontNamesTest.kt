package io.github.namecallfilter.gpui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer

/**
 * A font file names the family of each of its faces in the face's `name` table, gives its width in its `OS/2` table and
 * the weights of its weight axis in its `fvar` table, and the host reads those tables and the directories that lead to
 * them, nothing else, checking each offset and length against what holds it.
 */
class FontNamesTest {
	@Test
	fun aFaceIsOfTheTypographicFamilyItNamesAndElseOfItsFamily() {
		val black = face(name(windows(FAMILY, "Lato Black"), windows(TYPOGRAPHIC_FAMILY, "Lato")))
		assertEquals(listOf("Lato"), families(fontFile(black)))
		assertEquals(listOf("Ahem"), families(fontFile(face(name(windows(FAMILY, "Ahem"))))))
	}

	@Test
	fun aFaceIsOfTheWidthClassItsOs2TableGivesAndElseOfNormalWidth() {
		val name = name(windows(FAMILY, "Ahem"))
		assertEquals(listOf(3), widths(fontFile(face(name, os2 = os2(width = 3)))))
		assertEquals("with no OS/2 table", listOf(5), widths(fontFile(face(name))))
		for (width in listOf(0, 10)) {
			assertEquals("of width class $width", listOf(5), widths(fontFile(face(name, os2 = os2(width = width)))))
		}
		// The file ends where its OS/2 table does, before a width class would.
		val short = fontFile(listOf("name" to name, "OS/2" to os2(width = 3).copyOf(6)))
		val end = ByteBuffer.wrap(short).getInt(record(short, 0, "OS/2") + 8) + 6
		assertEquals("with an OS/2 table that ends before its width class", listOf(5), widths(short.copyOf(end)))
	}

	@Test
	fun aWindowsRecordInUsEnglishNamesTheFamilyBeforeAWindowsRecordInAnotherLanguageAUnicodeOneAndAMacintoshOne() {
		val mac = mac(FAMILY, "Mac")
		val unicode = unicode(FAMILY, "Unicode")
		val german = windows(FAMILY, "Deutsch", language = 0x0407)
		val english = windows(FAMILY, "English")
		val japanese = windows(FAMILY, "Japanese", language = 0x0411)
		assertEquals(listOf("English"), families(fontFile(face(name(mac, unicode, german, english)))))
		assertEquals(
			"in the order of their languages, as a name table sorts them",
			listOf("English"),
			families(fontFile(face(name(german, english, japanese)))),
		)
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
		val wide = fontFile(face(name(windows(FAMILY, "One")), os2 = os2(width = 7)), face(name(windows(FAMILY, "Two"))))
		assertEquals(listOf(7, 5), widths(wide))

		// The second face's directory points at the first face's name table, as a collection's faces may share tables.
		val shared = ByteBuffer.wrap(collection.copyOf())
		shared.putInt(nameRecord(collection, 1) + 8, shared.getInt(nameRecord(collection, 0) + 8))
		assertEquals(listOf("One", "One"), families(shared.array()))
	}

	@Test
	fun aFaceHasTheWeightsOfTheWghtAxisOfItsFvarTable() {
		val name = name(windows(FAMILY, "Ahem"))
		val axes = fvar("wdth" to 75f..125f, "wght" to 100f..900.5f)
		assertEquals(listOf(100f..900.5f), weights(fontFile(face(name, fvar = axes))))
		assertEquals("with no fvar table", listOf(null), weights(fontFile(face(name))))
		assertEquals("with no wght axis", listOf(null), weights(fontFile(face(name, fvar = fvar("wdth" to 75f..125f)))))
	}

	@Test
	fun anFvarTableThatDoesNotReadGivesNoWeightAxisWithAWarning() {
		val name = name(windows(FAMILY, "Ahem"))
		val wght = "wght" to 100f..900f
		val tables = mapOf(
			"shorter than its header" to fvar(wght).copyOf(12),
			"whose axes reach past its end" to fvar(wght).copyOf(16 + 19),
			"whose axes' records are too short" to fvar(wght).also { ByteBuffer.wrap(it).putShort(10, 12) },
			"whose wght axis starts below 1" to fvar("wght" to 0f..900f),
			"whose wght axis ends past 1000" to fvar("wght" to 100f..1001f),
			"whose wght axis ends before it starts" to fvar("wght" to 900f..100f),
		)
		for ((what, table) in tables) {
			val warnings = mutableListOf<String>()
			val faces = fontFaces(fontBytes(ByteBuffer.wrap(fontFile(face(name, fvar = table))))) { warnings += it }
			assertEquals(what, listOf(FontFace("Ahem", 5, null)), faces)
			assertEquals("one warning for a table $what: $warnings", 1, warnings.size)
		}
	}

	@Test
	fun onlyTheHeaderTheTableDirectoryTheNameTableTheWidthClassAndTheAxesUpToTheWghtAxisAreRead() {
		val name = name(windows(FAMILY, "Ahem"))
		val axes = fvar("wdth" to 75f..125f, "wght" to 100f..900f, "opsz" to 8f..144f)
		val file = fontFile(face(name, glyphs = ByteArray(100_000), os2 = os2(width = 3), fvar = axes))
		val reads = mutableListOf<Pair<Long, Int>>()
		val bytes = fontBytes(ByteBuffer.wrap(file))
		val faces = fontFaces(
			FontBytes { offset, length ->
				reads += offset to length
				bytes.read(offset, length)
			},
			::noWarning,
		)
		assertEquals(listOf(FontFace("Ahem", 3, 100f..900f)), faces)
		val os2At = ByteBuffer.wrap(file).getInt(record(file, 0, "OS/2") + 8).toLong()
		val fvarAt = ByteBuffer.wrap(file).getInt(record(file, 0, "fvar") + 8).toLong()
		val nameAt = ByteBuffer.wrap(file).getInt(nameRecord(file, 0) + 8).toLong()
		val fvarReads = listOf(fvarAt to 16, fvarAt + 16 to 16, fvarAt + 16 + 20 to 16)
		assertEquals(listOf(0L to 12, 12L to 4 * 16, os2At to 8) + fvarReads + listOf(nameAt to name.size), reads)
	}

	@Test
	fun aStreamIsReadOnceFromItsStartToItsEnd() {
		// The first face's OS/2 table comes after its name table, and the second's before it.
		val collection = fontFile(
			listOf("name" to name(windows(FAMILY, "One")), "OS/2" to os2(width = 3)),
			listOf("OS/2" to os2(width = 7), "name" to name(windows(FAMILY, "Two"))),
		)
		var opened = 0
		val faces = StreamFontBytes {
			opened++
			ByteArrayInputStream(collection)
		}.use { fontFaces(it, ::noWarning) }
		assertEquals(listOf(FontFace("One", 3, null), FontFace("Two", 7, null)), faces)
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

		val wide = fontFile(face(name(windows(FAMILY, "Ahem")), os2 = os2(width = 3)))
		val os2At = ByteBuffer.wrap(wide).getInt(record(wide, 0, "OS/2") + 8)
		assertThrows("a file cut in the width class", UnreadableFont::class.java) { families(wide.copyOf(os2At + 7)) }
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
	fun aNameTableLongerThanItsRecordsCanReachIsUnreadableWithoutBeingRead() {
		val file = fontFile(face(name(windows(FAMILY, "Ahem"))))
		val record = nameRecord(file, 0)
		// 4 GB, the most that a table's record can say.
		ByteBuffer.wrap(file).putInt(record + 12, -1)
		val nameAt = ByteBuffer.wrap(file).getInt(record + 8).toLong()
		val reads = mutableListOf<Long>()
		val bytes = fontBytes(ByteBuffer.wrap(file))
		assertThrows(UnreadableFont::class.java) {
			fontFaces(
				FontBytes { offset, length ->
					reads += offset
					bytes.read(offset, length)
				},
				::noWarning,
			)
		}
		assertFalse("the name table is read: $reads", nameAt in reads)
	}

	@Test
	fun aFileThatHasNoFaceWithAFamilyIsUnreadable() {
		val unnamed = ByteBuffer.wrap(fontFile(face(name(windows(FAMILY, "Ahem")))))
		unnamed.putInt(nameRecord(unnamed.array(), 0), 0x6e616d66)
		val woff = ByteBuffer.wrap(fontFile(face(name(windows(FAMILY, "Ahem"))))).putInt(0, 0x774f4646)
		val files = mapOf(
			"an image" to byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 0, 0, 0, 0x0d),
			"a collection of no fonts" to fontFile(collection = true),
			"a font with no name table" to unnamed.array(),
			"a file that starts as a WOFF font does" to woff.array(),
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

	/** An `OS/2` table of version 0, of [width] class. */
	private fun os2(width: Int): ByteArray = ByteBuffer.allocate(78).putShort(6, width.toShort()).array()

	/**
	 * An `fvar` table of [axes], each a tag and the weights from its start to its end, where it is by default, and of no
	 * named instances.
	 */
	private fun fvar(vararg axes: Pair<String, ClosedFloatingPointRange<Float>>): ByteArray {
		val table = ByteBuffer.allocate(16 + 20 * axes.size)
		for (field in intArrayOf(1, 0, 16, 2, axes.size, 20, 0, 4 + 4 * axes.size)) table.putShort(field.toShort())
		for ((tag, range) in axes) {
			table.put(tag.toByteArray(Charsets.US_ASCII))
			for (value in floatArrayOf(range.start, range.start, range.endInclusive)) {
				table.putInt((value * 65536).toInt())
			}
			table.putShort(0).putShort(256)
		}
		return table.array()
	}

	/**
	 * A face's tables by tag: a `glyf` table of [glyphs], an `OS/2` table, [os2], and an `fvar` table, [fvar], if any,
	 * before its `name` table, [name].
	 */
	private fun face(name: ByteArray, glyphs: ByteArray? = null, os2: ByteArray? = null, fvar: ByteArray? = null) =
		listOfNotNull(glyphs?.let { "glyf" to it }, os2?.let { "OS/2" to it }, fvar?.let { "fvar" to it }, "name" to name)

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
	private fun nameRecord(file: ByteArray, face: Int): Int = record(file, face, "name")

	/** Where the directory record of the table tagged [tag] of [face] is in [file], as [fontFile] lays it out. */
	private fun record(file: ByteArray, face: Int, tag: String): Int {
		val buffer = ByteBuffer.wrap(file)
		val at = if (buffer.getInt(0) == 0x74746366) buffer.getInt(12 + 4 * face) else 0
		val records = (0 until buffer.getShort(at + 4).toInt()).map { at + 12 + 16 * it }
		return records.first { buffer.getInt(it) == ByteBuffer.wrap(tag.toByteArray(Charsets.US_ASCII)).getInt() }
	}

	private fun families(file: ByteArray) = faces(file).map { it.family }

	private fun widths(file: ByteArray) = faces(file).map { it.width }

	private fun weights(file: ByteArray) = faces(file).map { it.weights }

	private fun faces(file: ByteArray) = fontFaces(fontBytes(ByteBuffer.wrap(file)), ::noWarning)

	private fun noWarning(warning: String): Unit = throw AssertionError("a warning: $warning")

	private companion object {
		const val FAMILY = 1
		const val STYLE = 2
		const val TYPOGRAPHIC_FAMILY = 16
		const val MACINTOSH = 1
		const val WINDOWS = 3
	}
}
