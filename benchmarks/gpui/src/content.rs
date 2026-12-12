use std::sync::LazyLock;

use gpui::SharedUri;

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
	pub dek: &'static str,
	pub author: &'static str,
	pub published: &'static str,
	pub minutes: &'static str,
}

impl Story {
	pub fn image(&self) -> SharedUri {
		SharedUri::from(format!("file:///android_asset/articles/{}.webp", self.slug))
	}

	pub fn initials(&self) -> String {
		self.author
			.split_whitespace()
			.take(2)
			.filter_map(|word| word.chars().next())
			.collect()
	}
}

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

pub fn stories() -> &'static [Story] {
	&STORIES
}

pub fn lines() -> &'static [Line] {
	&LINES
}
