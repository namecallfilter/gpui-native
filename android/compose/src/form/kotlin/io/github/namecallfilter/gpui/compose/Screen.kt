package io.github.namecallfilter.gpui.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private const val ROWS = 100
private const val ENTRIES = 30

/**
 * The `form` example: a hundred fields in the rows of a list, each under its label, beside a log of entries with a field
 * each that starts at its last, under a button that adds one. Both stay above the keyboard.
 */
@Composable
internal fun Screen() {
	val fields = remember { List(ROWS) { TextFieldState() } }
	val entries = remember { mutableStateListOf<TextFieldState>().apply { repeat(ENTRIES) { add(TextFieldState()) } } }
	Row(Modifier.fillMaxSize().background(Color.White).safeDrawingPadding()) {
		Column(Modifier.weight(1f)) {
			BasicText("Add", Modifier.clickable { entries.add(TextFieldState()) }.padding(8.dp), textStyle(Color.Black))
			// Reversed so that it starts at its last entry, as the example's list aligned to its bottom does.
			LazyColumn(Modifier.weight(1f), reverseLayout = true) {
				items(entries.size) { position ->
					val entry = entries.size - 1 - position
					Labelled("Entry $entry", entries[entry])
				}
			}
		}
		LazyColumn(Modifier.weight(1f)) {
			items(ROWS) { row -> Labelled("Field $row", fields[row]) }
		}
	}
}

/** A row of a list: [label] over the field of [state]. */
@Composable
private fun Labelled(label: String, state: TextFieldState) {
	val black = textStyle(Color.Black)
	Column(Modifier.padding(8.dp)) {
		BasicText(label, style = black)
		BasicTextField(state, Modifier.fillMaxWidth().background(Color(0xffdde4ee)).padding(8.dp), textStyle = black)
	}
}
