package io.github.namecallfilter.gpui.examples

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.request.ErrorResult
import coil3.request.allowHardware
import coil3.result
import io.github.namecallfilter.gpui.GpuiActivity
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import kotlin.concurrent.thread
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ImagesTest {
	@Test
	fun anImageWithNoSizeOfItsOwnHasADpForEachOfItsPixels() {
		val size = read { images -> Size(images[NATURAL]) }
		assertDp(40, 20, size)
	}

	@Test
	fun anImageWithAWidthOrAHeightKeepsItsRatio() {
		val (wide, low) = read { images -> Size(images[WIDE]) to Size(images[LOW]) }
		assertDp(80, 40, wide)
		assertDp(20, 10, low)
	}

	@Test
	fun anImageInGrayHasNoColor() {
		val red = read { images -> Drawn(images[GRAY]).at(5, 10) }
		assertTrue("the red of the flag is drawn as ${Integer.toHexString(red)}", isGray(red))
	}

	@Test
	fun anImageThatCannotBeLoadedShowsNothingAndTakesNoRoom() {
		val (drawable, size) = read { images -> images[MISSING].drawable to Size(images[MISSING]) }
		assertNull(drawable)
		assertDp(0, 0, size)
	}

	@Test
	fun anImageAtAPathIsLoadedFromTheFileThere() {
		val (size, red) = read { images -> Size(images[SAVED]) to Drawn(images[SAVED]).at(5, 10) }
		assertDp(40, 20, size)
		assertEquals(Color.RED, red)
	}

	@Test
	fun anImageAtAnHttpUriIsLoadedOverTheNetwork() {
		val flag = InstrumentationRegistry.getInstrumentation().targetContext.assets.open("flag.png").use { it.readBytes() }
		ServerSocket(8317, 1, InetAddress.getByName("127.0.0.1")).use { server ->
			thread {
				try {
					while (true) {
						server.accept().use { socket ->
							val request = socket.getInputStream().bufferedReader()
							do {
								val line = request.readLine()
							} while (line.isNotEmpty())
							val head = "HTTP/1.1 200 OK\r\nContent-Type: image/png\r\nContent-Length: ${flag.size}\r\nConnection: close\r\n\r\n"
							socket.getOutputStream().apply {
								write(head.toByteArray())
								write(flag)
								flush()
							}
						}
					}
				} catch (_: SocketException) {
					// The test is over and has closed the server.
				}
			}
			ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
				texts(scenario, { loaded(it) && images(it)[SERVED].drawable != null }) { true }
				val (size, red) = onActivity(scenario) { activity ->
					val served = images(activity)[SERVED]
					Size(served) to Drawn(served).at(5, 10)
				}
				assertDp(40, 20, size)
				assertEquals(Color.RED, red)
			}
		}
	}

	@Test
	fun anImageIsFittedToItsElementAsItsStyleSays() {
		val drawn = read { images ->
			listOf(FILLS, CONTAINED, COVERS, AS_IT_IS, SCALED_DOWN, NOT_SCALED_UP, CONTAINED_BY_A_LARGER_ELEMENT).map { Drawn(images[it]) }
		}
		val (fills, contained, covers, asItIs) = drawn
		val (scaledDown, notScaledUp, containedByALargerElement) = drawn.drop(4)

		assertEquals("the flag is stretched to the height of the square", listOf(Color.RED, Color.BLUE, Color.RED), fills.at(5 to 2, 20 to 2, 5 to 38))
		assertEquals(
			"the flag is as wide as the square, in its middle",
			listOf(CLEAR, Color.RED, Color.BLUE, CLEAR),
			contained.at(5 to 2, 5 to 20, 20 to 20, 5 to 38),
		)
		assertEquals(
			"the flag is as high as the square, which shows the middle of it",
			listOf(Color.BLUE, Color.BLUE, Color.BLUE),
			covers.at(2 to 2, 5 to 20, 38 to 38),
		)
		assertEquals(
			"the flag is at its own size from the top left corner, and cut to its element",
			listOf(Color.RED, Color.RED, Color.BLUE),
			asItIs.at(5 to 2, 5 to 18, 15 to 10),
		)
		assertEquals(
			"the flag is half its size in an element half as wide as it",
			listOf(CLEAR, Color.RED, Color.BLUE, CLEAR),
			scaledDown.at(2 to 2, 2 to 10, 10 to 10, 2 to 18),
		)
		assertEquals(
			"the flag is at its own size in the middle of a larger element",
			listOf(CLEAR, Color.RED, Color.BLUE, CLEAR),
			notScaledUp.at(5 to 20, 15 to 20, 30 to 20, 30 to 5),
		)
		assertEquals(
			"the flag is as wide as a larger element that contains it",
			listOf(Color.RED, Color.RED, Color.BLUE, CLEAR),
			containedByALargerElement.at(5 to 20, 5 to 7, 30 to 20, 30 to 2),
		)
	}

	@Test
	fun imagesThatAClickGivesAnotherImageShowItAtItsSizeAndNoneWhenTheyAreGivenNone() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			texts(scenario, ::loaded) { true }

			tap(image(scenario, CLICKED_IN_A_SQUARE))

			texts(scenario, { loaded(it) && Size(images(it)[CLICKED]).isDp(20, 40) }) { true }
			assertEquals(Color.GREEN, onActivity(scenario) { Drawn(images(it)[CLICKED]).at(10, 20) })
			assertEquals(
				"the square shows the image as high as it is, in its middle",
				listOf(Color.GREEN, CLEAR),
				onActivity(scenario) { Drawn(images(it)[CLICKED_IN_A_SQUARE]).at(20 to 2, 5 to 20) },
			)

			tap(image(scenario, CLICKED_IN_A_SQUARE))

			texts(scenario, { laidOut(it) && Size(images(it)[CLICKED]).isDp(0, 0) }) { true }
			val shown = onActivity(scenario) { activity ->
				val square = images(activity)[CLICKED_IN_A_SQUARE]
				val parent = square.parent as ViewGroup
				parent.removeView(square)
				parent.addView(square)
				listOf(CLICKED, CLICKED_IN_A_SQUARE).map { images(activity)[it].drawable }
			}
			assertEquals("neither shows an image, nor does the one that left its window and came back", listOf(null, null), shown)
			texts(scenario, ::laidOut) { true }

			tap(image(scenario, CLICKED_IN_A_SQUARE))

			texts(scenario, { loaded(it) && Size(images(it)[CLICKED]).isDp(40, 20) }) { true }
			assertEquals(Color.RED, onActivity(scenario) { Drawn(images(it)[CLICKED]).at(5, 10) })
			assertEquals(
				"the square shows the flag as wide as it is, in its middle",
				listOf(CLEAR, Color.RED),
				onActivity(scenario) { Drawn(images(it)[CLICKED_IN_A_SQUARE]).at(20 to 2, 5 to 20) },
			)
		}
	}

	@Test
	fun anImageThatAFingerGoesDownOnIsShownAnotherWayAndThenAsItWas() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val before = texts(scenario, ::loaded) { true }.single().text.removePrefix("Pressed ").toInt()

			tap(image(scenario, PRESSED))

			texts(scenario) { it.single().text == "Pressed ${before + 1}" }
			val blue = onActivity(scenario) { Drawn(images(it)[PRESSED]).at(5, 2) }
			assertTrue("the flag covers its element in gray, and draws ${Integer.toHexString(blue)}", isGray(blue))

			tap(image(scenario, PRESSED))

			texts(scenario) { it.single().text == "Pressed ${before + 2}" }
			val contained = onActivity(scenario) { Drawn(images(it)[PRESSED]).at(5 to 2, 5 to 20) }
			assertEquals("the flag is in the middle of its element in color", listOf(CLEAR, Color.RED), contained)
		}
	}

	@Test
	fun theRowsOfAListAreAsHighAsTheImagesInThem() {
		val (first, second, between) = read { images ->
			val tops = listOf(FIRST_ROW, SECOND_ROW).map { index -> Rect().also { images[index].getGlobalVisibleRect(it) }.top }
			Triple(Size(images[FIRST_ROW]), Size(images[SECOND_ROW]), tops[1] - tops[0])
		}
		assertDp(40, 20, first)
		assertDp(40, 20, second)
		assertTrue("the second row is $between pixels under the first", Size(0, between, first.density).isDp(0, 28))
	}

	/** What [read] makes of the views of the app's images, top to bottom, once they are loaded and laid out. */
	private fun <T> read(read: (List<ImageView>) -> T): T =
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			texts(scenario, ::loaded) { true }
			onActivity(scenario) { read(images(it)) }
		}

	/** Where the image at [index] is on the screen, as something to touch. */
	private fun image(scenario: ActivityScenario<GpuiActivity>, index: Int): Text =
		onActivity(scenario) { activity -> Text("", Rect().also { images(activity)[index].getGlobalVisibleRect(it) }) }

	/** Whether every image is shown or could not be loaded, and the views are laid out for them. */
	private fun loaded(activity: GpuiActivity): Boolean = laidOut(activity) && images(activity).all { it.drawable != null || it.result is ErrorResult }

	private fun laidOut(activity: GpuiActivity): Boolean =
		images(activity).size == IMAGES && !activity.findViewById<View>(android.R.id.content).isLayoutRequested

	private fun images(activity: GpuiActivity): List<ImageView> {
		val images = ArrayList<ImageView>()
		collect(activity.findViewById(android.R.id.content), images)
		return images
	}

	private fun collect(view: View, images: MutableList<ImageView>) {
		if (view is ViewGroup) {
			for (index in 0 until view.childCount) collect(view.getChildAt(index), images)
		} else if (view is ImageView) {
			images.add(view)
		}
	}

	/** Whether [color] is a gray that is neither black nor white, and not see-through. */
	private fun isGray(color: Int): Boolean {
		val gray = Color.red(color)
		return Color.alpha(color) == 255 && gray == Color.green(color) && gray == Color.blue(color) && gray in 1..254
	}

	private fun assertDp(width: Int, height: Int, size: Size) {
		assertTrue("an image that is $width by $height dp is ${size.width} by ${size.height} pixels", size.isDp(width, height))
	}

	/** The width and the height of a view in pixels, and how many pixels the view's screen has to the dp. */
	private data class Size(val width: Int, val height: Int, val density: Float) {
		constructor(view: View) : this(view.width, view.height, view.resources.displayMetrics.density)

		/** Whether this is [width] by [height] dp, to the pixel that a frame is rounded to. */
		fun isDp(width: Int, height: Int): Boolean = abs(this.width - width * density) <= 1 && abs(this.height - height * density) <= 1
	}

	/** What a view draws. */
	private class Drawn(view: View) {
		private val density = view.resources.displayMetrics.density
		private val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)

		init {
			view.draw(Canvas(bitmap))
		}

		/** The color in the middle of the dp that is [x] dp from the left of the view and [y] dp from its top. */
		fun at(x: Int, y: Int): Int = bitmap.getPixel(((x + 0.5f) * density).toInt(), ((y + 0.5f) * density).toInt())

		fun at(vararg points: Pair<Int, Int>): List<Int> = points.map { (x, y) -> at(x, y) }
	}

	private companion object {
		// The images of the app, top to bottom and left to right, and then those of its list's rows.
		const val NATURAL = 0
		const val WIDE = 1
		const val LOW = 2
		const val GRAY = 3
		const val MISSING = 4
		const val SERVED = 5
		const val SAVED = 6
		const val FILLS = 7
		const val CONTAINED = 8
		const val COVERS = 9
		const val AS_IT_IS = 10
		const val SCALED_DOWN = 11
		const val NOT_SCALED_UP = 12
		const val CONTAINED_BY_A_LARGER_ELEMENT = 13
		const val CLICKED = 14
		const val CLICKED_IN_A_SQUARE = 15
		const val PRESSED = 16
		const val FIRST_ROW = 17
		const val SECOND_ROW = 18
		const val IMAGES = 19

		const val CLEAR = 0

		// A view cannot be drawn to a bitmap, which is how these tests read what it draws, while it
		// shows a bitmap that only the graphics hardware holds.
		@BeforeClass
		@JvmStatic
		fun keepImagesInMemory() {
			SingletonImageLoader.setSafe { context -> ImageLoader.Builder(context).allowHardware(false).build() }
		}

		@BeforeClass
		@JvmStatic
		fun saveTheFlagAsAFile() {
			val context = InstrumentationRegistry.getInstrumentation().targetContext
			context.assets.open("flag.png").use { flag -> File(context.filesDir, "flag #1.png").outputStream().use { flag.copyTo(it) } }
		}
	}
}
