package io.github.namecallfilter.gpui.bench.compose

import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The tabs, of every story and of each topic's. */
private val Tabs = listOf("Top Stories" to null, "Tech" to "Tech", "Design" to "Design", "Science" to "Science")

private val Chips = listOf("Latest", "Popular", "Saved")

/** Every how many stories of a tab one is a card with its artwork across the feed. */
private const val CARD_EVERY = 8

/** The side of a story row's artwork. */
private val Thumbnail = 96.dp

/** The width of a card's artwork over its height. */
private const val ASPECT = 1.6f

/** A story at its place in the feed, by which the feed keeps whether it is saved. */
private class Entry(val index: Int, val story: Story)

/**
 * The news feed: a masthead, tabs of topics, filter chips and a long list of stories, each with its artwork, an
 * overline, a serif headline, a byline with an avatar, a reading-time badge and a bookmark, over a navigation bar. Every
 * few stories one is a card with its artwork across the feed. The stories load off the main thread, as from a network,
 * and the list is empty until they have, when the Activity reports itself fully drawn.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun News(modifier: Modifier) {
	val context = LocalContext.current
	val stories by produceState<List<Story>?>(null) {
		value = withContext(Dispatchers.Default) { Content.stories(context) }
	}
	ReportDrawnWhen { stories != null }
	var tab by rememberSaveable { mutableIntStateOf(0) }
	val chips = remember { mutableStateListOf(true, false, false) }
	val saved = remember(stories) { mutableStateListOf(*Array(stories?.size ?: 0) { false }) }
	val listed = remember(stories, tab) {
		val topic = Tabs[tab].second
		stories.orEmpty().mapIndexed(::Entry).filter { topic == null || it.story.topic == topic }
	}
	val scheme = MaterialTheme.colorScheme
	Scaffold(
		modifier,
		bottomBar = {
			ShortNavigationBar {
				ShortNavigationBarItem(true, {}, { Icon(Symbols.home, null) }, { Text("For you") })
				ShortNavigationBarItem(false, {}, { Icon(Symbols.label, null) }, { Text("Topics") })
				ShortNavigationBarItem(false, {}, { Icon(Symbols.bookmark, null) }, { Text("Saved") })
			}
		},
	) { padding ->
		Column(Modifier.padding(padding).consumeWindowInsets(padding)) {
			Row(Modifier.height(64.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
				Text(
					"Halftone",
					Modifier.weight(1f),
					style = MaterialTheme.typography.headlineSmall,
					fontFamily = FontFamily.Serif,
					fontWeight = FontWeight.Bold,
					color = scheme.onSurface,
				)
				StandardIconButton(Symbols.search, "Search") {}
				StandardIconButton(Symbols.moreVert, "More options") {}
			}
			PrimaryTabRow(selectedTabIndex = tab) {
				Tabs.forEachIndexed { at, (name, _) ->
					Tab(selected = tab == at, onClick = { tab = at }, text = { Text(name) })
				}
			}
			LazyColumn(Modifier.weight(1f).testTag("feed")) {
				if (stories != null) {
					item(key = "chips") {
						Row(
							Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
							horizontalArrangement = Arrangement.spacedBy(8.dp),
							verticalAlignment = Alignment.CenterVertically,
						) {
							Chips.forEachIndexed { at, label ->
								FilterChip(
									selected = chips[at],
									onClick = { chips[at] = !chips[at] },
									label = { Text(label) },
									leadingIcon = if (chips[at]) {
										{ Icon(Symbols.check, null, Modifier.size(FilterChipDefaults.IconSize)) }
									} else {
										null
									},
								)
							}
							Text(
								"${listed.size} stories",
								Modifier.weight(1f),
								style = MaterialTheme.typography.labelMedium,
								color = scheme.onSurfaceVariant,
								textAlign = TextAlign.End,
							)
						}
					}
					itemsIndexed(
						listed,
						key = { _, entry -> entry.index },
						contentType = { at, _ -> at % CARD_EVERY == 0 },
					) { at, entry ->
						val byline = @Composable {
							Byline(entry, saved[entry.index]) { saved[entry.index] = !saved[entry.index] }
						}
						if (at % CARD_EVERY == 0) StoryCard(entry, byline) else StoryRow(entry, byline)
					}
				}
			}
		}
	}
}

/** A story as a row: its overline, headline and byline beside its artwork. */
@Composable
private fun StoryRow(entry: Entry, byline: @Composable () -> Unit) {
	Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
		Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
			Overline(entry)
			Text(
				entry.story.title,
				style = MaterialTheme.typography.titleMedium,
				fontFamily = FontFamily.Serif,
				fontWeight = FontWeight.SemiBold,
				color = MaterialTheme.colorScheme.onSurface,
				maxLines = 3,
				overflow = TextOverflow.Ellipsis,
			)
			byline()
		}
		Picture(entry.story, Modifier.size(Thumbnail).clip(MaterialTheme.shapes.medium))
	}
}

/** A story as a card: its artwork across the feed over its overline, headline, dek and byline. */
@Composable
private fun StoryCard(entry: Entry, byline: @Composable () -> Unit) {
	Column(
		Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
		verticalArrangement = Arrangement.spacedBy(10.dp),
	) {
		Picture(entry.story, Modifier.fillMaxWidth().aspectRatio(ASPECT).clip(MaterialTheme.shapes.large))
		Overline(entry)
		Text(
			entry.story.title,
			style = MaterialTheme.typography.headlineSmall,
			fontFamily = FontFamily.Serif,
			fontWeight = FontWeight.SemiBold,
			color = MaterialTheme.colorScheme.onSurface,
		)
		Text(
			entry.story.dek,
			style = MaterialTheme.typography.bodyMedium,
			color = MaterialTheme.colorScheme.onSurfaceVariant,
			maxLines = 2,
			overflow = TextOverflow.Ellipsis,
		)
		byline()
	}
}

/** The author's avatar and name, the reading-time badge, and the bookmark. */
@Composable
private fun Byline(entry: Entry, saved: Boolean, toggle: () -> Unit) {
	val scheme = MaterialTheme.colorScheme
	val typography = MaterialTheme.typography
	Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
		Avatar(entry.story.initials, entry.index, 24.dp)
		Text(
			entry.story.author,
			Modifier.weight(1f),
			style = typography.labelMedium,
			color = scheme.onSurfaceVariant,
			maxLines = 1,
			overflow = TextOverflow.Ellipsis,
		)
		Row(
			Modifier.clip(CircleShape).background(scheme.secondaryContainer).padding(horizontal = 8.dp, vertical = 2.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(4.dp),
		) {
			Icon(Symbols.schedule, null, Modifier.size(14.dp), tint = scheme.onSecondaryContainer)
			Text("${entry.story.minutes} min", style = typography.labelSmall, color = scheme.onSecondaryContainer)
		}
		if (saved) {
			StandardIconButton(Symbols.bookmarkFilled, "Remove from saved", toggle)
		} else {
			StandardIconButton(Symbols.bookmark, "Save for later", toggle)
		}
	}
}

/** The topic and date over a headline, after a dot while the story is unread: every third. */
@Composable
private fun Overline(entry: Entry) {
	val scheme = MaterialTheme.colorScheme
	Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
		if (entry.index % 3 == 0) {
			Spacer(Modifier.size(6.dp).clip(CircleShape).background(scheme.primary))
		}
		val style = MaterialTheme.typography.labelMedium
		Text(entry.story.topic.uppercase(), style = style, color = scheme.primary, fontWeight = FontWeight.Bold)
		Text("· ${entry.story.published}", style = style, color = scheme.onSurfaceVariant)
	}
}
