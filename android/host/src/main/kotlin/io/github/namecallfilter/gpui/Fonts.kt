package io.github.namecallfilter.gpui

import android.content.res.AssetManager
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.graphics.fonts.FontStyle
import android.util.Log
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The font families that the app brings in its APK and adds as it runs, by the names that their fonts give them, which
 * the main thread alone reads and changes. A family of the app's is drawn in place of the device's family of the same
 * name, in its own fonts alone, as upstream GPUI draws a family that an app adds, and only in its fonts of one width
 * ([ofDrawnWidth]). Of two fonts of one family in one width and style, the one brought first is drawn: the APK's are
 * read as the first view is made, before the app starts, and the ones it adds come after them, in the order it adds
 * them.
 */
internal object Fonts {
	private val families = HashMap<String, Family>()
	private var assetsRead = false

	/**
	 * Registers the faces of each `.ttf`, `.otf` and `.ttc` file under the APK's `assets/fonts/`, once, in the order of
	 * their paths, by the families that they name. A file that is not a font the host can read is left out, with a
	 * warning in the log, and one warning names the fonts that the APK holds compressed.
	 */
	fun readAssets(assets: AssetManager) {
		if (assetsRead) return
		assetsRead = true
		val compressed = mutableListOf<String>()
		for (path in fontFiles(assets, ASSETS)) {
			if (!stored(assets, path)) compressed += "assets/$path"
			val faces = try {
				StreamFontBytes { assets.open(path) }.use {
					fontFaces(it) { warning -> Log.w(TAG, "assets/$path: $warning") }
				}
			} catch (e: UnreadableFont) {
				Log.w(TAG, "assets/$path is not a font that the host can read: ${e.message}")
				continue
			} catch (e: IOException) {
				Log.w(TAG, "assets/$path could not be read", e)
				continue
			}
			faces.forEachIndexed { index, face ->
				families.getOrPut(face.family, ::Family).add("assets/$path", face) {
					drawable(Font.Builder(assets, path).setTtcIndex(index))
				}
			}
		}
		if (compressed.isNotEmpty()) {
			Log.w(
				TAG,
				"${compressed.joinToString()}: the APK holds these fonts compressed, so each is inflated to read its names " +
					"and again to draw it. Store fonts uncompressed: androidResources { noCompress += listOf(\"ttf\", " +
					"\"otf\", \"ttc\") }",
			)
		}
	}

	/**
	 * Builds each font in each of [files], the bytes of a font or of a collection of them, with the face that it is, in
	 * order. Throws [UnreadableFont] if one is not a font the host can read.
	 */
	fun build(files: Array<ByteArray>): List<Pair<FontFace, Font>> = files.withIndex().flatMap { (index, bytes) ->
		val buffer = ByteBuffer.allocateDirect(bytes.size).apply {
			put(bytes)
			flip()
		}
		try {
			fontFaces(fontBytes(buffer)) { Log.w(TAG, "font $index: $it") }
				.mapIndexed { ttc, face -> face to drawable(Font.Builder(buffer).setTtcIndex(ttc)) }
		} catch (e: UnreadableFont) {
			throw UnreadableFont("font $index: ${e.message}")
		} catch (e: IOException) {
			throw UnreadableFont("font $index: ${e.message}")
		} catch (e: IllegalArgumentException) {
			// What Android throws for a font whose name table reads but that it cannot build, or make a family of.
			throw UnreadableFont("font $index: ${e.message}")
		}
	}

	/** Registers [fonts], each of the family that its face names, after the fonts that the family has. */
	fun add(fonts: List<Pair<FontFace, Font>>) {
		for ((face, font) in fonts) families.getOrPut(face.family, ::Family).add("an added font", face) { font }
	}

	/**
	 * The typeface of the app's [family] in its font nearest to [weight] and [italic], with the device's default family
	 * for each character that its fonts have no glyph of, as for a family of the device's. Where that font has a `wght`
	 * axis, it is drawn at [weight] along it, or at the axis's end nearest it. Null if the app brings no family of that
	 * name, or none of its fonts can be read.
	 */
	fun typeface(family: String, weight: Int, italic: Boolean): Typeface? {
		val fonts = families[family] ?: return null
		val style = FontStyle(weight, if (italic) FontStyle.FONT_SLANT_ITALIC else FontStyle.FONT_SLANT_UPRIGHT)
		val key = key(style.weight, style.slant)
		fonts.typefaces[key]?.let { return it }
		val faces = fonts.faces(style) ?: run {
			families.remove(family)
			return null
		}
		return Typeface.CustomFallbackBuilder(faces)
			.setStyle(style)
			.setSystemFallback(DEFAULT_FAMILY)
			.build()
			.also { fonts.typefaces[key] = it }
	}

	/** The fonts of a family, in the order they were brought, each built when the family is next drawn. */
	private class Family {
		/** The fonts brought and not yet built, each with where it came from and its face. */
		private val waiting = mutableListOf<Triple<String, FontFace, () -> Font>>()

		/** The fonts built, each with its face. */
		private val built = mutableListOf<Pair<Font, FontFace>>()

		/** The fonts built of the width drawn, the first of each style. */
		private var drawn: List<Pair<Font, FontFace>>? = null

		/** The typefaces made of the fonts, by the style asked for. */
		val typefaces = HashMap<Int, Typeface>()

		/** Adds the font of [face] that [load] builds from [source], after the fonts the family has. */
		fun add(source: String, face: FontFace, load: () -> Font) {
			waiting += Triple(source, face, load)
			drawn = null
			typefaces.clear()
		}

		/**
		 * The fonts to draw text of [style] in: the family's fonts of the width drawn, the first of each style, or null if
		 * it has none that can be built. Where the one that Android draws the text in has a `wght` axis, that font alone,
		 * built at the style's weight along the axis: at its new weight it could take the style of another of the fonts,
		 * which a family cannot hold twice, or lose the match to one.
		 */
		fun faces(style: FontStyle): FontFamily? {
			val drawn = this.drawn ?: build().also { this.drawn = it }
			val (font, face) = drawn.minByOrNull { (font) -> distance(font.style, style) } ?: return null
			face.weights?.let { return FontFamily.Builder(atWeight(font, it, style.weight)).build() }
			return drawn.drop(1).fold(FontFamily.Builder(drawn[0].first)) { builder, (font) -> builder.addFont(font) }.build()
		}

		/** Builds the fonts waiting, and gives the fonts built of the width drawn, the first of each style. */
		private fun build(): List<Pair<Font, FontFace>> {
			for ((source, face, load) in waiting) {
				try {
					built += load() to face
				} catch (e: IOException) {
					Log.w(TAG, "$source could not be read as a font", e)
				} catch (e: IllegalArgumentException) {
					// What Android throws for a font whose name table reads but that it cannot build, or make a family of.
					Log.w(TAG, "$source could not be read as a font", e)
				}
			}
			waiting.clear()
			return ofDrawnWidth(built) { it.second.width }
				.distinctBy { (font) -> key(font.style.weight, font.style.slant) }
		}
	}

	/**
	 * How far a font of [font] style is from text of [style] for Android, which draws the text in the font of its family
	 * that scores least, the first of those that do: the hundreds of the weights apart, and 2 more where their slants
	 * differ (minikin's `computeMatch`, the same from Android 10 to 16).
	 */
	private fun distance(font: FontStyle, style: FontStyle) =
		abs(font.weight / 100 - style.weight / 100) + if (font.slant == style.slant) 0 else 2

	/**
	 * [font] built at [weight] along its `wght` axis, whose range is [weights], or at the axis's end nearest it, and given
	 * that weight, so that Android fakes bold where the asked weight is past the axis's end as for a font of the end's
	 * weight.
	 */
	private fun atWeight(font: Font, weights: ClosedFloatingPointRange<Float>, weight: Int): Font {
		val at = weight.toFloat().coerceIn(weights)
		return Font.Builder(font.buffer)
			.setTtcIndex(font.ttcIndex)
			.setFontVariationSettings("'wght' $at")
			.setWeight(at.roundToInt())
			.build()
	}

	/**
	 * The font that [builder] builds, once Android has made a family of it alone too. Android builds a font that has no
	 * `cmap` table, and throws only as it makes a family whose font nearest 400 and upright is such a font.
	 *
	 * @throws IllegalArgumentException if Android cannot build the font, or make the family.
	 */
	private fun drawable(builder: Font.Builder): Font = builder.build().also { FontFamily.Builder(it).build() }

	/** Where under the APK's assets the fonts it brings are. */
	private const val ASSETS = "fonts"

	private const val DEFAULT_FAMILY = "sans-serif"

	private const val TAG = "gpui"

	private val EXTENSIONS = setOf("ttf", "otf", "ttc")

	private fun key(weight: Int, slant: Int) = weight * 2 + slant

	/** Whether the APK holds the asset at [path] uncompressed, as only such an asset opens by file descriptor. */
	private fun stored(assets: AssetManager, path: String): Boolean = try {
		assets.openFd(path).close()
		true
	} catch (e: IOException) {
		false
	}

	/** The font files in [directory] of [assets] and in each directory under it, in the order of their paths. */
	private fun fontFiles(assets: AssetManager, directory: String): List<String> =
		assets.list(directory).orEmpty().sorted().flatMap { name ->
			val path = "$directory/$name"
			if (name.substringAfterLast('.').lowercase() in EXTENSIONS) listOf(path) else fontFiles(assets, path)
		}
}

/**
 * Those of [fonts] of the width that is drawn, by each one's [width] class: normal, 5, where any is, else the widest
 * narrower than normal, else the narrowest wider. This is how upstream's font-kit picks a width for text of normal
 * width, before it picks a weight and a slant (`find_best_match`, after CSS Fonts 3 § 5.2), and GPUI asks for no other.
 */
internal fun <T> ofDrawnWidth(fonts: List<T>, width: (T) -> Int): List<T> {
	val widths = fonts.map(width)
	val drawn = if (NORMAL_WIDTH in widths) NORMAL_WIDTH else widths.filter { it < NORMAL_WIDTH }.maxOrNull() ?: widths.minOrNull()
	return fonts.filter { width(it) == drawn }
}
