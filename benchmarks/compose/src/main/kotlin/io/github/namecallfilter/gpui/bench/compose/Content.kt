package io.github.namecallfilter.gpui.bench.compose

import android.content.Context

class Story(
	val slug: String,
	val topic: String,
	val title: String,
	val dek: String,
	val author: String,
	val published: String,
	val minutes: String,
) {
	val image get() = "file:///android_asset/articles/$slug.webp"

	val initials get() = author.split(' ').filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1) }
}

class Line(val mine: Boolean, val text: String)

// Reads benchmarks/content/assets once per process, matching the Rust app's LazyLock.
object Content {
	@Volatile
	private var stories: List<Story>? = null

	@Volatile
	private var lines: List<Line>? = null

	fun stories(context: Context): List<Story> = stories ?: read(context, "stories.tsv") { fields ->
		val (slug, topic, title, dek, author, published, minutes) = fields
		Story(slug, topic, title, dek, author, published, minutes)
	}.also { stories = it }

	fun lines(context: Context): List<Line> = lines ?: read(context, "messages.tsv") { (author, text) ->
		Line(author == "me", text)
	}.also { lines = it }

	private fun <T> read(context: Context, file: String, parse: (List<String>) -> T): List<T> =
		context.assets.open(file).bufferedReader().useLines { lines -> lines.map { parse(it.split('\t')) }.toList() }

	private operator fun <T> List<T>.component6() = this[5]

	private operator fun <T> List<T>.component7() = this[6]
}
