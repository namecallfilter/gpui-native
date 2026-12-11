use gpui_native_wire as wire;

use crate::element::seal::Sealed;
use crate::{App, Pixels, Window};

/// What this engine adds to [`list`](crate::list) and [`uniform_list`](crate::uniform_list): which
/// way the list lays its items out, in how many lanes, how long a blank is that the list shows for
/// an item whose views have yet to come, and whether the user can pull it to refresh it.
pub trait ListElement: Sealed {
	/// Have the list show a blank `height` tall, or `height` wide if the list is
	/// [horizontal](Self::horizontal), for each item whose views have yet to come, until it has
	/// laid out an item with its views. From then on a blank is as long as the items the list
	/// shows are on average. The default is 48 dp.
	///
	/// # Panics
	///
	/// Panics if `height` is not more than zero: a list of blanks of no height would have every
	/// item in sight at once.
	#[must_use]
	fn row_height_estimate(self, height: Pixels) -> Self;

	/// Have the list lay its items out side by side and scroll sideways, from the side that a line
	/// of text starts at in the user's locale: the first item is at the right in a right-to-left
	/// locale. Each item is laid out in the height of the list, which its style can take with
	/// `h_full`, and is as wide as its content unless its style gives it a width.
	#[must_use]
	fn horizontal(self) -> Self;

	/// Have the list lay its items out in `lanes` columns, or rows if it is
	/// [horizontal](Self::horizontal), which share its width, or its height, evenly. The items
	/// fill a line of the lanes at a time, in order, each at the start of its lane, and each line
	/// is as tall, or as wide, as its tallest item, unless the list is
	/// [staggered](Self::staggered). The default is one lane.
	///
	/// # Panics
	///
	/// Panics if `lanes` is zero. When the list is rendered, panics if it has more than one lane
	/// and its [`ListState`](crate::ListState) aligns it to its bottom: Android lays the lines of
	/// lanes out only from the start.
	#[must_use]
	fn lanes(self, lanes: u16) -> Self;

	/// Have the list put each item in the lane that ends nearest its start, right after the last
	/// item in that lane, rather than fill a line of its [lanes](Self::lanes) at a time: the lanes
	/// are not lined up, and an item takes only its own length along its lane. Android may move
	/// items to other lanes when one before them changes its length, or when the list is scrolled
	/// back to its start and its lanes do not start in line there. A list in one lane is the same
	/// either way.
	#[must_use]
	fn staggered(self) -> Self;

	/// Let the user pull the list down from its top to refresh it. When the user lets go of a pull
	/// far enough down, the list shows at its top that it refreshes, and `listener` is called. It
	/// shows that until the app has handled the call, and then for as long as the list is
	/// [refreshing](Self::refreshing). A list that shows it is not pulled again.
	///
	/// # Panics
	///
	/// When the list is rendered, panics if it is [horizontal](Self::horizontal): the host pulls
	/// only a vertical list to refresh it.
	#[must_use]
	fn on_refresh(self, listener: impl Fn(&RefreshEvent, &mut Window, &mut App) + 'static) -> Self;

	/// Have the list show at its top that it refreshes while `refreshing`, as it does from a pull
	/// to [refresh](Self::on_refresh) it until the app has handled the pull. The default is
	/// false.
	///
	/// # Panics
	///
	/// When the list is rendered, panics if it is refreshing and [horizontal](Self::horizontal).
	#[must_use]
	fn refreshing(self, refreshing: bool) -> Self;
}

/// What an [`on_refresh`](ListElement::on_refresh) listener is told of a pull that refreshes a
/// list.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct RefreshEvent;

/// How a list lays its items out and whether it shows that it refreshes, as its [`ListElement`]
/// methods set it.
#[derive(Debug, Clone, Copy)]
pub(crate) struct ListLayout {
	/// The length along the list of a blank item until the list has laid out an item, if not
	/// the default.
	pub(crate) row_height_estimate: Option<Pixels>,
	pub(crate) axis: wire::Axis,
	pub(crate) lanes: u16,
	pub(crate) staggered: bool,
	pub(crate) refreshing: bool,
}

impl ListLayout {
	/// See [`ListElement::row_height_estimate`].
	pub(crate) fn estimate(&mut self, height: Pixels) {
		assert!(
			height > Pixels::ZERO,
			"a row height estimate is more than zero"
		);
		self.row_height_estimate = Some(height);
	}

	/// See [`ListElement::lanes`].
	pub(crate) fn lanes(&mut self, lanes: u16) {
		assert!(lanes > 0, "a list has at least one lane");
		self.lanes = lanes;
	}
}

impl Default for ListLayout {
	fn default() -> Self {
		Self {
			row_height_estimate: None,
			axis: wire::Axis::Vertical,
			lanes: 1,
			staggered: false,
			refreshing: false,
		}
	}
}
