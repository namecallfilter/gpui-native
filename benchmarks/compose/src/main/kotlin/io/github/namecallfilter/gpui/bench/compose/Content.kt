package io.github.namecallfilter.gpui.bench.compose

import android.content.Context

/** A story of the feed, a line of `stories.tsv`. */
class Story(
	val slug: String,
	val topic: String,
	val title: String,
	/** The line under the title that says what the story is about. */
	val dek: String,
	val author: String,
	val published: String,
	val minutes: String,
) {
	/** The story's artwork, which both apps have in their assets. */
	val image get() = "file:///android_asset/articles/$slug.webp"

	/** The first letter of each of the first two words of the author's name. */
	val initials get() = author.split(' ').filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1) }
}

/** A message of the chat, a line of `messages.tsv`, sent by the user or by the person they talk to. */
class Line(val mine: Boolean, val text: String)

/**
 * What the screens show, from the files in `benchmarks/content/assets`, which `benchmarks/gpui` builds into its
 * library: the stories of the feed and the messages of the chat. Each is read once a process, as the Rust app parses each
 * once.
 */
object Content {
	@Volatile
	private var stories: List<Story>? = null

	@Volatile
	private var lines: List<Line>? = null

	/** The stories of the feed, the newest first. */
	fun stories(context: Context): List<Story> = stories ?: read(context, "stories.tsv") { fields ->
		val (slug, topic, title, dek, author, published, minutes) = fields
		Story(slug, topic, title, dek, author, published, minutes)
	}.also { stories = it }

	/** The messages that the chat starts with, the oldest first. */
	fun lines(context: Context): List<Line> = lines ?: read(context, "messages.tsv") { (author, text) ->
		Line(author == "me", text)
	}.also { lines = it }

	private fun <T> read(context: Context, file: String, parse: (List<String>) -> T): List<T> =
		context.assets.open(file).bufferedReader().useLines { lines -> lines.map { parse(it.split('\t')) }.toList() }

	private operator fun <T> List<T>.component6() = this[5]

	private operator fun <T> List<T>.component7() = this[6]
}
