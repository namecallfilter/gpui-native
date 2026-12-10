package io.github.namecallfilter.gpui

import kotlinx.coroutines.CompletableDeferred

/**
 * What the app keeps with `SaveState` for the process that Android starts again after it killed this one, which each
 * Activity that shows the app saves in its own state. The app's library has the arguments and the values of the methods
 * in `saved_state.rs`.
 */
internal class SavedState {
	/** What an Activity saves: what the app kept, or, while it has kept nothing, what the first Activity restored. */
	var kept: String? = null
		private set

	private var keptByApp = false

	/** What the first Activity of this process that shows the app was made with, once it is made. */
	private val restored = CompletableDeferred<String?>()

	fun keep(state: String?) {
		kept = state
		keptByApp = true
	}

	/**
	 * Records [state], what an Activity that shows the app was made with, if it is the first such Activity of this
	 * process: only its state can be from the process before, which the app has not had.
	 */
	fun restore(state: String?) {
		if (restored.complete(state) && !keptByApp) kept = state
	}

	suspend fun restored(): String? = restored.await()

	companion object {
		/** The key of the app's state in the state of an Activity. */
		const val KEY = "io.github.namecallfilter.gpui.SAVED_STATE"

		/** The app's, which the host's views save and restore. */
		val app = SavedState()

		fun registerMethods() {
			GpuiHost.registerMethod("gpui.save_state") { app.keep(if (it.isNull("state")) null else it.getString("state")) }
			GpuiHost.registerMethod("gpui.restored_state") { app.restored() }
		}
	}
}
