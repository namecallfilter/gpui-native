package io.github.namecallfilter.gpui

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.media.session.MediaSession
import android.os.Bundle
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * The app's own Android code, as its Rust code reaches it: the methods that the app calls, and the streams of events
 * that it opens, each by the name it is registered as.
 *
 * Register them before the app asks for them, as in `Application.onCreate`, from any thread. One registered as a name
 * that has one replaces it for the requests made after. An app has one set of names for its methods and one for its
 * streams, so a library puts a name of its own in front of each. Names that start with `gpui.` are the host's.
 *
 * ```kotlin
 * GpuiHost.registerMethod("com.example.confirm") { arguments ->
 *     GpuiHost.withActivity { activity -> confirm(activity, arguments.getString("question")) }
 * }
 * GpuiHost.registerStream("com.example.battery") { batteryLevels(application) }
 * ```
 */
object GpuiHost {
	private val methods = ConcurrentHashMap<String, suspend (JSONObject) -> Any?>()
	private val streams = ConcurrentHashMap<String, (JSONObject) -> Flow<Any?>>()

	/**
	 * Each Activity that a view for the app was made in, until it is destroyed. The last is the one that showed the app
	 * last. It belongs to the main thread.
	 */
	private val activities = LinkedHashMap<Activity, ShownActivity>()

	/** Whether [lifecycle] hears of the app's Activities, which it does once the host first starts. */
	private var watchingActivities = false

	/**
	 * Follows the Activities that views for the app were made in. One callback for the process, and not one for each view,
	 * so that a view that leaves its window is not kept until its Activity is destroyed.
	 */
	private val lifecycle = object : Application.ActivityLifecycleCallbacks {
		override fun onActivityPostCreated(activity: Activity, savedInstanceState: Bundle?) {
			if (activity in activities) SavedState.app.restore(savedInstanceState?.getString(SavedState.KEY))
		}

		override fun onActivityStarted(activity: Activity) = started(activity, true)

		override fun onActivityStopped(activity: Activity) = started(activity, false)

		override fun onActivityResumed(activity: Activity) = resumed(activity, true)

		override fun onActivityPaused(activity: Activity) = resumed(activity, false)

		override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {
			if (activity in activities) SavedState.app.kept?.let { outState.putString(SavedState.KEY, it) }
		}

		override fun onActivityDestroyed(activity: Activity) = destroyed(activity)

		override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

		private fun started(activity: Activity, started: Boolean) {
			val shown = activities[activity] ?: return
			shown.started = started
			GpuiView.activityStarted(activity, started)
		}

		private fun resumed(activity: Activity, resumed: Boolean) {
			val shown = activities[activity] ?: return
			shown.resumed = resumed
			GpuiView.activityResumed(activity, resumed)
		}
	}

	/**
	 * Registers [method] as what `App::call_host` calls for a Rust `HostMethod` named [name].
	 *
	 * It is called on the main thread with the call's arguments, so it goes to another, with `withContext`, for work that
	 * would block. It returns null, `Unit` or what [JSONObject.wrap] takes: a boolean, a number, a string, or a list or a
	 * map of them, such as a [JSONObject]. An exception that it throws fails the call.
	 *
	 * The call goes on across Activities, so it holds on to an Activity only inside [withActivity]. The method is cancelled
	 * once the app drops the call, so it waits for a callback with `suspendCancellableCoroutine`, and lets go there of what
	 * would call back.
	 */
	fun registerMethod(name: String, method: suspend (arguments: JSONObject) -> Any?) {
		methods[name] = method
	}

	/**
	 * Registers [stream] as what `App::open_host_stream` opens for a Rust `HostStream` named [name].
	 *
	 * It is called on the main thread with the arguments that the stream is opened with, and the flow it returns is
	 * collected there until it ends, or until the app drops the stream, which cancels it: a `callbackFlow` lets go of its
	 * source in `awaitClose`. The app is given each value, of the kinds that a method returns, with none skipped however
	 * far behind it is. An exception that the flow throws fails the stream.
	 */
	fun registerStream(name: String, stream: (arguments: JSONObject) -> Flow<Any?>) {
		streams[name] = stream
	}

	/**
	 * Runs [block] on the main thread with the Activity that shows the app, or that last showed it, and returns what it
	 * returns. [block] is cancelled if that Activity is destroyed first, as it is when Android makes it again for a new
	 * configuration, and closes there what it has open in the Activity, such as a dialog.
	 *
	 * @throws NoActivityException if there is no such Activity, or it is destroyed before [block] returns. A method or a
	 * stream that lets it through fails with the Rust `HostError::NoActivity`.
	 */
	suspend fun <T> withActivity(block: suspend (Activity) -> T): T = withContext(Dispatchers.Main.immediate) {
		val alive = activities.values.lastOrNull()?.work ?: throw NoActivityException()
		// A child of the Activity's job, and not of the caller's, which goes on when the Activity is destroyed. It finds the
		// Activity rather than capture it, as a callback that outlives the work holds on to what the work captured.
		val work = async(alive) { block(activities.entries.first { it.value.work === alive }.key) }
		try {
			work.await()
		} catch (e: CancellationException) {
			work.cancel()
			ensureActive()
			throw if (alive.isActive) e else NoActivityException()
		}
	}

	/**
	 * The token of the media session of what the app plays, as it told Android with `App::set_media_session`, or null
	 * while it plays nothing. The app's media notification takes it, and a `MediaController`. Read it on the main thread.
	 */
	val mediaSessionToken: MediaSession.Token? get() = MediaSessions.session?.sessionToken

	/**
	 * What is done with a panic of the app's Rust code, on the thread that panicked, before the process aborts.
	 *
	 * By default the panic is that thread's uncaught exception, as one that Kotlin code threw would be: the handlers that
	 * crash reporters such as Crashlytics and Sentry put in front of Android's report it, and Android's ends the process as
	 * a crash of the app. An app that reports it otherwise sets this in `Application.onCreate`. Once it returns the process
	 * aborts, which crash reporters of native code see as a crash with the addresses of the stack.
	 */
	@Volatile
	var onPanic: (RustPanic) -> Unit = { panic ->
		val thread = Thread.currentThread()
		thread.uncaughtExceptionHandler.uncaughtException(thread, panic)
	}

	/**
	 * Gives [intent], which opened the app, to each `Intents` stream that the app has open, or to the first that it opens if
	 * it has none open.
	 *
	 * [GpuiActivity] calls this. An Activity of the app's own that shows a [GpuiView] calls it on the main thread: in
	 * `onNewIntent`, and in `onCreate` if it is given no saved state. One that is given its saved state is made again, from an
	 * intent that the app was given before. So is one that Android starts from Recents, whose intent this leaves out.
	 */
	fun deliverIntent(intent: Intent) = SystemIntents.deliver(intent)

	/**
	 * Calls the method that the app's Rust code registered as [name] with `App::register_method`, and returns what it
	 * returned: a boolean, a number, a string, a [JSONObject], a `JSONArray` or null.
	 *
	 * It needs no Activity, and starts the app if nothing has yet, so it is how a `WorkManager` worker, a service or a
	 * broadcast receiver runs Rust code. Android can end the app's process once none of them runs, so each goes on until
	 * the call returns. Cancelling the call drops the Rust task that answers it.
	 *
	 * ```kotlin
	 * class SyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
	 *     override suspend fun doWork(): Result = try {
	 *         GpuiHost.callApp(applicationContext, "com.example.sync")
	 *         Result.success()
	 *     } catch (_: AppCallException) {
	 *         Result.retry()
	 *     }
	 * }
	 * ```
	 *
	 * A push message reaches the app in the same way. Firebase gives it to a thread that may block until the app is done
	 * with it:
	 *
	 * ```kotlin
	 * class PushService : FirebaseMessagingService() {
	 *     override fun onMessageReceived(message: RemoteMessage) {
	 *         val data = JSONObject(message.data as Map<*, *>)
	 *         runBlocking { GpuiHost.callApp(applicationContext, "com.example.push", data) }
	 *     }
	 * }
	 * ```
	 *
	 * Any thread can call it, but the main thread must not block on it. [arguments] has the fields of the Rust
	 * `AppMethod`, and is null for a unit struct.
	 *
	 * @throws AppCallException if no method is registered as [name], [arguments] are not of its type, or it fails.
	 */
	suspend fun callApp(context: Context, name: String, arguments: JSONObject? = null): Any? = withContext(Dispatchers.Main) {
		GpuiView.load(context)
		start(context)
		Bridge.appCalls.call(name, arguments)
	}

	/** Readies what the app asks of the host. It is called on the main thread, the first time before the app starts. */
	internal fun start(context: Context) {
		Fonts.readAssets(context.assets)
		SystemServices.start(context)
		if (watchingActivities) return
		watchingActivities = true
		(context.applicationContext as Application).registerActivityLifecycleCallbacks(lifecycle)
	}

	internal fun method(name: String) = methods[name]

	internal fun stream(name: String) = streams[name]

	/**
	 * Has [withActivity] use [activity], which shows the app or is about to, until another does or it is destroyed, and
	 * gives its window what the app asked for.
	 */
	internal fun shows(activity: Activity) {
		activities[activity] = activities.remove(activity) ?: ShownActivity()
		WindowControls.giveTo(activity)
	}

	/** Cancels the work in [activity], and lets go of it. */
	internal fun destroyed(activity: Activity) {
		activities.remove(activity)?.work?.cancel()
	}

	/** Whether [activity] is started, as the host last heard. One it has not heard of is taken to be. */
	internal fun started(activity: Activity) = activities[activity]?.started ?: true

	/** Whether [activity] is resumed, as the host last heard. One it has not heard of is taken to be paused. */
	internal fun resumed(activity: Activity) = activities[activity]?.resumed ?: false
}

/**
 * An Activity that a view for the app was made in. The host hears of its lifecycle from when it starts, so one that was
 * resumed before then is taken to be paused until it is next resumed.
 */
private class ShownActivity {
	/** The parent of the work in the Activity, until it is destroyed. */
	val work: Job = SupervisorJob()
	var started = true
	var resumed = false
}

/**
 * A panic of the app's Rust code, which [GpuiHost.onPanic] is given. Its message is Rust's own: the thread that panicked,
 * where in the source and why. Its stack trace is the Rust stack that panicked, down to where the thread started. Each
 * element's class is the file name of the library that the frame's code is in, such as `libapp.so`. Its method is the offset
 * of the frame's call in the library, in hex, or, in a debug build whose library has its symbols, the function they name,
 * with the file and the line. Where they name the panic's own frames, the stack starts where Rust's short backtraces do, a
 * frame or two of `core::panicking` above the code that panicked.
 */
class RustPanic(message: String, frames: String) : Error(message) {
	init {
		stackTrace = frames.lineSequence().filter(String::isNotEmpty).map { frame ->
			val (library, offset, function, file, line) = frame.split('\t')
			StackTraceElement(library, function.ifEmpty { offset }, file.ifEmpty { null }, line.toIntOrNull() ?: -1)
		}.toList().toTypedArray()
	}
}

/** What [GpuiHost.callApp] called is not registered, takes other arguments, or failed, as the message says. */
class AppCallException(message: String) : Exception(message)

/** There is no Activity that shows the app, or the one that [GpuiHost.withActivity] gave was destroyed. */
class NoActivityException : IllegalStateException("no Activity shows the app, or the one in use was destroyed")
