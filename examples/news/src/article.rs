//! The stories the app shows, each a text file in `articles/` that is parsed once.
//!
//! A file starts with `key: value` lines, then a blank line, then its body: a line that starts with
//! `## ` is a heading, one that starts with `> ` is a pull quote whose attribution follows ` — `,
//! and any other line is a paragraph.

use std::sync::LazyLock;

use gpui::SharedUri;

/// How many words a reader gets through in a minute, for a story's reading time.
const WORDS_PER_MINUTE: usize = 200;

/// The desk of the paper that a story belongs to.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub enum Topic {
	Tech,
	Design,
	Science,
}

impl Topic {
	pub const ALL: [Self; 3] = [Self::Tech, Self::Design, Self::Science];

	pub fn name(self) -> &'static str {
		match self {
			Self::Tech => "Tech",
			Self::Design => "Design",
			Self::Science => "Science",
		}
	}

	/// What the desk covers, as the topics screen describes it.
	pub fn blurb(self) -> &'static str {
		match self {
			Self::Tech => "Chips, apps and the infrastructure that runs them.",
			Self::Design => "Type, color, objects and the interfaces we live in.",
			Self::Science => "Oceans, ice, the night sky and the creatures in between.",
		}
	}

	fn from_key(key: &str) -> Option<Self> {
		Self::ALL
			.into_iter()
			.find(|topic| topic.name().eq_ignore_ascii_case(key))
	}
}

/// A part of a story's body.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Block {
	Paragraph(&'static str),
	Heading(&'static str),
	Quote {
		text: &'static str,
		by: &'static str,
	},
}

#[derive(Debug)]
pub struct Article {
	pub slug: &'static str,
	pub topic: Topic,
	pub title: &'static str,
	/// The line under the title that says what the story is about.
	pub dek: &'static str,
	pub author: &'static str,
	pub published: &'static str,
	pub caption: &'static str,
	/// Whether the story is one of the editor's picks in the feed's carousel.
	pub featured: bool,
	/// Whether the story is held back until the user first pulls the feed to refresh it.
	pub fresh: bool,
	pub body: Vec<Block>,
	pub image: SharedUri,
	pub minutes: usize,
}

impl Article {
	/// Whether the story mentions `query`, which is lowercase, in its title, dek, author or topic.
	pub fn matches(&self, query: &str) -> bool {
		[self.title, self.dek, self.author, self.topic.name()]
			.iter()
			.any(|field| field.to_lowercase().contains(query))
	}

	/// The story's reading time as its badge shows it.
	pub fn reading_time(&self) -> String {
		format!("{} min read", self.minutes)
	}

	/// A link to the story, which a share sends.
	pub fn link(&self) -> String {
		format!("https://halftone.example/{}", self.slug)
	}

	fn parse(slug: &'static str, text: &'static str) -> Self {
		// Line by line, as Git may check the stories out with CRLF line endings.
		let mut lines = text.lines();
		let header: Vec<&str> = lines.by_ref().take_while(|line| !line.is_empty()).collect();
		let field = |key: &str| {
			header.iter().find_map(|line| {
				let (name, value) = line.split_once(": ")?;
				(name == key).then_some(value.trim())
			})
		};
		let required = |key: &str| field(key).unwrap_or_else(|| panic!("{slug} has a {key}"));
		let body: Vec<Block> = lines.filter_map(Block::parse).collect();
		let words: usize = body.iter().map(|block| block.words()).sum();
		Self {
			slug,
			topic: Topic::from_key(required("topic"))
				.unwrap_or_else(|| panic!("{slug} is in a topic the app has")),
			title: required("title"),
			dek: required("dek"),
			author: required("author"),
			published: required("published"),
			caption: required("caption"),
			featured: field("featured") == Some("yes"),
			fresh: field("fresh") == Some("yes"),
			body,
			image: SharedUri::from(format!("file:///android_asset/articles/{slug}.webp")),
			minutes: words.div_ceil(WORDS_PER_MINUTE).max(1),
		}
	}
}

impl Block {
	fn parse(line: &'static str) -> Option<Self> {
		let line = line.trim();
		if line.is_empty() {
			None
		} else if let Some(heading) = line.strip_prefix("## ") {
			Some(Self::Heading(heading))
		} else if let Some(quote) = line.strip_prefix("> ") {
			let (text, by) = quote.split_once(" — ").unwrap_or((quote, ""));
			Some(Self::Quote { text, by })
		} else {
			Some(Self::Paragraph(line))
		}
	}

	fn words(self) -> usize {
		match self {
			Self::Paragraph(text) | Self::Heading(text) | Self::Quote { text, .. } => {
				text.split_whitespace().count()
			}
		}
	}
}

macro_rules! stories {
	($($slug:literal),* $(,)?) => {
		[$(($slug, include_str!(concat!("../articles/", $slug, ".md")))),*]
	};
}

/// Every story, the newest first.
static ARTICLES: LazyLock<Vec<Article>> = LazyLock::new(|| {
	stories![
		"small-models",
		"bee-maps",
		"quiet-servers",
		"serif-revival",
		"kelp-forests",
		"offline-first",
		"city-colors",
		"backyard-astronomers",
		"chip-gardens",
		"glacier-sounds",
		"chair-history",
		"calm-interfaces",
	]
	.into_iter()
	.map(|(slug, text)| Article::parse(slug, text))
	.collect()
});

pub fn articles() -> &'static [Article] {
	&ARTICLES
}

/// The story whose slug is `slug`, if the app has one.
pub fn find(slug: &str) -> Option<&'static Article> {
	articles().iter().find(|article| article.slug == slug)
}

#[cfg(test)]
mod tests {
	use std::path::Path;

	use super::*;

	#[test]
	fn every_story_parses_with_an_attributed_quote_and_an_image_in_the_apk() {
		let assets = Path::new(env!("CARGO_MANIFEST_DIR")).join("app/src/main/assets/articles");
		for article in articles() {
			assert!(
				article
					.body
					.iter()
					.any(|block| matches!(block, Block::Quote { by, .. } if !by.is_empty())),
				"{} has an attributed pull quote",
				article.slug
			);
			let image = assets.join(format!("{}.webp", article.slug));
			assert!(image.is_file(), "{} is bundled", image.display());
		}
	}
}
