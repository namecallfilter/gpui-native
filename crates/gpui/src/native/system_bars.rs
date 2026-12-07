use std::mem;

use gpui_native_wire::{BatchWriter, NodeId, SystemBarIcons};

use crate::native::Base;

/// The icons that the app gave each system bar. A bar that it gave none has those that the
/// Activity's theme gives it.
#[derive(Debug, Default)]
pub(crate) struct SystemBars {
	status: Option<SystemBarIcons>,
	navigation: Option<SystemBarIcons>,
	/// Whether the app changed them since the last batch.
	changed: bool,
}

impl SystemBars {
	pub(crate) fn set_status(&mut self, icons: SystemBarIcons) {
		self.changed |= self.status.replace(icons) != Some(icons);
	}

	pub(crate) fn set_navigation(&mut self, icons: SystemBarIcons) {
		self.changed |= self.navigation.replace(icons) != Some(icons);
	}

	/// Whether the app changed them since the last batch.
	pub(crate) fn changed(&self) -> bool {
		self.changed
	}

	/// Sends them to the host in a batch that takes it from `base`, where the window's root is
	/// `root`: when the app changed them, and when the host has just attached, as its Activity's
	/// bars have their theme's icons.
	pub(crate) fn write(&mut self, writer: &mut BatchWriter, root: NodeId, base: Base) {
		let given = self.status.is_some() || self.navigation.is_some();
		if mem::take(&mut self.changed) || (base == Base::Nothing && given) {
			writer.set_system_bar_icons(root, self.status, self.navigation);
		}
	}
}
