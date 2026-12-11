//! The shows and episodes that the app offers. The shows are made up, and their covers are art
//! made for the example. Every episode streams [`SAMPLE`], a clip bundled with the app, so that
//! the app plays offline on any device, while the lengths that the lists show are the episodes'
//! own.

use std::time::Duration;

use gpui::SharedUri;

/// The media that every episode plays: an Android asset of the app, a minute of a lo-fi loop under
/// a moving equalizer.
pub const SAMPLE: &str = "asset:///media/sample.mp4";

/// How wide the sample's picture is for its height.
pub const VIDEO_RATIO: f32 = 16. / 9.;

/// Whether a show is listened to or watched.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Format {
	Audio,
	Video,
}

/// A show, which has episodes.
#[derive(Debug)]
pub struct Show {
	pub title: &'static str,
	pub author: &'static str,
	pub description: &'static str,
	/// The cover, as the path of the app's Android asset.
	cover: &'static str,
	/// The color that the cover is mostly in, which tints the now playing sheet.
	pub accent: u32,
	pub format: Format,
}

impl Show {
	/// The show's cover, for an `img`.
	#[must_use]
	pub fn cover(&self) -> SharedUri {
		SharedUri::from(self.cover)
	}
}

/// An episode of a show.
#[derive(Debug)]
pub struct Episode {
	pub show: ShowId,
	pub title: &'static str,
	/// The day it came out, as the lists show it.
	pub published: &'static str,
	/// How long it is in the show's feed.
	pub length: Duration,
}

/// A show of the catalog, by its place in it.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub struct ShowId(usize);

impl ShowId {
	/// Each show, in the order that the app lists them.
	pub fn all() -> impl Iterator<Item = Self> {
		(0..SHOWS.len()).map(Self)
	}

	#[must_use]
	pub fn show(self) -> &'static Show {
		&SHOWS[self.0]
	}

	/// The show's episodes, newest first.
	pub fn episodes(self) -> impl Iterator<Item = EpisodeId> {
		EpisodeId::all().filter(move |episode| episode.episode().show == self)
	}

	/// Where the show is in the catalog, which tells its elements apart.
	#[must_use]
	pub fn index(self) -> usize {
		self.0
	}
}

/// An episode of the catalog, by its place in it.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, PartialOrd, Ord)]
pub struct EpisodeId(usize);

impl EpisodeId {
	/// Each episode, newest first.
	pub fn all() -> impl Iterator<Item = Self> {
		(0..EPISODES.len()).map(Self)
	}

	#[must_use]
	pub fn episode(self) -> &'static Episode {
		&EPISODES[self.0]
	}

	#[must_use]
	pub fn show(self) -> &'static Show {
		self.episode().show.show()
	}

	/// Where the episode is in the catalog, which tells its elements apart and tags its rows for
	/// tests.
	#[must_use]
	pub fn index(self) -> usize {
		self.0
	}
}

/// The episode that is on as the app starts, paused.
pub const ON_START: EpisodeId = EpisodeId(1);

/// The episodes in the queue as the app starts.
pub const QUEUED_ON_START: [EpisodeId; 3] = [EpisodeId(4), EpisodeId(2), EpisodeId(8)];

/// The length of an episode as the lists show it: "48 min", or "1 hr 4 min".
#[must_use]
pub fn length_label(length: Duration) -> String {
	let minutes = length.as_secs().div_ceil(60);
	match (minutes / 60, minutes % 60) {
		(0, minutes) => format!("{minutes} min"),
		(hours, 0) => format!("{hours} hr"),
		(hours, minutes) => format!("{hours} hr {minutes} min"),
	}
}

const fn minutes(minutes: u64) -> Duration {
	Duration::from_secs(minutes * 60)
}

const QUIET_COMPILER: ShowId = ShowId(0);
const TIDEPOOL_HOURS: ShowId = ShowId(1);
const MIDNIGHT_CARTOGRAPHY: ShowId = ShowId(2);
const SECOND_BREAKFAST: ShowId = ShowId(3);
const STUDIO_SESSIONS: ShowId = ShowId(4);
const PIXEL_WORKSHOP: ShowId = ShowId(5);

static SHOWS: [Show; 6] = [
	Show {
		title: "The Quiet Compiler",
		author: "Ada Okafor & Lin Hale",
		description: "Unhurried conversations about software craft, the tools we build with, and \
		              the people who make them.",
		cover: "file:///android_asset/covers/quiet-compiler.webp",
		accent: 0x4b_3bc4,
		format: Format::Audio,
	},
	Show {
		title: "Tidepool Hours",
		author: "Marisol Vega",
		description: "A marine biologist explores the small worlds that the tide leaves behind, \
		              one rock pool at a time.",
		cover: "file:///android_asset/covers/tidepool-hours.webp",
		accent: 0x0e_7c86,
		format: Format::Audio,
	},
	Show {
		title: "Midnight Cartography",
		author: "Theo Lindqvist",
		description: "Stories of the maps, routes and borders that shaped how we see the world, \
		              told after dark.",
		cover: "file:///android_asset/covers/midnight-cartography.webp",
		accent: 0x3a_1c71,
		format: Format::Audio,
	},
	Show {
		title: "Second Breakfast Economics",
		author: "Priya Raman",
		description: "The economics of everyday things, from coffee to rent, in twenty minutes or \
		              less.",
		cover: "file:///android_asset/covers/second-breakfast.webp",
		accent: 0xff_7a45,
		format: Format::Audio,
	},
	Show {
		title: "Studio Sessions",
		author: "Northlight Collective",
		description: "Live sets filmed in one take at a converted boathouse, with the band \
		              talking through each song.",
		cover: "file:///android_asset/covers/studio-sessions.webp",
		accent: 0xa3_123f,
		format: Format::Video,
	},
	Show {
		title: "Pixel Workshop",
		author: "June Park",
		description: "Short video lessons on motion, color and layout for people who design \
		              interfaces.",
		cover: "file:///android_asset/covers/pixel-workshop.webp",
		accent: 0x1d_8a5b,
		format: Format::Video,
	},
];

static EPISODES: [Episode; 14] = [
	Episode {
		show: MIDNIGHT_CARTOGRAPHY,
		title: "The island that never was",
		published: "Dec 10",
		length: minutes(54),
	},
	Episode {
		show: QUIET_COMPILER,
		title: "Compilers that explain themselves",
		published: "Dec 9",
		length: minutes(48),
	},
	Episode {
		show: TIDEPOOL_HOURS,
		title: "What the anemone knows",
		published: "Dec 8",
		length: minutes(32),
	},
	Episode {
		show: SECOND_BREAKFAST,
		title: "Why coffee costs what it costs",
		published: "Dec 7",
		length: minutes(22),
	},
	Episode {
		show: STUDIO_SESSIONS,
		title: "Harbor Lights, live in one take",
		published: "Dec 6",
		length: minutes(12),
	},
	Episode {
		show: PIXEL_WORKSHOP,
		title: "Springs, not curves",
		published: "Dec 5",
		length: minutes(8),
	},
	Episode {
		show: QUIET_COMPILER,
		title: "Tabs, spaces and other treaties",
		published: "Dec 2",
		length: minutes(41),
	},
	Episode {
		show: TIDEPOOL_HOURS,
		title: "Night tide with a headlamp",
		published: "Nov 30",
		length: minutes(45),
	},
	Episode {
		show: SECOND_BREAKFAST,
		title: "The price of a spare room",
		published: "Nov 30",
		length: minutes(24),
	},
	Episode {
		show: MIDNIGHT_CARTOGRAPHY,
		title: "Drawing the Gulf Stream",
		published: "Nov 28",
		length: minutes(64),
	},
	Episode {
		show: PIXEL_WORKSHOP,
		title: "Color that survives dark mode",
		published: "Nov 27",
		length: minutes(11),
	},
	Episode {
		show: QUIET_COMPILER,
		title: "Debugging by walking",
		published: "Nov 25",
		length: minutes(37),
	},
	Episode {
		show: SECOND_BREAKFAST,
		title: "Tipping, explained",
		published: "Nov 23",
		length: minutes(19),
	},
	Episode {
		show: STUDIO_SESSIONS,
		title: "Slow Current, an acoustic set",
		published: "Nov 22",
		length: minutes(9),
	},
];

#[cfg(test)]
mod tests {
	use super::*;

	#[test]
	fn lengths_read_in_hours_and_minutes() {
		assert_eq!(length_label(minutes(48)), "48 min");
		assert_eq!(length_label(minutes(60)), "1 hr");
		assert_eq!(length_label(minutes(64)), "1 hr 4 min");
		assert_eq!(length_label(Duration::from_secs(90)), "2 min");
	}
}
