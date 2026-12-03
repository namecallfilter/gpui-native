//! What this engine has that GPUI does not: the boundary to the host that owns the native views.

#[cfg(target_os = "android")]
mod android;
mod android_entry;
mod attachment;
pub(crate) mod connection;
mod engine;
mod host;
mod host_event;
#[cfg(feature = "test-support")]
mod test_app;

pub(crate) use attachment::Base;
pub use connection::connect;
pub(crate) use engine::Engine;
pub use gpui_native_wire::{AttachmentId, BatchSeq, NodeId};
pub use host::Host;
pub use host_event::HostEvent;
#[cfg(feature = "test-support")]
pub use test_app::TestApp;

#[doc(inline)]
pub use crate::__android_entry as android_entry;
