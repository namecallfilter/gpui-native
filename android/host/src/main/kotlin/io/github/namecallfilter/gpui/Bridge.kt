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
	 * Lays the nodes out in [width] by [height] pixels, either of which is NaN for an unbounded axis.
	 * Each node's x, y, width and height are written to [frames] at four times the node's id. Text is
	 * measured with [GpuiView.measureText].
	 */
	@JvmStatic
	external fun nativeLayout(width: Float, height: Float, host: GpuiView, frames: FloatArray)

	/** Called on the app thread with each batch. */
	@JvmStatic
	fun submit(batch: ByteArray) {
		mainThread.post { host?.submit(batch) }
	}
}
