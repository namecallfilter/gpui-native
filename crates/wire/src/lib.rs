//! The binary protocol between the gpui-native engine and its host.
//!
//! The engine describes each change to the view tree as a batch of ops. A batch is one buffer that
//! crosses to the host's thread whole, so the host only ever shows a complete tree state.
//!
//! # Format
//!
//! Integers and floats are little-endian and nothing is padded.
//!
//! ```text
//! batch       = version:u32 attachment:u32 seq:u32 op*
//! op          = code:u8 node:u32 body
//! Create      = kind:u8
//! SetProps    = entry* 0:u16
//! entry       = id:u16 value              sets the prop
//!             | (id | 0x8000):u16         resets the prop to its default
//! SetChildren = count:u32 child:u32*
//! ScrollTo    = x:f32 y:f32
//! ListSplice  = version:u32 start:u32 removed:u32 inserted:u32
//! ListRows    = start:u32 count:u32 row:u32*
//! ListScrollTo = version:u32 row:u32 offset:f32
//! SetText     = base:u32 forced:bool text:string
//! string      = len:u32 utf8:u8*
//! runs        = count:u32 run*
//! run         = start:u32 end:u32 option*   one option for each other field of a `TextRun`
//! image       = source:string width:f32 height:f32   the value of a run's `image`
//! shadows     = count:u32 shadow*
//! shadow      = color:u32 x:f32 y:f32 blur:f32 spread:f32
//! pressed     = count:u32 (id:u16 value)*   each a prop that a transition can move
//! range       = min:f32 max:f32 value:f32
//! bool        = 0:u8 | 1:u8
//! option      = 0:u8 | 1:u8 value
//! ```
//!
//! `Delete`, `SetRoot`, `Focus`, `Blur` and `FinishActivity` have no body. Each prop has one value type, so a value carries
//! no tag, and one default ([`PropId::default_value`]), which a new node has for every prop.
//!
//! What the host tells the engine does not cross as bytes and is not defined here, apart from the
//! codes it carries, such as a [`ClickSource`] or a [`PointerPhase`], so that both sides are built
//! from one table.
//!
//! # Examples
//!
//! ```
//! use gpui_native_wire::{
//! 	AttachmentId, Batch, BatchSeq, BatchWriter, Header, NodeId, NodeKind, Op, Prop, PropChange,
//! };
//!
//! let header = Header {
//! 	attachment: AttachmentId(1),
//! 	seq: BatchSeq(1),
//! };
//! let mut writer = BatchWriter::new(Vec::new(), header);
//! writer.create(NodeId(0), NodeKind::Text);
//! writer.set_props(NodeId(0), [PropChange::Set(Prop::Text("hello"))]);
//! writer.set_root(NodeId(0));
//! let bytes = writer.finish();
//!
//! let batch = Batch::parse(&bytes)?;
//! assert_eq!(batch.header(), header);
//! assert_eq!(batch.ops().count(), 3);
//! let Some(Op::SetProps { mut props, .. }) = batch.ops().nth(1) else {
//! 	panic!("the second op sets the text");
//! };
//! assert_eq!(props.next(), Some(PropChange::Set(Prop::Text("hello"))));
//! # Ok::<(), gpui_native_wire::DecodeError>(())
//! ```

mod accessibility;
mod batch;
mod batch_writer;
mod box_shadows;
mod click_source;
mod decode_error;
mod display_list;
#[cfg(test)]
mod kotlin;
mod pointer_phase;
mod pressed;
mod prop;
mod reader;
mod records;
mod rows;
mod text_runs;
mod transition;
mod value;

pub use accessibility::{AccessibilityAction, LiveRegion, Role, Toggled, ValueRange};
pub use batch::{
	AttachmentId, Batch, BatchSeq, Header, NodeId, NodeIds, NodeKind, Op, Ops, WIRE_VERSION,
};
pub use batch_writer::BatchWriter;
pub use box_shadows::{BoxShadow, BoxShadows, BoxShadowsBuf};
pub use click_source::ClickSource;
pub use decode_error::{DecodeError, DecodeErrorKind};
pub use display_list::{
	ClipRect, Command, DisplayList, DisplayListBuf, FillRule, Floats, LineCap, LineJoin,
	LinearGradient, Paint, Quad, Segment, Segments, Stroke, Transform,
};
pub use pointer_phase::PointerPhase;
pub use pressed::{AnimatedProp, Pressed, PressedBuf};
pub use prop::{Prop, PropChange, PropId, Props};
pub use records::{Records, RecordsBuf};
pub use rows::Rows;
pub use text_runs::{InlineImage, TextRun, TextRuns, TextRunsBuf};
pub use transition::{TimingKind, Transition, Transitions, TransitionsBuf};
pub use value::{
	AlignContent, AlignItems, DefiniteLength, Display, FlexDirection, FlexWrap, ImeAction,
	InputType, Length, ListAlignment, ObjectFit, PointerEvents, Position, Rgba, TextAlign,
};
