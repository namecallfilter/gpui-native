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
