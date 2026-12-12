package io.github.namecallfilter.gpui.bench.macrobenchmark

import android.content.Intent
import android.net.Uri
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector

/**
 * The two apps that draw the same screens: `benchmarks/gpui` in gpui-native and `benchmarks/compose` in Jetpack
 * Compose. [sections] are the trace sections of each one's own work in a frame. [applies] are those, in order, through
 * which what an input changes reaches the app's views: in Compose the recomposition of what read it, and in gpui the
 * render on the app thread and the apply of its batch on the main thread.
 */
enum class App(val packageName: String, val sections: List<String>, val applies: List<String>) {
	Gpui(
		"io.github.namecallfilter.gpui.bench.gpui",
		sections = listOf("gpui:render", "gpui:apply"),
		applies = listOf("gpui:render", "gpui:apply"),
	),
	Compose(
		"io.github.namecallfilter.gpui.bench.compose",
		sections = listOf("Recomposer:recompose"),
		applies = listOf("Recomposer:recompose"),
	),
}

/** A screen of both apps, which a link opens, and what it shows once it is fully drawn. */
enum class Screen(private val link: String?, val drawn: BySelector) {
	/** The greeting, which the launcher opens. */
	Hello(null, By.res("count")),

	/** The news feed, drawn once its stories have loaded. */
	News("bench://news", By.desc("Save for later")),

	Chat("bench://chat", By.res("thread")),
	;

	/** The intent that opens the screen in the app [packageName], or null for the launcher's. */
	fun intent(packageName: String): Intent? =
		link?.let { Intent(Intent.ACTION_VIEW, Uri.parse(it)).setPackage(packageName) }
}
