package io.github.namecallfilter.gpui

import android.os.Handler
import android.os.Looper
import android.util.Log

/** The natives of the app's library, and what the library calls back. */
internal object Bridge {
	// A view that changes between frames leaves a sync barrier in the main thread's queue until the next frame's
	// traversal. A batch posted behind it would come due a frame after that traversal, so it is posted asynchronously,
	// which the barrier lets through, and so are the fonts that go before it.
	private val mainThread = Handler.createAsync(Looper.getMainLooper())

	/** The view the app is attached to, if any. It belongs to the main thread. */
	var host: GpuiView? = null

	private val requests by lazy {
		HostRequests(object : HostRequests.Answers {
			override fun reply(request: Long, value: String) = nativeReply(request, value)

			override fun streamItem(request: Long, value: String) = nativeStreamItem(request, value)

			override fun streamEnded(request: Long) = nativeStreamEnded(request)

			override fun notRegistered(request: Long, name: String) = nativeNotRegistered(request, name)

			override fun failed(request: Long, exception: Exception) {
				if (exception is NoActivityException) return nativeNoActivity(request)
				// The app is told only what it is.
				Log.w("gpui", "a method or a stream of the app's Android code failed", exception)
				nativeRequestFailed(request, exception.toString())
			}
		})
	}

	/** The calls that the app's Android code makes of the app. It belongs to the main thread. */
	val appCalls = AppCalls(::nativeCallApp, ::nativeCancelAppCall)

	@JvmStatic
	external fun nativeWireVersion(): Int

	/** Attaches a host whose view and screen are as [nativeEnvironment] takes them, and returns the attachment's id. */
	@JvmStatic
	external fun nativeAttach(
		width: Float,
		height: Float,
		density: Float,
		fontScale: Float,
		durationScale: Float,
		interactiveTimeout: Int,
		nonInteractiveTimeout: Int,
		touchExploration: Boolean,
		top: Float,
		right: Float,
		bottom: Float,
		left: Float,
		keyboard: Float,
		dialogWidth: Float,
		dark: Boolean,
		palette: IntArray?,
		rtl: Boolean,
		locales: String,
		hostStrings: Array<String>,
		calendar: Array<String>,
		firstDayOfWeek: Int,
		today: Long,
	): Int

	@JvmStatic
	external fun nativeDetach()

	/** Checks [batch], which must be for the current attachment, and takes its layout props. */
	@JvmStatic
	external fun nativeApply(batch: ByteArray)

	/** Tells the app that every view has batch [seq] applied. */
	@JvmStatic
	external fun nativeApplied(seq: Int)

	/**
	 * Tells the app that [source], a [Wire.ClickSource], clicked the view of [node] when batch [seq]
	 * was the last applied.
	 */
	@JvmStatic
	external fun nativeClick(seq: Int, node: Int, source: Int)

	/**
	 * Tells the app that [source], a [Wire.ClickSource], made a long press on the view of [node] when batch [seq] was the
	 * last applied, with a finger that came down at ([x], [y]) in the host's view, in dp, if it is a touch.
	 */
	@JvmStatic
	external fun nativeLongPress(seq: Int, node: Int, source: Int, x: Float, y: Float)

	/**
	 * Tells the app that a touch tapped the view of [node] twice when batch [seq] was the last applied, with a finger that
	 * came down for the second tap at ([x], [y]) in the host's view, in dp.
	 */
	@JvmStatic
	external fun nativeDoubleTap(seq: Int, node: Int, x: Float, y: Float)

	/**
	 * Tells the app that a touch tapped the range [range], by its index among the text's clickable ranges, of the text
	 * [node] when batch [seq] was the last applied.
	 */
	@JvmStatic
	external fun nativeTextClick(seq: Int, node: Int, range: Int)

	/**
	 * Tells the app that the user let go of a pull of the list [node] far enough down to refresh it when batch [seq]
	 * was the last applied.
	 */
	@JvmStatic
	external fun nativeListRefresh(seq: Int, node: Int)

	/**
	 * Tells the app that the user let go of the row [from] of the list [node] at [to], having dragged it there, when batch
	 * [seq] was the last applied and the list was as of [version].
	 */
	@JvmStatic
	external fun nativeListReorder(seq: Int, node: Int, version: Int, from: Int, to: Int)

	/**
	 * Tells the app that a touch went down and came up on the modal overlay [node] and on none of its
	 * children when batch [seq] was the last applied.
	 */
	@JvmStatic
	external fun nativeOutsideClick(seq: Int, node: Int)

	/**
	 * Tells the app that the host took back for [node] when batch [seq] was the last applied, at the
	 * end of a predictive back gesture if [gesture], which settled the node's back value if [settled].
	 */
	@JvmStatic
	external fun nativeBack(seq: Int, node: Int, gesture: Boolean, settled: Boolean)

	/**
	 * Tells the app that an accessibility service asked for [action], a [Wire.AccessibilityAction], on
	 * the view of [node] when batch [seq] was the last applied. [value] is the value to set, which is
	 * read only for a set.
	 */
	@JvmStatic
	external fun nativeAccessibilityAction(seq: Int, node: Int, action: Int, value: Float)

	/**
	 * Tells the app that the view of [node] is laid out [width] by [height] dp, [x] dp right and [y] dp
	 * down of the top left of the node it is in, before that node scrolls it, when batch [seq] was the
	 * last applied.
	 */
	@JvmStatic
	external fun nativeLaidOut(seq: Int, node: Int, x: Float, y: Float, width: Float, height: Float)

	/**
	 * Tells the app that the pointer went through [phase], a [Wire.PointerPhase], at ([x], [y]) dp in
	 * the host's view when batch [seq] was the last applied. [node] is the node the phase is
	 * reported on, or -1 for none.
	 */
	@JvmStatic
	external fun nativePointer(seq: Int, node: Int, phase: Int, x: Float, y: Float)

	/**
	 * Tells the app that a mouse or a stylus started to hover over the view of [node] if [hovered], and stopped if not, when
	 * batch [seq] was the last applied.
	 */
	@JvmStatic
	external fun nativeHover(seq: Int, node: Int, hovered: Boolean)

	/**
	 * Tells the app that the view of [node], which scrolls, has its children [x] dp left and [y] dp up
	 * of where they start.
	 */
	@JvmStatic
	external fun nativeScroll(node: Int, x: Float, y: Float)

	/** Tells the app that the view of the canvas [node] is laid out [width] by [height] dp. */
	@JvmStatic
	external fun nativeCanvasSize(node: Int, width: Float, height: Float)

	/** Tells the app that the load of the image at [source] for the image [node] stands as [load], a [Wire.ImageLoad]. */
	@JvmStatic
	external fun nativeImageLoad(node: Int, source: String, load: Int)

	/**
	 * Tells the app that the host wants a node for each of the rows from [start] up to [end] of the
	 * list [node], which it has as it is after the `ListSplice` op that gave it [version].
	 */
	@JvmStatic
	external fun nativeListRange(node: Int, version: Int, start: Int, end: Int)

	/**
	 * Tells the app that the list [node], which the host has as it is after the `ListSplice` op that
	 * gave it [version], has the rows from [first] up to [end] in sight with the top of the row
	 * [first] [offset] dp above the top of the list, and whether the list is at its start.
	 */
	@JvmStatic
	external fun nativeListScroll(node: Int, version: Int, first: Int, end: Int, offset: Float, atStart: Boolean)

	/**
	 * Tells the app that input focus moved to the view of [node], or to none of the host's views if it
	 * is -1, when batch [seq] was the last applied.
	 */
	@JvmStatic
	external fun nativeFocusChanged(seq: Int, node: Int)

	/**
	 * Offers the app the key [code] that went down with the modifiers [meta], if the app could use it or if an earlier key
	 * [waits] for what becomes of it. The key types [plain] with no modifier but shift and num lock, and [typed] with those
	 * that are down, or 0 for nothing, and it repeats if [held]. Returns the id that [keyAnswered] calls it, or 0 if the app
	 * is not offered it.
	 */
	@JvmStatic
	external fun nativeKeyDown(code: Int, meta: Int, plain: Int, typed: Int, held: Boolean, waits: Boolean): Int

	/** Tells the app, if it listens to keys, that a key came up, which [nativeKeyDown] tells of. */
	@JvmStatic
	external fun nativeKeyUp(code: Int, meta: Int, plain: Int, typed: Int)

	/**
	 * Tells the app that the host moved the driven value [value] to [number] when batch [seq] was the
	 * last applied.
	 */
	@JvmStatic
	external fun nativeValueChanged(seq: Int, value: Int, number: Float)

	/**
	 * Tells the app that the animation [token] of the driven value [value] stopped at [number], which is its target if
	 * [completed].
	 */
	@JvmStatic
	external fun nativeValueSettled(value: Int, token: Int, completed: Boolean, number: Float)

	/**
	 * Tells the app that a drag of the driven value [value] ended at [number] when batch [seq] was the last applied:
	 * settled on the snap point at [snap], or on none if that is [NO_SNAP], or [cancelled] there by another writer.
	 */
	@JvmStatic
	external fun nativeDragEnded(seq: Int, value: Int, cancelled: Boolean, snap: Int, number: Float)

	/**
	 * Tells the app that the host's view is [width] by [height] pixels at [density] pixels to the dp, that the host
	 * draws text [fontScale] times its size and animations [durationScale] times as long as their own, that UI that hides
	 * itself stays at least [interactiveTimeout] milliseconds with controls and [nonInteractiveTimeout] without, as the
	 * user or an accessibility service asked, that a touch exploration service, such as TalkBack, is on if
	 * [touchExploration], that the system bars and the display cutout cover the view [top],
	 * [right], [bottom] and [left] pixels in from its edges and the keyboard [keyboard] pixels up from its bottom, that
	 * the platform prefers dialogs [dialogWidth] pixels wide, or 0 where it has no such width, and whether the system is
	 * [dark]. [palette] is the system's tonal palettes as [systemPalette] reads them, or null where it has none.
	 *
	 * The host shows the app from right to left if [rtl], and the app takes every x from there: [left] is then in from the
	 * right edge. [locales] are the language tags of the user's locales, the one they like best first, with commas between
	 * them, and [hostStrings] are in the user's language, as the function of that name reads them. [calendar] is how the
	 * first of the locales names the months and the days and writes dates, as [calendarNames] reads it, [firstDayOfWeek]
	 * the day its weeks start on, from 1 for Monday to 7 for Sunday, and [today] the user's date, as
	 * `LocalDate.toEpochDay` counts it. A host whose density, font scale, direction or locales change attaches again
	 * instead.
	 *
	 * Returns whether that pads a node differently, which the host's next [nativeLayout] does.
	 */
	@JvmStatic
	external fun nativeEnvironment(
		width: Float,
		height: Float,
		density: Float,
		fontScale: Float,
		durationScale: Float,
		interactiveTimeout: Int,
		nonInteractiveTimeout: Int,
		touchExploration: Boolean,
		top: Float,
		right: Float,
		bottom: Float,
		left: Float,
		keyboard: Float,
		dialogWidth: Float,
		dark: Boolean,
		palette: IntArray?,
		rtl: Boolean,
		locales: String,
		hostStrings: Array<String>,
		calendar: Array<String>,
		firstDayOfWeek: Int,
		today: Long,
	): Boolean

	/**
	 * Pads the nodes that avoid the keyboard by [keyboard], how far up from the bottom of the host's view the keyboard
	 * covers it in this frame. While the keyboard moves, that is not what [nativeEnvironment] told the app, which is
	 * where the keyboard ends.
	 *
	 * Returns whether that pads a node differently, which the host's next [nativeLayout] does.
	 */
	@JvmStatic
	external fun nativeKeyboard(keyboard: Float): Boolean

	/** Tells the app that the Activity that shows the host was resumed, or paused if not [resumed]. */
	@JvmStatic
	external fun nativeActivityResumed(resumed: Boolean)

	/** Tells the app that the Activity that shows the host was started, or stopped if not [started]. */
	@JvmStatic
	external fun nativeActivityStarted(started: Boolean)

	/** Tells the app that the host's window gained input focus, or lost it if not [active]. */
	@JvmStatic
	external fun nativeWindowActive(active: Boolean)

	/**
	 * Returns how many turns the app ran since the last call, how long they took together and how long the longest took,
	 * in nanoseconds.
	 */
	@JvmStatic
	external fun nativeTurnTimes(): LongArray

	/** Tells the app that the host drew a frame at [time], in nanoseconds, as `Choreographer` tells. */
	@JvmStatic
	external fun nativeFrame(time: Long)

	/**
	 * Measures the text input [node] again at the next layout, and tells the app that the user edited
	 * its text to [text], whose revision is [revision], with the UTF-16 code units from [start] to [end]
	 * selected, when batch [seq] was the last applied.
	 */
	@JvmStatic
	external fun nativeTextChanged(seq: Int, node: Int, revision: Int, text: String, start: Int, end: Int)

	/**
	 * Tells the app that the user selected the UTF-16 code units from [start] to [end] of the text of the
	 * text input [node], whose revision is [revision], when batch [seq] was the last applied.
	 */
	@JvmStatic
	external fun nativeSelectionChanged(seq: Int, node: Int, revision: Int, start: Int, end: Int)

	/**
	 * Tells the app that the user submitted [text], whose revision is [revision], in the text input
	 * [node] when batch [seq] was the last applied.
	 */
	@JvmStatic
	external fun nativeSubmit(seq: Int, node: Int, revision: Int, text: String)

	/** Lets go of [row], a node that the host was given for a row of the list [node], and tells the app. */
	@JvmStatic
	external fun nativeRowReleased(node: Int, row: Int)

	/**
	 * Tells the layout that the view of the image node [node] shows an image [width] by [height] of
	 * its own pixels, and returns whether that changes the node's size, so that the nodes are to be
	 * laid out again.
	 */
	@JvmStatic
	external fun nativeImageSize(node: Int, width: Float, height: Float): Boolean

	/**
	 * Tells the layout that what the view of the native view node [node] shows has changed size, so
	 * that the next layout measures the node again.
	 */
	@JvmStatic
	external fun nativeMeasureAgain(node: Int)

	/**
	 * Lays the node [node] out with [value] for the layout prop [prop], a length in the unit [tag], until a batch sets
	 * the prop or resets it. The nodes are then to be laid out again.
	 */
	@JvmStatic
	external fun nativeShowLayout(node: Int, prop: Int, tag: Int, value: Float)

	/**
	 * Returns each prop that a frame has had show another value since the last call, in the order they changed, or null
	 * if there is none: one that a batch stopped from following a frame shows its own value, and one whose length a
	 * layout resolved shows that length. Each is the id of its node and then the prop's id and its value, as a
	 * `SetProps` op has them, little-endian.
	 */
	@JvmStatic
	external fun nativeFrameLengths(): ByteArray?

	/**
	 * Returns how much of each pixel the SVG [document] covers once it is scaled until it is [width]
	 * pixels wide, one byte a pixel, row by row from the top, or null if it cannot be shown at that
	 * width. The number of rows follows from the SVG's proportions.
	 */
	@JvmStatic
	external fun nativeSvgMask(document: String, width: Int): ByteArray?

	/**
	 * Returns the bytes of the encoded image that the app has in memory at [uri], or null if it shows none there. Any
	 * thread can call this.
	 */
	@JvmStatic
	external fun nativeImageBytes(uri: String): ByteArray?

	/**
	 * Returns the frame at [index] of the decoded image that the app has in memory at [uri], or null if it shows none there
	 * or it has no such frame. A frame is its width and height, how many milliseconds it is shown for and then its
	 * pixels, each a color, row by row from the top. Any thread can call this.
	 */
	@JvmStatic
	external fun nativeImageFrame(uri: String, index: Int): IntArray?

	/**
	 * Lays the nodes out in [width] by [height] pixels, either of which is NaN for an unbounded axis,
	 * apart from the nodes that show the rows of a list. The x, y, width and height of each node that
	 * is laid out are written to [frames] at four times the node's id. Text, native views and text
	 * inputs are measured with [GpuiView.measureNode], each node that scrolls is given the size of what
	 * it shows with [GpuiView.scrollContent], and each native view and text input the insets of what it
	 * holds with [GpuiView.insets].
	 */
	@JvmStatic
	external fun nativeLayout(width: Float, height: Float, host: GpuiView, frames: FloatArray)

	/**
	 * Lays out [row], a node that shows a row of a list, and the nodes in it, in a space [across] pixels
	 * long across the list and as long along it as what the row shows. The host is told of the layout as
	 * [nativeLayout] tells it. Returns the length in pixels that the row and its margins take along the list.
	 */
	@JvmStatic
	external fun nativeLayoutRow(row: Int, across: Float, host: GpuiView, frames: FloatArray): Float

	/** Tells the app that the method that [request] called returned [value], which is JSON. */
	@JvmStatic
	external fun nativeReply(request: Long, value: String)

	/** Tells the app that the stream that [request] opened emitted [value], which is JSON. */
	@JvmStatic
	external fun nativeStreamItem(request: Long, value: String)

	/** Tells the app that the stream that [request] opened has ended. */
	@JvmStatic
	external fun nativeStreamEnded(request: Long)

	/** Tells the app that [request] asked for a method or a stream that is not registered as [name]. */
	@JvmStatic
	external fun nativeNotRegistered(request: Long, name: String)

	/** Tells the app that [request] failed for want of an Activity. */
	@JvmStatic
	external fun nativeNoActivity(request: Long)

	/** Tells the app that [request] failed with [exception]. */
	@JvmStatic
	external fun nativeRequestFailed(request: Long, exception: String)

	/**
	 * Calls the method that the app registered as [name] with [arguments], which are JSON, once the app has started, which
	 * this starts if nothing has yet. The app answers with [replyToCall] or [failCall].
	 */
	@JvmStatic
	external fun nativeCallApp(call: Long, name: String, arguments: String)

	/** Has the app drop what answers [call], and not answer it. */
	@JvmStatic
	external fun nativeCancelAppCall(call: Long)

	/** Called on the app thread once the method that [call] called has returned [value], which is JSON. */
	@JvmStatic
	fun replyToCall(call: Long, value: String) {
		mainThread.post { appCalls.reply(call, value) }
	}

	/** Called on the app thread once [call] has failed with [error]. */
	@JvmStatic
	fun failCall(call: Long, error: String) {
		mainThread.post { appCalls.fail(call, error) }
	}

	/** Called on the app thread to call the method registered as [name] with [arguments], which are JSON. */
	@JvmStatic
	fun call(request: Long, name: String, arguments: String) = requests.call(request, name, arguments)

	/** Called on the app thread to open the stream registered as [name] with [arguments], which are JSON. */
	@JvmStatic
	fun openStream(request: Long, name: String, arguments: String) = requests.openStream(request, name, arguments)

	/** Called on the app thread once the app has dropped [request]. */
	@JvmStatic
	fun cancel(request: Long) = requests.cancel(request)

	/**
	 * Called on a thread of the app's Rust code that panicked, with Rust's [message] of the panic and the [frames] of its
	 * stack, as [RustPanic] reads them. The process aborts once this returns.
	 */
	@JvmStatic
	fun panicked(message: String, frames: String) = GpuiHost.onPanic(RustPanic(message, frames))

	/** Called on the app thread to read the clipboard, as [SystemServices.readClipboard] does. */
	@JvmStatic
	fun readClipboard(): Array<String?>? = SystemServices.readClipboard()

	/** Called on the app thread to write to the clipboard, as [SystemServices.writeClipboard] does. */
	@JvmStatic
	fun writeClipboard(text: String, metadata: String?) = SystemServices.writeClipboard(text, metadata)

	/** Called on a thread of the app's background executor to open a content URI, as [SystemServices.openContent] does. */
	@JvmStatic
	fun openContent(uri: String): Int = SystemServices.openContent(uri)

	/**
	 * Called with the fonts that the app adds, on the thread that adds them, each the bytes of a font file: builds each font
	 * in them, and has the main thread register them before the batches submitted after this. Returns why one of them could
	 * not be read, with none of them registered, or null.
	 */
	@JvmStatic
	fun addFonts(files: Array<ByteArray>): String? {
		val fonts = try {
			Fonts.build(files)
		} catch (e: UnreadableFont) {
			return e.message
		}
		mainThread.post {
			Fonts.add(fonts)
			host?.fontsAdded(fonts.mapTo(HashSet()) { it.first.family })
		}
		return null
	}

	/** Called on the app thread once it is known whether the app [used] the key that it was offered as [key]. */
	@JvmStatic
	fun keyAnswered(key: Int, used: Boolean) {
		mainThread.post { host?.keys?.answered(key, used) }
	}

	/** Called on the app thread with each batch. */
	@JvmStatic
	fun submit(batch: ByteArray) {
		mainThread.post { host?.submit(batch) }
	}
}
