package io.github.namecallfilter.gpui.bench.macrobenchmark

import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/**
 * In each app's chat, typing and sending messages, each of which the list adds and scrolls to, and dragging the sheet
 * of what to attach, which springs back open when let go.
 */
@RunWith(Parameterized::class)
class ChatBenchmark(private val app: App) {
	@get:Rule
	val rule = MacrobenchmarkRule()

	@OptIn(ExperimentalMetricApi::class)
	@Test
	fun typeAndSend() = rule.measureRepeated(
		packageName = app.packageName,
		metrics = frameMetrics(app) + InputToDrawMetric(app),
		compilationMode = Compilation,
		iterations = ITERATIONS,
		setupBlock = {
			// gpui keeps its app's state while its process lives, so each journey starts in a new one.
			killProcess()
			start(Screen.Chat)
			focusComposer()
		},
	) {
		Messages.forEach { typeAndSend(it) }
	}

	@Test
	fun dragSheet() = rule.measureRepeated(
		packageName = app.packageName,
		metrics = frameMetrics(app),
		compilationMode = Compilation,
		iterations = ITERATIONS,
		setupBlock = {
			killProcess()
			start(Screen.Chat)
			openSheet()
		},
	) {
		dragSheet(3)
	}

	companion object {
		@JvmStatic
		@Parameterized.Parameters(name = "{0}")
		fun parameters() = App.entries.toList()
	}
}
