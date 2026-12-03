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
}
