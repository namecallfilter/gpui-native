package io.github.namecallfilter.gpui.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The `hello` example: a greeting over a line of text. */
@Composable
internal fun Screen() {
	Column(Modifier.fillMaxSize().background(Dark).safeDrawingPadding().padding(16.dp)) {
		// GPUI's `text_xl` is 1.25 rem, on a line 1.75 rem tall.
		BasicText("Hello, Android!", Modifier.padding(bottom = 8.dp), textStyle(Color.White).copy(fontSize = 20.sp, lineHeight = 28.sp))
		BasicText(
			"Every node on this screen is an Android view, placed by a layout that runs on the main thread.",
			style = textStyle(Color.White),
		)
	}
}
