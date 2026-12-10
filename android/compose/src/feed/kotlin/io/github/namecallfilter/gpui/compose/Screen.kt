package io.github.namecallfilter.gpui.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private const val START = 300

/** The `feed` example: a few hundred posts, newest first and every third one tall, under buttons that add and hide one. */
@Composable
internal fun Screen() {
	val posts = remember { (START - 1 downTo 0).toList().toMutableStateList() }
	var brought by remember { mutableIntStateOf(START) }
	val list = rememberLazyListState()
	val white = textStyle(Color.White)
	Column(Modifier.fillMaxSize().background(Dark).safeDrawingPadding()) {
		BasicText("${posts.size} posts", Modifier.padding(16.dp), white)
		Row(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
			Button("New") {
				// A keyed list keeps its first item in sight as one comes before it, where the example's feed stays at its top.
				if (!list.canScrollBackward) list.requestScrollToItem(0)
				posts.add(0, brought++)
			}
			Button("Hide") {
				val top = list.firstVisibleItemIndex
				if (top < posts.size) posts.removeAt(top)
			}
		}
		LazyColumn(Modifier.weight(1f).fillMaxWidth(), list) {
			items(posts, key = { it }) { number ->
				BasicText(
					"Post $number",
					Modifier.padding(horizontal = 16.dp, vertical = if (number % 3 == 0) 24.dp else 8.dp),
					white,
				)
			}
		}
	}
}
