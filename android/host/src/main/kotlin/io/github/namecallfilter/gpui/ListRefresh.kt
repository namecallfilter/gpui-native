package io.github.namecallfilter.gpui

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.View
import android.widget.EdgeEffect
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.CircularProgressDrawable
import kotlin.math.max
import kotlin.math.min

/**
 * Whether a list shows that it refreshes, and which pulls of it the app is told of: one that the user lets go of far
 * enough down while the list does not show that. The list shows it from then until the app answers the pull, and while
 * the app says that the list refreshes.
 */
internal class Refresh {
	/** Whether the user can pull the list to refresh it, as its `ListRefreshable` prop says. */
	var refreshable = false

	/** Whether the app says that the list refreshes, as its `ListRefreshing` prop does. */
	var refreshing = false

	/** Whether the app was told of a pull that it has not answered. */
	private var unanswered = false

	/** Whether the list shows that it refreshes. */
	val shown get() = refreshing || unanswered

	/** Whether the user can pull the list to refresh it now. */
	val pullable get() = refreshable && !shown

	/** Lets go of a pull that went [far] enough down. Returns whether the app is told of it. */
	fun letGo(far: Boolean): Boolean {
		if (!far || !pullable) return false
		unanswered = true
		return true
	}

	/** Runs a `ListRefreshed` op: the app has answered the pull that it was told of. */
	fun answered() {
		unanswered = false
	}
}

/**
 * The pull that refreshes a vertical list, and what the list shows at its top while it refreshes: the spinner of
 * Android's `SwipeRefreshLayout` in its circle, which comes down from above the list as far as that layout's does. The
 * pull is the list's own scroll past its top, which the list gives [edge] in place of Android's stretch, and [report]
 * tells the app of it.
 */
internal class ListRefresh(private val list: RecyclerView, private val report: () -> Unit) {
	val state = Refresh()

	private val density = list.resources.displayMetrics.density

	/** How far the circle comes down from out of sight while the list refreshes, as `SwipeRefreshLayout`'s does. */
	private val rest = 64 * density
	private val diameter = 40 * density

	/** How far in pixels the finger has pulled the list past its top. */
	private var pulled = 0f

	/** How far in pixels the circle is down from out of sight above the list. */
	private var travel = 0f
	private var settling: ValueAnimator? = null

	/** Redraws the list as [spinner] turns. A drawable holds its callback only weakly, so this holds it. */
	private val redraw = object : Drawable.Callback {
		override fun invalidateDrawable(who: Drawable) = list.invalidate()

		override fun scheduleDrawable(who: Drawable, what: Runnable, `when`: Long) {
			list.postDelayed(what, `when` - SystemClock.uptimeMillis())
		}

		override fun unscheduleDrawable(who: Drawable, what: Runnable) {
			list.removeCallbacks(what)
		}
	}

	private val spinner = CircularProgressDrawable(list.context).apply {
		setStyle(CircularProgressDrawable.DEFAULT)
		callback = redraw
	}

	private val circle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
		color = 0xFFFAFAFA.toInt()
		setShadowLayer(3.5f * density, 0f, 1.75f * density, 0x1E000000)
	}

	/** The edge effect at the top of the list while the user can pull it to refresh it. */
	val edge: EdgeEffect = object : EdgeEffect(list.context) {
		override fun onPull(deltaDistance: Float) {
			pull(deltaDistance)
		}

		override fun onPull(deltaDistance: Float, displacement: Float) {
			pull(deltaDistance)
		}

		override fun onPullDistance(deltaDistance: Float, displacement: Float) = pull(deltaDistance)

		override fun getDistance() = if (list.height > 0) pulled / list.height else 0f

		override fun onRelease() = letGo()

		override fun onAbsorb(velocity: Int) {}

		override fun isFinished() = pulled == 0f

		override fun draw(canvas: Canvas) = false
	}

	init {
		list.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
			override fun onViewAttachedToWindow(view: View) {
				if (state.shown) spinner.start()
			}

			override fun onViewDetachedFromWindow(view: View) {
				spinner.stop()
				settling?.end()
			}
		})
	}

	/**
	 * Moves the pull by [delta], a part of the list's height, as the list's scroll past its top does. Returns how much
	 * of that it moved.
	 */
	private fun pull(delta: Float): Float {
		if (!state.pullable || list.height == 0) return 0f
		val before = pulled
		pulled = max(pulled + delta * list.height, 0f)
		settling?.cancel()
		// `SwipeRefreshLayout` moves the circle half as far as the finger.
		travel = min(pulled / 2, rest * 1.5f)
		val far = min(travel / rest, 1f)
		spinner.arrowEnabled = true
		spinner.setArrowScale(far)
		spinner.setStartEndTrim(0f, 0.8f * far)
		spinner.progressRotation = 0.5f * far
		list.invalidate()
		return (pulled - before) / list.height
	}

	/**
	 * Lets go of the pull. The list calls this as the finger lifts, and as the list scrolls back from its top while the
	 * finger drags it, which drops the pull.
	 */
	private fun letGo() {
		if (pulled == 0f) return
		val far = list.scrollState != RecyclerView.SCROLL_STATE_DRAGGING && travel >= rest
		pulled = 0f
		if (state.letGo(far)) report()
		show()
	}

	/** Runs a `ListRefreshing` prop. */
	fun refreshing(refreshing: Boolean) {
		state.refreshing = refreshing
		show()
	}

	/** Runs a `ListRefreshed` op. */
	fun refreshed() {
		state.answered()
		show()
	}

	/** Brings the circle down and spins it while the list shows that it refreshes, and takes it away otherwise. */
	private fun show() {
		if (state.shown) {
			if (!spinner.isRunning) {
				spinner.arrowEnabled = false
				spinner.start()
			}
			settle(rest)
		} else if (pulled == 0f) {
			spinner.stop()
			settle(0f)
		}
	}

	private fun settle(to: Float) {
		settling?.cancel()
		if (travel == to) return
		settling = ValueAnimator.ofFloat(travel, to).apply {
			duration = 200
			addUpdateListener {
				travel = it.animatedValue as Float
				list.invalidate()
			}
			start()
		}
	}

	/** Draws the circle over the rows, where it has come down to. */
	fun draw(canvas: Canvas) {
		if (travel <= 0f) return
		val radius = diameter / 2
		val x = list.width / 2f
		val y = travel - radius
		canvas.drawCircle(x, y, radius, circle)
		spinner.setBounds((x - radius).toInt(), (y - radius).toInt(), (x + radius).toInt(), (y + radius).toInt())
		spinner.draw(canvas)
	}
}
