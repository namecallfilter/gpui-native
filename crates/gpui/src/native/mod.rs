//! What this engine has that GPUI does not: the boundary to the host that owns the native views.

pub(crate) mod connection;
mod engine;
mod host;
mod host_event;
#[cfg(feature = "test-support")]
mod test_app;

pub use connection::connect;
pub(crate) use engine::Engine;
pub use gpui_native_wire::{AttachmentId, BatchSeq};
pub use host::Host;
pub use host_event::HostEvent;
#[cfg(feature = "test-support")]
pub use test_app::TestApp;
