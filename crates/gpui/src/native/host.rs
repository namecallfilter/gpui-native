/// Whatever shows the app: it owns the native views and receives every change to them.
pub trait Host {
	/// Takes the changes of one turn, encoded as the `gpui-native-wire` crate documents.
	///
	/// A batch is one complete tree state. The host applies it whole, so that what is on screen is
	/// never part of one turn's changes without the rest.
	fn submit(&mut self, batch: Vec<u8>);
}
