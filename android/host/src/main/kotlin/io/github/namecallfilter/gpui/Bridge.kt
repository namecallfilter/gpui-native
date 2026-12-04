package io.github.namecallfilter.gpui

import android.os.Handler
import android.os.Looper

/** The natives of the app's library, and what the library calls back. */
internal object Bridge {
	private val mainThread = Handler(Looper.getMainLooper())

	/** The view the app is attached to, if any. It belongs to the main thread. */
	var host: GpuiView? = null

	@JvmStatic
	external fun nativeWireVersion(): Int

	/** Attaches a host whose screen has [density] pixels to the dp, and returns the attachment's id. */
	@JvmStatic
	external fun nativeAttach(density: Float): Int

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
	 * Tells the app that the pointer went through [phase], a [Wire.PointerPhase], at ([x], [y]) dp in
	 * the host's view when batch [seq] was the last applied. [node] is the node the phase is
	 * reported on, or -1 for none.
	 */
	@JvmStatic
	external fun nativePointer(seq: Int, node: Int, phase: Int, x: Float, y: Float)

	/**
	 * Tells the app that the view of [node], which scrolls, has its children [x] dp left and [y] dp up
	 * of where they start.
	 */
	@JvmStatic
	external fun nativeScroll(node: Int, x: Float, y: Float)

	/**
	 * Lays the nodes out in [width] by [height] pixels, either of which is NaN for an unbounded axis.
	 * Each node's x, y, width and height are written to [frames] at four times the node's id. Text is
	 * measured with [GpuiView.measureText], and each node that scrolls is given the size of what it
	 * shows with [GpuiView.scrollContent].
	 */
	@JvmStatic
	external fun nativeLayout(width: Float, height: Float, host: GpuiView, frames: FloatArray)

	/** Called on the app thread with each batch. */
	@JvmStatic
	fun submit(batch: ByteArray) {
		mainThread.post { host?.submit(batch) }
	}
}
