//! Numbers that live on the host and move props without a render, which GPUI has no need of on a
//! desktop, where the app thread draws every frame.

use std::ops::RangeInclusive;
use std::time::Duration;

use gpui_native_wire::{
	self as wire, Binding, MappingBuf, PropChange, Repeat, ScrollValuesBuf, StopsBuf, ValueId,
	ValueSource,
};

use super::{Animated, Timing};
use crate::node_props::{definite_length, dp, finite_scale, opacity, rgba};
use crate::{
	AbsoluteLength, App, Axis, Context, Corner, DefiniteLength, Entity, Hsla, InteractiveElement,
	ListState, ScrollHandle, StyleRefinement,
};

/// A number that lives on the host, and moves the props of elements bound to it on the frame it
/// changes, whether or not the app thread is free. One value can move props of several elements,
/// such as a panel's translation and the opacity of the scrim behind it.
///
/// The app makes one with `cx.new(|cx| DrivenValue::free(0., cx))`, or a value the host runs
/// itself with [`looping`](Self::looping), or that an element's scrolls move with
/// [`scroll_offset`](Self::scroll_offset), [`scroll_movement`](Self::scroll_movement) or
/// [`list_movement`](Self::list_movement), and keeps the entity as it keeps a
/// [`ScrollHandle`]. The host has the value from the first batch that binds a prop to it, or that
/// shows an element whose scrolls move it, until a batch after its last handle is dropped. An
/// element holds a handle to each value it binds or its scrolls move, and a scroll handle or list
/// state to each value its scrolls move, so no element outlives a value it uses.
///
/// [`number`](Self::number) is the last number the app was told or set. The host tells the app of
/// its own changes to the number only while the app observes the value: while it has an
/// [`observe`](Context::observe) of it, or once a view read it in a render, until the value is
/// released.
#[derive(Debug)]
pub struct DrivenValue {
	id: ValueId,
	source: ValueSource,
	number: f32,
	/// How many times the app has set the number.
	sets: u64,
}

impl DrivenValue {
	/// A value at `number` that only the app moves.
	///
	/// # Panics
	///
	/// Panics if `number` is not a finite number.
	pub fn free(number: f32, cx: &mut Context<Self>) -> Self {
		assert!(number.is_finite(), "a driven value is a finite number");
		Self::new(cx.value_ids.next(), ValueSource::Free, number)
	}

	/// A value that the host runs from 0 to 1 over `period`, and on as `repeat` says, on every
	/// frame while a node bound to it is shown and the Activity is started, whether or not the app
	/// thread is free. It starts at 0, and again from 0 each time the app attaches a host.
	///
	/// # Panics
	///
	/// Panics if `period` is zero.
	pub fn looping(period: Duration, repeat: Repeat, cx: &mut Context<Self>) -> Self {
		assert!(!period.is_zero(), "a looping value takes some time to loop");
		let source = ValueSource::Looping {
			period: period.as_secs_f32() * 1000.,
			repeat,
		};
		Self::new(cx.value_ids.next(), source, 0.)
	}

	/// A value that the host keeps at how far the element that tracks `handle` is scrolled along
	/// `axis`, in logical pixels, on every frame it scrolls, whether or not the app thread is
	/// free. It grows as the element's content moves up or left, so it is the handle's
	/// [`offset`](ScrollHandle::offset) negated, which it starts at.
	///
	/// The handle holds the value until the handle is dropped. The scrolls of an element that
	/// tracks the handle move it, and it stands still while no element that scrolls tracks the
	/// handle.
	pub fn scroll_offset(handle: &ScrollHandle, axis: Axis, cx: &mut Context<Self>) -> Self {
		use crate::Along;

		let id = cx.value_ids.next();
		handle.link(cx.entity(), id);
		let source = ValueSource::ScrollOffset {
			axis: wire_axis(axis),
		};
		Self::new(id, source, 0. - f32::from(handle.offset().along(axis)))
	}

	/// A value that the host moves by each distance, in logical pixels, that the element that
	/// tracks `handle` scrolls along `axis`, whether or not the app thread is free: up as the
	/// element's content moves up or left, and down as it moves back, kept in `range`. It starts
	/// at the start of `range`.
	///
	/// The user's scrolls move it, as do those that accessibility services make and those that
	/// bring a focused view into sight. A jump to where the handle asks does not, nor a scroll
	/// that a change in the size of the element's content makes.
	///
	/// The handle holds the value until the handle is dropped. The scrolls of an element that
	/// tracks the handle move it, and it stands still while no element that scrolls tracks the
	/// handle.
	///
	/// # Panics
	///
	/// Panics if an end of `range` is not a finite number, or its start is after its end.
	pub fn scroll_movement(
		handle: &ScrollHandle, axis: Axis, range: RangeInclusive<f32>, cx: &mut Context<Self>,
	) -> Self {
		let id = cx.value_ids.next();
		handle.link(cx.entity(), id);
		Self::movement(id, axis, &range)
	}

	/// A value that the host moves by each distance, in logical pixels, that a list that shows
	/// `list` scrolls, whether or not the app thread is free: up as the list's items move up, and
	/// down as they move back, kept in `range`. It starts at the start of `range`.
	///
	/// The user's scrolls move it, as do those that accessibility services make and those that
	/// bring a focused view into sight. A [`scroll_to`](ListState::scroll_to) of the state does
	/// not, nor items that come and go, so a [`splice`](ListState::splice) does not move it.
	///
	/// The state holds the value until the state is dropped. The scrolls of a list that shows the
	/// state move it, and it stands still while no list does.
	///
	/// # Panics
	///
	/// Panics if an end of `range` is not a finite number, or its start is after its end.
	pub fn list_movement(
		list: &ListState, range: RangeInclusive<f32>, cx: &mut Context<Self>,
	) -> Self {
		let id = cx.value_ids.next();
		list.link(cx.entity(), id);
		Self::movement(id, Axis::Vertical, &range)
	}

	fn new(id: ValueId, source: ValueSource, number: f32) -> Self {
		Self {
			id,
			source,
			number,
			sets: 0,
		}
	}

	fn movement(id: ValueId, axis: Axis, range: &RangeInclusive<f32>) -> Self {
		let (&min, &max) = (range.start(), range.end());
		assert!(
			min.is_finite() && max.is_finite() && min <= max,
			"a scroll moves a value in a range of finite numbers, from the lower to the higher, not \
			 {min}..={max}"
		);
		let source = ValueSource::ScrollMovement {
			axis: wire_axis(axis),
			min,
			max,
		};
		Self::new(id, source, min)
	}

	/// The number as the app last set it or was told of it.
	#[must_use]
	pub fn number(&self) -> f32 {
		self.number
	}

	/// Sets the number. The value has it at once, and the host at the end of the turn, which moves
	/// each prop bound to it then.
	///
	/// # Panics
	///
	/// Panics if `number` is not a finite number, or if the value is not [`free`](Self::free),
	/// since the host moves any other.
	pub fn set(&mut self, number: f32, cx: &mut Context<Self>) {
		assert!(number.is_finite(), "a driven value is a finite number");
		assert_eq!(
			self.source,
			ValueSource::Free,
			"only the host moves a value that is not free"
		);
		self.number = number;
		self.sets += 1;
		cx.notify();
	}

	pub(crate) fn id(&self) -> ValueId {
		self.id
	}

	pub(crate) fn source(&self) -> ValueSource {
		self.source
	}

	/// How many times the app has set the number, which a host that has fewer of those sets is
	/// given the number for.
	pub(crate) fn sets(&self) -> u64 {
		self.sets
	}

	/// Records that the host moved the value to `number`.
	pub(crate) fn told(&mut self, number: f32, cx: &mut Context<Self>) {
		self.number = number;
		cx.notify();
	}
}

fn wire_axis(axis: Axis) -> wire::Axis {
	match axis {
		Axis::Horizontal => wire::Axis::Horizontal,
		Axis::Vertical => wire::Axis::Vertical,
	}
}

/// The driven values that the scrolls of an element move, as its scroll handle or list state
/// holds them and its node names them.
#[derive(Debug, Clone, Default, PartialEq)]
pub(crate) struct ScrollLink {
	values: Vec<Entity<DrivenValue>>,
	ids: ScrollValuesBuf,
}

impl ScrollLink {
	pub(crate) fn push(&mut self, value: Entity<DrivenValue>, id: ValueId) {
		self.values.push(value);
		self.ids.push(&id);
	}

	pub(crate) fn values(&self) -> &[Entity<DrivenValue>] {
		&self.values
	}

	/// The node's `ScrollValues`.
	pub(crate) fn prop(&self) -> wire::Prop<'_> {
		wire::Prop::ScrollValues(self.ids.as_records())
	}
}

/// The ids of an app's driven values. Each value takes the next, so no id names a second value.
#[derive(Debug, Default)]
pub(crate) struct ValueIds {
	next: u32,
}

impl ValueIds {
	fn next(&mut self) -> ValueId {
		let id = ValueId(self.next);
		self.next = self
			.next
			.checked_add(1)
			.expect("an app makes fewer than 2^32 driven values");
		id
	}
}

/// One prop of an element and how it follows a value: through stops, each a number of the value
/// and the prop's value there, linear between them and clamped outside them, or as visibility.
///
/// Each constructor that takes stops panics if there are none, or if a stop's number is not a
/// finite number above the one before, and a translation's if they are in two units: lengths
/// and fractions of the element's size. A translation of 0 is in either.
#[derive(Debug, Clone, PartialEq)]
pub struct Bound {
	prop: BoundProp,
	mapping: MappingBuf,
}

/// A prop that a value can drive.
#[derive(Debug, Clone, Copy, PartialEq)]
enum BoundProp {
	Opacity,
	TranslateX,
	TranslateY,
	ScaleX,
	ScaleY,
	Rotate,
	Background,
	BorderColor,
	CornerRadius(Corner),
	Hidden,
}

impl Bound {
	/// The element's opacity, which is kept from 0 to 1.
	#[must_use]
	pub fn opacity(stops: impl IntoIterator<Item = (f32, f32)>) -> Self {
		let stops = stops.into_iter();
		Self::stops(
			BoundProp::Opacity,
			stops.map(|(at, value)| (at, wire::Prop::Opacity(opacity(value)))),
		)
	}

	/// How far right of where it is laid out the element is drawn, as
	/// [`translate_x`](super::StyledExt::translate_x) gives it.
	#[must_use]
	pub fn translate_x(stops: impl IntoIterator<Item = (f32, impl Into<DefiniteLength>)>) -> Self {
		let stops = stops
			.into_iter()
			.map(|(at, x)| (at, wire::Prop::TranslateX(definite_length(x.into()))));
		Self::stops(BoundProp::TranslateX, stops)
	}

	/// How far down from where it is laid out the element is drawn, as
	/// [`translate_y`](super::StyledExt::translate_y) gives it.
	#[must_use]
	pub fn translate_y(stops: impl IntoIterator<Item = (f32, impl Into<DefiniteLength>)>) -> Self {
		let stops = stops
			.into_iter()
			.map(|(at, y)| (at, wire::Prop::TranslateY(definite_length(y.into()))));
		Self::stops(BoundProp::TranslateY, stops)
	}

	/// How many times its width the element is drawn.
	#[must_use]
	pub fn scale_x(stops: impl IntoIterator<Item = (f32, f32)>) -> Self {
		let stops = stops.into_iter();
		Self::stops(
			BoundProp::ScaleX,
			stops.map(|(at, scale)| (at, wire::Prop::ScaleX(finite_scale(scale)))),
		)
	}

	/// How many times its height the element is drawn.
	#[must_use]
	pub fn scale_y(stops: impl IntoIterator<Item = (f32, f32)>) -> Self {
		let stops = stops.into_iter();
		Self::stops(
			BoundProp::ScaleY,
			stops.map(|(at, scale)| (at, wire::Prop::ScaleY(finite_scale(scale)))),
		)
	}

	/// How far the element is turned, in degrees clockwise.
	#[must_use]
	pub fn rotate(stops: impl IntoIterator<Item = (f32, f32)>) -> Self {
		let stops = stops.into_iter();
		Self::stops(
			BoundProp::Rotate,
			stops.map(|(at, degrees)| (at, wire::Prop::Rotation(degrees))),
		)
	}

	/// The element's background color.
	#[must_use]
	pub fn background(stops: impl IntoIterator<Item = (f32, impl Into<Hsla>)>) -> Self {
		let stops = stops
			.into_iter()
			.map(|(at, color)| (at, wire::Prop::Background(rgba(color.into()))));
		Self::stops(BoundProp::Background, stops)
	}

	/// The color of the element's border.
	#[must_use]
	pub fn border_color(stops: impl IntoIterator<Item = (f32, impl Into<Hsla>)>) -> Self {
		let stops = stops
			.into_iter()
			.map(|(at, color)| (at, wire::Prop::BorderColor(rgba(color.into()))));
		Self::stops(BoundProp::BorderColor, stops)
	}

	/// The radius of one of the element's corners.
	#[must_use]
	pub fn corner_radius(
		corner: Corner, stops: impl IntoIterator<Item = (f32, impl Into<AbsoluteLength>)>,
	) -> Self {
		let stops = stops.into_iter().map(|(at, radius)| {
			let radius = dp(radius.into());
			let prop = match corner {
				Corner::TopLeft => wire::Prop::TopLeftRadius(radius),
				Corner::TopRight => wire::Prop::TopRightRadius(radius),
				Corner::BottomRight => wire::Prop::BottomRightRadius(radius),
				Corner::BottomLeft => wire::Prop::BottomLeftRadius(radius),
			};
			(at, prop)
		});
		Self::stops(BoundProp::CornerRadius(corner), stops)
	}

	/// Whether the element is hidden, as [`invisible`](crate::Styled::invisible) hides it: while
	/// the value is at `number`, and not otherwise.
	///
	/// # Panics
	///
	/// Panics if `number` is not a finite number.
	#[must_use]
	pub fn hidden_at(number: f32) -> Self {
		assert!(
			number.is_finite(),
			"an element is hidden at a finite number"
		);
		Self {
			prop: BoundProp::Hidden,
			mapping: MappingBuf::HiddenAt(number),
		}
	}

	fn stops<'a>(prop: BoundProp, mut stops: impl Iterator<Item = (f32, wire::Prop<'a>)>) -> Self {
		let (at, first) = stops.next().expect("a binding has at least one stop");
		let mut buf = StopsBuf::new(at, first);
		for (at, value) in stops {
			buf.push(at, value);
		}
		Self {
			prop,
			mapping: MappingBuf::Stops(buf),
		}
	}
}

impl BoundProp {
	/// Whether `style` gives this prop a value.
	fn is_set_in(self, style: &StyleRefinement) -> bool {
		match self {
			Self::Opacity => style.opacity.is_some(),
			Self::TranslateX => style.translate.x.is_some(),
			Self::TranslateY => style.translate.y.is_some(),
			Self::ScaleX => style.scale.width.is_some(),
			Self::ScaleY => style.scale.height.is_some(),
			Self::Rotate => style.rotate.is_some(),
			Self::Background => style.background.is_some(),
			Self::BorderColor => style.border_color.is_some(),
			Self::CornerRadius(Corner::TopLeft) => style.corner_radii.top_left.is_some(),
			Self::CornerRadius(Corner::TopRight) => style.corner_radii.top_right.is_some(),
			Self::CornerRadius(Corner::BottomRight) => style.corner_radii.bottom_right.is_some(),
			Self::CornerRadius(Corner::BottomLeft) => style.corner_radii.bottom_left.is_some(),
			Self::Hidden => style.visibility.is_some(),
		}
	}
}

/// What this engine adds to [`InteractiveElement`]: props that follow a [`DrivenValue`].
pub trait DrivenElement: InteractiveElement {
	/// Has `value` give the element the prop that `bound` names, from the host, on each frame the
	/// value changes. A later binding of the same prop replaces this one.
	///
	/// A bound prop gets its value from the binding alone: no value of the element's own, none
	/// while it is pressed, and no transition, entrance or exit. A debug build panics when it
	/// renders an element that gives a bound prop a value in its style, its active style, its
	/// entrance or its exit, or a transition.
	#[must_use]
	fn bind(mut self, value: &Entity<DrivenValue>, bound: Bound) -> Self {
		let bindings = &mut self.interactivity().bindings;
		bindings.retain(|binding| binding.bound.prop != bound.prop);
		bindings.push(ElementBinding {
			value: value.clone(),
			bound,
		});
		self
	}
}

impl<E: InteractiveElement> DrivenElement for E {}

/// A prop of an element and the value it follows, as the element is given it.
#[derive(Debug)]
pub(crate) struct ElementBinding {
	value: Entity<DrivenValue>,
	bound: Bound,
}

/// A prop of a node and the value it follows, as the tree keeps it.
#[derive(Debug, Clone, PartialEq)]
pub(crate) struct NodeBinding {
	value: Entity<DrivenValue>,
	id: ValueId,
	mapping: MappingBuf,
}

impl ElementBinding {
	/// The binding of a node that shows an element whose style is `style`, `pressed` while it is
	/// pressed, `entrance` where its entrance starts and `exit` where its exit goes, and whose
	/// props move as `transitions` say.
	///
	/// # Panics
	///
	/// Panics in a debug build if one of the styles gives the prop a value of its own, or a
	/// transition moves it.
	pub(crate) fn lower(
		self, style: &StyleRefinement, pressed: Option<&StyleRefinement>,
		entrance: Option<&StyleRefinement>, exit: Option<&StyleRefinement>,
		transitions: &[(Animated, Timing)], cx: &App,
	) -> NodeBinding {
		let prop = self.bound.prop;
		debug_assert!(
			!prop.is_set_in(style),
			"the element's {prop:?} is bound to a value, so its style gives it no other value"
		);
		debug_assert!(
			!pressed.is_some_and(|pressed| prop.is_set_in(pressed)),
			"the element's {prop:?} is bound to a value, so it has no other value while pressed"
		);
		debug_assert!(
			!entrance.is_some_and(|entrance| prop.is_set_in(entrance)),
			"the element's {prop:?} is bound to a value, so its entrance starts it from no other"
		);
		debug_assert!(
			!exit.is_some_and(|exit| prop.is_set_in(exit)),
			"the element's {prop:?} is bound to a value, so its exit takes it to no other"
		);
		let binding = NodeBinding {
			id: cx.read_untracked(&self.value).id(),
			value: self.value,
			mapping: self.bound.mapping,
		};
		debug_assert!(
			!transitions
				.iter()
				.any(|(animated, _)| animated.props().contains(&binding.prop())),
			"the element's {prop:?} is bound to a value, so no transition moves it"
		);
		binding
	}
}

impl NodeBinding {
	pub(crate) fn value(&self) -> &Entity<DrivenValue> {
		&self.value
	}

	/// The entry of a `SetProps` that binds the prop.
	pub(crate) fn change(&self) -> PropChange<'_> {
		PropChange::Bind(self.binding())
	}

	pub(crate) fn prop(&self) -> wire::PropId {
		self.binding().prop()
	}

	fn binding(&self) -> Binding<'_> {
		Binding {
			value: self.id,
			mapping: self.mapping.as_mapping(),
		}
	}
}
