package io.github.namecallfilter.gpui

internal data class Masked(val text: String, val cursor: Int)

// Mask slots: '#' digit, 'A' letter, '*' alphanumeric; all other characters are literals.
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

private fun takes(place: Char) = place == '#' || place == 'A' || place == '*'

private fun fits(place: Char, char: Char) = when (place) {
	'#' -> char.isDigit()
	'A' -> char.isLetter()
	else -> char.isLetterOrDigit()
}
