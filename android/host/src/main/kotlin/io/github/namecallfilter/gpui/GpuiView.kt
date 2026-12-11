package io.github.namecallfilter.gpui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Point
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.Trace
import android.util.SparseArray
import android.util.SparseBooleanArray
import android.util.SparseIntArray
import android.view.Choreographer
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.view.WindowInsetsAnimation
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.InputMethodManager
import androidx.annotation.RequiresApi
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.accessibility.AccessibilityEventCompat
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.LocalDate
import java.time.temporal.WeekFields
import java.util.BitSet
import kotlin.math.max
import org.json.JSONObject

/**
 * Shows the app of the library that [load] loads, with an Android view for every node the app
 * renders.
 *
 * The app has one host at a time, of all the views in the process. A view takes it at its first
 * layout in a window, from the view that had it, and gives it up when it is detached, to the view
 * in a started Activity that had it last.
 *
 * A window that is new when the view joins it is first drawn once the view shows the app, or
 * without the app if that takes longer than a second.
 */
class GpuiView(context: Context) : ViewGroup(context) {
	/** The id of this view's attachment to the app, while it is the app's host. */
	private var attachment: Int? = null

	/** The number of the last batch applied, or 0 before the attachment's first. */
	private var applied = 0

	/** What the app was last told of this view and its screen. */
	private var environment: Environment? = null

	/**
	 * Whether the app is shown from right to left, which stays so for as long as the view has the app. The app, the wire
	 * and the layout measure along the window from the edge it starts at, which they call the left one, and the host shows
	 * the mirror image of that: it turns around each x as it places and draws a node's view, and as it tells the app of one.
	 */
	internal val rtl: Boolean get() = environment!!.rtl

	/** The system's tonal palettes, read again as the view attaches and on each configuration change. */
	private var palette: List<Int>? = null

	/** How many touches have ended whose clicks the views may still have to report. */
	private var settlingTouches = 0

	/** How many of the [settlingTouches] lifted from a view that clicks for the app. */
	private var settlingClicks = 0

	/** The batch that came due while a touch was settling. */
	private var held: ByteArray? = null

	/** The events of the touches that started while another was settling, which wait for it. */
	private val waiting = ArrayDeque<MotionEvent>()

	/** The id of the finger that is the app's pointer, while that finger is down and the app's. */
	private var pointer = MotionEvent.INVALID_POINTER_ID

	/** Where the pointer last was in this view, in pixels. */
	private val pointerAt = PointF()

	/** The [Wire.ClickSource] of a click that a view reports now. */
	private var clickSource = Wire.ClickSource.TOUCH

	/** The node whose view the app was last told has input focus, or [NO_NODE] for none. */
	private var reportedFocus = NO_NODE

	/** Whether a batch is being applied, which reports where focus is, and shows or hides the keyboard, once it is done. */
	private var applying = false

	/** The reports of the edits that the batch being applied made, as formatting a text that it set does. */
	private val editedInBatch = ArrayList<() -> Unit>()

	/**
	 * Whether the batch being applied hid the view that had input focus or made the focused input read only, so that its
	 * end shows or hides the keyboard.
	 */
	private var keyboardStale = false

	/**
	 * The focused inputs that the batch being applied disables, which are disabled once the batch has moved focus, while
	 * still no view can take focus: Android hides the keyboard of an input that it disables while the keyboard edits it,
	 * and the input the batch focuses would show it again a frame later.
	 */
	private val disabledOnceFocusMoves = ArrayList<TextInputView>()

	private val focusMoves = ViewTreeObserver.OnGlobalFocusChangeListener { _, _ ->
		highlightFocus()
		if (attachment != null && !applying) {
			reportFocus(always = false)
			hideStrayKeyboard()
		}
	}

	// A view that keeps focus as the window enters or leaves touch mode, as a text input does, hears of no change of its
	// state, and its focus is visible only out of touch mode.
	private val touchModeChanges = ViewTreeObserver.OnTouchModeChangeListener {
		for (index in 0 until viewStates.size()) {
			val state = viewStates.valueAt(index)
			if (state.isFocused) propsOf(viewStates.keyAt(index)) { showState(state) }
		}
		highlightFocus()
	}

	// What covers this view is measured against where the view is, which a layout of any view in the window can
	// move. A node that it pads differently is laid out again before the frame is drawn.
	// The view has its size and its place in the window only once it is laid out there, so the app's first render is
	// for them. Android clears isLaidOut as a view joins a window.
	private val layoutsInWindow = ViewTreeObserver.OnGlobalLayoutListener {
		if (attachesAtLayout && isLaidOut) attach() else reportAndLayOut()
	}

	/**
	 * Whether the view takes the app at its next layout: it joined its window, or its density, font scale, locales or
	 * layout direction changed, since it last took it. A view that another took the app from takes it back as [reattach] says.
	 */
	private var attachesAtLayout = false

	/** Until when, on the clock of [SystemClock.uptimeMillis], [firstDraw] can hold the window's first draw. */
	private var firstDrawDeadline = 0L

	/**
	 * Holds the first draw of the view's window until the app's first batch is applied, which can be no sooner than the
	 * frame after the layout that the view attaches at. Android keeps the starting window up until that draw, and tries it
	 * again on each frame. An app that has sent no batch by [firstDrawDeadline] has the window drawn without it.
	 */
	private val firstDraw = object : ViewTreeObserver.OnPreDrawListener {
		override fun onPreDraw(): Boolean {
			val holds = attachment != null && applied == 0 && SystemClock.uptimeMillis() < firstDrawDeadline
			if (!holds) viewTreeObserver.removeOnPreDrawListener(this)
			return !holds
		}
	}

	/**
	 * Tells the app of this view and its screen if they changed, pads the nodes that avoid the keyboard by where it is,
	 * and lays the nodes out again if either pads a node differently.
	 */
	private fun reportAndLayOut() {
		if (attachment == null) return
		val reported = reportEnvironment()
		val padded = padKeyboard(keyboardMoving ?: environment!!.keyboard)
		val root = root
		if ((reported || padded) && root != null) {
			traced("gpui:layout") { Bridge.nativeLayout(spaceWidth, spaceHeight, this, frames) }
			placeAll(root)
		}
	}

	/** How far up the keyboard covers this view in this frame while it moves, and null while it does not. */
	private var keyboardMoving: Float? = null

	/** How far up the keyboard covers this view as the nodes that avoid it were last padded. */
	private var keyboardPadded = 0f

	/**
	 * Each node's view, indexed by node id. A container has none until something first needs it, as [keepView] says, and
	 * what is in the container is in the view around it until then.
	 */
	private val nodes = ArrayList<View?>()

	/** The nodes that are hidden, whose views are invisible while they are not gone. */
	private val hidden = BitSet()

	/** The translation of each node that has been moved, which is applied again whenever the node is laid out. */
	private val translations = SparseArray<Translation>()

	/** The layout props that a transition can move of each node that has been given one that is not its default. */
	private val layoutLengths = SparseArray<LayoutLengths>()

	/** What a developer knows each node that the app names by, which [NodeInspection] shows. */
	private val debugNames = SparseArray<String>()

	/** The nodes whose width or height goes to auto, until the layout of the tree or of the row they are in learns where. */
	private val measuringAuto = ArrayList<Int>()

	/** The nodes whose views have shown a layout prop while a batch is applied, which they are laid out with once it is. */
	private val shownInBatch = SparseBooleanArray()

	/** Whether the views of the nodes are being given their frames. */
	private var placing = false

	/** Whether a view has shown a layout prop, which the layout has then, while the views were given their frames. */
	private var shownWhilePlacing = false

	/**
	 * The nodes that showed a length from a frame at once while the views were given their frames, before [placeAll] lays
	 * them out again. Their views are laid out by then, but not drawn, so they show the second layout's lengths at once
	 * too.
	 */
	private val shownAtOnce = SparseBooleanArray()

	/** What each node that looks different while its view is pressed or its focus is visible shows then, and its view's state. */
	private val viewStates = SparseArray<ViewState>()

	/** Where each node that has a back handler comes in the order that the app gave them in. */
	private val backHandlers = SparseIntArray()

	/** The value that a back gesture moves while back goes to each node that names one, which has a back handler. */
	private val backValues = SparseIntArray()

	/** Where in the text of its parent's first child each node that is drawn in the place of an inline image of it is. */
	private val inlineAt = SparseIntArray()

	/** The node that back went to as the back gesture under way started, until the gesture moves a value or ends. */
	private var backStart: Int? = null

	/** The back gesture under way that moves the value of the node it started on, from Android 14 on, until it ends. */
	private var backGesture: BackGesture? = null

	/** The completed back gesture whose value settles, until back goes to its node once the value has settled. */
	private var backSettle: BackGesture? = null

	/** Whether [backHandlersChanged] is posted to run once a value that hid or showed a node has moved. */
	private var backHandlersPosted = false

	/** The list that each node that shows a row of one is given to. */
	private val rowLists = SparseArray<ListView>()

	/** The children of each node that has been given any, overlays among them, indexed by node id. */
	private val children = ArrayList<IntArray?>()

	/** The node that each node that is a child of one, and not an overlay, is in. */
	private val parents = SparseIntArray()

	/** The nodes whose focus is shown otherwise than by Android's highlight. */
	private val focusShownOtherwise = SparseBooleanArray()

	/**
	 * The highlight that [highlightFocus] last put over a view, which is over it while it is the highlight's callback.
	 * Each view is given a new one, as Android gives each view its own, so that it fades in as the view gains focus.
	 */
	private var focusHighlight: FocusHighlight? = null

	/** Where the props that are drawn of each node that has an exit go when it is removed. */
	private val exits = SparseArray<List<AnimatedValue>>()

	/** The views that `SetChildren` ops in the batch being applied took from their parents and keep drawing there for their exits. */
	private val leaving = ArrayList<View>()

	/** The nodes that a `SetChildren` op keeps as children, while it is applied. */
	private val kept = BitSet()

	/**
	 * The view of each node whose exit runs, which its parent keeps drawing where it was though the node is gone, by an id
	 * that no node has, from -1 down. Its props move under that id.
	 */
	private val exiting = SparseArray<View>()

	/** The layer above the root's view that shows the overlays. */
	private val overlays = Overlays(context, this).also { addView(it) }

	internal val tabOrder = TabOrder(overlays)

	internal val keys = Keys(this)

	/** Takes back from Android while a back handler is shown, given whether one is, from Android 13 on. */
	private val takeBack = takeBackFor(this)

	/** Whether the Activity this view is in is resumed, as [GpuiHost.resumed] says. */
	private val resumed: Boolean get() = activity()?.let(GpuiHost::resumed) ?: false

	/** Whether the Activity this view is in is started, as [GpuiHost.started] says. */
	private val started: Boolean get() = activity()?.let(GpuiHost::started) ?: true

	/** Whether a batch asked for a frame while the Activity was stopped, which the first frame once it starts answers. */
	private var frameWaits = false

	/**
	 * Whether the view shows over the app what its frames, the app's turns and applying the app's batches cost, and how many
	 * views it holds, once a second. While it does not, none of that is measured.
	 */
	var performanceOverlay = false
		set(value) {
			if (field == value) return
			field = value
			if (isAttachedToWindow) if (value) showPerformance() else hidePerformance()
		}

	/** The overlay that [performanceOverlay] shows, while the view is in a window. */
	private var performance: PerformanceOverlay? = null

	init {
		clipChildren = false
		GpuiHost.start(context)
		activity()?.let(GpuiHost::shows)
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) setWindowInsetsAnimationCallback(KeyboardMoves())
		addOnUnhandledKeyEventListener { _, event -> attachment != null && keys.offerUnhandled(event) }
	}

	override fun getChildVisibleRect(child: View, r: Rect, offset: Point?) =
		inSight(super.getChildVisibleRect(child, r, offset), r)

	/**
	 * Pads the nodes that avoid the keyboard by where it is in each frame while it moves, from Android 11 on. Before
	 * that, the keyboard is where it ends as soon as it moves.
	 */
	@RequiresApi(Build.VERSION_CODES.R)
	private inner class KeyboardMoves : WindowInsetsAnimation.Callback(DISPATCH_MODE_STOP) {
		// The view is given the insets that the keyboard ends at before it starts to move.
		override fun onPrepare(animation: WindowInsetsAnimation) {
			if (movesKeyboard(animation)) keyboardMoving = keyboardPadded
		}

		override fun onProgress(insets: WindowInsets, running: List<WindowInsetsAnimation>): WindowInsets {
			if (running.any(::movesKeyboard)) {
				val keyboard = fromWindowBottom(insets.getInsets(WindowInsets.Type.ime()).bottom)
				keyboardMoving = keyboard
				if (attachment != null && padKeyboard(keyboard)) requestLayout()
			}
			return insets
		}

		override fun onEnd(animation: WindowInsetsAnimation) {
			if (!movesKeyboard(animation)) return
			keyboardMoving = null
			if (attachment != null && padKeyboard(environment().keyboard)) requestLayout()
		}

		private fun movesKeyboard(animation: WindowInsetsAnimation) = animation.typeMask and WindowInsets.Type.ime() != 0
	}

	/**
	 * Pads the nodes that avoid the keyboard by [keyboard], and keeps anchored overlays above it, and returns whether that
	 * pads a node differently.
	 */
	private fun padKeyboard(keyboard: Float): Boolean {
		if (keyboard != keyboardPadded) {
			keyboardPadded = keyboard
			// Nothing else need draw a frame as the keyboard moves.
			overlays.follow()
		}
		return Bridge.nativeKeyboard(keyboard)
	}

	private var root: Int? = null

	/** Each node's x, y, width and height in pixels, at four times the node's id. */
	private var frames = FloatArray(0)

	/** The width and height in pixels that the nodes were last laid out in, NaN for an unbounded axis. */
	private var spaceWidth = Float.NaN
	private var spaceHeight = Float.NaN

	/** The frame the app was last told of, of each node whose frame it asks for, or NaNs before the first. */
	private val reportedFrames = SparseArray<FloatArray>()

	private val props = Props()

	private val transitions = Transitions(object : Transitions.Host {
		override fun shown(node: Int, prop: Int, into: FloatArray) {
			props.node = node
			props.shown(prop, into)
		}

		override fun show(node: Int, prop: Int, value: FloatArray) {
			props.node = node
			props.show(prop, value)
		}

		override fun settled(node: Int) {
			if (node < 0) endExit(node)
		}
	})

	// A value that presses or scrolls move can move while another node's props are read.
	private val drivenValues = DrivenValues(object : DrivenValues.Host {
		override fun show(node: Int, prop: Int, value: FloatArray) = propsOf(node) { show(prop, value) }

		override fun draw(node: Int, drawing: Drawing, value: FloatArray?) =
			(nodes[node] as CanvasNodeView).follow(drawing, value)

		override fun images(node: Int, images: Set<CanvasImage>) = (nodes[node] as CanvasNodeView).images(images)

		override fun hide(node: Int, hidden: Boolean) {
			if (this@GpuiView.hidden[node] == hidden) return
			propsOf(node) { this.hidden(hidden) }
			// After the frame or event that moved the value: a back gesture whose value hides its own node as it settles
			// has settled by then, and goes to the node.
			if (backHandlersPosted) return
			backHandlersPosted = true
			post {
				backHandlersPosted = false
				backHandlersChanged()
			}
		}

		override fun measureIn(node: Int, prop: Int, tag: Int) {
			if (LayoutLengths.has(prop)) {
				val lengths = layoutLengths[node] ?: LayoutLengths().also { layoutLengths.put(node, it) }
				return lengths.bindIn(prop, tag)
			}
			val translation = translations[node] ?: Translation().also { translations.put(node, it) }
			if (prop == Wire.PropId.TRANSLATE_X) translation.xTag = tag else translation.yTag = tag
		}

		override fun isShown(node: Int) = isShownHere(nodes[node]!!)

		override fun isInShown(node: Int) = containerOf(nodes[node]!!)?.let(::isShownHere) ?: false

		override fun scrollOffset(node: Int, axis: Int): Float {
			val view = nodes[node]!!
			if (view is ListView) return view.offset()
			val offset = if (axis == Wire.Axis.HORIZONTAL) (view as ScrollNode).offsetX else view.scrollY
			return offset / resources.displayMetrics.density
		}

		override fun report(value: Int, number: Float) = Bridge.nativeValueChanged(applied, value, number)

		override fun settled(value: Int, token: Int, completed: Boolean, number: Float) =
			Bridge.nativeValueSettled(value, token, completed, number)

		override fun dragEnded(value: Int, cancelled: Boolean, snap: Int, number: Float) =
			Bridge.nativeDragEnded(applied, value, cancelled, snap, number)
	})

	private val touchHost = object : Drags.Host {
		override fun forEachNodeAt(x: Float, y: Float, visit: (node: Int, view: View, x: Float, y: Float) -> Unit) =
			forEachViewAt(x, y) { if (it is NodeView) visit(it.node, it, pointIn[0], pointIn[1]) }

		override fun take() {
			parent?.requestDisallowInterceptTouchEvent(true)
			cancelPointer()
		}

		override fun isViewOf(node: Int, view: View) = nodes.getOrNull(node) === view

		override val rtl get() = this@GpuiView.rtl
	}

	private val drags = Drags(context, touchHost, drivenValues)
	private val pinches = Pinches(this, touchHost, drivenValues, drags)

	private val taps = Taps(this, object : Taps.Host {
		override fun isAt(node: Int, x: Float, y: Float): Boolean {
			var at = false
			forEachViewAt(x, y) { if (it is NodeView && it.node == node) at = true }
			return at
		}

		override fun click(node: Int, source: Int) = Bridge.nativeClick(applied, node, source)

		override fun longPress(node: Int, source: Int, x: Float, y: Float) {
			val density = resources.displayMetrics.density
			Bridge.nativeLongPress(applied, node, source, fromStart(x) / density, y / density)
		}

		override fun doubleTap(node: Int, x: Float, y: Float) {
			val density = resources.displayMetrics.density
			Bridge.nativeDoubleTap(applied, node, fromStart(x) / density, y / density)
		}
	})

	private val hover = Hover(object : Hover.Host {
		override fun nodesUnder(x: Float, y: Float): List<Int> {
			val under = ArrayList<Int>()
			forEachViewAt(x, y) {
				if (it !is InteractiveView) return@forEachViewAt
				if (it.occludes) under.clear()
				under.add(it.node)
			}
			return under
		}

		override fun show(node: Int, hovered: Boolean) {
			val state = viewStates[node] ?: return
			state.isHovered = hovered
			propsOf(node) { showState(state) }
		}

		override fun report(node: Int, hovered: Boolean) = Bridge.nativeHover(applied, node, hovered)

		override fun move(x: Float, y: Float) {
			val node = pointerTarget(x, y, moved = true)
			if (node == NO_NODE) return
			val density = resources.displayMetrics.density
			Bridge.nativePointer(applied, node, Wire.PointerPhase.HOVER, fromStart(x) / density, y / density)
		}
	})

	internal val animatedImages = AnimatedImages(this)

	/**
	 * Wakes the driven values each time the duration scale changes while the view is in a window, to run their loops,
	 * plays the animated images or stops them, and tells the app of the scale. Below Android 13 [DurationScale] follows
	 * the setting only once a watch has read it, so the watch starts before the view attaches.
	 */
	private lateinit var scaleWatch: AutoCloseable

	/** Tells the app of the user's accessibility timeouts each time they change while the view is in a window. */
	private lateinit var timeoutsWatch: AutoCloseable

	/** Tells the app whether touch exploration is on each time it turns on or off while the view is in a window. */
	private lateinit var touchExplorationWatch: AutoCloseable

	/** Tells the app of today's date each time it may have changed while the view is in a window. */
	private lateinit var dateWatch: AutoCloseable

	override fun onAttachedToWindow() {
		super.onAttachedToWindow()
		scaleWatch = DurationScale.watch(context) {
			drivenValues.wake()
			animatedImages.update()
			reportAndLayOut()
		}
		timeoutsWatch = watchTimeouts()
		touchExplorationWatch = watchTouchExploration()
		dateWatch = watchDate(context, ::reportAndLayOut)
		inWindows.add(0, this)
		drivenValues.started = started
		attachesAtLayout = true
		viewTreeObserver.addOnGlobalFocusChangeListener(focusMoves)
		viewTreeObserver.addOnTouchModeChangeListener(touchModeChanges)
		viewTreeObserver.addOnGlobalLayoutListener(layoutsInWindow)
		viewTreeObserver.addOnPreDrawListener(animatedImages)
		// A window that was laid out before the view joined it goes on drawing what else it shows.
		if (!rootView.isLaidOut) {
			firstDrawDeadline = SystemClock.uptimeMillis() + FIRST_DRAW_HOLD
			viewTreeObserver.addOnPreDrawListener(firstDraw)
		}
		if (performanceOverlay) showPerformance()
	}

	private fun showPerformance() {
		performance = PerformanceOverlay(this, activity()?.window).also { it.show() }
	}

	private fun hidePerformance() {
		performance?.hide()
		performance = null
	}

	/**
	 * Has this view, which another took the app from, take it back if its Activity is started and no view in a started
	 * Activity has it: as its Activity starts again, as the Activity of the view that has it stops, or as that view leaves
	 * its window. Of two views in started Activities, the one that took the app last keeps it, as [handOff] says.
	 */
	private fun reattach() {
		if (attachment != null || !started || !isLaidOut || Bridge.host?.started == true) return
		attach()
	}

	/** Takes the app from the view that has it. */
	private fun attach() {
		Bridge.host?.detach()
		Bridge.host = this
		inWindows.remove(this)
		inWindows.add(this)
		activity()?.let {
			GpuiHost.shows(it)
			PictureInPicture.shown.value = it.isInPictureInPictureMode
		}
		// A view made after its Activity's onCreate hears of no state that the Activity was made with.
		SavedState.app.restore(null)
		attachesAtLayout = false
		applied = 0
		reportedFocus = NO_NODE
		palette = systemPalette(context)
		val environment = environment()
		this.environment = environment
		keyboardPadded = environment.keyboard
		attachment = with(environment) {
			Bridge.nativeAttach(
				width, height, density, fontScale, durationScale, interactiveTimeout, nonInteractiveTimeout,
				touchExploration, top, right, bottom, left, keyboard, dialogWidth, dark, palette?.toIntArray(), rtl, locales,
				hostStrings.toTypedArray(), calendar.toTypedArray(), firstDayOfWeek, today,
			)
		}
		if (hasWindowFocus()) Bridge.nativeWindowActive(true)
		if (started) Bridge.nativeActivityStarted(true)
		if (resumed) Bridge.nativeActivityResumed(true)
	}

	override fun onDetachedFromWindow() {
		hidePerformance()
		viewTreeObserver.removeOnGlobalFocusChangeListener(focusMoves)
		viewTreeObserver.removeOnTouchModeChangeListener(touchModeChanges)
		viewTreeObserver.removeOnGlobalLayoutListener(layoutsInWindow)
		viewTreeObserver.removeOnPreDrawListener(animatedImages)
		viewTreeObserver.removeOnPreDrawListener(firstDraw)
		scaleWatch.close()
		timeoutsWatch.close()
		touchExplorationWatch.close()
		dateWatch.close()
		// A view out of its window hears of no end to the keyboard's moves.
		keyboardMoving = null
		inWindows.remove(this)
		if (attachment != null) {
			detach()
			// Once what leaves the window with this view has left it too.
			mainThread.post(::handOff)
		}
		super.onDetachedFromWindow()
	}

	// A window that is hidden draws no frame.
	override fun onWindowVisibilityChanged(visibility: Int) {
		super.onWindowVisibilityChanged(visibility)
		animatedImages.update()
	}

	override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
		super.onWindowFocusChanged(hasWindowFocus)
		if (attachment == null) return
		Bridge.nativeWindowActive(hasWindowFocus)
		if (!hasWindowFocus) keys.clear()
		// Below Android 13 Android tells an app of no change of the user's accessibility timeouts, which they change in
		// the system's settings, out of this window.
		if (hasWindowFocus && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) reportAndLayOut()
	}

	// A listener that an app sets on this view takes the place of onApplyWindowInsets, and not of this.
	override fun dispatchApplyWindowInsets(insets: WindowInsets): WindowInsets {
		if (attachment != null) hideStrayKeyboard()
		return super.dispatchApplyWindowInsets(insets)
	}

	/**
	 * From Android 13 on, tells the app of the user's accessibility timeouts each time Android tells of a change of
	 * the state of the accessibility services, which it does once it has the new timeouts, until the watch this
	 * returns is closed. Below that the view reads them again as its window gains focus.
	 */
	private fun watchTimeouts(): AutoCloseable {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return AutoCloseable {}
		val accessibility = context.getSystemService(AccessibilityManager::class.java)
		val listener = AccessibilityManager.AccessibilityServicesStateChangeListener { reportAndLayOut() }
		accessibility.addAccessibilityServicesStateChangeListener(context.mainExecutor, listener)
		return AutoCloseable { accessibility.removeAccessibilityServicesStateChangeListener(listener) }
	}

	/**
	 * Tells the app whether touch exploration is on each time Android tells that it turned on or off, until the watch
	 * this returns is closed.
	 */
	private fun watchTouchExploration(): AutoCloseable {
		val accessibility = context.getSystemService(AccessibilityManager::class.java)
		val listener = AccessibilityManager.TouchExplorationStateChangeListener { reportAndLayOut() }
		// Given no handler, Android calls the listener on the main thread.
		accessibility.addTouchExplorationStateChangeListener(listener)
		return AutoCloseable { accessibility.removeTouchExplorationStateChangeListener(listener) }
	}

	override fun onConfigurationChanged(newConfig: Configuration) {
		super.onConfigurationChanged(newConfig)
		val reported = environment ?: return
		if (attachment == null) return
		val environment = environment()
		// The layout keeps the density it was attached with, and each text view the size in pixels it was given. Text is
		// shaped for the locale it is shown in, and a native view can show text of its own in the user's language.
		if (environment.density != reported.density || environment.fontScale != reported.fontScale || environment.locales != reported.locales) {
			attachAgain()
		} else {
			palette = systemPalette(context)
		}
	}

	override fun onRtlPropertiesChanged(layoutDirection: Int) {
		super.onRtlPropertiesChanged(layoutDirection)
		if (attachment != null && rtl != (layoutDirection == LAYOUT_DIRECTION_RTL)) attachAgain()
	}

	/** Gives the app up and takes it again at the next layout, with the size and insets that the view has then. */
	private fun attachAgain() {
		detach()
		attachesAtLayout = true
		requestLayout()
	}

	/**
	 * Tells the app of this view and its screen if they changed since it was last told, and returns whether that
	 * pads a node differently.
	 */
	private fun reportEnvironment(): Boolean {
		val environment = environment()
		if (environment == this.environment) return false
		this.environment = environment
		return with(environment) {
			Bridge.nativeEnvironment(
				width, height, density, fontScale, durationScale, interactiveTimeout, nonInteractiveTimeout,
				touchExploration, top, right, bottom, left, keyboard, dialogWidth, dark, palette?.toIntArray(), rtl, locales,
				hostStrings.toTypedArray(), calendar.toTypedArray(), firstDayOfWeek, today,
			)
		}
	}

	/** This view and its screen as they are now, with what covers the view measured against its bounds. */
	private fun environment(): Environment {
		val configuration = resources.configuration
		val dark = configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
		val accessibility = context.getSystemService(AccessibilityManager::class.java)
		val insets = rootWindowInsets
		val bars: IntArray
		val keyboard: Int
		when {
			insets == null -> {
				bars = IntArray(4)
				keyboard = 0
			}
			Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
				val covered = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
				bars = intArrayOf(covered.left, covered.top, covered.right, covered.bottom)
				keyboard = insets.getInsets(WindowInsets.Type.ime()).bottom
			}
			else -> {
				// Before Android 11 the keyboard is in the system window's bottom inset, and only there: the stable
				// inset has the bars without it. Where the keyboard is up, the bottom inset reaches its top.
				@Suppress("DEPRECATION")
				val bottom = minOf(insets.systemWindowInsetBottom, insets.stableInsetBottom)
				val cutout = insets.displayCutout
				@Suppress("DEPRECATION")
				bars = intArrayOf(
					maxOf(insets.systemWindowInsetLeft, cutout?.safeInsetLeft ?: 0),
					maxOf(insets.systemWindowInsetTop, cutout?.safeInsetTop ?: 0),
					maxOf(insets.systemWindowInsetRight, cutout?.safeInsetRight ?: 0),
					maxOf(bottom, cutout?.safeInsetBottom ?: 0),
				)
				@Suppress("DEPRECATION")
				keyboard = if (insets.systemWindowInsetBottom > bottom) insets.systemWindowInsetBottom else 0
			}
		}
		val at = IntArray(2)
		getLocationInWindow(at)
		val window = rootView
		val (x, y) = at
		// How far an inset from each edge of the window reaches into this view.
		fun fromLeft(inset: Int) = (inset - x).coerceIn(0, width).toFloat()
		fun fromTop(inset: Int) = (inset - y).coerceIn(0, height).toFloat()
		fun fromRight(inset: Int) = (x + width - (window.width - inset)).coerceIn(0, width).toFloat()
		val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
		val locales = configuration.locales.toLanguageTags()
		val locale = configuration.locales[0]
		return Environment(
			width = width.toFloat(),
			height = height.toFloat(),
			density = resources.displayMetrics.density,
			fontScale = configuration.fontScale,
			durationScale = DurationScale.current(),
			interactiveTimeout = accessibility.getRecommendedTimeoutMillis(0, AccessibilityManager.FLAG_CONTENT_CONTROLS),
			nonInteractiveTimeout = accessibility.getRecommendedTimeoutMillis(0, AccessibilityManager.FLAG_CONTENT_TEXT),
			touchExploration = accessibility.isTouchExplorationEnabled,
			top = fromTop(bars[1]),
			right = if (rtl) fromLeft(bars[0]) else fromRight(bars[2]),
			bottom = fromWindowBottom(bars[3]),
			left = if (rtl) fromRight(bars[2]) else fromLeft(bars[0]),
			keyboard = fromWindowBottom(keyboard),
			dialogWidth = if (PREF_DIALOG_WIDTH == 0) 0f else resources.getDimension(PREF_DIALOG_WIDTH),
			dark = dark,
			palette = palette,
			rtl = rtl,
			locales = locales,
			hostStrings = environment?.takeIf { it.locales == locales }?.hostStrings ?: hostStrings(resources),
			calendar = environment?.takeIf { it.locales == locales }?.calendar ?: calendarNames(locale),
			firstDayOfWeek = WeekFields.of(locale).firstDayOfWeek.value,
			today = LocalDate.now().toEpochDay(),
		)
	}

	/** How far up from this view's bottom an inset [inset] pixels up from the bottom of its window reaches. */
	private fun fromWindowBottom(inset: Int): Float {
		val at = IntArray(2)
		getLocationInWindow(at)
		return (at[1] + height - (rootView.height - inset)).coerceIn(0, height).toFloat()
	}

	/** Drops every node's view. The app builds them again for its next host. */
	internal fun detach() {
		if (attachment == null) return
		attachment = null
		Bridge.host = null
		// The app hears where each drag, pinch and animation ended, and of a back gesture whose value settled, before it
		// hears that the host is gone.
		backStart = null
		taps.settle()
		hover.end()
		drags.finish()
		pinches.finish()
		drivenValues.finish()
		backGesture = null
		backSettle = null
		Bridge.nativeDetach()
		keys.clear()
		// A view is unpressed as it leaves its window, and the props of a node that is gone go nowhere.
		viewStates.clear()
		waiting.forEach(MotionEvent::recycle)
		waiting.clear()
		while (exiting.size() > 0) endExit(exiting.keyAt(0))
		if (root != null) removeViewAt(0)
		overlays.clear()
		nodes.clear()
		reportedFrames.clear()
		translations.clear()
		layoutLengths.clear()
		debugNames.clear()
		measuringAuto.clear()
		exits.clear()
		transitions.clear()
		drivenValues.clear()
		drags.clear()
		pinches.clear()
		taps.clear()
		hover.clear()
		backHandlers.clear()
		backValues.clear()
		rowLists.clear()
		children.clear()
		parents.clear()
		tabOrder.clear()
		focusShownOtherwise.clear()
		frameWaits = false
		root = null
		takeBack?.invoke(false)
	}

	/** Takes a batch, which is applied at the next frame, before that frame is laid out and drawn. */
	internal fun submit(batch: ByteArray) {
		Choreographer.getInstance().postFrameCallback { time ->
			if (holdsBatches()) held = batch else applyBatch(batch, time)
		}
	}

	/** Whether a batch that comes due waits: for the click of a touch that settles, or for touches that wait to be seen. */
	private fun holdsBatches() = settlingClicks > 0 || waiting.isNotEmpty()

	override fun dispatchTouchEvent(event: MotionEvent): Boolean {
		// The view that a finger lifts from also posts what unpresses it, which can run after the
		// next finger has pressed the view again. The view would then be unpressed when that finger
		// lifts, and make no click, so a finger that comes down while a touch settles waits.
		val action = event.actionMasked
		val fingerDown = action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN
		if (waiting.isNotEmpty() || fingerDown && settlingTouches > 0) {
			waiting.addLast(MotionEvent.obtain(event))
			return true
		}
		return dispatch(event)
	}

	// The app is told of the pointer whichever view the touch is on, so this view takes every touch
	// that starts on it while it shows the app: a touch that no view takes is not seen to its end.
	private fun dispatch(event: MotionEvent): Boolean {
		if (root != null) reportPointer(event)
		if (event.actionMasked == MotionEvent.ACTION_DOWN) overlays.wentDown(event.x, event.y)
		taps.follow(event)
		pinches.follow(event)
		val handled = drags.watch(event) { super.dispatchTouchEvent(event) } || root != null
		val action = event.actionMasked
		if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
			// A view posts the click that a touch ends in, and a frame can run before what is
			// posted. The click is on the views as they are now, so a batch that comes due before
			// the click is reported waits for it. A touch that lifts from no view that clicks for the
			// app holds no batch: what it posted can wait behind a traversal that a view it focused
			// asked for, until that traversal's frame has passed.
			val clicks = clickPosted(this)
			settlingTouches++
			if (clicks) settlingClicks++
			post {
				settlingTouches--
				if (clicks) settlingClicks--
				taps.clicked()
				while (settlingTouches == 0) {
					val next = waiting.removeFirstOrNull() ?: break
					dispatch(next)
					next.recycle()
				}
				val batch = held
				if (batch != null && !holdsBatches()) {
					held = null
					applyBatch(batch, null)
				}
			}
		}
		return handled
	}

	/**
	 * Whether a view in [view] that clicks for the app is pressed: a touch that lifts from such a view has posted its
	 * click, and the view stays pressed until what unpresses it, posted after the click, runs.
	 */
	private fun clickPosted(view: View): Boolean {
		if (view.isPressed && view.hasOnClickListeners()) return true
		if (view !is ViewGroup) return false
		for (index in 0 until view.childCount) if (clickPosted(view.getChildAt(index))) return true
		return false
	}

	override fun dispatchHoverEvent(event: MotionEvent): Boolean {
		if (root != null) hover.follow(event)
		return super.dispatchHoverEvent(event)
	}

	/** Tells the app what the first finger of a touch does in [event], if anything. */
	private fun reportPointer(event: MotionEvent) {
		val phase = when (event.actionMasked) {
			MotionEvent.ACTION_DOWN -> {
				pointer = event.getPointerId(0)
				Wire.PointerPhase.DOWN
			}
			MotionEvent.ACTION_MOVE -> Wire.PointerPhase.MOVE
			MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
				if (event.getPointerId(event.actionIndex) != pointer) return
				Wire.PointerPhase.UP
			}
			MotionEvent.ACTION_CANCEL -> Wire.PointerPhase.CANCEL
			else -> return
		}
		val index = event.findPointerIndex(pointer)
		if (index < 0) return
		// Android passes a cancel down to a view without moving it into the view's coordinates, so
		// the finger is where it last was.
		if (phase != Wire.PointerPhase.CANCEL) pointerAt.set(event.getX(index), event.getY(index))
		val lifted = phase == Wire.PointerPhase.UP || phase == Wire.PointerPhase.CANCEL
		if (lifted) pointer = MotionEvent.INVALID_POINTER_ID

		// The elements that a pointer lifts outside of are told of it, so it is reported wherever
		// it lifts.
		val node = pointerTarget(pointerAt.x, pointerAt.y, phase == Wire.PointerPhase.MOVE)
		if (node == NO_NODE && !lifted) return
		val density = resources.displayMetrics.density
		Bridge.nativePointer(applied, node, phase, fromStart(pointerAt.x) / density, pointerAt.y / density)
	}

	/** How far [x], from the left of this view, is from the edge that the app is shown from. */
	private fun fromStart(x: Float) = if (rtl) width - x else x

	// A drag or a pinch that takes a touch takes it from the views under the fingers, which are no longer pressed and make
	// no click.
	override fun onInterceptTouchEvent(event: MotionEvent) = drags.taken || pinches.taken

	// A view asks this of the views around it when it takes a touch for itself, as one that scrolls
	// does when a finger has moved far enough. The touch is then no longer the app's pointer, and
	// no drag or pinch takes it.
	override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
		super.requestDisallowInterceptTouchEvent(disallowIntercept)
		if (!disallowIntercept) return
		drags.letGo()
		pinches.letGo()
		cancelPointer()
	}

	/** Tells the app that the touch is no longer its pointer, if it is. */
	private fun cancelPointer() {
		if (pointer == MotionEvent.INVALID_POINTER_ID) return
		pointer = MotionEvent.INVALID_POINTER_ID
		val density = resources.displayMetrics.density
		Bridge.nativePointer(applied, NO_NODE, Wire.PointerPhase.CANCEL, fromStart(pointerAt.x) / density, pointerAt.y / density)
	}

	/**
	 * The innermost node at ([x], [y]) in this view that the app is told of the pointer on, or
	 * [NO_NODE]: one that takes every event of the pointer if it [moved], and any of them if not, and not one around a
	 * view there that occludes, as GPUI has no element around one that occludes under the mouse.
	 */
	private fun pointerTarget(x: Float, y: Float, moved: Boolean): Int {
		val least = if (moved) Wire.PointerEvents.ALL else Wire.PointerEvents.EDGES
		var node = NO_NODE
		forEachViewAt(x, y) {
			if (it !is InteractiveView) return@forEachViewAt
			if (it.occludes) node = NO_NODE
			if (it.pointerEvents >= least) node = it.node
		}
		return node
	}

	/** Calls [visit] with each view that a touch at ([x], [y]) in this view goes to, from the outermost in. */
	private inline fun forEachViewAt(x: Float, y: Float, visit: (View) -> Unit) {
		pointIn[0] = x
		pointIn[1] = y
		var view = childAt(this, pointIn)
		while (view != null) {
			visit(view)
			if (view !is ViewGroup) break
			view = if (view === overlays) overlays.childAt(pointIn) else childAt(view, pointIn)
		}
	}

	/** A point that [childAt] moves from a view's coordinates into its child's. */
	private val pointIn = FloatArray(2)
	private val inverse = Matrix()

	/**
	 * The topmost child of [parent] that is drawn at [point] in it and takes a touch there, as Android finds the child
	 * a touch goes to, with [point] moved into the child's coordinates. Where no child is, it is the nearest child
	 * whose box for touches holds [point], with [point] at the nearest point of the child's bounds, as [TouchTargets]
	 * passes the touch to it.
	 */
	internal fun childAt(parent: ViewGroup, point: FloatArray): View? {
		val x = point[0]
		val y = point[1]
		var nearest: View? = null
		var nearestDistance = Float.POSITIVE_INFINITY
		for (index in parent.childCount - 1 downTo 0) {
			val child = parent.getChildAt(index)
			if (child.visibility != VISIBLE) continue
			point[0] = x
			point[1] = y
			if (!toChild(parent, child, point)) continue
			if (point[0] < 0 || point[0] >= child.width || point[1] < 0 || point[1] >= child.height) {
				val distance = touchDistance(child, point)
				if (distance < nearestDistance) {
					nearest = child
					nearestDistance = distance
				}
				continue
			}
			if (child is PassesTouches && !child.takes(point[0], point[1])) continue
			return child
		}
		point[0] = x
		point[1] = y
		if (nearest == null || !toChild(parent, nearest, point)) return null
		point[0] = clamp(point[0], nearest.width)
		point[1] = clamp(point[1], nearest.height)
		return nearest
	}

	/**
	 * Moves [point] from [parent]'s coordinates into those of its [child], and says whether it could: a view scaled to
	 * nothing is drawn nowhere.
	 */
	internal fun toChild(parent: ViewGroup, child: View, point: FloatArray): Boolean {
		point[0] += parent.scrollX - child.left
		point[1] += parent.scrollY - child.top
		if (child.matrix.isIdentity) return true
		if (!child.matrix.invert(inverse)) return false
		inverse.mapPoints(point)
		return true
	}

	/** Makes [parent] pass touches that none of its children take to one whose box for touches is larger than it. */
	private fun delegateTouches(parent: ViewGroup) {
		if (parent.touchDelegate !is TouchTargets) parent.touchDelegate = TouchTargets(parent, this)
	}

	/**
	 * Tells the app that a touch went down and came up on the modal overlay [node] and on none of its children, or went
	 * down outside the overlay [node] that is not modal.
	 */
	internal fun outsideClick(node: Int) = Bridge.nativeOutsideClick(applied, node)

	/** Places each anchored overlay again: a view that scrolls has scrolled. */
	internal fun scrolled() = overlays.follow()

	/**
	 * Sets [out] to the area of this view that anchored overlays are placed in: its safe area, above the keyboard, with x
	 * from the edge that the app is shown from.
	 */
	internal fun anchorArea(out: RectF) = with(environment!!) {
		out.set(left, top, width - right, height - max(bottom, keyboardPadded))
	}

	/**
	 * Takes back from the window or leaves it, as a back handler is shown or not now that a batch, a frame or a value
	 * changed what is shown, and cancels the back gesture under way or settling if back can no longer go to the node it
	 * started on. A gesture under way that is cancelled moves the value no more, and back goes nowhere once it ends.
	 */
	internal fun backHandlersChanged() {
		takeBack?.invoke(backNode() != null)
		backStart?.let { if (!handlesBack(it)) backStart = null }
		backGesture?.let { if (!handlesBack(it.node)) drivenValues.cancelBack(it.value) }
		val settle = backSettle ?: return
		if (handlesBack(settle.node)) return
		backSettle = null
		drivenValues.cancelBack(settle.value)
	}

	// While a modal overlay is shown, accessibility services and the keys that move focus see only it and what is above
	// it.
	override fun addChildrenForAccessibility(outChildren: ArrayList<View>) {
		val from = outChildren.size
		super.addChildrenForAccessibility(outChildren)
		overlays.dropBeneathModal(outChildren, from)
	}

	override fun addFocusables(views: ArrayList<View>, direction: Int, focusableMode: Int) {
		val from = views.size
		super.addFocusables(views, direction, focusableMode)
		overlays.dropBeneathModal(views, from)
		tabOrder.arrange(views, from, direction)
	}

	// Android gives focus to the first view that takes it when a key finds none focused.
	override fun onRequestFocusInDescendants(direction: Int, previouslyFocusedRect: Rect?): Boolean {
		val forward = direction and FOCUS_FORWARD != 0
		val views = ArrayList<View>()
		addFocusables(views, if (forward) FOCUS_FORWARD else FOCUS_BACKWARD, FOCUSABLES_ALL)
		if (!forward) views.reverse()
		return views.any { it.requestFocus(direction, previouslyFocusedRect) }
	}

	// A view clicks itself while it is given the key or the accessibility action that makes the
	// click, and posts the click that a touch makes.
	override fun dispatchKeyEvent(event: KeyEvent): Boolean = (attachment != null && keys.offer(event)) ||
		clicking(Wire.ClickSource.KEYBOARD) { super.dispatchKeyEvent(event) }

	/** Runs [dispatch], in which [source] makes the clicks. */
	private inline fun clicking(source: Int, dispatch: () -> Boolean): Boolean {
		val before = clickSource
		clickSource = source
		try {
			return dispatch()
		} finally {
			clickSource = before
		}
	}

	/** Runs [dispatch], the action that an accessibility service asked of a view, in which it makes the clicks. */
	internal fun accessibilityAction(dispatch: () -> Boolean): Boolean = clicking(Wire.ClickSource.ACCESSIBILITY, dispatch)

	/**
	 * Tells the app that an accessibility service asked for [action], a [Wire.AccessibilityAction], on
	 * the range of the view of [node]. [value] is the value to set, which is read only for a set.
	 */
	internal fun rangeAction(node: Int, action: Int, value: Float) =
		Bridge.nativeAccessibilityAction(applied, node, action, value)

	/** Tells the app that an accessibility service asked to dismiss the view of [node]. */
	internal fun dismissAction(node: Int) =
		Bridge.nativeAccessibilityAction(applied, node, Wire.AccessibilityAction.DISMISS, 0f)

	/** Runs [block] as the section [name] of the system trace. */
	private inline fun <T> traced(name: String, block: () -> T): T {
		Trace.beginSection(name)
		try {
			return block()
		} finally {
			Trace.endSection()
		}
	}

	/** Applies [batch] as [apply] does, as the section `gpui:apply` of the system trace, timed for the performance overlay. */
	private fun applyBatch(batch: ByteArray, frameTime: Long?) {
		val performance = performance
		val started = if (performance != null) System.nanoTime() else 0L
		traced("gpui:apply") { apply(batch, frameTime) }
		performance?.applied(System.nanoTime() - started)
	}

	/** Applies [batch] in the frame of [frameTime], if in one. */
	private fun apply(batch: ByteArray, frameTime: Long?) {
		val buffer = ByteBuffer.wrap(batch).order(ByteOrder.LITTLE_ENDIAN)
		buffer.position(Int.SIZE_BYTES) // The wire version, which `load` checked.
		if (buffer.getInt() != attachment) return
		val seq = buffer.getInt()

		// After this the ops need no checking.
		traced("gpui:decode") { Bridge.nativeApply(batch) }
		// While the views change, Android would move focus to another of them when the focused one
		// goes or a `Blur` op clears it, so none of them can take focus until a `Focus` op runs.
		applying = true
		val focusability = descendantFocusability
		descendantFocusability = FOCUS_BLOCK_DESCENDANTS
		var focus = NO_NODE
		var commandsFocus = false
		var asksFrame = false
		while (buffer.hasRemaining()) {
			val op = buffer.get().toInt()
			val node = buffer.getInt()
			when (op) {
				Wire.OpCode.CREATE -> create(node, buffer.get().toInt())
				Wire.OpCode.DELETE -> delete(node)
				Wire.OpCode.SET_PROPS -> setProps(node, buffer)
				Wire.OpCode.ENTER -> {
					keepView(node)
					props.node = node
					props.enter(Wire.readAnimatedValues(buffer))
				}
				Wire.OpCode.SET_CHILDREN -> setChildren(node, buffer)
				Wire.OpCode.SET_ROOT -> {
					keepView(node)
					// The root's view is under the overlays.
					if (root != null) removeViewAt(0)
					addView(nodes[node], 0)
					root = node
				}
				Wire.OpCode.FOCUS -> {
					focus = node
					commandsFocus = true
				}
				Wire.OpCode.BLUR -> {
					nodes[node]!!.findFocus()?.clearFocus()
					commandsFocus = true
				}
				Wire.OpCode.FINISH_ACTIVITY -> activity()?.finish()
				Wire.OpCode.REQUEST_FRAME -> asksFrame = true
				Wire.OpCode.SET_SYSTEM_BAR_ICONS -> setSystemBarIcons(activity()?.window, buffer)
				Wire.OpCode.SCROLL_TO, Wire.OpCode.ANIMATE_SCROLL_TO -> {
					val density = resources.displayMetrics.density
					val x = buffer.getFloat() * density
					val y = buffer.getFloat() * density
					val timing = if (op == Wire.OpCode.ANIMATE_SCROLL_TO) Wire.readTiming(buffer) else null
					(nodes[node] as ScrollNode).target = ScrollTarget(x, y, timing)
				}
				Wire.OpCode.LIST_SPLICE -> {
					val version = buffer.getInt()
					val start = buffer.getInt()
					val removed = buffer.getInt()
					(nodes[node] as ListView).splice(version, start, removed, buffer.getInt())
				}
				Wire.OpCode.LIST_ROWS -> {
					val list = nodes[node] as ListView
					val start = buffer.getInt()
					for (offset in 0 until buffer.getInt()) {
						val row = buffer.getInt()
						rowLists.put(row, list)
						keepView(row)
						list.giveRow(start + offset, nodes[row]!!)
					}
				}
				Wire.OpCode.LIST_SCROLL_TO -> {
					val version = buffer.getInt()
					val row = buffer.getInt()
					(nodes[node] as ListView).scrollTo(version, row, buffer.getFloat())
				}
				Wire.OpCode.LIST_SCROLL_TO_START -> (nodes[node] as ListView).scrollToStart(buffer.getInt())
				Wire.OpCode.LIST_WANTED -> (nodes[node] as ListView).want(buffer.getInt(), buffer.getInt())
				Wire.OpCode.LIST_REVEAL -> {
					val version = buffer.getInt()
					val row = buffer.getInt()
					(nodes[node] as ListView).reveal(version, row, buffer.get().toInt())
				}
				Wire.OpCode.LIST_REFRESHED -> (nodes[node] as ListView).refresh.refreshed()
				Wire.OpCode.LIST_MOVE -> {
					val version = buffer.getInt()
					val from = buffer.getInt()
					(nodes[node] as ListView).move(version, from, buffer.getInt())
				}
				Wire.OpCode.SET_TEXT -> {
					val base = buffer.getInt()
					val forced = buffer.get().toInt() != 0
					val text = Wire.readString(buffer)
					val selection = Wire.readTextRange(buffer)
					(nodes[node] as TextInputView).set(base, forced, text, selection)
				}
				// The id of a value op is the value's.
				Wire.OpCode.CREATE_VALUE -> drivenValues.create(node, buffer)
				Wire.OpCode.DELETE_VALUE -> drivenValues.delete(node)
				Wire.OpCode.SET_VALUE -> drivenValues.set(node, buffer.getFloat())
				Wire.OpCode.OBSERVE_VALUE -> drivenValues.observe(node, buffer.get().toInt() != 0)
				Wire.OpCode.ANIMATE_VALUE -> {
					val token = buffer.getInt()
					val target = buffer.getFloat()
					drivenValues.animate(node, token, target, Wire.readTiming(buffer))
				}
				else -> throw IllegalArgumentException("unknown op $op")
			}
		}
		showFrameLengths()
		for (index in 0 until shownInBatch.size()) {
			val node = shownInBatch.keyAt(index)
			if (layoutLengths[node]?.layOutAll(node) == true) nodes[node]?.requestLayout()
		}
		shownInBatch.clear()
		overlays.update()
		if (focus != NO_NODE && !isShownHere(nodes[focus]!!)) {
			findFocus()?.clearFocus()
			focus = NO_NODE
		}
		if (focus != NO_NODE) {
			descendantFocusability = focusability
			nodes[focus]!!.requestFocus()
			descendantFocusability = FOCUS_BLOCK_DESCENDANTS
		}
		for (input in disabledOnceFocusMoves) input.disabled(true)
		disabledOnceFocusMoves.clear()
		descendantFocusability = focusability
		if (commandsFocus || keyboardStale) keyboardFollowsFocus()
		keyboardStale = false
		applying = false
		if (frames.size < 4 * nodes.size) frames = FloatArray(8 * nodes.size)
		requestLayout()
		applied = seq
		Bridge.nativeApplied(seq)
		if (asksFrame) frameAsked(frameTime)
		for (report in editedInBatch) report()
		editedInBatch.clear()
		reportFocus(always = commandsFocus)
		backHandlersChanged()
		drivenValues.wake()
	}

	/**
	 * Tells the app of the frame of [frameTime], which a batch that asks for a frame was applied in, or of the next
	 * frame if it was applied in none. While the Activity is stopped, the first frame once it starts is told of instead.
	 */
	private fun frameAsked(frameTime: Long?) {
		when {
			!started -> frameWaits = true
			frameTime != null -> Bridge.nativeFrame(frameTime)
			else -> tellNextFrame()
		}
	}

	/** Tells the app of the next frame, unless this view has detached by then, or attached again. */
	private fun tellNextFrame() {
		val asked = attachment
		Choreographer.getInstance().postFrameCallback { if (attachment == asked) Bridge.nativeFrame(it) }
	}

	/**
	 * The node that back goes to: of the nodes whose back handler is shown, the one that the app
	 * gave its handler last, leaving out those beneath the topmost modal overlay, or null if none
	 * is shown.
	 */
	private fun backNode(): Int? {
		var handler: Int? = null
		var last = 0
		for (index in 0 until backHandlers.size()) {
			val node = backHandlers.keyAt(index)
			val order = backHandlers.valueAt(index)
			val view = nodes[node]!!
			if ((handler == null || Integer.compareUnsigned(order, last) > 0) && takesBack(view)) {
				handler = node
				last = order
			}
		}
		return handler
	}

	/** Whether back can go to the node of [view], which has a back handler: it is shown, and not beneath a modal overlay. */
	private fun takesBack(view: View) = isShownHere(view) && !overlays.isBeneathModal(view)

	/** Whether [node] has a back handler that back can go to. */
	private fun handlesBack(node: Int) = backHandlers.indexOfKey(node) >= 0 && takesBack(nodes[node]!!)

	/** Records the node that back goes to as a back gesture starts, which the gesture belongs to. */
	internal fun backStarted() {
		backStart = backNode()
	}

	/**
	 * Moves the value of the node that the back gesture under way started on, from where the gesture [fromRight] or
	 * from the left is [progress] of the way to its end. The first move starts the gesture on the value, if the node
	 * names one and it is at 0.
	 */
	internal fun backProgressed(fromRight: Boolean, progress: Float) {
		val side = if (fromRight != rtl) -1f else 1f
		val gesture = backGesture ?: startBackGesture(side) ?: return
		drivenValues.backTo(gesture.value, progress * gesture.side)
	}

	/** Has the back gesture under way, coming from [side], move the value of the node it started on, if it can. */
	private fun startBackGesture(side: Float): BackGesture? {
		val node = backStart ?: return null
		backStart = null
		val index = backValues.indexOfKey(node)
		if (index < 0) return null
		val value = backValues.valueAt(index)
		if (!drivenValues.startBack(value)) return null
		return BackGesture(node, value, side).also { backGesture = it }
	}

	/**
	 * Reports back on the node that it goes to, at the end of a predictive back gesture if
	 * [gesture], and returns whether there was one. A gesture that moves a value settles it first, and then reports
	 * back on the node it started on as one that settled its value, or reports nothing if another writer took the value
	 * over or the gesture was cancelled.
	 */
	internal fun back(gesture: Boolean): Boolean {
		backStart = null
		backGesture?.let { moving ->
			backGesture = null
			// The value settles at once while animations are off.
			backSettle = moving
			val held = drivenValues.endBack(moving.value, moving.side) {
				if (backSettle === moving) backSettle = null
				Bridge.nativeBack(applied, moving.node, gesture = true, settled = true)
			}
			if (!held) backSettle = null
			return true
		}
		val node = backNode() ?: return false
		Bridge.nativeBack(applied, node, gesture, settled = false)
		return true
	}

	/** Settles the value of the back gesture under way at 0, now that the gesture is cancelled. */
	internal fun backCancelled() {
		backStart = null
		val gesture = backGesture ?: return
		backGesture = null
		drivenValues.endBack(gesture.value, 0f, null)
	}

	/** A back gesture that moves [value], the value of the back handler [node], toward [side], 1 or -1. */
	private class BackGesture(val node: Int, val value: Int, val side: Float)

	/**
	 * Gives back to the app if it shows a back handler, and returns whether it did. Before Android
	 * 13 an Activity hears of back in `onBackPressed`, and one that shows this view calls this
	 * there and leaves the app only if it returns false. From Android 13 on this view takes back
	 * from its window itself while the app shows a back handler, once the Activity's manifest sets
	 * `android:enableOnBackInvokedCallback="true"`.
	 */
	fun onBackPressed(): Boolean = back(gesture = false)

	/**
	 * Tells the app that its Activity went into picture-in-picture, or out of it if not [shown]. An Activity that shows
	 * this view and supports picture-in-picture calls this from its method of the same name.
	 */
	fun onPictureInPictureModeChanged(shown: Boolean) {
		PictureInPicture.shown.value = shown
	}

	/**
	 * Goes into picture-in-picture if the app asked for that as the user leaves it. Before Android 12 an Activity that
	 * shows this view and supports picture-in-picture calls this from its method of the same name. From then on Android
	 * goes there by itself, and this does nothing.
	 */
	fun onUserLeaveHint() {
		if (attachment != null) activity()?.let(PictureInPicture::onUserLeaveHint)
	}

	/** Follows its Activity, which [started] or stopped. */
	private fun activityStarted(started: Boolean) {
		drivenValues.started = started
		if (attachment != null) Bridge.nativeActivityStarted(started)
		if (started && frameWaits) {
			frameWaits = false
			tellNextFrame()
		}
	}

	/** The Activity this view is in, if it is in one. */
	private fun activity(): Activity? {
		var context = context
		while (context !is Activity && context is ContextWrapper) context = context.baseContext
		return context as? Activity
	}

	/**
	 * Shows the on-screen keyboard if a text input that is not read only has input focus, and hides it if nothing that
	 * edits text has focus in the window.
	 */
	private fun keyboardFollowsFocus() {
		val input = (findFocus() as? TextInputView)?.takeIf { it.onCheckIsTextEditor() }
		if (input != null) {
			input.showKeyboard()
		} else if (!editorFocused()) {
			hideKeyboard()
		}
	}

	/** Whether the view that has focus in this view's window edits text, which is when the keyboard may be up. */
	private fun editorFocused() = rootView.findFocus()?.onCheckIsTextEditor() == true

	private fun hideKeyboard() {
		context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0)
	}

	/**
	 * Hides the keyboard if it is up in this window while the window has focus and nothing that edits text has focus in
	 * it, whoever showed it. Android shows the keyboard for a window that gains focus where the keyboard was up before,
	 * even when focus has left the input by the time it shows. The insets that a hide gives the window have the
	 * keyboard gone, even as it slides away.
	 */
	private fun hideStrayKeyboard() {
		if (hasWindowFocus() && !editorFocused() &&
			ViewCompat.getRootWindowInsets(this)?.isVisible(WindowInsetsCompat.Type.ime()) == true
		) {
			hideKeyboard()
		}
	}

	/**
	 * Tells the app which node's view has input focus if that is not the one it was last told of, or
	 * [always].
	 */
	private fun reportFocus(always: Boolean) {
		var view: View? = findFocus()
		while (view != null && view !is NodeView) view = view.parent as? View
		val node = (view as? NodeView)?.node ?: NO_NODE
		if (!always && node == reportedFocus) return
		reportedFocus = node
		Bridge.nativeFocusChanged(applied, node)
	}

	/**
	 * Puts Android's focus highlight over the view that has focus, and takes it from any other, where Android draws it:
	 * out of touch mode, over the view of a node whose focus is not shown otherwise and that has no ripple, which shows
	 * focus itself.
	 */
	private fun highlightFocus() {
		val view = findFocus()?.takeIf {
			USES_FOCUS_HIGHLIGHT && !isInTouchMode && it is NodeView && !focusShownOtherwise[it.node] &&
				(it.foreground == null || it.foreground === focusHighlight)
		}
		val over = focusHighlight?.callback as? View
		if (over === view) return
		over?.foreground = null
		focusHighlight = view?.let { FocusHighlight(context).also { highlight -> it.foreground = highlight } }
	}

	/**
	 * Whether [view] and each view it is in, up to this one, are visible, where the view of a row
	 * that no slot of its list shows is in the list. Android focuses a view in an invisible or gone
	 * one when it is asked to, where a node that is hidden or in a hidden one takes no focus, and
	 * focusing it takes focus from every view as a `Blur` op does.
	 */
	private fun isShownHere(view: View): Boolean {
		var shown = view
		while (shown !== this) {
			if (shown.visibility != VISIBLE) return false
			shown = containerOf(shown) ?: return false
		}
		return true
	}

	/** The view that [view] is in, where the view of a row that no slot of its list shows is in the list. */
	private fun containerOf(view: View): View? = view.parent as? View ?: rowLists[(view as NodeView).node]

	/**
	 * Lets go of [node], whose id is free from now on. The view of a node that has an exit, if a `SetChildren` op in the
	 * batch took it from its parent or it is an overlay that goes on its own, is drawn there still for the exit. Where
	 * the batch deletes nested nodes, only the outermost one's exit runs, and the views of those in it stay as they are
	 * in it, apart from an overlay, which goes.
	 */
	private fun delete(node: Int) {
		children[node] = null
		parents.delete(node)
		debugNames.remove(node)
		val view = nodes[node] ?: return layoutLengths.remove(node)
		val exit = exits[node]
		if (view is OverlayView) {
			val declaredIn = view.declaredIn as NodeView?
			if (exit != null && view.parent === overlays && declaredIn != null && nodes[declaredIn.node] === declaredIn) {
				overlays.startViewTransition(view)
				leaving.add(view)
			}
			overlays.remove(view)
		}
		val runsExit = leaving.remove(view)
		if (!runsExit && !isInExit(view)) {
			(view as? ParentView)?.content?.let { content ->
				content.removeAllViews()
				endExitsIn(content)
			}
		}
		// The view may yet be taken from its parent, which unpresses it.
		(view.background as? Box)?.onState = null
		// A view kept drawn for an exit is not detached, which would unpress it, so a tap in a scroll container can leave
		// it pressed for a moment after the finger lifts.
		viewStates[node]?.let { if (it.isPressed) drivenValues.press(it.values, false) }
		viewStates.remove(node)
		nodes[node] = null
		layoutLengths.remove(node)
		drivenValues.forget(node)
		drags.forget(node)
		pinches.declare(node, null)
		taps.forget(node)
		hover.forget(node)
		backHandlers.delete(node)
		inlineAt.delete(node)
		backValues.delete(node)
		rowLists.delete(node)
		tabOrder.forget(node)
		focusShownOtherwise.delete(node)
		exits.remove(node)
		if (runsExit) {
			exit(node, view, exit!!)
		} else {
			translations.remove(node)
			transitions.forget(node)
		}
	}

	/** Runs the exit of [node], which is gone: its view [view] is drawn where it was until its props get to [to]. */
	private fun exit(node: Int, view: View, to: List<AnimatedValue>) {
		val id = exitId()
		exiting.put(id, view)
		translations[node]?.let { translations.put(id, it) }
		translations.remove(node)
		// A layout prop that is moving stops: the view is laid out no more.
		transitions.rename(node, id) { !laysOut(it, view) }
		still(view)
		props.node = id
		props.leave(to)
		if (!transitions.isMoving(id)) endExit(id)
	}

	/** An id for a view drawn for an exit that no node and no other such view has. */
	private fun exitId() = if (exiting.size() == 0) -1 else exiting.keyAt(0) - 1

	/**
	 * Keeps [row], the view of a row that a splice removes from its list, drawn as it is while the list fades it out, as
	 * the view of an exit is: the `Delete` ops of its node and those in it, later in the batch, leave its views as they
	 * are, until [endRemovedRow].
	 */
	internal fun keepRemovedRow(row: View) {
		exiting.put(exitId(), row)
		still(row)
	}

	/** Stops drawing [row], which [keepRemovedRow] kept, unless the host has let go of every view since. */
	internal fun endRemovedRow(row: View) {
		val index = exiting.indexOfValue(row)
		if (index >= 0) endExit(exiting.keyAt(index))
	}

	/** Stops drawing the view whose exit runs under [id]. */
	private fun endExit(id: Int) {
		val view = exiting[id]
		exiting.remove(id)
		translations.remove(id)
		layoutLengths.remove(id)
		transitions.forget(id)
		(view.parent as ViewGroup?)?.endViewTransition(view)
	}

	/** Ends the exits that run in [container], which goes. */
	private fun endExitsIn(container: ViewGroup) {
		for (index in exiting.size() - 1 downTo 0) {
			if (exiting.valueAt(index).parent === container) endExit(exiting.keyAt(index))
		}
	}

	/** Whether [view] is the view of a node whose exit runs, or is in one. */
	private fun isInExit(view: View): Boolean {
		if (exiting.size() == 0) return false
		var at: View? = view
		while (at != null) {
			if (exiting.indexOfValue(at) >= 0) return true
			at = at.parent as? View
		}
		return false
	}

	/**
	 * Stops what [view] and the views in it, whose nodes are gone and their ids free, would do on their own and tell the
	 * app of: an image stops loading and a scroll stops. The view that a native view node holds goes.
	 */
	private fun still(view: View) {
		when (view) {
			is ImageNodeView -> view.stopLoading()
			is ScrollNode -> {
				view.stopFling()
				view.glide.stop()
			}
			is ListView -> view.stopScroll()
			is NativeSlotView -> view.removeAllViews()
		}
		if (view is ViewGroup) for (index in 0 until view.childCount) still(view.getChildAt(index))
	}

	/**
	 * Makes the children of [node] the nodes listed next in [buffer], where an overlay is declared
	 * in [node] and shown in [overlays].
	 */
	private fun setChildren(node: Int, buffer: ByteBuffer) {
		val count = buffer.getInt()
		val parent = nodes[node] as ParentView?
		if (exits.size() > 0 && parent != null) keepLeaving(parent.content, buffer, count)
		val listed = IntArray(count) { buffer.getInt() }
		children[node] = listed
		for (child in listed) if (nodes[child] !is OverlayView) parents.put(child, node)
		keepViewsIn(node)
		for (child in listed) (nodes[child] as? OverlayView)?.declaredIn = nodes[node]
	}

	private fun hasTouchBox(node: Int) = ((nodes[node] as? InteractiveView)?.touchTarget ?: 0f) > 0f

	/** Gives [node], which needs a view from here on, its own if it has none, and puts that among the others. */
	private fun keepView(node: Int) {
		if (nodes[node] != null) return
		createView(node, Wire.NodeKind.CONTAINER)
		showChildren(parents.get(node, node))
	}

	/**
	 * Shows the children of [node], giving it and them views where a child needs them: an overlay is placed by the view
	 * it is declared in and by those of its children, an exit is drawn in the view of the parent, and a box for touches
	 * ends where the parent does and gives way to the siblings.
	 */
	private fun keepViewsIn(node: Int) {
		val listed = children[node]!!
		val touchBoxes = listed.any(::hasTouchBox)
		if (touchBoxes || listed.any { nodes[it] is OverlayView || exits[it] != null }) {
			if (nodes[node] == null) createView(node, Wire.NodeKind.CONTAINER)
		}
		if (touchBoxes || nodes[node] is OverlayView) {
			for (child in listed) if (nodes[child] == null) createView(child, Wire.NodeKind.CONTAINER)
		}
		showChildren(node)
	}

	/** Puts the views of the children of [node] in its own, or in the nearest one around it once there is one. */
	private fun showChildren(node: Int) {
		var holder = node
		while (nodes[holder]?.parent == null && parents.indexOfKey(holder) >= 0) holder = parents[holder]
		if (nodes[holder] != null) fill(holder)
	}

	/** Makes the views in that of [node] those of its children, and of the children of each that has none. */
	private fun fill(node: Int) {
		val container = (nodes[node] as ParentView).content
		val end = fill(container, 0, node)
		// Unlike removing one child, removing a range of them clears the parent of a child that is kept drawn for an
		// exit, which it is drawn by and ends its exit in.
		while (container.childCount > end) container.removeViewAt(end)
	}

	/**
	 * Puts the views of what is in [node] in [container] from [start] on, and returns where they end. A view that stays
	 * where it is among those kept is not detached, which would cancel a touch on it.
	 */
	private fun fill(container: ChildrenView, start: Int, node: Int): Int {
		var index = start
		for (child in children[node] ?: return start) {
			val view = nodes[child]
			if (view is OverlayView) continue
			if (view == null) {
				index = fill(container, index, child)
				continue
			}
			if (hasTouchBox(child)) delegateTouches(container)
			when (view.parent) {
				// The view is further on. Those before it have left or come back later.
				container -> while (container.getChildAt(index) !== view) container.removeViewAt(index)
				null -> {
					container.addView(view, index)
					// What is in the view is in the one around it, if the view is new, or was not shown yet.
					if (view is ParentView) fill(child)
				}
				else -> {
					// The views around a focused one have to take it that focus is in another child of theirs.
					descendantFocusability = FOCUS_BEFORE_DESCENDANTS
					container.take(view, index)
					descendantFocusability = FOCUS_BLOCK_DESCENDANTS
				}
			}
			index++
		}
		return index
	}

	/**
	 * Has [container] keep drawing each child that has an exit and is not one of the [count] nodes listed next in
	 * [buffer], which it keeps, once it is taken out. The `Delete` op of the child's node, later in the batch, starts its
	 * exit.
	 */
	private fun keepLeaving(container: ViewGroup, buffer: ByteBuffer, count: Int) {
		val start = buffer.position()
		repeat(count) { kept.set(buffer.getInt()) }
		buffer.position(start)
		for (index in 0 until container.childCount) {
			val child = container.getChildAt(index)
			val node = (child as NodeView).node
			if (!kept[node] && exits[node] != null) {
				container.startViewTransition(child)
				leaving.add(child)
			}
		}
		kept.clear()
	}

	private fun create(node: Int, kind: Int) {
		if (node == nodes.size) {
			nodes.add(null)
			children.add(null)
		}
		if (kind != Wire.NodeKind.CONTAINER) createView(node, kind)
	}

	private fun createView(node: Int, kind: Int) {
		val view = when (kind) {
			Wire.NodeKind.CONTAINER -> ContainerView(context, node, drags)
			Wire.NodeKind.TEXT -> TextNodeView(context, node, animatedImages) { range -> Bridge.nativeTextClick(applied, node, range) }
			Wire.NodeKind.SCROLL_X -> ScrollXView(context, node, this)
			Wire.NodeKind.SCROLL_Y -> ScrollYView(context, node, this)
			Wire.NodeKind.LIST -> ListView(context, node, this)
			Wire.NodeKind.IMAGE -> ImageNodeView(context, node, this, drags)
			Wire.NodeKind.SVG -> SvgNodeView(context, node)
			Wire.NodeKind.TEXT_INPUT -> TextInputView(context, node, this)
			Wire.NodeKind.NATIVE_VIEW -> NativeSlotView(context, node, this)
			Wire.NodeKind.CANVAS -> CanvasNodeView(context, node, animatedImages)
			Wire.NodeKind.OVERLAY -> OverlayView(context, node, this)
			else -> throw IllegalArgumentException("unknown node kind $kind")
		}
		// Android fades a view with overlapping rendering through a layer of its size, which cuts off what is drawn past
		// it. Without one, each thing the view draws is faded on its own, as GPUI fades each thing it paints.
		view.forceHasOverlappingRendering(false)
		// Android decides whether to draw its focus highlight over a view only as the view gains focus, so
		// `highlightFocus` draws it instead.
		view.defaultFocusHighlightEnabled = false
		// Android has a view take its parent's direction as it measures the parent, and the host measures few of its views.
		if (rtl) view.layoutDirection = LAYOUT_DIRECTION_RTL
		nodes[node] = view
		// A container has its layout props and its name before its view, which shows them.
		val lengths = layoutLengths[node]
		val name = debugNames[node]
		layoutLengths.remove(node)
		propsOf(node) {
			resetAll()
			applyTransitions()
		}
		if (lengths != null) layoutLengths.put(node, lengths)
		if (name != null) debugNames.put(node, name)
	}

	private fun setProps(node: Int, buffer: ByteBuffer) {
		props.node = node
		var inParent = false
		while (true) {
			val entry = buffer.getShort().toInt() and 0xFFFF
			when {
				entry == Wire.PROP_END -> {
					// A prop that changes along with the node's transitions moves by the ones it had before.
					props.applyTransitions()
					(nodes[node] as? NativeSlotView)?.show()
					if (inParent && parents.indexOfKey(node) >= 0) keepViewsIn(parents[node])
					return
				}
				entry and Wire.PROP_BIND != 0 -> {
					val prop = entry xor Wire.PROP_BIND
					keepView(node)
					transitions.stop(node, prop)
					drivenValues.bind(node, prop, buffer)
				}
				entry and Wire.PROP_RESET != 0 -> {
					val prop = entry xor Wire.PROP_RESET
					drivenValues.unbind(node, prop)
					props.reset(prop)
				}
				else -> {
					// The app sets a prop only to what is not its default.
					if (!LAYOUT_PROPS[entry]) keepView(node)
					drivenValues.unbind(node, entry)
					props.read(entry, buffer)
					if (entry == Wire.PropId.EXIT || entry == Wire.PropId.TOUCH_TARGET) inParent = true
				}
			}
		}
	}

	/**
	 * Called by [Bridge.nativeLayout] and [Bridge.nativeLayoutRow] for each text, native view or text input node they
	 * have to measure, with a `View.MeasureSpec` mode and a length in pixels for each axis. Returns the width and the height
	 * in pixels as two floats in a long. A text is measured in its width, and is not broken without one.
	 */
	@Suppress("unused")
	private fun measureNode(node: Int, widthMode: Int, width: Float, heightMode: Int, height: Float): Long =
		when (val view = nodes[node]) {
			is TextNodeView -> view.measure(if (widthMode == MeasureSpec.UNSPECIFIED) Float.POSITIVE_INFINITY else width)
			is NativeSlotView -> view.measure(widthMode, width, heightMode, height)
			is TextInputView -> view.measure(if (widthMode == MeasureSpec.UNSPECIFIED) Float.POSITIVE_INFINITY else width)
			else -> throw IllegalArgumentException("node $node is not measured")
		}

	/** Tells the app that the user let go of a pull of the list [node] far enough down to refresh it. */
	internal fun pulledToRefresh(node: Int) = Bridge.nativeListRefresh(applied, node)

	/** Tells the app that the user let go of the row [from] of the list [node], as of [version], at [to], having dragged it there. */
	internal fun reordered(node: Int, version: Int, from: Int, to: Int) = Bridge.nativeListReorder(applied, node, version, from, to)

	/** Moves the values that the scrolls of [node] move, now that it has scrolled by [dx] and [dy] pixels. */
	internal fun scrolled(node: Int, dx: Int, dy: Int) {
		val density = resources.displayMetrics.density
		drivenValues.scrolled(node, dx / density, dy / density)
	}

	/**
	 * Draws each text node and text input in [families], which gained fonts, in them: the next layout measures each again,
	 * and so does the list whose row holds one.
	 */
	internal fun fontsAdded(families: Set<String>) {
		for ((node, view) in nodes.withIndex()) {
			// A canvas looks its fonts up as it draws.
			if (view is CanvasNodeView) view.invalidate()
			if (view is TextNodeView && view.fontsAdded(families) || view is TextInputView && view.fontsAdded(families)) {
				measureAgain(node)
				view.requestLayout()
			}
		}
	}

	/** What a developer knows [node] by, if the app names it. */
	internal fun debugName(node: Int): String? = debugNames[node]

	/** Has the next layout measure the node [node] again: what its view shows has changed. */
	internal fun measureAgain(node: Int) {
		if (attachment != null) Bridge.nativeMeasureAgain(node)
	}

	/**
	 * Called by [Bridge.nativeLayout] and [Bridge.nativeLayoutRow] with the size in pixels of what each
	 * node that scrolls shows.
	 */
	@Suppress("unused")
	private fun scrollContent(node: Int, width: Float, height: Float) {
		val content = (nodes[node] as ScrollNode).content
		content.contentWidth = width.toInt()
		content.contentHeight = height.toInt()
	}

	/**
	 * Called by [Bridge.nativeLayout] and [Bridge.nativeLayoutRow] with how far in from each edge of its frame, in
	 * pixels, the view of each native view or text input node shows what it holds.
	 */
	@Suppress("unused")
	private fun insets(node: Int, start: Float, top: Float, end: Float, bottom: Float) {
		val left = if (rtl) end else start
		val right = if (rtl) start else end
		when (val view = nodes[node]) {
			is NativeSlotView -> view.inset(left.toInt(), top.toInt(), right.toInt(), bottom.toInt())
			else -> (view as TextInputView).inset(left.toInt(), top.toInt(), right.toInt(), bottom.toInt())
		}
	}

	/**
	 * Tells the app that the user edited the text of the text input [node] to [text], whose revision
	 * is [revision], with [start] to [end] selected, and lays the nodes out again.
	 */
	internal fun textEdited(node: Int, revision: Int, text: String, start: Int, end: Int) {
		// The app drops a report as of the batch before as one of a text that this batch replaced.
		if (applying) {
			editedInBatch.add { textEdited(node, revision, text, start, end) }
			return
		}
		Bridge.nativeTextChanged(applied, node, revision, text, start, end)
		requestLayout()
	}

	/** Tells the app that the user selected [start] to [end] of the text of the text input [node], whose revision is [revision]. */
	internal fun textSelected(node: Int, revision: Int, start: Int, end: Int) =
		Bridge.nativeSelectionChanged(applied, node, revision, start, end)

	/** Tells the app that the user submitted [text], whose revision is [revision], in the text input [node]. */
	internal fun textSubmitted(node: Int, revision: Int, text: String) = Bridge.nativeSubmit(applied, node, revision, text)

	/** Lays the nodes out again if an image of [width] by [height] pixels changes the size of the image node [node]. */
	internal fun imageLoaded(node: Int, width: Int, height: Int) {
		if (Bridge.nativeImageSize(node, width.toFloat(), height.toFloat())) requestLayout()
	}

	override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
		var width = 0f
		var height = 0f
		val root = root
		if (root != null) {
			spaceWidth = available(widthMeasureSpec)
			spaceHeight = available(heightMeasureSpec)
			traced("gpui:layout") { Bridge.nativeLayout(spaceWidth, spaceHeight, this, frames) }
			width = frames[4 * root + 2]
			height = frames[4 * root + 3]
		}
		setMeasuredDimension(
			resolveSize(width.toInt(), widthMeasureSpec),
			resolveSize(height.toInt(), heightMeasureSpec),
		)
	}

	// This view does not scroll, so a view in it is pressed as soon as a finger is on it, unless
	// it is in a view that does.
	override fun shouldDelayChildPressedState(): Boolean = false

	override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
		overlays.layout(0, 0, right - left, bottom - top)
		placeAll(root ?: return)
	}

	/**
	 * Places the view of [root] and each view in it at the frames of the last layout, and the overlays.
	 *
	 * A list or a scroll view moves the values that its scrolls move as it is placed, and such a value can move a layout
	 * prop of a node whose frame was laid out before then. The layout that the prop's view asks for then goes no further
	 * than this view while it is being laid out, so the nodes are laid out and placed once more here, and no more: a
	 * value that moves a layout prop again as they are, as it would where the new frames move the view that moves it,
	 * is laid out on the next frame. Each pass that places the views so lays them out once more at most, never in a loop,
	 * and values that keep moving each other's layout props, such as a length that follows a scroll's offset that the
	 * length clamps, are laid out again on each frame for as long as they move.
	 *
	 * The props whose lengths a layout takes from frames are shown as the views are placed after it, so a width that
	 * shows its length at once is laid out once more in the same way. The layout tree has a width follow a frame only
	 * where it moves no frame that is followed, so the second layout has no width show another length.
	 *
	 * A width or height that goes to auto is laid out at auto first, to learn the size it moves to. That layout is not
	 * placed, which would tell the app of frames no view is drawn at: the length is shown where it moves from, and the
	 * second layout is placed.
	 *
	 * The request for the next frame is made as that frame starts: a scroll in this pass can have that frame's vsync
	 * queued ahead of a message posted now, and the frame would be drawn with no layout.
	 */
	private fun placeAll(root: Int) {
		placeOnce(root)
		if (shownWhilePlacing) {
			traced("gpui:layout again") { Bridge.nativeLayout(spaceWidth, spaceHeight, this, frames) }
			placeOnce(root)
			if (shownWhilePlacing) postOnAnimation { requestLayout() }
		}
		shownAtOnce.clear()
	}

	private fun placeOnce(root: Int) {
		placing = true
		shownWhilePlacing = false
		showFrameLengths()
		if (!moveToAutoSizes(NO_NODE) || !shownWhilePlacing) {
			place(nodes[root]!!, width)
			overlays.place()
		}
		placing = false
	}

	override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
		drawShadows(canvas, child)
		return super.drawChild(canvas, child, drawingTime)
	}

	/**
	 * Lays out [row], a node that shows a row of a list, in a space [across] pixels long across the list, and returns
	 * the length that it and its margins take along the list. A row whose layout has a width show its length from a
	 * frame at once is laid out once more, as [placeAll] lays out the tree: a list lays out a row that scrolls into view
	 * while it is measured, and the layout that the width's view asks for then would not reach the row.
	 */
	internal fun layoutRow(row: Int, across: Int): Int {
		val layOut = { Bridge.nativeLayoutRow(row, across.toFloat(), this, frames) }
		var along = traced("gpui:layout row", layOut)
		if (showFrameLengths() or moveToAutoSizes(row)) {
			along = traced("gpui:layout row again", layOut)
			showFrameLengths()
		}
		return along.toInt()
	}

	/**
	 * Shows each prop that a frame has had show another value since this last ran, as [Bridge.nativeFrameLengths] gives
	 * them, and returns whether one of them is a layout length shown at once.
	 */
	private fun showFrameLengths(): Boolean {
		val shown = Bridge.nativeFrameLengths() ?: return false
		val buffer = ByteBuffer.wrap(shown).order(ByteOrder.LITTLE_ENDIAN)
		var laidOutAtOnce = false
		while (buffer.hasRemaining()) propsOf(buffer.getInt()) { if (follow(buffer)) laidOutAtOnce = true }
		return laidOutAtOnce
	}

	/**
	 * Moves each width and height that goes to auto in [row], or in no list's row if it is [NO_NODE], to the size that
	 * the layout just gave it auto, and returns whether one does.
	 */
	private fun moveToAutoSizes(row: Int): Boolean {
		var moved = false
		val each = measuringAuto.iterator()
		while (each.hasNext()) {
			val node = each.next()
			if (rowOf(node) != row) continue
			each.remove()
			val lengths = layoutLengths[node] ?: continue
			for (prop in Wire.PropId.WIDTH..Wire.PropId.HEIGHT) {
				if (!lengths.isMeasuring(prop)) continue
				val size = frames[4 * node + 2 + prop - Wire.PropId.WIDTH] / resources.displayMetrics.density
				propsOf(node) { moveToAuto(prop, size) }
				moved = true
			}
		}
		return moved
	}

	/** The row of a list that [node] is in, or [NO_NODE] if it is in none. */
	private fun rowOf(node: Int): Int {
		var top = node
		while (parents.indexOfKey(top) >= 0) top = parents[top]
		return if (rowLists[top] != null) top else NO_NODE
	}

	/**
	 * Gives [view], the view of a node, the frame of the node's last layout in a space [within] pixels wide, and so each
	 * view of a node in it. A list places the views of its rows itself, each when it has laid the row out.
	 */
	internal fun place(view: View, within: Int) = place(view, 0, 0, within)

	/**
	 * Places [view] as above, where the node it is in is [within] pixels wide and starts at [left] and [top] in the view
	 * around it.
	 */
	private fun place(view: View, left: Int, top: Int, within: Int) {
		val node = (view as NodeView).node
		val x = left + leftOf(node, within)
		val y = top + frames[4 * node + 1].toInt()
		val width = frames[4 * node + 2].toInt()
		val height = frames[4 * node + 3].toInt()
		when (view) {
			is ScrollNode -> layoutScroll(view, x, y, width, height)
			is ListView -> view.layoutRows(x, y, width, height)
			is TextInputView -> view.place(x, y, width, height)
			is NativeSlotView -> view.place(x, y, width, height)
			is CanvasNodeView -> view.place(x, y, width, height)
			else -> view.layout(x, y, x + width, y + height)
		}
		translations[node]?.moveBy(view, resources.displayMetrics.density, rtl)
		reportedFrames[node]?.let { reportFrame(node, it) }
		if (view is ParentView) placeIn(node, 0, 0, if (view is ScrollNode) view.content.width else width)
	}

	/**
	 * Places the views of what is in [node], which shows it in a space [within] pixels wide that starts at [left] and [top]
	 * in the view that they are in.
	 */
	private fun placeIn(node: Int, left: Int, top: Int, within: Int) {
		val listed = children[node] ?: return
		for (child in listed) {
			if (inlineAt.indexOfKey(child) >= 0) placeInline(child, listed[0])
			when (val view = nodes[child]) {
				null -> placeIn(child, left + leftOf(child, within), top + frames[4 * child + 1].toInt(), frames[4 * child + 2].toInt())
				is OverlayView -> Unit
				else -> place(view, left, top, within)
			}
		}
	}

	/**
	 * Moves the frame of [node] to where [text], a node placed before it, draws the inline image that the node is drawn
	 * in the place of, and hides the node's view while the text does not show the image.
	 */
	private fun placeInline(node: Int, text: Int) {
		val textView = nodes[text] as? TextNodeView ?: return
		val image = textView.imageBounds(inlineAt[node])
		nodes[node]?.visibility = if (image == null) INVISIBLE else VISIBLE
		if (image == null) return
		val at = 4 * node
		frames[at] = frames[4 * text] + if (rtl) textView.width - image.right else image.left
		frames[at + 1] = frames[4 * text + 1] + image.centerY() - frames[at + 3] / 2
	}

	/** How far the frame of [node] is from the left of the space [within] pixels wide that it was laid out in. */
	private fun leftOf(node: Int, within: Int): Int {
		val start = frames[4 * node].toInt()
		return if (rtl) within - start - frames[4 * node + 2].toInt() else start
	}

	/** Tells the app the frame of [node] if it is not [reported], the one the app was last told of. */
	private fun reportFrame(node: Int, reported: FloatArray) {
		val at = 4 * node
		if (frames[at] == reported[0] && frames[at + 1] == reported[1] && frames[at + 2] == reported[2] && frames[at + 3] == reported[3]) return
		frames.copyInto(reported, 0, at, at + 4)
		val density = resources.displayMetrics.density
		val (x, y, width, height) = reported
		Bridge.nativeLaidOut(applied, node, x / density, y / density, width / density, height / density)
	}

	private fun available(measureSpec: Int): Float =
		if (MeasureSpec.getMode(measureSpec) == MeasureSpec.UNSPECIFIED) {
			Float.NaN
		} else {
			MeasureSpec.getSize(measureSpec).toFloat()
		}

	/**
	 * Moves the props of [node] that show another value while its view is pressed or its focus is visible, and the values
	 * it presses, to where they are now that the view is [pressed] and [focused], or is not. Its view's box tells this
	 * each change of the view's state.
	 */
	private fun stateChanged(node: Int, pressed: Boolean, focused: Boolean) {
		val state = viewStates[node] ?: return
		if (state.isPressed == pressed && state.isFocused == focused) return
		if (state.isPressed != pressed) drivenValues.press(state.values, pressed)
		state.isPressed = pressed
		state.isFocused = focused
		// Android tells this from within whatever changes the view's state, which can be while another node's props are
		// read.
		propsOf(node) { showState(state) }
	}

	/** Gives [change] the props of [node], and then goes back to the node whose props were being read. */
	private inline fun propsOf(node: Int, change: Props.() -> Unit) {
		val reading = props.node
		props.node = node
		props.change()
		props.node = reading
	}

	/** Gives each prop to the view of [node], apart from those only the layout uses. */
	private inner class Props : Wire.PropReader() {
		var node = 0
		private val view: View get() = viewOrNull!!
		private val viewOrNull: View? get() = if (node < 0) exiting[node] else nodes[node]

		override fun display(value: Int) {
			if (value == Wire.Display.NONE) keepView(node)
			viewOrNull?.visibility = when {
				value == Wire.Display.NONE -> GONE
				hidden[node] -> INVISIBLE
				else -> VISIBLE
			}
		}

		override fun flexDirection(value: Int) = Unit

		override fun flexGrow(value: Float) = Unit

		override fun flexShrink(value: Float) = Unit

		override fun width(tag: Int, value: Float) = setLayout { it.width(tag, value) }

		override fun height(tag: Int, value: Float) = setLayout { it.height(tag, value) }

		override fun paddingTop(tag: Int, value: Float) = setLayout { it.paddingTop(tag, value) }

		override fun paddingRight(tag: Int, value: Float) = setLayout { it.paddingRight(tag, value) }

		override fun paddingBottom(tag: Int, value: Float) = setLayout { it.paddingBottom(tag, value) }

		override fun paddingLeft(tag: Int, value: Float) = setLayout { it.paddingLeft(tag, value) }

		override fun marginTop(tag: Int, value: Float) = setLayout { it.marginTop(tag, value) }

		override fun marginRight(tag: Int, value: Float) = setLayout { it.marginRight(tag, value) }

		override fun marginBottom(tag: Int, value: Float) = setLayout { it.marginBottom(tag, value) }

		override fun marginLeft(tag: Int, value: Float) = setLayout { it.marginLeft(tag, value) }

		override fun columnGap(tag: Int, value: Float) = setLayout { it.columnGap(tag, value) }

		override fun rowGap(tag: Int, value: Float) = setLayout { it.rowGap(tag, value) }

		override fun alignItems(value: Int?) = Unit

		override fun alignSelf(value: Int?) = Unit

		override fun alignContent(value: Int?) = Unit

		override fun justifyContent(value: Int?) = Unit

		override fun flexWrap(value: Int) = Unit

		override fun flexBasis(tag: Int, value: Float) = Unit

		override fun minWidth(tag: Int, value: Float) = Unit

		override fun minHeight(tag: Int, value: Float) = Unit

		override fun maxWidth(tag: Int, value: Float) = Unit

		override fun maxHeight(tag: Int, value: Float) = Unit

		override fun aspectRatio(value: Float?) = Unit

		override fun gridColumns(value: Int?) = Unit

		override fun gridRows(value: Int?) = Unit

		override fun gridColumnStart(tag: Int, value: Int) = Unit

		override fun gridColumnEnd(tag: Int, value: Int) = Unit

		override fun gridRowStart(tag: Int, value: Int) = Unit

		override fun gridRowEnd(tag: Int, value: Int) = Unit

		override fun position(value: Int) = Unit

		override fun insetTop(tag: Int, value: Float) = Unit

		override fun insetRight(tag: Int, value: Float) = Unit

		override fun insetBottom(tag: Int, value: Float) = Unit

		override fun insetLeft(tag: Int, value: Float) = Unit

		override fun trackedFrame(value: Int?) = Unit

		override fun frameLengths(value: List<Wire.FrameLength>) = Unit

		override fun background(rgba: Int) = set { it.background(rgba) }

		override fun backgroundGradient(value: Wire.Gradient?) = box { it.gradient = value }

		override fun clipShape(value: Wire.Outline?) = box { it.clipShape = value }

		// A ripple with no mask is an unbounded one, a circle about the touch. Only the mask's alpha
		// counts. The view's outline or drawBox cuts the ripple to its corners.
		override fun ripple(rgba: Int?) {
			view.foreground = rgba?.let { RippleDrawable(ColorStateList.valueOf(argb(it)), null, ColorDrawable(Color.WHITE)) }
			if (view.isFocused) highlightFocus()
		}

		override fun borderTopWidth(value: Float) = setLayout { it.borderTopWidth(value) }

		override fun borderRightWidth(value: Float) = setLayout { it.borderRightWidth(value) }

		override fun borderBottomWidth(value: Float) = setLayout { it.borderBottomWidth(value) }

		override fun borderLeftWidth(value: Float) = setLayout { it.borderLeftWidth(value) }

		override fun borderColor(rgba: Int) = set { it.borderColor(rgba) }

		override fun topLeftRadius(value: Float) = set { it.topLeftRadius(value) }

		override fun topRightRadius(value: Float) = set { it.topRightRadius(value) }

		override fun bottomRightRadius(value: Float) = set { it.bottomRightRadius(value) }

		override fun bottomLeftRadius(value: Float) = set { it.bottomLeftRadius(value) }

		override fun safeAreaPadding(value: Int) = Unit

		override fun avoidKeyboard(value: Boolean) = Unit

		override fun scrollValues(value: IntArray) = drivenValues.link(node, value)

		override fun drag(value: Wire.Drag?) = drags.declare(node, value)

		override fun pressValues(value: IntArray) {
			val state = viewState(value.isNotEmpty()) ?: return
			if (state.isPressed) {
				// Pressing before releasing leaves a value that the node still presses where it is going.
				drivenValues.press(value, true)
				drivenValues.press(state.values, false)
			}
			state.values = value
			forgetUnused(state)
		}

		override fun translateX(tag: Int, value: Float) = set { it.translateX(tag, value) }

		override fun translateY(tag: Int, value: Float) = set { it.translateY(tag, value) }

		override fun scaleX(value: Float) = set { it.scaleX(value) }

		override fun scaleY(value: Float) = set { it.scaleY(value) }

		override fun rotation(value: Float) = set { it.rotation(value) }

		override fun elevation(value: Float) = set { it.elevation(value) }

		override fun blur(value: Float) = set { it.blur(value) }

		/**
		 * Moves the node's view along the axis of [prop] to [length], one channel that is a length in the unit [tag]. Only
		 * a node that has been moved has a [Translation]. A change of unit applies at once, unless the view is drawn at 0
		 * along the axis or goes to 0.
		 */
		private fun translate(prop: Int, tag: Int, length: FloatArray) {
			val value = length[0]
			val translation = translations[node] ?: if (value == 0f) return else Translation().also { translations.put(node, it) }
			val change = translation.measureIn(prop == Wire.PropId.TRANSLATE_X, tag, value)
			if (change != UnitChange.KEEP) transitions.stop(node, prop)
			if (change == UnitChange.JUMP || !transitions.move(node, prop, length)) show(prop, length)
		}

		private inline fun transform(change: (View) -> Unit) {
			val view = view
			change(view)
			// The view's parent draws its shadows, where the view is drawn.
			if ((view.background as? Box)?.castsShadows == true) (view.parent as? View)?.invalidate()
		}

		override fun boxShadows(value: List<Wire.BoxShadow>) = box { box ->
			box.shadows = value.map { Shadow(argb(it.color), pixels(it.offsetX), pixels(it.offsetY), pixels(it.blur), pixels(it.spread)) }
		}

		override fun opacity(value: Float) = set { it.opacity(value) }

		/** The transitions read for the node since they were last applied. */
		private var givenTransitions: List<Wire.Transition>? = null

		override fun transitions(value: List<Wire.Transition>) {
			givenTransitions = value
		}

		/** Gives the node the transitions read for it since this was last called, if any were. */
		fun applyTransitions() {
			givenTransitions?.let { this@GpuiView.transitions.set(node, it) }
			givenTransitions = null
		}

		override fun pressed(value: Wire.AnimatedValues) = shownWhile(value) { state, shown -> state.pressed = shown }

		override fun focused(value: Wire.AnimatedValues) = shownWhile(value) { state, shown -> state.focused = shown }

		override fun hovered(value: Wire.AnimatedValues) = shownWhile(value) { state, shown -> state.hovered = shown }

		override fun reportsHover(value: Boolean) = hover.declare(node, value)

		/** Gives the node's view state the values that [value] says props show in one of the view's states, as [give] does. */
		private inline fun shownWhile(value: Wire.AnimatedValues, give: (ViewState, List<AnimatedValue>) -> Unit) {
			val shown = ArrayList<AnimatedValue>(value.size)
			value.forEach(reader) { shown.add(reader.value()) }
			val state = viewState(shown.isNotEmpty()) ?: return
			give(state, shown)
			showState(state)
			forgetUnused(state)
		}

		/** The view state of the node, which it has from when [needed] while it shows other values or presses any. */
		private fun viewState(needed: Boolean): ViewState? {
			viewStates[node]?.let { return it }
			if (!needed) return null
			val node = node
			val drawn = view.drawableState
			val state = ViewState(android.R.attr.state_pressed in drawn, android.R.attr.state_focused in drawn, node in hover)
			viewStates.put(node, state)
			box { box -> box.onState = { pressed, focused -> stateChanged(node, pressed, focused) } }
			return state
		}

		/** Forgets the node's view [state] once the node neither shows other values in a state nor presses a value. */
		private fun forgetUnused(state: ViewState) {
			if (!state.isUnused) return
			viewStates.remove(node)
			box { it.onState = null }
		}

		/**
		 * Starts the entrance of the node, which the batch being applied creates: each prop in [from], one that is drawn,
		 * shows its value there at once, and then moves to the node's own as its transition moves it.
		 */
		fun enter(from: Wire.AnimatedValues) {
			from.forEach(reader) {
				val prop = reader.prop
				val own = showing(prop)
				if (prop == Wire.PropId.TRANSLATE_X || prop == Wire.PropId.TRANSLATE_Y) {
					val translation = translations[node] ?: Translation().also { translations.put(node, it) }
					translation.measureIn(prop == Wire.PropId.TRANSLATE_X, reader.tag, reader.channels[0])
				}
				show(prop, reader.channels)
				moveTo(own)
			}
		}

		override fun exit(value: Wire.AnimatedValues) {
			// A native view node is not kept for an exit.
			if (value.size == 0 || view is NativeSlotView) {
				exits.remove(node)
			} else {
				val to = ArrayList<AnimatedValue>(value.size)
				value.forEach(reader) { to.add(reader.value()) }
				exits.put(node, to)
			}
		}

		/** Moves each prop of the node, whose exit runs, to its value in [to], as its transition moves it. */
		fun leave(to: List<AnimatedValue>) {
			for (value in to) moveTo(value)
		}

		/**
		 * Moves the node's props to what they show in the view's [state], and each that shows another value no longer back
		 * to its own.
		 */
		fun showState(state: ViewState) {
			val shown = state.shows(focusVisible = !this@GpuiView.isInTouchMode)
			val bases = state.bases.iterator()
			while (bases.hasNext()) {
				val base = bases.next()
				if (shown.any { it.prop == base.prop }) continue
				moveTo(base)
				bases.remove()
			}
			for (value in shown) {
				if (state.bases.none { it.prop == value.prop }) state.bases.add(showing(value.prop))
				if (state.shown.none { it.isSameAs(value) }) moveTo(value)
			}
			state.shown = shown
		}

		private val reader = ChannelReader()

		/** Gives the node its own value of a prop that a transition can move, which [read] reads. */
		private inline fun set(read: (ChannelReader) -> Unit) {
			read(reader)
			setRead()
		}

		/**
		 * Gives the node its own value of the prop that [reader] read last. A prop that shows another value in its view's
		 * state goes to its own once the view is out of that state.
		 */
		private fun setRead() {
			if (!setBase()) moveTo(reader.prop, reader.tag, reader.channels)
		}

		/**
		 * Gives the prop that [reader] read last the value it goes back to once the view is out of its state, if it shows
		 * another value in that state, and returns whether it does.
		 */
		private fun setBase(): Boolean {
			val bases = viewStates[node]?.bases ?: return false
			val base = bases.indexOfFirst { it.prop == reader.prop }
			if (base == -1) return false
			bases[base] = reader.value()
			return true
		}

		/**
		 * Gives the node its own value of a layout prop that a transition can move, which [read] reads and the batch
		 * being applied has given the layout already. The layout then has what the node's view shows instead, where that
		 * is another value: the one the prop moves from, or the one it shows in the view's state.
		 */
		private inline fun setLayout(read: (ChannelReader) -> Unit) {
			read(reader)
			val prop = reader.prop
			val length = reader.channels[0]
			val lengths = layoutLengths[node] ?: if (LayoutLengths.isDefault(prop, reader.tag, length)) return else lengths()
			lengths.laidOut(prop, reader.tag, length)
			setRead()
			if (laysOut(prop, viewOrNull) && lengths.layOut(node, prop)) viewOrNull?.requestLayout()
		}

		private fun lengths(): LayoutLengths = layoutLengths[node] ?: LayoutLengths().also { layoutLengths.put(node, it) }

		/**
		 * Gives the node its own value of a prop that a frame had show another value, which [buffer] holds as the prop's
		 * id and its value and the layout does not have yet, and returns whether the node's view shows a layout length at
		 * once. It moves there as the prop's transition moves it, or at once while the node's view has not been drawn,
		 * as a new node shows the values that its batch gives it.
		 */
		fun follow(buffer: ByteBuffer): Boolean {
			reader.read(buffer.getShort().toInt() and 0xFFFF, buffer)
			if (viewOrNull?.isLaidOut == true && !shownAtOnce[node]) {
				setRead()
				return false
			}
			if (placing) shownAtOnce.put(node, true)
			if (setBase()) return false
			val prop = reader.prop
			val length = reader.channels[0]
			transitions.stop(node, prop)
			when {
				prop == Wire.PropId.TRANSLATE_X ->
					(translations[node] ?: Translation().also { translations.put(node, it) }).measureIn(true, reader.tag, length)
				LayoutLengths.has(prop) -> lengths().measureIn(prop, reader.tag, length)
			}
			show(prop, reader.channels)
			return LayoutLengths.has(prop)
		}

		/**
		 * Moves the node's layout prop [prop] to [length], one channel in the unit [tag]. A change between units applies at
		 * once, unless the prop is drawn at 0 or goes to 0, as does a change to or from auto that [moveSize] does not move.
		 */
		private fun moveLayout(prop: Int, tag: Int, length: FloatArray) {
			if (moveSize(prop, tag, length)) return
			val change = lengths().measureIn(prop, tag, length[0])
			if (change != UnitChange.KEEP) transitions.stop(node, prop)
			if (change == UnitChange.JUMP || !transitions.move(node, prop, length)) showLayout(prop, tag, length[0])
		}

		/**
		 * Moves the node's width or height [prop] to [length] in the unit [tag] from auto, or to auto, and returns whether it
		 * does, which it does only where the node's transition moves it and its view has been laid out. From auto, it moves
		 * from the size that the layout last gave it to a length in dp or to 0. To auto, it moves from a length in dp or 0 to
		 * the size that auto gives it, which the next layout of the tree or the row it is in learns, and is auto again once
		 * it gets there.
		 */
		private fun moveSize(prop: Int, tag: Int, length: FloatArray): Boolean {
			if (prop != Wire.PropId.WIDTH && prop != Wire.PropId.HEIGHT || node < 0) return false
			if (viewOrNull?.isLaidOut != true || !transitions.moves(node, prop)) return false
			val lengths = lengths()
			val shown = lengths.tag(prop)
			when {
				shown == Wire.LengthTag.AUTO && (tag == Wire.LengthTag.DP || length[0] == 0f) -> {
					val size = frames[4 * node + 2 + prop - Wire.PropId.WIDTH] / resources.displayMetrics.density
					lengths.leaveAuto(prop, size, tag)
					transitions.move(node, prop, length)
				}
				tag == Wire.LengthTag.AUTO && shown != Wire.LengthTag.AUTO && (shown == Wire.LengthTag.DP || lengths.length(prop) == 0f) -> {
					lengths.measureAuto(prop)
					if (node !in measuringAuto) measuringAuto.add(node)
					showLayout(prop, Wire.LengthTag.DP, lengths.length(prop))
				}
				else -> return false
			}
			return true
		}

		/**
		 * Moves the node's width or height [prop], which the layout has had auto to learn where it goes, to [size] in dp, the
		 * size that auto gave it, and has the layout have it where it is.
		 */
		fun moveToAuto(prop: Int, size: Float) {
			val lengths = lengths()
			lengths.measured(prop)
			if (transitions.move(node, prop, floatArrayOf(size))) {
				showLayout(prop, Wire.LengthTag.DP, lengths.length(prop))
			} else {
				showLayout(prop, Wire.LengthTag.AUTO, 0f)
			}
		}

		/**
		 * Has the node's view show [length] of the layout prop [prop] in the unit [tag], and lays it out with it: at once, or
		 * while a batch is applied, once all its ops are read. The batch has given the layout its props already, which
		 * [setLayout] records as each node's are read, so a value that moves before then, as one does when the batch ends a
		 * press, or that moves a node the batch deletes, would give the layout a length behind that record.
		 */
		private fun showLayout(prop: Int, tag: Int, length: Float) {
			val lengths = lengths()
			lengths.show(prop, tag, length)
			if (!laysOut(prop, viewOrNull)) return
			if (applying) {
				shownInBatch.put(node, true)
			} else if (lengths.layOut(node, prop)) {
				viewOrNull?.requestLayout()
				if (placing) shownWhilePlacing = true
			}
		}

		private fun moveTo(value: AnimatedValue) = moveTo(value.prop, value.tag, value.channels)

		/**
		 * Shows [channels] of [prop], in the unit [tag] if it is a length, moved there by the node's transition for it if it
		 * has one.
		 */
		private fun moveTo(prop: Int, tag: Int, channels: FloatArray) {
			when {
				prop == Wire.PropId.TRANSLATE_X || prop == Wire.PropId.TRANSLATE_Y -> translate(prop, tag, channels)
				LayoutLengths.has(prop) -> moveLayout(prop, tag, channels)
				!transitions.move(node, prop, channels) -> show(prop, channels)
			}
		}

		/** The value of [prop] that the node's view shows, or is on its way to if it is moving. */
		private fun showing(prop: Int): AnimatedValue {
			val channels = FloatArray(channelCount(prop))
			if (!transitions.target(node, prop, channels)) shown(prop, channels)
			val tag = when {
				prop == Wire.PropId.TRANSLATE_X -> translations[node]?.xTag ?: Wire.LengthTag.DP
				prop == Wire.PropId.TRANSLATE_Y -> translations[node]?.yTag ?: Wire.LengthTag.DP
				LayoutLengths.has(prop) -> layoutLengths[node]?.targetTag(prop) ?: LayoutLengths.defaultTag(prop)
				else -> 0
			}
			return AnimatedValue(prop, tag, channels)
		}

		/** Reads into [into] the channels of [prop], a prop that a transition moves, as the node's view shows it. */
		fun shown(prop: Int, into: FloatArray) {
			val view = view
			val box = view.background as? Box
			when (prop) {
				Wire.PropId.OPACITY -> into[0] = view.alpha
				Wire.PropId.SCALE_X -> into[0] = view.scaleX
				Wire.PropId.SCALE_Y -> into[0] = view.scaleY
				Wire.PropId.ROTATION -> into[0] = view.rotation
				Wire.PropId.TRANSLATE_X -> into[0] = translations[node]?.x ?: 0f
				Wire.PropId.TRANSLATE_Y -> into[0] = translations[node]?.y ?: 0f
				Wire.PropId.BACKGROUND -> channels(box?.color ?: Color.TRANSPARENT, into)
				Wire.PropId.BORDER_COLOR -> channels(box?.borderColor ?: Color.TRANSPARENT, into)
				Wire.PropId.TEXT_COLOR -> channels(textColor(view), into)
				Wire.PropId.TOP_LEFT_RADIUS, Wire.PropId.TOP_RIGHT_RADIUS, Wire.PropId.BOTTOM_RIGHT_RADIUS, Wire.PropId.BOTTOM_LEFT_RADIUS ->
					into[0] = (box?.radius(corner(prop)) ?: 0f) / resources.displayMetrics.density
				Wire.PropId.ELEVATION -> into[0] = (box?.elevation ?: 0f) / resources.displayMetrics.density
				Wire.PropId.BLUR -> into[0] = (box?.blur ?: 0f) / resources.displayMetrics.density
				in BORDER_WIDTHS -> into[0] = (box?.borderWidth(edge(prop)) ?: 0f) / resources.displayMetrics.density
				Wire.PropId.BORDER_GAP_START -> into[0] = (box?.gapStart ?: 0f) / resources.displayMetrics.density
				Wire.PropId.BORDER_GAP_LENGTH -> into[0] = (box?.gapLength ?: 0f) / resources.displayMetrics.density
				Wire.PropId.DISPLAY_LIST -> (view as CanvasNodeView).drawing.channels(into)
				else -> into[0] = layoutLengths[node]?.length(prop) ?: 0f
			}
		}

		/**
		 * Shows [value], the channels of [prop], on the node's view, and lays the view out with it if [laysOut] says so. A
		 * spring that overshoots does not take a value past its limits: opacity stays from 0 to 1, a color's channels too,
		 * and a radius does not go below 0, nor does an elevation, a blur, a border's width, its gap's start and length, a
		 * size, a padding or a gap.
		 */
		fun show(prop: Int, value: FloatArray) {
			when (prop) {
				Wire.PropId.OPACITY -> {
					val alpha = value[0].coerceIn(0f, 1f)
					if (alpha != view.alpha) {
						view.alpha = alpha
						fadeShadows(view)
					}
				}
				Wire.PropId.SCALE_X -> transform { it.scaleX = value[0] }
				Wire.PropId.SCALE_Y -> transform { it.scaleY = value[0] }
				Wire.PropId.ROTATION -> transform { it.rotation = value[0] }
				Wire.PropId.TRANSLATE_X, Wire.PropId.TRANSLATE_Y -> {
					val translation = translations[node]!!
					if (prop == Wire.PropId.TRANSLATE_X) translation.x = value[0] else translation.y = value[0]
					transform { translation.moveBy(it, resources.displayMetrics.density, rtl) }
				}
				Wire.PropId.BACKGROUND -> box { it.color = color(value) }
				Wire.PropId.BORDER_COLOR -> box { it.borderColor = color(value) }
				Wire.PropId.TEXT_COLOR -> when (val view = view) {
					is TextNodeView -> view.color(color(value))
					is SvgNodeView -> view.color(color(value))
					is TextInputView -> view.color(color(value))
				}
				Wire.PropId.TOP_LEFT_RADIUS, Wire.PropId.TOP_RIGHT_RADIUS, Wire.PropId.BOTTOM_RIGHT_RADIUS, Wire.PropId.BOTTOM_LEFT_RADIUS ->
					box { it.setRadius(corner(prop), pixels(max(value[0], 0f))) }
				Wire.PropId.ELEVATION -> box { it.elevation = pixels(max(value[0], 0f)) }
				Wire.PropId.BLUR -> {
					val blur = pixels(max(value[0], 0f))
					if (blur != ((view.background as? Box)?.blur ?: 0f)) {
						box { it.blur = blur }
						blur(view, blur)
					}
				}
				in BORDER_WIDTHS -> {
					box { it.setBorderWidth(edge(prop), pixels(max(value[0], 0f))) }
					showLayout(prop, Wire.LengthTag.DP, value[0])
				}
				Wire.PropId.BORDER_GAP_START -> box { it.gapStart = pixels(max(value[0], 0f)) }
				Wire.PropId.BORDER_GAP_LENGTH -> box { it.gapLength = pixels(max(value[0], 0f)) }
				Wire.PropId.DISPLAY_LIST -> (view as CanvasNodeView).show(value)
				else -> {
					val lengths = lengths()
					if (lengths.targetTag(prop) == Wire.LengthTag.AUTO && !lengths.isMeasuring(prop) && !transitions.isMoving(node, prop)) {
						showLayout(prop, Wire.LengthTag.AUTO, 0f)
					} else {
						showLayout(prop, lengths.tag(prop), value[0])
					}
				}
			}
		}

		/** The color of the text, svg or text input that [view] shows, or none if it shows none of them. */
		private fun textColor(view: View): Int = when (view) {
			is TextNodeView -> view.color
			is SvgNodeView -> view.color
			is TextInputView -> view.color
			else -> Color.TRANSPARENT
		}

		/** The edge of a box that the border width [prop] is of. */
		private fun edge(prop: Int): Int = when (prop) {
			Wire.PropId.BORDER_TOP_WIDTH -> Box.TOP
			Wire.PropId.BORDER_RIGHT_WIDTH -> edgeOf(Wire.Edge.RIGHT)
			Wire.PropId.BORDER_BOTTOM_WIDTH -> Box.BOTTOM
			Wire.PropId.BORDER_LEFT_WIDTH -> edgeOf(Wire.Edge.LEFT)
			else -> throw IllegalArgumentException("$prop is no border width")
		}

		/** The edge of a box that shows what the app gives [edge], a [Wire.Edge]. */
		private fun edgeOf(edge: Int): Int = when {
			rtl && edge == Wire.Edge.LEFT -> Box.RIGHT
			rtl && edge == Wire.Edge.RIGHT -> Box.LEFT
			else -> edge
		}

		/** The corner of a box that the radius [prop] is of. */
		private fun corner(prop: Int): Int = when (prop) {
			Wire.PropId.TOP_LEFT_RADIUS -> if (rtl) Box.TOP_RIGHT else Box.TOP_LEFT
			Wire.PropId.TOP_RIGHT_RADIUS -> if (rtl) Box.TOP_LEFT else Box.TOP_RIGHT
			Wire.PropId.BOTTOM_RIGHT_RADIUS -> if (rtl) Box.BOTTOM_LEFT else Box.BOTTOM_RIGHT
			Wire.PropId.BOTTOM_LEFT_RADIUS -> if (rtl) Box.BOTTOM_RIGHT else Box.BOTTOM_LEFT
			else -> throw IllegalArgumentException("no transition moves the prop $prop")
		}

		override fun hidden(value: Boolean) {
			hidden[node] = value
			val focused = value && view.hasFocus()
			if (view.visibility != GONE) view.visibility = if (value) INVISIBLE else VISIBLE
			// Android takes focus from a view that it hides, but leaves the keyboard up. A batch can focus another input
			// after this, and Android 10 can carry out a hide asked for now after a show asked for then.
			if (focused) {
				if (applying) keyboardStale = true else keyboardFollowsFocus()
			}
		}

		/** A box with nothing in it, for the next view that needs one. */
		private var spare = Box()

		/**
		 * Changes the box of the node's view. A view has no box while there is nothing in it: a view
		 * group that has no background is not asked to draw itself.
		 */
		private inline fun box(change: (Box) -> Unit) {
			val view = view
			val box = view.background as Box? ?: spare
			box.gapFromRight = rtl
			val hadShadows = box.castsShadows
			change(box)
			if (box.isEmpty) {
				if (box !== spare) {
					view.background = null
					spare = box
				}
			} else if (box === spare) {
				view.background = box
				spare = Box()
			}
			if (view.clipToOutline != box.roundsOutline) view.clipToOutline = box.roundsOutline
			view.invalidateOutline()
			// The view's parent draws its shadows.
			if (hadShadows || box.castsShadows) (view.parent as? View)?.invalidate()
		}

		private fun pixels(dp: Float): Float = dp * resources.displayMetrics.density

		override fun text(value: String) {
			(view as? TextNodeView)?.text(value)
		}

		override fun textColor(rgba: Int) = set { it.textColor(rgba) }

		override fun textSize(value: Float) {
			when (val view = view) {
				is TextNodeView -> view.size(value)
				is TextInputView -> view.size(value)
			}
		}

		override fun fontWeight(value: Float) {
			when (val view = view) {
				is TextNodeView -> view.weight(value)
				is TextInputView -> view.weight(value)
			}
		}

		override fun fontItalic(value: Boolean) {
			when (val view = view) {
				is TextNodeView -> view.italic(value)
				is TextInputView -> view.italic(value)
			}
		}

		override fun fontFamily(value: String) {
			when (val view = view) {
				is TextNodeView -> view.family(value)
				is TextInputView -> view.family(value)
			}
		}

		override fun lineHeight(value: Float) {
			when (val view = view) {
				is TextNodeView -> view.lineHeight(value)
				is TextInputView -> view.lineHeight(value)
			}
		}

		override fun letterSpacing(value: Float) {
			when (val view = view) {
				is TextNodeView -> view.letterSpacing(value)
				is TextInputView -> view.letterSpacing = value
			}
		}

		override fun textAlign(value: Int) {
			when (val view = view) {
				is TextNodeView -> view.align(value)
				is TextInputView -> view.align(value)
			}
		}

		override fun textWrap(value: Boolean) {
			(view as? TextNodeView)?.wrap(value)
		}

		override fun textEllipsis(value: Boolean) {
			(view as? TextNodeView)?.ellipsis(value)
		}

		override fun lineClamp(value: Int?) {
			when (val view = view) {
				is TextNodeView -> view.lineClamp(value)
				is TextInputView -> view.lineClamp(value)
			}
		}

		override fun underline(value: Boolean) {
			(view as? TextNodeView)?.underline(value)
		}

		override fun strikethrough(value: Boolean) {
			(view as? TextNodeView)?.strikethrough(value)
		}

		override fun textBackground(rgba: Int) {
			(view as? TextNodeView)?.background(argb(rgba))
		}

		override fun textRuns(value: List<Wire.TextRun>) {
			when (val view = view) {
				is TextNodeView -> view.runs(value)
				is TextInputView -> view.runs(value)
			}
		}

		override fun clickableRanges(value: List<Wire.TextRange>) {
			(view as? TextNodeView)?.clickableRanges(value)
		}

		override fun selectable(value: Boolean) {
			(view as? TextNodeView)?.selectable(value)
		}

		override fun clickable(value: Boolean) {
			if (value) {
				val node = node
				view.setOnClickListener { taps.click(node, clickSource) }
			} else if (view.isClickable) {
				taps.drop(node)
				view.setOnClickListener(null)
				// A touch focuses a text input only while it is clickable.
				view.isClickable = view is TextInputView
			}
			// A service's click is reported as one.
			described { it.clickable = value }
		}

		override fun longPressable(value: Boolean) {
			if (value) {
				val node = node
				view.setOnLongClickListener {
					taps.longPress(node, clickSource)
					true
				}
			} else if (view.isLongClickable) {
				view.setOnLongClickListener(null)
				// A long press selects the text of a text input.
				view.isLongClickable = view is TextInputView
			}
		}

		override fun doubleTappable(value: Boolean) = taps.declare(node, value)

		override fun dragAcross(value: Wire.Drag?) = drags.declareAcross(node, value)

		override fun pinch(value: Wire.Pinch?) = pinches.declare(node, value)

		override fun accessibilityLabel(value: String) = described { it.label = value }

		override fun accessibilityRole(value: Int?) = described { it.role = value }

		override fun checked(value: Int?) = described { it.checked = value }

		override fun selected(value: Boolean?) {
			val tab = (view as? InteractiveView)?.accessibility?.takeIf { it.role == Wire.Role.TAB }
			if (value == true && tab != null && tab.selected != true) {
				// A view that becomes selected tells services so, in place of a change, and Compose's tab does as one.
				// Nothing else that the view tells services changes.
				tab.selected = true
				view.sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_SELECTED)
				return
			}
			described { it.selected = value }
		}

		override fun expanded(value: Boolean?) = described { it.expanded = value }

		override fun disabled(value: Boolean) = described { it.disabled = value }

		override fun valueRange(value: Wire.ValueRange?) = described { it.range = value }

		override fun stateDescription(value: String) =
			described(AccessibilityEventCompat.CONTENT_CHANGE_TYPE_STATE_DESCRIPTION) { it.stateDescription = value }

		override fun adjustable(value: Boolean) = described { it.adjustable = value }

		override fun dismissable(value: Boolean) = described { it.dismissable = value }

		override fun selectableGroup(value: Boolean) = described { it.selectableGroup = value }

		override fun backHandler(value: Int?) {
			if (value == null) backHandlers.delete(node) else backHandlers.put(node, value)
		}

		override fun backValue(value: Int?) {
			if (value == null) backValues.delete(node) else backValues.put(node, value)
		}

		override fun reportsLayout(value: Boolean) {
			if (value) reportedFrames.put(node, FloatArray(4) { Float.NaN }) else reportedFrames.remove(node)
		}

		override fun liveRegion(value: Int) {
			view.accessibilityLiveRegion = when (value) {
				Wire.LiveRegion.POLITE -> ACCESSIBILITY_LIVE_REGION_POLITE
				Wire.LiveRegion.ASSERTIVE -> ACCESSIBILITY_LIVE_REGION_ASSERTIVE
				else -> ACCESSIBILITY_LIVE_REGION_NONE
			}
		}

		override fun paneTitle(value: String) = described { it.paneTitle = value }

		override fun accessibilityError(value: String?) = described(ERROR_CHANGE) { it.error = value }

		override fun accessibilityHidden(value: Boolean) = described { it.hidden = value }

		override fun testTag(value: String) {
			view.tag = value.ifEmpty { null }
			described { it.testTag = value }
		}

		override fun clickLabel(value: String) = described { it.clickLabel = value }

		override fun longPressLabel(value: String) = described { it.longPressLabel = value }

		override fun debugName(value: String) {
			if (value.isEmpty()) debugNames.remove(node) else debugNames.put(node, value)
		}

		override fun scrollbarColor(rgba: Int?) {
			(view as? ScrollNode)?.scrollbarColor(rgba?.let { argb(it) })
		}

		/** What tells services nothing, for the next view that tells them something. */
		private var spareAccessibility = NodeAccessibility(this@GpuiView)

		/**
		 * Changes what the node's view tells accessibility services, and tells them that it changed in
		 * the way [changeType], an `AccessibilityEvent.CONTENT_CHANGE_TYPE_`, says, or that its state did
		 * if that is [NodeAccessibility.ownState] and the change is one of it. A view has a
		 * [NodeAccessibility] only while it tells them something, is clickable, or has a test tag or a
		 * label of an action.
		 */
		private inline fun described(
			changeType: Int = AccessibilityEvent.CONTENT_CHANGE_TYPE_UNDEFINED,
			change: (NodeAccessibility) -> Unit,
		) {
			val view = view as? InteractiveView ?: return
			val accessibility = view.accessibility ?: spareAccessibility
			val ownState = accessibility.ownState
			change(accessibility)
			if (!accessibility.isUsed) {
				if (accessibility === spareAccessibility) return
				view.accessibility = null
				spareAccessibility = accessibility
			} else if (accessibility === spareAccessibility) {
				view.accessibility = accessibility
				spareAccessibility = NodeAccessibility(this@GpuiView)
			}
			val stateChanged = accessibility.ownState != ownState
			accessibility.applyTo(view as View, if (stateChanged) AccessibilityEventCompat.CONTENT_CHANGE_TYPE_STATE_DESCRIPTION else changeType)
		}

		override fun pointerEvents(value: Int) {
			(view as? InteractiveView)?.pointerEvents = value
		}

		override fun touchTarget(value: Float) {
			(view as? InteractiveView)?.touchTarget = pixels(value)
		}

		override fun overflowX(value: Int) {
			(view as? OverflowView)?.overflow?.x = value
		}

		override fun overflowY(value: Int) {
			(view as? OverflowView)?.overflow?.y = value
		}

		/**
		 * A border that stops being an overlay takes room, so the layout has the widths that the view shows from then on,
		 * which may be on their way. A batch gives a node's widths before this, which the layout had then only if the
		 * border took room.
		 */
		override fun borderOverlay(value: Boolean) {
			box { it.borderOverlay = value }
			if (value) return
			if (applying) shownInBatch.put(node, true) else if (layoutLengths[node]?.layOutAll(node) == true) view.requestLayout()
		}

		override fun borderGapEdge(value: Int) = box { it.gapEdge = edgeOf(value) }

		override fun borderGapStart(value: Float) = set { it.borderGapStart(value) }

		override fun borderGapLength(value: Float) = set { it.borderGapLength(value) }

		override fun autoMirrored(value: Boolean) {
			(view as? DrawingView)?.mirrored = value && rtl
		}

		override fun listAlignment(value: Int) {
			(view as? ListView)?.align(value)
		}

		override fun rowHeightEstimate(value: Float) {
			(view as? ListView)?.estimateRowHeight(value)
		}

		override fun listAxis(value: Int) {
			(view as? ListView)?.orient(value)
		}

		override fun listLanes(value: Int) {
			(view as? ListView)?.lanes(value)
		}

		override fun listStaggered(value: Boolean) {
			(view as? ListView)?.stagger(value)
		}

		override fun listRefreshable(value: Boolean) {
			(view as? ListView)?.refreshable(value)
		}

		override fun listRefreshing(value: Boolean) {
			(view as? ListView)?.refresh?.refreshing(value)
		}

		override fun listStickyHeaders(value: IntArray) {
			(view as? ListView)?.stick(value)
		}

		override fun listPaged(value: Boolean) {
			(view as? ListView)?.page(value)
		}

		override fun listAnimated(value: Boolean) {
			(view as? ListView)?.animate(value)
		}

		override fun listReorderable(value: Boolean) {
			(view as? ListView)?.reorder?.reorderable(value)
		}

		override fun scrollSnapOffsets(value: FloatArray) {
			(view as? ScrollXView)?.snapOffsets = value
		}

		override fun imageSource(value: String) {
			(view as? ImageNodeView)?.source(value)
		}

		override fun objectFit(value: Int) {
			(view as? ImageNodeView)?.fit(value)
		}

		override fun grayscale(value: Boolean) {
			(view as? ImageNodeView)?.grayscale(value)
		}

		override fun reportsImageLoad(value: Boolean) {
			(view as? ImageNodeView)?.reportsLoad = value
		}

		override fun imageCachePolicy(value: Int) {
			(view as? ImageNodeView)?.cachePolicy = value
		}

		override fun svgDocument(value: String) {
			(view as? SvgNodeView)?.document(value)
		}

		override fun nativeViewName(value: String) {
			(view as? NativeSlotView)?.name = value
		}

		override fun nativeViewArguments(value: String) {
			(view as? NativeSlotView)?.arguments = value
		}

		override fun displayList(value: Wire.DisplayList) {
			val canvas = view as? CanvasNodeView ?: return
			val drawing = Drawing(value)
			canvas.images(drawing.images)
			if (!drawing.matches(canvas.drawing)) {
				transitions.stop(node, Wire.PropId.DISPLAY_LIST)
			} else if (transitions.move(node, Wire.PropId.DISPLAY_LIST, drawing.channels())) {
				return
			}
			canvas.draw(drawing)
		}

		// A view that is not focusable is left as Android makes it: one that is clickable can take
		// focus from a keyboard, and one that scrolls is focusable so that a keyboard can scroll it.
		override fun focusable(value: Boolean) {
			view.focusable = if (value || view is ScrollNode || view is ListView) FOCUSABLE else FOCUSABLE_AUTO
		}

		override fun duplicatesParentState(value: Boolean) {
			view.isDuplicateParentStateEnabled = value
			view.refreshDrawableState()
		}

		override fun defaultFocusHighlight(value: Boolean) {
			if (value) focusShownOtherwise.delete(node) else focusShownOtherwise.put(node, true)
			if (view.isFocused) highlightFocus()
		}

		override fun tabIndex(value: Int) = tabOrder.index(node, value)

		override fun tabGroup(value: Boolean) = tabOrder.group(node, value)

		override fun tabStop(value: Boolean) = tabOrder.stop(node, value)

		override fun occlude(value: Boolean) {
			val view = view as? InteractiveView ?: return
			if (view.occludes == value) return
			view.occludes = value
			val occlusion = if (value) Occlusion else null
			this.view.setOnTouchListener(occlusion)
			this.view.setOnGenericMotionListener(occlusion)
		}

		override fun hint(value: String) {
			(view as? TextInputView)?.hint(value)
		}

		override fun hintColor(rgba: Int?) {
			(view as? TextInputView)?.hintColor(rgba?.let { argb(it) })
		}

		override fun autofillHints(value: String) {
			(view as? TextInputView)?.autofillHints(value)
		}

		override fun inlineAt(value: Int?) {
			if (value == null) inlineAt.delete(node) else inlineAt.put(node, value)
		}

		override fun inputMask(value: String) {
			(view as? TextInputView)?.mask(value)
		}

		override fun multiLine(value: Boolean) {
			(view as? TextInputView)?.multiLine(value)
		}

		override fun inputType(value: Int) {
			(view as? TextInputView)?.inputType(value)
		}

		override fun imeAction(value: Int) {
			(view as? TextInputView)?.imeAction(value)
		}

		override fun cursorColor(rgba: Int?) {
			(view as? TextInputView)?.cursorColor(rgba?.let { argb(it) })
		}

		override fun selectionColor(rgba: Int?) {
			(view as? TextInputView)?.selectionColor(rgba?.let { argb(it) })
		}

		override fun readOnly(value: Boolean) {
			val input = view as? TextInputView ?: return
			input.readOnly(value)
			// Android leaves the keyboard of a view that it stops editing. Props are set only in a batch, whose end hides it
			// unless the batch focuses another input.
			if (value && input.isFocused) keyboardStale = true
		}

		override fun inputDisabled(value: Boolean) {
			val input = view as? TextInputView ?: return
			if (value && input.isFocused) disabledOnceFocusMoves.add(input) else input.disabled(value)
		}

		override fun overlayModal(value: Boolean) {
			(view as? OverlayView)?.modal = value
		}

		override fun anchorSide(value: Int?) {
			(view as? OverlayView)?.anchorSide = value
		}

		override fun anchorAlign(value: Int) {
			(view as? OverlayView)?.anchorAlign = value
		}

		override fun overlayOrder(value: Int) {
			(view as? OverlayView)?.let { overlays.order(it, value) }
		}

		override fun overlayEdgeMarginX(value: Float) {
			(view as? OverlayView)?.edgeMarginX = value
		}

		override fun overlayEdgeMarginY(value: Float) {
			(view as? OverlayView)?.edgeMarginY = value
		}
	}

	companion object {
		private const val NO_NODE = -1

		/** How long a window's first draw waits for the app's first batch, in milliseconds. */
		private const val FIRST_DRAW_HOLD = 1_000L

		private val BORDER_WIDTHS = Wire.PropId.BORDER_TOP_WIDTH..Wire.PropId.BORDER_LEFT_WIDTH

		/**
		 * The props that only lay a node out, where its view shows none of them, apart from a display of none, and its name,
		 * which no view shows.
		 */
		private val LAYOUT_PROPS = BitSet().apply {
			set(Wire.PropId.DISPLAY, Wire.PropId.PADDING_LEFT + 1)
			set(Wire.PropId.FLEX_SHRINK)
			set(Wire.PropId.MARGIN_TOP, Wire.PropId.INSET_LEFT + 1)
			set(Wire.PropId.GRID_COLUMNS, Wire.PropId.GRID_ROW_END + 1)
			set(Wire.PropId.AVOID_KEYBOARD)
			set(Wire.PropId.SAFE_AREA_PADDING)
			set(Wire.PropId.TRACKED_FRAME)
			set(Wire.PropId.DEBUG_NAME)
		}

		/**
		 * The id of the platform's preferred dialog width, `config_prefDialogWidth`, which Android measures a dialog window
		 * that wraps its content at first, or 0 on a device that has none by that name: the platform keeps it out of its
		 * public resources.
		 */
		private val PREF_DIALOG_WIDTH = Resources.getSystem().getIdentifier("config_prefDialogWidth", "dimen", "android")

		/**
		 * Whether Android draws a highlight over a focused view on this device, as `config_useDefaultFocusHighlight` says,
		 * which the platform keeps out of its public resources. A device without it by that name draws one.
		 */
		private val USES_FOCUS_HIGHLIGHT = Resources.getSystem().run {
			val id = getIdentifier("config_useDefaultFocusHighlight", "bool", "android")
			id == 0 || getBoolean(id)
		}

		/**
		 * Whether the layout gives room to [prop] of the node whose view is [view], so that the view is laid out again as
		 * it shows another value: a size, a padding, a margin, a gap or the width of a border that is not an overlay.
		 */
		private fun laysOut(prop: Int, view: View?): Boolean =
			LayoutLengths.has(prop) || prop in BORDER_WIDTHS && (view?.background as? Box)?.borderOverlay != true

		private val mainThread = Handler(Looper.getMainLooper())

		/** The views in windows, the one that took the app last at the end. They belong to the main thread. */
		private val inWindows = ArrayList<GpuiView>()

		/** Tells the views in [activity] that it [started] or stopped, and has a view take the app if it needs one. */
		internal fun activityStarted(activity: Activity, started: Boolean) {
			for (view in inWindows) if (view.activity() === activity) view.activityStarted(started)
			handOff()
		}

		/** Tells the app that [activity] was [resumed] or paused, if a view in it has the app. */
		internal fun activityResumed(activity: Activity, resumed: Boolean) {
			if (Bridge.host?.activity() === activity) Bridge.nativeActivityResumed(resumed)
		}

		/**
		 * Has the view that took the app last, of those in windows that can take it back as [reattach] says, take it if the
		 * view that has it is not in a started Activity.
		 */
		private fun handOff() {
			for (view in inWindows.reversed()) view.reattach()
		}

		/** The factories of native views, by the name each is registered as. They belong to the main thread. */
		private val nativeViews = HashMap<String, NativeViewFactory<*>>()

		/**
		 * Registers [factory] as the one that makes the view of each `native_view(name)` element the app shows,
		 * replacing a factory registered as [name] before. Register factories on the main thread before a view shows
		 * the app, such as in `Application.onCreate` or a [GpuiPlugin].
		 *
		 * The host calls [NativeViewFactory.create] with the `Context` of the view that shows the app, which is its
		 * Activity's, each time it makes the view of such an element: when the element is first shown, again for each
		 * new Activity, and for a row of a list that comes back after the list let go of it. The view belongs to the
		 * host from then on, so what the app keeps across views, such as a video player, it keeps outside of them.
		 */
		fun registerNativeView(name: String, factory: NativeViewFactory<*>) {
			nativeViews[name] = factory
		}

		/** Registers [factory] as [registerNativeView] does a [NativeViewFactory] that takes no arguments. */
		fun registerNativeView(name: String, factory: (Context) -> View) = registerNativeView(
			name,
			object : NativeViewFactory<View> {
				override fun create(context: Context) = factory(context)

				override fun update(view: View, arguments: JSONObject) = Unit
			},
		)

		/** The factory registered as [name]. */
		internal fun nativeViewFactory(name: String): NativeViewFactory<*> = checkNotNull(nativeViews[name]) {
			"the app shows a native view named \"$name\" and no factory is registered as \"$name\": register one " +
				"with GpuiView.registerNativeView before the app shows it"
		}

		private const val LIBRARY = "io.github.namecallfilter.gpui.library"

		/**
		 * Loads the app's library, `lib<name>.so`, which the manifest names on its `application`:
		 *
		 * ```xml
		 * <meta-data android:name="io.github.namecallfilter.gpui.library" android:value="hello" />
		 * ```
		 *
		 * It registers the plugins that the manifest names, as [GpuiPlugin] says.
		 *
		 * The app starts when the first view is attached to a window, or at the first [GpuiHost.callApp].
		 * [GpuiActivity] calls this; an app that puts a [GpuiView] in its own activity calls it before the
		 * view is shown.
		 */
		fun load(context: Context) {
			val application = context.packageManager.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
			val metaData = application.metaData ?: Bundle.EMPTY
			val name = checkNotNull(metaData.getString(LIBRARY)) {
				"the manifest gives its application no `$LIBRARY` meta-data naming the app's library"
			}
			System.loadLibrary(name)
			checkWireVersion("lib$name.so", Bridge.nativeWireVersion())
			Plugins.register(context, metaData)
		}
	}
}

/**
 * What a node whose props show other values while its view is pressed or hovered over or its focus is visible shows then,
 * the values it presses, and whether its view [isPressed], [isFocused] and [isHovered].
 */
private class ViewState(var isPressed: Boolean, var isFocused: Boolean, var isHovered: Boolean) {
	/** The value that each prop shows while the view is pressed. */
	var pressed = emptyList<AnimatedValue>()

	/** The value that each prop shows while the view's focus is visible. */
	var focused = emptyList<AnimatedValue>()

	/** The value that each prop shows while a pointer hovers over the view. */
	var hovered = emptyList<AnimatedValue>()

	/** The ids of the driven values that the node presses. */
	var values = IntArray(0)

	/** The values that props show now in place of their own. */
	var shown = emptyList<AnimatedValue>()

	/** The node's own value of each prop in [shown], which it goes back to once it shows no other. */
	val bases = ArrayList<AnimatedValue>()

	val isUnused: Boolean get() = pressed.isEmpty() && focused.isEmpty() && hovered.isEmpty() && values.isEmpty()

	/**
	 * The values that props show in this state, where the view's focus is visible while it has focus if [focusVisible]:
	 * what they show pressed over what they show hovered over, and that over what they show while focus is visible.
	 */
	fun shows(focusVisible: Boolean): List<AnimatedValue> {
		var shown = if (isFocused && focusVisible) focused else emptyList()
		if (isHovered) shown = hovered.over(shown)
		if (isPressed) shown = pressed.over(shown)
		return shown
	}

	/** These values, and those of [others] of the props that have none of these. */
	private fun List<AnimatedValue>.over(others: List<AnimatedValue>) =
		this + others.filter { other -> none { it.prop == other.prop } }
}

/** How far a node's view is drawn from its frame along each axis, each a length as the wire tags it. */
private class Translation {
	var xTag = Wire.LengthTag.DP
	var x = 0f
	var yTag = Wire.LengthTag.DP
	var y = 0f

	/**
	 * Has the axis [x], or y if not, go to [target], a length in the unit [tag], which it is drawn in unless it keeps its
	 * own unit, and returns how it changes unit.
	 */
	fun measureIn(x: Boolean, tag: Int, target: Float): UnitChange {
		val change = if (x) unitChange(xTag, this.x, tag, target) else unitChange(yTag, y, tag, target)
		if (change != UnitChange.KEEP) if (x) xTag = tag else yTag = tag
		return change
	}

	/** Moves [view] by this translation, to the left along x if the app is shown from right to left, as [rtl] says, where a fraction is of the view's size now. */
	fun moveBy(view: View, density: Float, rtl: Boolean) {
		val along = pixels(xTag, x, view.width, density)
		view.translationX = if (rtl) -along else along
		view.translationY = pixels(yTag, y, view.height, density)
	}

	private fun pixels(tag: Int, length: Float, size: Int, density: Float): Float =
		if (tag == Wire.LengthTag.FRACTION) length * size else length * density
}

/** What the app is told of a host's view and its screen, in pixels, where [left] is the edge that the app is shown from. */
private data class Environment(
	val width: Float,
	val height: Float,
	val density: Float,
	val fontScale: Float,
	val durationScale: Float,
	val interactiveTimeout: Int,
	val nonInteractiveTimeout: Int,
	val touchExploration: Boolean,
	val top: Float,
	val right: Float,
	val bottom: Float,
	val left: Float,
	val keyboard: Float,
	val dialogWidth: Float,
	val dark: Boolean,
	val palette: List<Int>?,
	val rtl: Boolean,
	val locales: String,
	val hostStrings: List<String>,
	val calendar: List<String>,
	val firstDayOfWeek: Int,
	val today: Long,
)

/** The color that Android has for the `0xRRGGBBAA` bits of a wire color. */
internal fun argb(rgba: Int): Int = (rgba ushr 8) or (rgba shl 24)

/** The `0xRRGGBBAA` bits of a wire color that Android has as [argb]. */
internal fun rgba(argb: Int): Int = (argb shl 8) or (argb ushr 24)

/** Fails unless [library] speaks [version] of the wire format, the one this host speaks. */
internal fun checkWireVersion(library: String, version: Int) {
	check(version == Wire.VERSION) {
		"$library speaks version $version of the wire format and this host speaks version ${Wire.VERSION}: " +
			"build both from the same release of gpui-native"
	}
}
