package io.github.namecallfilter.gpui.bench.macrobenchmark

import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** Flings each app's feed down and back up, from the top of a feed just started. */
@RunWith(Parameterized::class)
class ScrollBenchmark(private val app: App) {
	@get:Rule
	val rule = MacrobenchmarkRule()

	@Test
	fun flingFeed() = rule.measureRepeated(
		packageName = app.packageName,
		metrics = frameMetrics(app),
		compilationMode = Compilation,
		iterations = ITERATIONS,
		setupBlock = {
			// gpui keeps its app's state while its process lives, so each journey starts in a new one.
			killProcess()
			start(Screen.News)
		},
	) {
		flingFeed()
	}

	companion object {
		@JvmStatic
		@Parameterized.Parameters(name = "{0}")
		fun parameters() = App.entries.toList()
	}
}
