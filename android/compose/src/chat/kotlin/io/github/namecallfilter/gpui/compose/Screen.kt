package io.github.namecallfilter.gpui.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val START = 10_000
private const val OLDER = 50
private const val EVERY_MILLIS = 20L

/**
 * The `chat` example: a log of ten thousand messages that starts at its last, every third one tall, under buttons that
 * bring older messages, send one, have one come every few milliseconds, start the log over and go back to the last.
 */
@Composable
internal fun Screen() {
	var count by remember { mutableIntStateOf(START) }
	var older by remember { mutableIntStateOf(0) }
	var streaming by remember { mutableStateOf(false) }
	val log = rememberLazyListState()
	val scope = rememberCoroutineScope()
	val readingOlder by remember { derivedStateOf { log.canScrollBackward } }
	// A keyed list keeps its first item in sight as one comes before it, where the example's log stays at its last message.
	val send: () -> Unit = {
		if (!log.canScrollBackward) log.requestScrollToItem(0)
		count++
	}
	LaunchedEffect(streaming) {
		while (streaming) {
			delay(EVERY_MILLIS)
			send()
		}
	}
	val white = textStyle(Color.White)
	Column(Modifier.fillMaxSize().background(Dark).safeDrawingPadding()) {
		BasicText("$count messages", Modifier.padding(16.dp), white)
		Row(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
			Button("Older") {
				count += OLDER
				older += OLDER
			}
			Button("Send", send)
			Button(if (streaming) "Stop" else "Stream") { streaming = !streaming }
			Button("Reset") {
				count = START
				older = 0
				streaming = false
				scope.launch { log.scrollToItem(0) }
			}
			if (readingOlder) Button("Latest") { scope.launch { log.scrollToItem(0) } }
		}
		// The list is reversed so that it starts at its last message, as the example's list aligned to its bottom does.
		LazyColumn(Modifier.weight(1f).fillMaxWidth(), log, reverseLayout = true) {
			items(count, key = { count - 1 - it - older }) { position ->
				val item = count - 1 - position
				val (name, number) = if (item >= older) "Message" to item - older else "Earlier message" to older - item
				BasicText(
					"$name $number",
					Modifier.padding(horizontal = 16.dp, vertical = if (number % 3 == 0) 24.dp else 8.dp),
					white,
				)
			}
		}
	}
}
