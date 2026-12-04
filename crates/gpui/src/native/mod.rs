//! What this engine has that GPUI does not: the boundary to the host that owns the native views,
//! images in text, and text inputs.

#[cfg(target_os = "android")]
mod android;
mod android_entry;
mod attachment;
pub(crate) mod connection;
mod engine;
mod host;
mod host_event;
mod inline_image;
mod queue;
#[cfg(feature = "test-support")]
mod test_app;
mod text_input;

pub(crate) use attachment::Base;
pub use connection::connect;
pub(crate) use engine::Engine;
pub use gpui_native_wire::{AttachmentId, BatchSeq, ClickSource, NodeId, PointerPhase};
pub use host::Host;
pub use host_event::HostEvent;
pub use inline_image::{InlineImage, StyledTextExt};
pub(crate) use queue::Message;
pub use queue::{AppGone, EventQueue, EventSender, event_queue};
#[cfg(feature = "test-support")]
pub use test_app::TestApp;
pub use text_input::{ImeAction, InputType, TextInput, TextInputEvent, TextInputState, text_input};
pub(crate) use text_input::{InputNode, TextReport};

#[doc(inline)]
pub use crate::__android_entry as android_entry;
