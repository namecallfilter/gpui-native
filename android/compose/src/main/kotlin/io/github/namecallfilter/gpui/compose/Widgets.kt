package io.github.namecallfilter.gpui.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val Dark = Color(0xff1e1f22)

/**
 * Text as GPUI draws it unless told otherwise: one rem, 16 dp, on a line 1.618 times as tall, which Compose would trim
 * above the first line and below the last.
 */
internal fun textStyle(color: Color) = TextStyle(
	color = color,
	fontSize = 16.sp,
	lineHeight = (16 * 1.618).sp,
	lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

/** The examples' button: [label] on blue, darker while it is pressed. */
@Composable
internal fun Button(label: String, onClick: () -> Unit) {
	val interactions = remember { MutableInteractionSource() }
	val pressed by interactions.collectIsPressedAsState()
	BasicText(
		label,
		Modifier
			.background(if (pressed) Color(0xff4752c4) else Color(0xff5865f2))
			.clickable(interactions, indication = null, onClick = onClick)
			.padding(12.dp),
		textStyle(Color.White),
	)
}
