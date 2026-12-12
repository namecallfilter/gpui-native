package io.github.namecallfilter.gpui.bench.macrobenchmark

import androidx.benchmark.macro.junit4.BaselineProfileRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/**
 * Records each app's baseline profile over every journey that the benchmarks measure. It runs against the apps'
 * `nonMinified` builds, whose code keeps its names; R8 rewrites the profile for the minified build. See README.md.
 */
@RunWith(Parameterized::class)
class BaselineProfileGenerator(private val app: App) {
	@get:Rule
	val rule = BaselineProfileRule()

	@Test
	fun generate() = rule.collect(app.packageName) {
		pressHome()
		start(Screen.Hello)
		killProcess()
		start(Screen.News)
		flingFeed()
		killProcess()
		start(Screen.Chat)
		focusComposer()
		typeAndSend(Messages.first())
		openSheet()
		dragSheet(1)
	}

	companion object {
		@JvmStatic
		@Parameterized.Parameters(name = "{0}")
		fun parameters() = App.entries.toList()
	}
}
