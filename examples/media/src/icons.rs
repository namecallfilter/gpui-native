//! The app's assets: the symbols of `gpui::material_symbols`, and the Material Symbols that the app
//! uses beyond those, which it bundles itself. They are Google's
//! [material-design-icons](https://github.com/google/material-design-icons), under the Apache
//! License 2.0, at the commit that `gpui::material_symbols` takes its own from.

use std::borrow::Cow;

use gpui::material_symbols::MaterialSymbols;
use gpui::{AssetSource, Result, SharedString};

pub(crate) const EXPLORE: &str = "icons/explore.svg";
pub(crate) const EXPLORE_FILLED: &str = "icons/explore_filled.svg";
pub(crate) const GRAPHIC_EQ: &str = "icons/graphic_eq.svg";
pub(crate) const LIBRARY_MUSIC: &str = "icons/library_music.svg";
pub(crate) const LIBRARY_MUSIC_FILLED: &str = "icons/library_music_filled.svg";
pub(crate) const PICTURE_IN_PICTURE: &str = "icons/picture_in_picture_alt.svg";
pub(crate) const PLAYLIST_ADD: &str = "icons/playlist_add.svg";
pub(crate) const PLAYLIST_ADD_CHECK: &str = "icons/playlist_add_check.svg";
pub(crate) const PODCASTS: &str = "icons/podcasts.svg";
pub(crate) const QUEUE_MUSIC: &str = "icons/queue_music.svg";
pub(crate) const QUEUE_MUSIC_FILLED: &str = "icons/queue_music_filled.svg";
pub(crate) const REPLAY: &str = "icons/replay.svg";
pub(crate) const SMART_DISPLAY: &str = "icons/smart_display.svg";

const DOCUMENTS: [(&str, &str); 13] = [
	(EXPLORE, include_str!("../assets/icons/explore.svg")),
	(
		EXPLORE_FILLED,
		include_str!("../assets/icons/explore_filled.svg"),
	),
	(GRAPHIC_EQ, include_str!("../assets/icons/graphic_eq.svg")),
	(
		LIBRARY_MUSIC,
		include_str!("../assets/icons/library_music.svg"),
	),
	(
		LIBRARY_MUSIC_FILLED,
		include_str!("../assets/icons/library_music_filled.svg"),
	),
	(
		PICTURE_IN_PICTURE,
		include_str!("../assets/icons/picture_in_picture_alt.svg"),
	),
	(
		PLAYLIST_ADD,
		include_str!("../assets/icons/playlist_add.svg"),
	),
	(
		PLAYLIST_ADD_CHECK,
		include_str!("../assets/icons/playlist_add_check.svg"),
	),
	(PODCASTS, include_str!("../assets/icons/podcasts.svg")),
	(QUEUE_MUSIC, include_str!("../assets/icons/queue_music.svg")),
	(
		QUEUE_MUSIC_FILLED,
		include_str!("../assets/icons/queue_music_filled.svg"),
	),
	(REPLAY, include_str!("../assets/icons/replay.svg")),
	(
		SMART_DISPLAY,
		include_str!("../assets/icons/smart_display.svg"),
	),
];

/// The app's [`AssetSource`].
#[derive(Debug, Clone, Copy, Default)]
pub struct Assets;

impl AssetSource for Assets {
	fn load(&self, path: &str) -> Result<Option<Cow<'static, [u8]>>> {
		let document = DOCUMENTS
			.iter()
			.find(|(bundled, _)| *bundled == path)
			.map(|(_, document)| *document)
			.or_else(|| MaterialSymbols::get(path));
		Ok(document.map(|document| Cow::Borrowed(document.as_bytes())))
	}

	fn list(&self, path: &str) -> Result<Vec<SharedString>> {
		let mut paths = MaterialSymbols.list(path)?;
		paths.extend(
			DOCUMENTS
				.iter()
				.filter(|(bundled, _)| bundled.starts_with(path))
				.map(|(bundled, _)| SharedString::from(*bundled)),
		);
		Ok(paths)
	}
}
