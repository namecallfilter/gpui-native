//! Mentions of people in a message: an `@` and then a first name.

use std::ops::Range;

/// The ranges of `text` that mention one of `names`: an `@` that follows no letter or digit, and
/// then one of the names, in any case, that no letter or digit follows. The ranges are in order
/// and apart, as highlights take them.
#[must_use]
pub fn mentions(text: &str, names: &[&str]) -> Vec<Range<usize>> {
	text.match_indices('@')
		.filter(|&(at, _)| starts_word(text, at))
		.filter_map(|(at, _)| {
			let rest = &text[at + 1..];
			let name = names.iter().find(|name| {
				rest.get(..name.len())
					.is_some_and(|start| start.eq_ignore_ascii_case(name))
					&& !rest[name.len()..]
						.chars()
						.next()
						.is_some_and(char::is_alphanumeric)
			})?;
			Some(at..at + 1 + name.len())
		})
		.collect()
}

/// The mention that `text` ends in while it is being typed: where its `@` is, and the letters
/// typed after it so far.
#[must_use]
pub fn typing(text: &str) -> Option<(usize, &str)> {
	let at = text.rfind('@')?;
	let typed = &text[at + 1..];
	(starts_word(text, at) && typed.chars().all(char::is_alphabetic)).then_some((at, typed))
}

fn starts_word(text: &str, at: usize) -> bool {
	!text[..at]
		.chars()
		.next_back()
		.is_some_and(char::is_alphanumeric)
}

#[cfg(test)]
mod tests {
	use super::*;

	const NAMES: [&str; 2] = ["Maya", "Leo"];

	#[test]
	fn a_mention_is_an_at_and_a_name_in_any_case() {
		let text = "@maya and @Leo, can you bring the stove?";
		assert_eq!(mentions(text, &NAMES), [0..5, 10..14]);
	}

	#[test]
	fn an_at_inside_a_word_or_before_a_longer_word_mentions_no_one() {
		assert_eq!(mentions("maya@leo.com @Leonard @Sam", &NAMES), []);
	}

	#[test]
	fn a_mention_being_typed_is_the_letters_after_the_last_at() {
		assert_eq!(typing("Thanks @Pr"), Some((7, "Pr")));
		assert_eq!(typing("Thanks @"), Some((7, "")));
		assert_eq!(typing("Thanks @Priya "), None);
		assert_eq!(typing("priya@ex"), None);
	}
}
