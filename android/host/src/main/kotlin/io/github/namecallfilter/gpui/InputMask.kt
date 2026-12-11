package io.github.namecallfilter.gpui

/** A text that a text input's mask formatted, with the cursor at [cursor] of it. */
internal data class Masked(val text: String, val cursor: Int)

/**
 * [text] formatted to [mask], with [cursor] of it where it is among the characters the user typed. Each `#` of the mask
 * takes a digit, each `A` a letter and each `*` either, and each other character is the mask's own.
 *
 * What the user typed is each character of [text] that fits the next place of the mask that takes one, skipping those of
 * the mask's own that [text] has where the mask has them. A character that fits no place left is dropped. The mask's own
 * characters are shown up to the last place that the user filled, and the cursor goes after the typed character before
 * it, or before the first if none is.
 */
internal fun masked(mask: String, text: CharSequence, cursor: Int): Masked {
	val typed = StringBuilder()
	var typedBeforeCursor = 0
	var at = 0
	for ((index, char) in text.withIndex()) {
		if (at < mask.length && !takes(mask[at]) && char == mask[at]) {
			at++
			continue
		}
		var place = at
		while (place < mask.length && !takes(mask[place])) place++
		if (place < mask.length && fits(mask[place], char)) {
			typed.append(char)
			if (index < cursor) typedBeforeCursor++
			at = place + 1
		}
	}
	val masked = StringBuilder()
	var shownCursor = 0
	var placed = 0
	for (char in mask) {
		if (placed == typed.length) break
		if (!takes(char)) {
			masked.append(char)
			continue
		}
		if (placed == 0 && typedBeforeCursor == 0) shownCursor = masked.length
		masked.append(typed[placed++])
		if (placed == typedBeforeCursor) shownCursor = masked.length
	}
	return Masked(masked.toString(), shownCursor)
}

/** Whether [place] of a mask takes a character the user types, where any other character is the mask's own. */
private fun takes(place: Char) = place == '#' || place == 'A' || place == '*'

private fun fits(place: Char, char: Char) = when (place) {
	'#' -> char.isDigit()
	'A' -> char.isLetter()
	else -> char.isLetterOrDigit()
}
