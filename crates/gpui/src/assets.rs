// Adapted from gpui 0.2.2, `src/assets.rs`.

use std::borrow::Cow;

use crate::{Result, SharedString};

/// A source of assets for this app to use.
pub trait AssetSource: 'static + Send + Sync {
	/// Load the given asset from the source path.
	///
	/// # Errors
	///
	/// Returns an error if the source cannot be read. An asset that the source does not have is
	/// `Ok(None)`.
	fn load(&self, path: &str) -> Result<Option<Cow<'static, [u8]>>>;

	/// List the assets at the given path.
	///
	/// # Errors
	///
	/// Returns an error if the source cannot be read.
	fn list(&self, path: &str) -> Result<Vec<SharedString>>;
}

impl AssetSource for () {
	fn load(&self, _path: &str) -> Result<Option<Cow<'static, [u8]>>> {
		Ok(None)
	}

	fn list(&self, _path: &str) -> Result<Vec<SharedString>> {
		Ok(vec![])
	}
}
