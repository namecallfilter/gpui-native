package io.github.namecallfilter.gpui.bench.macrobenchmark

import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class StartupBenchmark(private val app: App, private val screen: Screen, private val mode: StartupMode) {
	@get:Rule
	val rule = MacrobenchmarkRule()

	@Test
	fun start() = rule.measureRepeated(
		packageName = app.packageName,
		metrics = listOf(StartupTimingMetric()),
		compilationMode = Compilation,
		startupMode = mode,
		iterations = ITERATIONS,
		setupBlock = { pressHome() },
	) {
		start(screen)
	}

	companion object {
		@JvmStatic
		@Parameterized.Parameters(name = "{0}-{1}-{2}")
		fun parameters() = App.entries.flatMap { app ->
			listOf(Screen.Hello, Screen.News).flatMap { screen ->
				listOf(StartupMode.COLD, StartupMode.WARM).map { mode -> arrayOf(app, screen, mode) }
			}
		}
	}
}
