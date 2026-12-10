use std::borrow::Cow;
use std::sync::Arc;
use std::time::Duration;

use crate::native::HostRequest;

/// Whatever shows the app: it owns the native views and receives every change to them.
///
/// A host is attached and detached with [`HostEvent`](crate::native::HostEvent)s, and is sent
/// batches only while attached.
pub trait Host {
	/// Takes everything that changed since the last batch, encoded as the `gpui-native-wire` crate
	/// documents.
	///
	/// A batch is one complete tree state. The host applies it whole, so that what is on screen is
	/// never part of those changes without the rest, and then reports it with
	/// [`HostEvent::Applied`](crate::native::HostEvent::Applied). It is sent no other batch until
	/// it has.
	///
	/// A batch can reach a host after it detached, and names the attachment it was written for,
	/// so that the host can drop it.
	fn submit(&mut self, batch: Vec<u8>);

	/// Is told that a turn of the app took `took`, from the event or task that started it to the end of
	/// the batch it sent, if any, which a host can show. By default it is dropped.
	fn turn_took(&mut self, _took: Duration) {}

	/// Takes `request`, which is for the app's own Android code, whether or not the host is attached.
	/// By default it is dropped, and never answered.
	fn request(&mut self, _request: HostRequest) {}

	/// Returns where [`TextSystem::add_fonts`](crate::TextSystem::add_fonts) adds fonts, which the
	/// app asks for once, as it starts. A host that draws no text has fonts added to nothing, as
	/// upstream GPUI does with no platform to draw text.
	fn fonts(&self) -> Arc<dyn Fonts> {
		Arc::new(NoFonts)
	}
}

/// The fonts that a host draws text in, which an app adds to from any thread.
pub trait Fonts: Send + Sync {
	/// Adds `fonts`, each the bytes of a TrueType or OpenType font or a collection of them, to the
	/// families that their data names. A batch sent after this returns draws text in those
	/// families in them, and text the host has drawn in a family that gains a font is laid out
	/// again in it.
	///
	/// # Errors
	///
	/// Returns an error, and adds none of `fonts`, if any is not a font the host can read.
	fn add(&self, fonts: Vec<Cow<'static, [u8]>>) -> anyhow::Result<()>;
}

struct NoFonts;

impl Fonts for NoFonts {
	fn add(&self, _fonts: Vec<Cow<'static, [u8]>>) -> anyhow::Result<()> {
		Ok(())
	}
}
