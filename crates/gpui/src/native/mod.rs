//! What this engine has that GPUI does not: the boundary to the host that owns the native views,
//! images in text, and views that the app makes itself.

#[cfg(target_os = "android")]
mod android;
mod android_entry;
mod attachment;
pub(crate) mod connection;
mod engine;
mod host;
mod host_event;
mod inline_image;
mod native_view;
mod queue;
#[cfg(feature = "test-support")]
mod test_app;

pub(crate) use attachment::Base;
pub use connection::connect;
pub(crate) use engine::Engine;
pub use gpui_native_wire::{AttachmentId, BatchSeq, ClickSource, NodeId, PointerPhase};
pub use host::Host;
pub use host_event::HostEvent;
pub use inline_image::{InlineImage, StyledTextExt};
pub use native_view::{NativeView, native_view};
pub(crate) use queue::Message;
pub use queue::{AppGone, EventQueue, EventSender, event_queue};
#[cfg(feature = "test-support")]
pub use test_app::TestApp;

#[doc(inline)]
pub use crate::__android_entry as android_entry;
