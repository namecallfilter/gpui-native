// Adapted from gpui 0.2.2, `src/platform.rs`.

#![expect(
	clippy::derivable_impls,
	clippy::doc_paragraphs_missing_punctuation,
	reason = "vendored from GPUI; kept close to upstream"
)]

mod keystroke;

pub use keystroke::*;
use serde::{Deserialize, Serialize};

/// The style of the cursor (pointer)
#[derive(Copy, Clone, Debug, PartialEq, Eq, Hash, Serialize, Deserialize)]
pub enum CursorStyle {
	/// The default cursor
	Arrow,

	/// A text input cursor
	/// corresponds to the CSS cursor value `text`
	IBeam,

	/// A crosshair cursor
	/// corresponds to the CSS cursor value `crosshair`
	Crosshair,

	/// A closed hand cursor
	/// corresponds to the CSS cursor value `grabbing`
	ClosedHand,

	/// An open hand cursor
	/// corresponds to the CSS cursor value `grab`
	OpenHand,

	/// A pointing hand cursor
	/// corresponds to the CSS cursor value `pointer`
	PointingHand,

	/// A resize left cursor
	/// corresponds to the CSS cursor value `w-resize`
	ResizeLeft,

	/// A resize right cursor
	/// corresponds to the CSS cursor value `e-resize`
	ResizeRight,

	/// A resize cursor to the left and right
	/// corresponds to the CSS cursor value `ew-resize`
	ResizeLeftRight,

	/// A resize up cursor
	/// corresponds to the CSS cursor value `n-resize`
	ResizeUp,

	/// A resize down cursor
	/// corresponds to the CSS cursor value `s-resize`
	ResizeDown,

	/// A resize cursor directing up and down
	/// corresponds to the CSS cursor value `ns-resize`
	ResizeUpDown,

	/// A resize cursor directing up-left and down-right
	/// corresponds to the CSS cursor value `nesw-resize`
	ResizeUpLeftDownRight,

	/// A resize cursor directing up-right and down-left
	/// corresponds to the CSS cursor value `nwse-resize`
	ResizeUpRightDownLeft,

	/// A cursor indicating that the item/column can be resized horizontally.
	/// corresponds to the CSS cursor value `col-resize`
	ResizeColumn,

	/// A cursor indicating that the item/row can be resized vertically.
	/// corresponds to the CSS cursor value `row-resize`
	ResizeRow,

	/// A text input cursor for vertical layout
	/// corresponds to the CSS cursor value `vertical-text`
	IBeamCursorForVerticalLayout,

	/// A cursor indicating that the operation is not allowed
	/// corresponds to the CSS cursor value `not-allowed`
	OperationNotAllowed,

	/// A cursor indicating that the operation will result in a link
	/// corresponds to the CSS cursor value `alias`
	DragLink,

	/// A cursor indicating that the operation will result in a copy
	/// corresponds to the CSS cursor value `copy`
	DragCopy,

	/// A cursor indicating that the operation will result in a context menu
	/// corresponds to the CSS cursor value `context-menu`
	ContextualMenu,

	/// Hide the cursor
	None,
}

impl Default for CursorStyle {
	fn default() -> Self {
		Self::Arrow
	}
}

/// A clipboard item that should be copied to the clipboard
#[derive(Clone, Debug, Eq, PartialEq)]
pub struct ClipboardItem {
	entries: Vec<ClipboardEntry>,
}

/// What a [`ClipboardItem`] holds.
#[derive(Clone, Debug, Eq, PartialEq)]
#[non_exhaustive]
pub enum ClipboardEntry {
	/// A string entry
	String(ClipboardString),
}

impl ClipboardItem {
	/// Create a new `ClipboardItem::String` with no associated metadata
	#[must_use]
	pub fn new_string(text: String) -> Self {
		Self {
			entries: vec![ClipboardEntry::String(ClipboardString::new(text))],
		}
	}

	/// Create a new `ClipboardItem::String` with the given text and associated metadata
	#[must_use]
	pub fn new_string_with_metadata(text: String, metadata: String) -> Self {
		Self {
			entries: vec![ClipboardEntry::String(ClipboardString {
				text,
				metadata: Some(metadata),
			})],
		}
	}

	/// Create a new `ClipboardItem::String` with the given text and associated metadata
	///
	/// # Panics
	///
	/// Panics if the metadata has no JSON.
	pub fn new_string_with_json_metadata<T: Serialize>(text: String, metadata: T) -> Self {
		Self {
			entries: vec![ClipboardEntry::String(
				ClipboardString::new(text).with_json_metadata(metadata),
			)],
		}
	}

	/// Concatenates together all the [`ClipboardString`] entries in the item.
	/// Returns None if there were no [`ClipboardString`] entries.
	#[must_use]
	pub fn text(&self) -> Option<String> {
		let mut answer = String::new();
		let mut any_entries = false;

		for entry in &self.entries {
			let ClipboardEntry::String(ClipboardString { text, metadata: _ }) = entry;
			answer.push_str(text);
			any_entries = true;
		}

		if any_entries { Some(answer) } else { None }
	}

	/// If this item is one `ClipboardEntry::String`, returns its metadata.
	#[must_use]
	pub fn metadata(&self) -> Option<&String> {
		match self.entries() {
			[ClipboardEntry::String(clipboard_string)] => clipboard_string.metadata.as_ref(),
			_ => None,
		}
	}

	/// Get the item's entries
	#[must_use]
	pub fn entries(&self) -> &[ClipboardEntry] {
		&self.entries
	}

	/// Get owned versions of the item's entries
	pub fn into_entries(self) -> impl Iterator<Item = ClipboardEntry> {
		self.entries.into_iter()
	}
}

impl From<ClipboardString> for ClipboardEntry {
	fn from(value: ClipboardString) -> Self {
		Self::String(value)
	}
}

impl From<String> for ClipboardEntry {
	fn from(value: String) -> Self {
		Self::from(ClipboardString::from(value))
	}
}

impl From<ClipboardEntry> for ClipboardItem {
	fn from(value: ClipboardEntry) -> Self {
		Self {
			entries: vec![value],
		}
	}
}

impl From<String> for ClipboardItem {
	fn from(value: String) -> Self {
		Self::from(ClipboardEntry::from(value))
	}
}

/// A clipboard item that should be copied to the clipboard
#[derive(Clone, Debug, Eq, PartialEq)]
pub struct ClipboardString {
	text: String,
	metadata: Option<String>,
}

impl ClipboardString {
	/// Create a new clipboard string with the given text
	#[must_use]
	pub fn new(text: String) -> Self {
		Self {
			text,
			metadata: None,
		}
	}

	/// Return a new clipboard item with the metadata replaced by the given metadata,
	/// after serializing it as JSON.
	///
	/// # Panics
	///
	/// Panics if the metadata has no JSON.
	#[must_use]
	pub fn with_json_metadata<T: Serialize>(mut self, metadata: T) -> Self {
		self.metadata =
			Some(serde_json::to_string(&metadata).expect("the caller's metadata has JSON"));
		self
	}

	/// Get the text of the clipboard string
	#[must_use]
	pub fn text(&self) -> &String {
		&self.text
	}

	/// Get the owned text of the clipboard string
	#[must_use]
	pub fn into_text(self) -> String {
		self.text
	}

	/// Get the metadata of the clipboard string, formatted as JSON
	#[must_use]
	pub fn metadata_json<T>(&self) -> Option<T>
	where
		T: for<'a> Deserialize<'a>,
	{
		self.metadata
			.as_ref()
			.and_then(|m| serde_json::from_str(m).ok())
	}
}

impl From<String> for ClipboardString {
	fn from(value: String) -> Self {
		Self {
			text: value,
			metadata: None,
		}
	}
}
