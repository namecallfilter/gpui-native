package io.github.namecallfilter.gpui.bench.compose

import androidx.activity.compose.ReportDrawn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Who the user talks to. */
private const val NAME = "Maya Lin"

/** The side of the avatar beside the other person's messages. */
private val AvatarSize = 32.dp

/** The radius of a bubble's corners, but where it meets the next of its group. */
private val Round = 20.dp

/** The radius of a bubble's corners where it meets the next of its group. */
private val Joined = 4.dp

/** The most lines the text grows to before it scrolls. */
private const val LINES = 5

/** What the sheet offers to attach, in rows of three. */
private val Attachments = listOf(
	"Camera" to Symbols.photoCamera,
	"Gallery" to Symbols.image,
	"File" to Symbols.description,
	"Location" to Symbols.locationOn,
	"Contact" to Symbols.person,
	"Event" to Symbols.event,
)

/** How many recent photos the sheet shows. */
private const val PHOTOS = 4

/**
 * The chat: a conversation in a list that starts at its latest message, in bubbles grouped by author with the other
 * person's avatar, a composer whose text is sent with a button, and a sheet of what to attach that the button beside
 * the text opens.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Chat(modifier: Modifier) {
	ReportDrawn()
	val context = LocalContext.current
	val messages = remember { mutableStateListOf(*Content.lines(context).toTypedArray()) }
	val list = rememberLazyListState()
	val text = rememberTextFieldState()
	val scope = rememberCoroutineScope()
	var attaching by rememberSaveable { mutableStateOf(false) }
	val send = {
		val sent = text.text.trim().toString()
		if (sent.isNotEmpty()) {
			text.clearText()
			messages.add(Line(true, sent))
			scope.launch { list.scrollToItem(0) }
		}
	}
	Scaffold(
		modifier,
		topBar = {
			TopAppBar(
				title = { Text(NAME) },
				subtitle = { Text("Active now") },
				navigationIcon = { StandardIconButton(Symbols.arrowBack, "Back") {} },
				actions = {
					StandardIconButton(Symbols.call, "Call") {}
					StandardIconButton(Symbols.moreVert, "More options") {}
				},
			)
		},
	) { padding ->
		Column(Modifier.padding(padding).consumeWindowInsets(padding).imePadding()) {
			BoxWithConstraints(Modifier.weight(1f).testTag("thread")) {
				val bubble = (maxWidth - 24.dp) * 0.78f
				// Laid out from the bottom, so the list starts at, and stays at, the latest message.
				LazyColumn(state = list, reverseLayout = true) {
					items(messages.size, key = { messages.lastIndex - it }) { reversed ->
						Bubble(messages, messages.lastIndex - reversed, bubble)
					}
				}
			}
			Composer(text, onAttach = { attaching = true }, onSend = send)
		}
	}
	if (attaching) {
		ModalBottomSheet(onDismissRequest = { attaching = false }) {
			Attachments()
		}
	}
}

@Composable
private fun Bubble(messages: List<Line>, index: Int, widest: Dp) {
	val scheme = MaterialTheme.colorScheme
	val message = messages[index]
	val mine = message.mine
	val first = messages.getOrNull(index - 1)?.mine != mine
	val last = messages.getOrNull(index + 1)?.mine != mine
	val radius = { round: Boolean -> if (round) Round else Joined }
	val shape = if (mine) {
		RoundedCornerShape(topStart = Round, topEnd = radius(first), bottomEnd = radius(last), bottomStart = Round)
	} else {
		RoundedCornerShape(topStart = radius(first), topEnd = Round, bottomEnd = Round, bottomStart = radius(last))
	}
	Row(
		Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = if (first) 16.dp else 2.dp),
		horizontalArrangement = Arrangement.spacedBy(8.dp, if (mine) Alignment.End else Alignment.Start),
		verticalAlignment = Alignment.Bottom,
	) {
		if (!mine) {
			if (last) Avatar(initials(), 1, AvatarSize) else Spacer(Modifier.width(AvatarSize))
		}
		Text(
			message.text,
			Modifier
				.widthIn(max = widest)
				.clip(shape)
				.background(if (mine) scheme.primary else scheme.surfaceContainerHigh)
				.padding(horizontal = 14.dp, vertical = 10.dp),
			color = if (mine) scheme.onPrimary else scheme.onSurface,
			style = MaterialTheme.typography.bodyLarge,
		)
	}
}

@Composable
private fun Composer(
	text: TextFieldState,
	onAttach: () -> Unit,
	onSend: () -> Unit,
) {
	val scheme = MaterialTheme.colorScheme
	val style = MaterialTheme.typography.bodyLarge
	Row(
		Modifier.background(scheme.surface).padding(horizontal = 4.dp, vertical = 8.dp),
		horizontalArrangement = Arrangement.spacedBy(4.dp),
		verticalAlignment = Alignment.Bottom,
	) {
		StandardIconButton(Symbols.add, "Attach", onAttach)
		Box(
			Modifier
				.weight(1f)
				.heightIn(min = 48.dp)
				.clip(RoundedCornerShape(24.dp))
				.background(scheme.surfaceContainerHigh)
				.padding(horizontal = 16.dp, vertical = 12.dp),
			contentAlignment = Alignment.CenterStart,
		) {
			BasicTextField(
				text,
				Modifier.fillMaxWidth().testTag("composer"),
				textStyle = style.copy(color = scheme.onSurface),
				cursorBrush = SolidColor(scheme.primary),
				lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = LINES),
				decorator = { field ->
					if (text.text.isEmpty()) Text("Message", style = style, color = scheme.onSurfaceVariant)
					field()
				},
			)
		}
		FilledIconButton(onSend, Modifier.labeled("Send"), enabled = text.text.isNotBlank()) {
			Icon(Symbols.send, null)
		}
	}
}

/** The sheet's tiles of what to attach and its row of recent photos. */
@Composable
private fun Attachments() {
	val scheme = MaterialTheme.colorScheme
	val typography = MaterialTheme.typography
	val context = LocalContext.current
	val photos = remember { Content.stories(context).take(PHOTOS) }
	Column(
		Tagged.testTag("attach-sheet").padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
		verticalArrangement = Arrangement.spacedBy(16.dp),
	) {
		Text("Share", style = typography.titleMedium, color = scheme.onSurface)
		Attachments.chunked(3).forEach { row ->
			Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
				row.forEach { (label, symbol) ->
					Column(
						Modifier.width(88.dp),
						horizontalAlignment = Alignment.CenterHorizontally,
						verticalArrangement = Arrangement.spacedBy(8.dp),
					) {
						Box(
							Modifier.size(56.dp).clip(CircleShape).background(scheme.secondaryContainer),
							contentAlignment = Alignment.Center,
						) {
							Icon(symbol, null, Modifier.size(24.dp), tint = scheme.onSecondaryContainer)
						}
						Text(label, style = typography.labelMedium, color = scheme.onSurface)
					}
				}
			}
		}
		Text("Recent photos", style = typography.titleSmall, color = scheme.onSurfaceVariant)
		Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
			photos.forEach { story ->
				Picture(story, Modifier.weight(1f).aspectRatio(1f).clip(MaterialTheme.shapes.medium))
			}
		}
	}
}

/** The other person's initials. */
private fun initials() = NAME.split(' ').joinToString("") { it.take(1) }
