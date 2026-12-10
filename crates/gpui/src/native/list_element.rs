use crate::Pixels;
use crate::element::seal::Sealed;

/// What this engine adds to [`list`](crate::list) and [`uniform_list`](crate::uniform_list): how
/// tall a blank is that the list shows for an item whose views have yet to come.
pub trait ListElement: Sealed {
	/// Have the list show a blank `height` tall for each item whose views have yet to come, until
	/// it has laid out an item with its views. From then on a blank is as tall as the items the
	/// list shows are on average. The default is 48 dp.
	///
	/// # Panics
	///
	/// Panics if `height` is not more than zero: a list of blanks of no height would have every
	/// item in sight at once.
	#[must_use]
	fn row_height_estimate(self, height: Pixels) -> Self;
}
