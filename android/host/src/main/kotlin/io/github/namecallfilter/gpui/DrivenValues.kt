package io.github.namecallfilter.gpui

import android.util.SparseArray
import android.view.Choreographer
import android.view.animation.AnimationUtils
import android.view.animation.PathInterpolator
import java.nio.ByteBuffer

/**
 * The driven values that the app has given this host, and the props of nodes that follow them. A prop that follows a
 * value is drawn from the value's number each time the number changes, with no transition.
 *
 * A frame is asked for only while a looping value runs, a value animates, or the app is to be told of a number: a
 * looping value runs on each frame while the Activity is started and a node bound to it is shown, and the app is told
 * of the numbers the host moves a value to while it observes the value. A scroll-linked value moves as the node whose
 * `ScrollValues` names it scrolls, and stands still while no node names it. A press-linked value goes to 1 while a node
 * that presses it is pressed, or a drag that presses it holds a finger, and back to 0 once none does. A back-linked
 * value follows the back gesture that [startBack] has move it, and settles where [endBack] says once the gesture ends.
 *
 * Time passes for looping values and animations at the real rate divided by Android's animator duration scale. While
 * the scale is 0 an animation ends at once and a looping value stands at 1.
 *
 * One writer moves a free or back-linked value at a time: a set, an animation, a finger's drag, a pinch or a back gesture
 * takes over from the writer before it, through [takeOver], which tells the app where that one stopped. A drag that a
 * finger [hold]s ends once the finger is [release]d and the value settles, or when another writer takes over, and a pinch
 * once the fingers [leave] the value, or then. A back gesture that another writer takes over ends with nothing told.
 */
internal class DrivenValues(private val host: Host) : Choreographer.FrameCallback {
	interface Host {
		/** Has the view of [node] show [value], the channels of [prop], as [Transitions.Host.show] does. */
		fun show(node: Int, prop: Int, value: FloatArray)

		/** Has the canvas [node] draw [drawing], with the numbers and colors whose channels [value] has if it is given. */
		fun draw(node: Int, drawing: Drawing, value: FloatArray?)

		/** Has the canvas [node] load [images], those of the drawings it follows, and let go of any others. */
		fun images(node: Int, images: Set<CanvasImage>)

		/** Has the view of [node] hidden or not, as the prop Hidden does. */
		fun hide(node: Int, hidden: Boolean)

		/** Measures the length [prop] of [node], a translation or a layout prop, in the unit [tag] from here on. */
		fun measureIn(node: Int, prop: Int, tag: Int)

		/** Whether the view of [node] and each view it is in are visible. */
		fun isShown(node: Int): Boolean

		/** Whether each view that the view of [node] is in is visible. */
		fun isInShown(node: Int): Boolean

		/** How far the view of [node] is scrolled along [axis], in dp, as [ListView.offset] has it for a list. */
		fun scrollOffset(node: Int, axis: Int): Float

		/** Tells the app that the host moved [value] to [number]. */
		fun report(value: Int, number: Float)

		/** Tells the app that the animation [token] of [value] stopped at [number], which is its target if [completed]. */
		fun settled(value: Int, token: Int, completed: Boolean, number: Float)

		/**
		 * Tells the app that a drag of [value] ended at [number]: settled on the snap point at [snap], or on none if that
		 * is [NO_SNAP], or [cancelled] there by another writer.
		 */
		fun dragEnded(value: Int, cancelled: Boolean, snap: Int, number: Float)
	}

	/** A finger's drag or a pinch, which [lost] tells that another writer took its value over, so that it moves it no more. */
	fun interface Holder {
		fun lost()
	}

	/** Whether the Activity is started. Looping values stand still while it is stopped. */
	var started = true
		set(started) {
			field = started
			// The next frame may come only after the Activity starts again: with SurfaceFlinger's no_vsyncs_on_screen_off
			// (Android 15 QPR2 on), none comes until the screen is on. So the loops stand still from now on.
			if (!started) for (index in 0 until values.size()) values.valueAt(index).loop?.stand()
			wake()
		}

	private var posted = false

	/** Each value, by its id. */
	private val values = SparseArray<Value>()

	/** The props of each node that follow a value, by node. */
	private val bound = SparseArray<ArrayList<Binding>>()

	/** The values that each node's scrolls move, by node. */
	private val linked = SparseArray<Array<Value>>()

	/** Creates [value] at the number and from the source that [buffer] has next. */
	fun create(value: Int, buffer: ByteBuffer) {
		val told = buffer.getFloat()
		var loop: Loop? = null
		var scroll: Scroll? = null
		var press: Press? = null
		var back: Back? = null
		when (buffer.get().toInt()) {
			Wire.ValueSourceKind.LOOPING -> loop = Loop(buffer.getFloat(), buffer.get().toInt())
			Wire.ValueSourceKind.SCROLL_OFFSET -> scroll = Scroll(buffer.get().toInt(), null)
			Wire.ValueSourceKind.SCROLL_MOVEMENT -> {
				val axis = buffer.get().toInt()
				scroll = Scroll(axis, buffer.getFloat()..buffer.getFloat())
			}
			Wire.ValueSourceKind.PRESSED -> press = Press(Wire.readTiming(buffer), Wire.readTiming(buffer))
			Wire.ValueSourceKind.BACK -> back = Back(Wire.readTiming(buffer))
		}
		// A looping or press-linked value starts at 0, whatever number the app has for it, but a looping one stands at 1
		// while the duration scale is 0.
		val number = when {
			loop == null && press == null -> told
			loop != null && DurationScale.current() == 0f -> 1f
			else -> 0f
		}
		values.put(value, Value(number, told, loop, scroll, press, back))
	}

	/** Forgets [value], which no prop follows and no node's scrolls move any more. */
	fun delete(value: Int) {
		values.remove(value)
	}

	/** Moves [value] to [number], which the app set it to. */
	fun set(value: Int, number: Float) {
		val moved = values[value]!!
		takeOver(value, moved, AnimationUtils.currentAnimationTimeMillis())
		moved.told = number
		move(moved, number)
	}

	/**
	 * Moves [value] to [target] with [timing] on the frames from here on, from where it is, and at the speed an animation
	 * that this takes over from moved it. Tells the app with [token] once it gets there.
	 */
	fun animate(value: Int, token: Int, target: Float, timing: Wire.Timing) = run(value, values[value]!!, token, target, timing)

	/**
	 * Moves each of the values [ids], which a node or a drag presses, as it now [pressed] them or not: a value goes to 1
	 * once a node or drag presses it, and back to 0 once none does.
	 */
	fun press(ids: IntArray, pressed: Boolean) {
		for (id in ids) {
			val value = values[id]!!
			val press = value.press!!
			press.pressing += if (pressed) 1 else -1
			if (pressed && press.pressing == 1) run(id, value, null, 1f, press.press)
			if (!pressed && press.pressing == 0) run(id, value, null, 0f, press.release)
		}
		wake()
	}

	/**
	 * Has [holder], a finger's drag or a pinch, move [value] from now on in place of the writer that moved it, and returns
	 * where the value is.
	 */
	fun hold(value: Int, holder: Holder): Float {
		val held = values[value]!!
		takeOver(value, held, AnimationUtils.currentAnimationTimeMillis())
		held.holder = holder
		return held.number
	}

	/** Where [value] is now. */
	fun number(value: Int): Float = values[value]!!.number

	/**
	 * Has a back gesture move [value], a back-linked one, from now on, and returns whether it does: it does only if the
	 * value is at 0, and then takes the value over from the writer that moves it, if one does.
	 */
	fun startBack(value: Int): Boolean {
		val moved = values[value]!!
		if (moved.number != 0f) return false
		takeOver(value, moved, AnimationUtils.currentAnimationTimeMillis())
		moved.back!!.held = true
		return true
	}

	/** Moves [value] to [number], if the back gesture that [startBack] had move it still holds it. */
	fun backTo(value: Int, number: Float) {
		val moved = values[value] ?: return
		if (!moved.back!!.held) return
		moveTo(moved, number)
		wake()
	}

	/**
	 * Ends the back gesture that holds [value], if one still does, and settles the value at [target] with its timing.
	 * If [settled] is given, tells the app the value's number once it gets there and then calls [settled], unless another
	 * writer takes it over first or [cancelBack] cancels the gesture. Returns whether a gesture held the value.
	 */
	fun endBack(value: Int, target: Float, settled: (() -> Unit)?): Boolean {
		val moved = values[value] ?: return false
		val back = moved.back!!
		if (!back.held) return false
		back.held = false
		run(value, moved, null, target, back.settle, settled = settled)
		return true
	}

	/** Cancels the back gesture that moves [value], if one does or settles it, and settles the value at 0 with its timing. */
	fun cancelBack(value: Int) {
		val moved = values[value] ?: return
		val back = moved.back!!
		if (!back.held && moved.animation?.settled == null) return
		back.held = false
		run(value, moved, null, 0f, back.settle)
	}

	/** Moves [value], which a finger's drag or a pinch holds, to [number]. */
	fun drag(value: Int, number: Float) {
		moveTo(values[value]!!, number)
		wake()
	}

	/**
	 * Lets go of [value], which a finger's drag held, and settles it on the snap point at [snap], [target], with [timing],
	 * from [velocity] per second, or leaves it where it is if [snap] is [NO_SNAP]. Tells the app once it is at rest.
	 */
	fun release(value: Int, snap: Int, target: Float, velocity: Float, timing: Wire.Timing) {
		if (snap == NO_SNAP) return leave(value)
		val released = values[value]!!
		released.holder = null
		run(value, released, null, target, timing, snap, velocity)
	}

	/**
	 * Lets go of [value], which a finger's drag held, and has it coast on from [velocity] per second with [friction], as
	 * [Motion.coast] does, until it comes to rest or to [min] or [max]. Tells the app once it is at rest, as of a drag that
	 * settles on no snap point.
	 */
	fun coast(value: Int, velocity: Float, friction: Float, min: Float, max: Float) {
		val coasting = values[value]!!
		coasting.holder = null
		val motion = Motion(1, PRECISION)
		motion.value[0] = coasting.number
		motion.velocity[0] = velocity
		motion.coast(friction, min, max, AnimationUtils.currentAnimationTimeMillis())
		coasting.animation = Animation(null, motion, NO_SNAP, null)
		if (!posted) post()
	}

	/** Lets go of [value], which a finger's drag or a pinch held, and leaves it where it is, which the app is told. */
	fun leave(value: Int) {
		val left = values[value]!!
		left.holder = null
		left.told = left.number
		host.dragEnded(value, false, NO_SNAP, left.number)
	}

	/**
	 * Brings each animation to its target and tells the app, once each back gesture that holds a value has put it back
	 * at 0, and tells the app where each value it observes is, as the host does before it detaches. The app makes each
	 * value again where it was last told.
	 */
	fun finish() {
		for (index in 0 until values.size()) {
			val id = values.keyAt(index)
			val value = values.valueAt(index)
			if (value.back?.held == true) {
				value.back.held = false
				move(value, 0f)
			}
			value.animation?.let { animation ->
				animation.motion.finish()
				move(value, animation.motion.value[0])
				arrive(id, value, animation)
			}
			if (value.untold()) {
				value.told = value.number
				host.report(id, value.number)
			}
		}
	}

	/** Has the app told, or not, of the numbers the host moves [value] to. */
	fun observe(value: Int, observed: Boolean) {
		values[value]!!.observed = observed
	}

	/**
	 * Has [prop] of [node] follow the value that [buffer] names next, as the mapping after it says, from now on. A
	 * canvas's drawing can follow a second value too, which the mapping names first.
	 */
	fun bind(node: Int, prop: Int, buffer: ByteBuffer) {
		unbind(node, prop)
		val value = values[buffer.getInt()]!!
		val binding = when (prop) {
			Wire.PropId.HIDDEN -> HiddenAt(node, value, buffer.getFloat())
			Wire.PropId.DISPLAY_LIST -> if (buffer.get() == 0.toByte()) {
				readDrawings(node, value, buffer)
			} else {
				readGrid(node, value, values[buffer.getInt()]!!, buffer)
			}
			else -> readStops(node, prop, value, buffer)
		}
		value.bindings.add(binding)
		binding.across?.bindings?.add(binding)
		val bindings = bound[node] ?: ArrayList<Binding>(1).also { bound.put(node, it) }
		bindings.add(binding)
		binding.show(value.number)
	}

	/** Has [prop] of [node] follow no value, if it follows one. */
	fun unbind(node: Int, prop: Int) {
		val bindings = bound[node] ?: return
		val index = bindings.indexOfFirst { it.prop == prop }
		if (index < 0) return
		val binding = bindings.removeAt(index)
		binding.value.bindings.remove(binding)
		binding.across?.bindings?.remove(binding)
		if (bindings.isEmpty()) bound.remove(node)
	}

	/**
	 * Has the scrolls of [node] move the values [ids] from now on, and no others. An offset value is moved to where the
	 * node is scrolled now.
	 */
	fun link(node: Int, ids: IntArray) {
		if (ids.isEmpty()) {
			linked.remove(node)
			return
		}
		val moved = Array(ids.size) { values[ids[it]]!! }
		linked.put(node, moved)
		for (value in moved) {
			val scroll = value.scroll!!
			if (scroll.range == null) moveTo(value, host.scrollOffset(node, scroll.axis))
		}
	}

	/**
	 * Moves the values that the scrolls of [node] move, now that it has scrolled: each offset value to where the node is
	 * scrolled, and each movement value by the distance in dp, [dx] and [dy], that it scrolled, which is none for a
	 * scroll that the host makes as it lays the node out.
	 */
	fun scrolled(node: Int, dx: Float, dy: Float) {
		val moved = linked[node] ?: return
		for (value in moved) {
			val scroll = value.scroll!!
			val range = scroll.range
			if (range == null) {
				moveTo(value, host.scrollOffset(node, scroll.axis))
			} else {
				val distance = if (scroll.axis == Wire.Axis.HORIZONTAL) dx else dy
				moveTo(value, (value.number + distance).coerceIn(range))
			}
		}
		wake()
	}

	/** Forgets [node], which is gone, and its id free for another. */
	fun forget(node: Int) {
		linked.remove(node)
		val bindings = bound[node] ?: return
		for (binding in bindings) {
			binding.value.bindings.remove(binding)
			binding.across?.bindings?.remove(binding)
		}
		bound.remove(node)
	}

	fun clear() {
		values.clear()
		bound.clear()
		linked.clear()
		Choreographer.getInstance().removeFrameCallback(this)
		posted = false
	}

	/**
	 * Asks for a frame if a looping value is to run in it, or to stand at 1 while the duration scale is 0, an animation
	 * moves a value, or the app is to be told of a number.
	 */
	fun wake() {
		if (posted) return
		val scale = DurationScale.current()
		for (index in 0 until values.size()) {
			val value = values.valueAt(index)
			val loops = value.loop != null && if (scale == 0f) value.number != 1f else runs(value)
			if (loops || value.animation != null || value.untold()) {
				post()
				return
			}
		}
	}

	override fun doFrame(frameTimeNanos: Long) {
		posted = false
		val now = AnimationUtils.currentAnimationTimeMillis()
		val scale = DurationScale.current()
		var running = false
		for (index in 0 until values.size()) {
			val value = values.valueAt(index)
			val loop = value.loop
			if (loop != null) {
				if (scale != 0f && runs(value)) {
					move(value, loop.run(now, scale))
					running = true
				} else {
					loop.stand()
					if (scale == 0f) moveTo(value, 1f)
				}
			}
			val animation = value.animation
			if (animation != null) {
				animation.motion.advance(now)
				move(value, animation.motion.value[0])
				if (animation.motion.done) arrive(values.keyAt(index), value, animation) else running = true
			}
			if (value.untold()) {
				value.told = value.number
				host.report(values.keyAt(index), value.number)
			}
		}
		if (running) post()
	}

	private fun post() {
		posted = true
		Choreographer.getInstance().postFrameCallback(this)
	}

	private fun runs(value: Value) = value.loop != null && started && value.bindings.any { it.isShown() }

	/**
	 * Moves [value], whose id is [id], to [target] with [timing] on the frames from here on, from where it is, and at
	 * [velocity] per second if it is given, or else at the speed an animation that this takes over from moved it. Tells
	 * the app once it gets there if the app's animation [token] moves it, or it settles a drag on the snap point at
	 * [snap], and not if the host moves it otherwise. Calls [settled] once it gets there if that is given.
	 */
	private fun run(
		id: Int,
		value: Value,
		token: Int?,
		target: Float,
		timing: Wire.Timing,
		snap: Int? = null,
		velocity: Float? = null,
		settled: (() -> Unit)? = null,
	) {
		val now = AnimationUtils.currentAnimationTimeMillis()
		val running = takeOver(id, value, now)
		val motion = running ?: Motion(1, PRECISION).also { it.value[0] = value.number }
		val animation = Animation(token, motion, snap, settled)
		if (!Motion.moves(timing)) {
			move(value, target)
			arrive(id, value, animation)
			return
		}
		if (velocity != null) animation.motion.velocity[0] = velocity
		animation.motion.start(timing, floatArrayOf(target), now)
		value.animation = animation
		if (!posted) post()
	}

	/**
	 * Stops the finger's drag that holds [value], whose id is [id], or the animation that moves it, if one does, where it
	 * is at [now], and tells the app if it is the app's animation or a drag.
	 * Returns the animation's motion, which keeps the speed it had. Every writer of a value takes over through here.
	 */
	private fun takeOver(id: Int, value: Value, now: Long): Motion? {
		value.back?.held = false
		value.holder?.let { holder ->
			value.holder = null
			holder.lost()
			host.dragEnded(id, true, NO_SNAP, value.number)
		}
		val animation = value.animation ?: return null
		value.animation = null
		animation.motion.advance(now)
		move(value, animation.motion.value[0])
		val done = animation.motion.done
		animation.token?.let { host.settled(id, it, done, value.number) }
		animation.snap?.let { host.dragEnded(id, !done, if (done) it else NO_SNAP, value.number) }
		// The app takes the number from a drag's end only if it settled. It takes it from a settle unless a later command
		// of its own is on the way, which tells it where the value is when that command moves it or settles, as in `arrive`.
		if (animation.token != null || (animation.snap != null && done)) value.told = value.number
		return animation.motion
	}

	/**
	 * Ends [animation] of [value], whose id is [id], at its target, and tells the app if it is the app's animation, a
	 * drag's settle or the settle of a completed back gesture. The app hears where a back gesture settled the value
	 * before it hears of the back that follows, whether or not it observes the value.
	 */
	private fun arrive(id: Int, value: Value, animation: Animation) {
		value.animation = null
		animation.settled?.let { settled ->
			value.told = value.number
			host.report(id, value.number)
			settled()
		}
		if (animation.token == null && animation.snap == null) return
		value.told = value.number
		animation.token?.let { host.settled(id, it, true, value.number) }
		animation.snap?.let { host.dragEnded(id, false, it, value.number) }
	}

	/** Moves [value] to [number], and draws each prop that follows it there. */
	private fun move(value: Value, number: Float) {
		value.number = number
		for (binding in value.bindings) binding.show(number)
	}

	/** Moves [value] to [number] if it is not there. */
	private fun moveTo(value: Value, number: Float) {
		if (number != value.number) move(value, number)
	}

	/**
	 * A value at [number], which the app has as [told], which [loop] runs if it is looping, which a node's scrolls move as
	 * [scroll] says if it is scroll-linked, which presses move as [press] says if it is press-linked, and which a back
	 * gesture moves as [back] says if it is back-linked.
	 */
	private class Value(
		var number: Float,
		var told: Float,
		val loop: Loop?,
		val scroll: Scroll?,
		val press: Press?,
		val back: Back?,
	) {
		/** The props that follow this value. */
		val bindings = ArrayList<Binding>(1)

		/** Whether the app observes the value, so that it is told of each number the host moves the value to. */
		var observed = false

		/** The animation that moves the value, if one does. */
		var animation: Animation? = null

		/** The finger's drag that holds the value, if one does. */
		var holder: Holder? = null

		/** Whether the app observes the value and has another number for it. */
		fun untold() = observed && number != told
	}

	/**
	 * The animation that [motion] runs: the app's animation [token], a drag's settle on the snap point at [snap], or one
	 * that the host runs itself if both are null, which calls [settled] once it gets there if that is given.
	 */
	private class Animation(val token: Int?, val motion: Motion, val snap: Int?, val settled: (() -> Unit)?)

	/** How a back gesture moves a value: as it [held] it, until it ends, and to where it ends with [settle]. */
	private class Back(val settle: Wire.Timing) {
		/** Whether a back gesture holds the value. */
		var held = false
	}

	/**
	 * How presses move a value: to 1 with [press] while one of the nodes or drags that press it does, and back to 0 with
	 * [release].
	 */
	private class Press(val press: Wire.Timing, val release: Wire.Timing) {
		/** How many of the nodes and drags that press the value press it now. */
		var pressing = 0
	}

	/**
	 * How the scrolls of a node move a value along [axis]: to how far the node is scrolled if [range] is null, and
	 * otherwise by each distance it scrolls, kept in [range].
	 */
	private class Scroll(val axis: Int, val range: ClosedFloatingPointRange<Float>?)

	/** Runs a value from 0 to 1 over [period] milliseconds, and on as [repeat] says. */
	private class Loop(private val period: Float, private val repeat: Int) {
		/** How long the loop has run, in milliseconds as the duration scale has them pass. */
		private var elapsed = 0.0

		/** The time of the last frame the loop ran in, or null if it stood still in that frame. */
		private var ranAt: Long? = null

		/**
		 * Runs the loop to the frame at [now], with the time since the last frame passing at the real rate divided by
		 * [scale], and returns its number there.
		 */
		fun run(now: Long, scale: Float): Float {
			ranAt?.let { elapsed += (now - it) / scale.toDouble() }
			ranAt = now
			val periods = elapsed / period
			val number = if (repeat == Wire.Repeat.REVERSE) {
				val turn = periods % 2.0
				if (turn <= 1.0) turn else 2.0 - turn
			} else {
				periods % 1.0
			}
			return number.toFloat()
		}

		/** Has the loop stand still in this frame. */
		fun stand() {
			ranAt = null
		}
	}

	private abstract inner class Binding(val node: Int, val prop: Int, val value: Value) {
		/** The second value that the prop follows, if it follows two. */
		open val across: Value? = null

		/** Draws the prop as it is with the value at [number]. */
		abstract fun show(number: Float)

		/** Whether the node is shown, so that a looping value it follows runs. */
		open fun isShown() = host.isShown(node)
	}

	private inner class HiddenAt(node: Int, value: Value, private val at: Float) :
		Binding(node, Wire.PropId.HIDDEN, value) {
		override fun show(number: Float) = host.hide(node, number == at)

		// The value hides the node, so the node counts as shown while what it is in is: a looping value that hid it
		// would otherwise stand still at the number that hides it.
		override fun isShown() = host.isInShown(node)
	}

	/**
	 * Stops that give the prop's channels at numbers of the value, [inputs] in ascending order, and [outputs] the
	 * channels at each one after another. Between two stops each channel is on the line between them, and outside them
	 * it is at the nearer one.
	 */
	private inner class Stops(
		node: Int,
		prop: Int,
		value: Value,
		private val inputs: FloatArray,
		private val outputs: FloatArray,
	) : Binding(node, prop, value) {
		/** The channels as they are drawn. */
		private val shown = FloatArray(outputs.size / inputs.size)

		override fun show(number: Float) {
			val channels = shown.size
			val after = inputs.indexOfFirst { it > number }
			when (after) {
				0 -> outputs.copyInto(shown, 0, 0, channels)
				-1 -> outputs.copyInto(shown, 0, outputs.size - channels, outputs.size)
				else -> {
					val before = after - 1
					val fraction = (number - inputs[before]) / (inputs[after] - inputs[before])
					for (channel in 0 until channels) {
						val from = outputs[before * channels + channel]
						val to = outputs[after * channels + channel]
						shown[channel] = from + (to - from) * fraction
					}
				}
			}
			host.show(node, prop, shown)
		}
	}

	/**
	 * The drawings of a canvas at numbers of the value: [inputs] in ascending order, and the interval between each two
	 * neighbors in [intervals]. Before the first stop the canvas draws the first interval's start, and after the last
	 * the last interval's end.
	 */
	private inner class Drawings(
		node: Int,
		value: Value,
		private val inputs: FloatArray,
		private val intervals: Array<Interval>,
	) : Binding(node, Wire.PropId.DISPLAY_LIST, value) {
		override fun show(number: Float) {
			val after = inputs.indexOfFirst { it > number }
			when (after) {
				0 -> intervals.first().show(node, 0f)
				-1 -> intervals.last().show(node, 1f)
				else -> {
					val before = after - 1
					val fraction = (number - inputs[before]) / (inputs[after] - inputs[before])
					intervals[before].show(node, fraction)
				}
			}
		}
	}

	/**
	 * An interval between two stops of [Drawings], which moves the canvas from [from] to [to] along [easing] when the two
	 * match, and otherwise draws [from] for the first half of the eased interval and [to] for the rest.
	 */
	private inner class Interval(
		private val easing: PathInterpolator,
		private val from: Drawing,
		private val to: Drawing,
	) {
		/** The channels of [from] and of [to] if the two match, which are read before [from] is drawn moved. */
		private val ends = if (from.matches(to)) Pair(from.channels(), to.channels()) else null

		/** The channels as they are drawn. */
		private val shown = FloatArray(ends?.first?.size ?: 0)

		/** Draws the canvas [node] [fraction] of the way through the interval. */
		fun show(node: Int, fraction: Float) {
			val eased = easing.getInterpolation(fraction)
			if (ends == null) return host.draw(node, if (eased < 0.5f) from else to, null)
			val (start, end) = ends
			for (channel in shown.indices) shown[channel] = start[channel] + (end[channel] - start[channel]) * eased
			host.draw(node, from, shown)
		}
	}

	/**
	 * The drawings of a canvas at numbers of two values: [along]'s stops of [value] and [acrossStops]' of [across], and
	 * the drawings at the corners of each cell between two neighboring stops of each in [cells], those of the first
	 * interval along first. Before a value's first stop the canvas is drawn as at that stop, and after its last as at the
	 * last.
	 */
	private inner class Grid(
		node: Int,
		value: Value,
		override val across: Value,
		private val along: GridStops,
		private val acrossStops: GridStops,
		private val cells: Array<Cell>,
	) : Binding(node, Wire.PropId.DISPLAY_LIST, value) {
		// Either value draws the canvas as it moves, so the canvas is drawn at the number of each, not the one given.
		override fun show(number: Float) {
			val alongInterval = along.interval(value.number)
			val acrossInterval = acrossStops.interval(across.number)
			val cell = cells[alongInterval * acrossStops.intervals + acrossInterval]
			cell.show(node, along.eased(alongInterval, value.number), acrossStops.eased(acrossInterval, across.number))
		}
	}

	/** The stops of one value of a [Grid]: numbers of it, [inputs] in ascending order, and the easing of each interval. */
	private class GridStops(private val inputs: FloatArray, private val easings: Array<PathInterpolator>) {
		val intervals get() = easings.size

		/** The interval that [number] is in: the first before the first stop, and the last after the last. */
		fun interval(number: Float): Int {
			val after = inputs.indexOfFirst { it > number }
			return if (after < 0) easings.size - 1 else maxOf(after - 1, 0)
		}

		/** How far through [interval] [number] is along its easing, from 0 at its start to 1 at its end. */
		fun eased(interval: Int, number: Float): Float {
			val fraction = (number - inputs[interval]) / (inputs[interval + 1] - inputs[interval])
			return easings[interval].getInterpolation(fraction.coerceIn(0f, 1f))
		}
	}

	/**
	 * A cell of a [Grid], which moves the canvas between the drawings at its [corners] when the four match, and otherwise
	 * draws the corner that each eased interval is nearer. The corners are at its first stop along and first across, its
	 * second along and first across, its first along and second across, and its second of each.
	 */
	private inner class Cell(private val corners: Array<Drawing>) {
		/** The channels of each corner if the four match, which are read before the first is drawn moved. */
		private val ends = if (corners.all { corners[0].matches(it) }) corners.map(Drawing::channels) else null

		/** The channels as they are drawn. */
		private val shown = FloatArray(ends?.first()?.size ?: 0)

		/** Draws the canvas [node] [along] of the way through the cell's interval along and [across] through the other. */
		fun show(node: Int, along: Float, across: Float) {
			if (ends == null) {
				return host.draw(node, corners[(if (along < 0.5f) 0 else 1) + (if (across < 0.5f) 0 else 2)], null)
			}
			val (start, alongEnd, acrossEnd, end) = ends
			for (channel in shown.indices) {
				val first = start[channel] + (alongEnd[channel] - start[channel]) * along
				val second = acrossEnd[channel] + (end[channel] - acrossEnd[channel]) * along
				shown[channel] = first + (second - first) * across
			}
			host.draw(node, corners[0], shown)
		}
	}

	/** Reads each stop's value of a prop. */
	private val stop = ChannelReader()

	private companion object {
		/** How close to its target, and how slow, a value that a spring moves is at rest. */
		const val PRECISION = 0.001f
	}

	/** Reads the drawings of the canvas [node] from [buffer]. */
	private fun readDrawings(node: Int, value: Value, buffer: ByteBuffer): Drawings {
		val inputs = FloatArray(buffer.getInt())
		inputs[0] = buffer.getFloat()
		val images = HashSet<CanvasImage>()
		val intervals = Array(inputs.size - 1) { index ->
			val easing = Wire.readEasing(buffer)
			val from = Drawing(Wire.readDisplayList(buffer))
			val to = Drawing(Wire.readDisplayList(buffer))
			inputs[index + 1] = buffer.getFloat()
			images += from.images
			images += to.images
			Interval(PathInterpolator(easing.x1, easing.y1, easing.x2, easing.y2), from, to)
		}
		host.images(node, images)
		return Drawings(node, value, inputs, intervals)
	}

	/** Reads the drawings of the canvas [node] at numbers of [value] and of [across] from [buffer]. */
	private fun readGrid(node: Int, value: Value, across: Value, buffer: ByteBuffer): Grid {
		val along = readGridStops(buffer)
		val acrossStops = readGridStops(buffer)
		val images = HashSet<CanvasImage>()
		val cells = Array(along.intervals * acrossStops.intervals) {
			val corners = Array(4) { Drawing(Wire.readDisplayList(buffer)) }
			for (corner in corners) images += corner.images
			Cell(corners)
		}
		host.images(node, images)
		return Grid(node, value, across, along, acrossStops, cells)
	}

	private fun readGridStops(buffer: ByteBuffer): GridStops {
		val inputs = FloatArray(buffer.getInt()) { buffer.getFloat() }
		val easings = Array(inputs.size - 1) {
			val easing = Wire.readEasing(buffer)
			PathInterpolator(easing.x1, easing.y1, easing.x2, easing.y2)
		}
		return GridStops(inputs, easings)
	}

	/** Reads the stops of [prop] of [node] from [buffer], where the value at each is in the prop's own encoding. */
	private fun readStops(node: Int, prop: Int, value: Value, buffer: ByteBuffer): Stops {
		val count = buffer.getInt()
		val channels = channelCount(prop)
		val inputs = FloatArray(count)
		val outputs = FloatArray(count * channels)
		// A length's stops are in one unit, apart from those at 0, which is the same in either.
		var tag = Wire.LengthTag.DP
		for (index in 0 until count) {
			inputs[index] = buffer.getFloat()
			stop.read(prop, buffer)
			stop.channels.copyInto(outputs, index * channels)
			if (stop.channels[0] != 0f) tag = stop.tag
		}
		if (prop == Wire.PropId.TRANSLATE_X || prop == Wire.PropId.TRANSLATE_Y || LayoutLengths.has(prop)) {
			host.measureIn(node, prop, tag)
		}
		return Stops(node, prop, value, inputs, outputs)
	}
}
