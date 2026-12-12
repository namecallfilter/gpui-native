//! What the screens show, from the files in `benchmarks/content/assets`, which the Compose app reads
//! from its assets: the stories of the feed, the twelve articles five times over, and the messages
//! of the chat.

use std::sync::LazyLock;

use gpui::SharedUri;

/// The desk that a story belongs to.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Topic {
	Tech,
	Design,
	Science,
}

impl Topic {
	pub fn name(self) -> &'static str {
		match self {
			Self::Tech => "Tech",
			Self::Design => "Design",
			Self::Science => "Science",
		}
	}
}

#[derive(Debug)]
pub struct Story {
	pub slug: &'static str,
	pub topic: Topic,
	pub title: &'static str,
	/// The line under the title that says what the story is about.
	pub dek: &'static str,
	pub author: &'static str,
	pub published: &'static str,
	pub minutes: &'static str,
}

impl Story {
	/// The story's artwork, which both apps have in their assets.
	pub fn image(&self) -> SharedUri {
		SharedUri::from(format!("file:///android_asset/articles/{}.webp", self.slug))
	}

	/// The first letter of each of the first two words of the author's name.
	pub fn initials(&self) -> String {
		self.author
			.split_whitespace()
			.take(2)
			.filter_map(|word| word.chars().next())
			.collect()
	}
}

/// A line of the chat, sent by the user or by the person they talk to.
#[derive(Debug)]
pub struct Line {
	pub mine: bool,
	pub text: &'static str,
}

static STORIES: LazyLock<Vec<Story>> = LazyLock::new(|| {
	include_str!("../../content/assets/stories.tsv")
		.lines()
		.map(|line| {
			let fields: Vec<&str> = line.split('\t').collect();
			let [slug, topic, title, dek, author, published, minutes] = fields[..] else {
				panic!("a story has seven fields: {line}");
			};
			let topic = match topic {
				"Tech" => Topic::Tech,
				"Design" => Topic::Design,
				"Science" => Topic::Science,
				_ => panic!("{slug} is in a topic the feed has"),
			};
			Story {
				slug,
				topic,
				title,
				dek,
				author,
				published,
				minutes,
			}
		})
		.collect()
});

static LINES: LazyLock<Vec<Line>> = LazyLock::new(|| {
	include_str!("../../content/assets/messages.tsv")
		.lines()
		.map(|line| {
			let (author, text) = line
				.split_once('\t')
				.unwrap_or_else(|| panic!("a line has an author: {line}"));
			Line {
				mine: author == "me",
				text,
			}
		})
		.collect()
});

/// The stories of the feed, the newest first.
pub fn stories() -> &'static [Story] {
	&STORIES
}

/// The messages that the chat starts with, the oldest first.
pub fn lines() -> &'static [Line] {
	&LINES
}
