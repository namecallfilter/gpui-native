package io.github.namecallfilter.gpui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.FrameMetrics
import android.view.View
import android.view.ViewGroup
import android.view.Window
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.util.Locale
import kotlin.math.max

// Drawn in view.overlay so it adds no View to the hierarchy and intercepts no input.
internal class PerformanceOverlay(private val view: GpuiView, private val window: Window?) :
	Drawable(),
	Window.OnFrameMetricsAvailableListener {
	private val density = view.resources.displayMetrics.density
	private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
		color = Color.WHITE
		typeface = Typeface.MONOSPACE
		textSize = 11 * density
	}
	private val background = Paint().apply { color = 0xb0000000.toInt() }

	private val frame = Times()
	private val layout = Times()
	private val draw = Times()
	private val apply = Times()
	private var late = 0
	private var lines = lines(LongArray(3))

	private val refresh = object : Runnable {
		override fun run() {
			update()
			view.postDelayed(this, PERIOD)
		}
	}

	fun show() {
		window?.addOnFrameMetricsAvailableListener(this, Handler(Looper.getMainLooper()))
		Bridge.nativeTurnTimes()
		// Set bounds before adding so ViewOverlay invalidates a non-empty rect.
		place()
		view.overlay.add(this)
		view.postDelayed(refresh, PERIOD)
	}

	fun hide() {
		view.removeCallbacks(refresh)
		view.overlay.remove(this)
		window?.removeOnFrameMetricsAvailableListener(this)
	}

	fun applied(nanos: Long) = apply.add(nanos)

	override fun onFrameMetricsAvailable(window: Window, metrics: FrameMetrics, dropCountSinceLastInvocation: Int) {
		val total = metrics.getMetric(FrameMetrics.TOTAL_DURATION)
		val deadline = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
			metrics.getMetric(FrameMetrics.DEADLINE)
		} else {
			(1e9 / (view.display?.refreshRate ?: 60f)).toLong()
		}
		frame.add(total)
		layout.add(metrics.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION))
		draw.add(metrics.getMetric(FrameMetrics.DRAW_DURATION))
		if (total > deadline) late++
	}

	// Keep the last active second visible when the only frame drawn was this overlay's own refresh.
	private fun update() {
		val turns = Bridge.nativeTurnTimes()
		if (frame.count > 1 || apply.count > 0 || turns[0] > 0) {
			lines = lines(turns)
			place()
			invalidateSelf()
		}
		frame.clear()
		layout.clear()
		draw.clear()
		apply.clear()
		late = 0
	}

	private fun lines(turns: LongArray) = listOf(
		"${frame.count} frames/s, $late late",
		"         avg ms  max ms",
		frame.line("frame"),
		layout.line("layout"),
		draw.line("draw"),
		apply.line("apply"),
		line("turn", turns[0], turns[1], turns[2]),
		"views ${views(view) - 1}",
	)

	private fun place() {
		val covered = ViewCompat.getRootWindowInsets(view)
			?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
		val padding = (4 * density).toInt()
		val width = lines.maxOf { text.measureText(it) }.toInt() + 2 * padding
		val height = (lines.size * text.fontSpacing).toInt() + 2 * padding
		val right = view.width - (covered?.right ?: 0) - padding
		val top = (covered?.top ?: 0) + padding
		setBounds(right - width, top, right, top + height)
	}

	override fun draw(canvas: Canvas) {
		canvas.drawRect(bounds, background)
		val padding = 4 * density
		var baseline = bounds.top + padding - text.ascent()
		for (line in lines) {
			canvas.drawText(line, bounds.left + padding, baseline, text)
			baseline += text.fontSpacing
		}
	}

	override fun setAlpha(alpha: Int) = Unit

	override fun setColorFilter(colorFilter: ColorFilter?) = Unit

	@Deprecated("Deprecated in Java")
	override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

	private class Times {
		var count = 0
		private var total = 0L
		private var longest = 0L

		fun add(nanos: Long) {
			count++
			total += nanos
			longest = max(longest, nanos)
		}

		fun line(name: String) = line(name, count.toLong(), total, longest)

		fun clear() {
			count = 0
			total = 0
			longest = 0
		}
	}

	private companion object {
		const val PERIOD = 1000L

		fun line(name: String, count: Long, total: Long, longest: Long): String {
			val average = if (count == 0L) 0.0 else total / count / 1e6
			return "%-7s %6.2f  %6.2f  x%d".format(Locale.ROOT, name, average, longest / 1e6, count)
		}

		fun views(view: View): Int =
			if (view is ViewGroup) 1 + (0 until view.childCount).sumOf { views(view.getChildAt(it)) } else 1
	}
}
