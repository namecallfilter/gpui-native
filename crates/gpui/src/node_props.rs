use std::iter;
use std::ops::Range;

use gpui_native_wire::{self as wire, Prop, PropChange};

use crate::color::BackgroundTag;
use crate::native::InlineImage;
use crate::{
	AbsoluteLength, DefiniteLength, Display, Fill, FlexDirection, FontStyle, Hsla, ImageSource,
	ImageStyle, Length, ObjectFit, Pixels, Rgba, SharedString, Style, StyledText, TextAlign,
	TextRun, TextStyle, WhiteSpace, px, transparent_black,
};

/// Geometry in rems does not follow the system font scale. Text sizes do, because they are sent in
/// sp.
const REM_SIZE: Pixels = px(16.);

/// The value of every wire prop of one node.
///
/// A node of any kind has every prop, as it does on the host: the ones its element does not set
/// stay at their defaults.
#[derive(Debug, Clone, PartialEq)]
pub(crate) struct NodeProps {
	style: StyleProps,
	text: TextProps,
	clickable: bool,
	pointer_events: wire::PointerEvents,
	list_alignment: wire::ListAlignment,
	image: ImageProps,
	focusable: bool,
	/// The text of the SVG document that the host renders, which is empty on a node that is not
	/// an SVG and on one that shows none.
	svg: SharedString,
}

#[derive(Debug, Clone, Copy, PartialEq)]
struct StyleProps {
	display: wire::Display,
	flex_direction: wire::FlexDirection,
	flex_grow: f32,
	flex_shrink: f32,
	width: wire::Length,
	height: wire::Length,
	padding_top: wire::DefiniteLength,
	padding_right: wire::DefiniteLength,
	padding_bottom: wire::DefiniteLength,
	padding_left: wire::DefiniteLength,
	background: wire::Rgba,
	pressed_background: Option<wire::Rgba>,
}

#[derive(Debug, Clone, PartialEq)]
#[expect(
	clippy::struct_excessive_bools,
	reason = "each is the value of a wire prop that is a bool"
)]
struct TextProps {
	text: SharedString,
	color: wire::Rgba,
	size: f32,
	weight: f32,
	italic: bool,
	family: SharedString,
	line_height: f32,
	align: wire::TextAlign,
	wrap: bool,
	ellipsis: bool,
	line_clamp: Option<u32>,
	underline: bool,
	strikethrough: bool,
	background: wire::Rgba,
	runs: wire::TextRunsBuf,
}

#[derive(Debug, Clone, PartialEq)]
struct ImageProps {
	/// The URI that the host loads the image from, which is empty on a node that is not an
	/// image and on one whose image the host is given nowhere to load from.
	source: SharedString,
	object_fit: wire::ObjectFit,
	grayscale: bool,
}

impl NodeProps {
	/// These props with the ones a container decides replaced: those of its `style` and of
	/// `pressed_style`, which is its style while it is pressed if it has another then, whether
	/// the host reports clicks on it, and which of a pointer's events it reports.
	///
	/// A container with no click listeners is clickable all the same if it looks different
	/// pressed, because Android presses only a view that is clickable.
	pub(crate) fn with_container(
		&self, style: &Style, pressed_style: Option<&Style>, has_click_listeners: bool,
		pointer_events: wire::PointerEvents,
	) -> Self {
		let style = StyleProps::lower(style, pressed_style);
		Self {
			style,
			text: self.text.clone(),
			clickable: has_click_listeners || style.pressed_background.is_some(),
			pointer_events,
			list_alignment: self.list_alignment,
			image: self.image.clone(),
			focusable: self.focusable,
			svg: self.svg.clone(),
		}
	}

	/// These props for a list that lays its rows out from the end `alignment`.
	pub(crate) fn with_list_alignment(mut self, alignment: wire::ListAlignment) -> Self {
		self.list_alignment = alignment;
		self
	}

	/// These props for a node that can take input focus if `focusable`.
	pub(crate) fn with_focusable(mut self, focusable: bool) -> Self {
		self.focusable = focusable;
		self
	}

	/// These props for an image node that shows the image at `source` as `style` has it.
	pub(crate) fn with_image(mut self, source: &ImageSource, style: &ImageStyle) -> Self {
		self.image = ImageProps {
			source: source.location(),
			object_fit: match style.object_fit {
				ObjectFit::Fill => wire::ObjectFit::Fill,
				ObjectFit::Contain => wire::ObjectFit::Contain,
				ObjectFit::Cover => wire::ObjectFit::Cover,
				ObjectFit::ScaleDown => wire::ObjectFit::ScaleDown,
				ObjectFit::None => wire::ObjectFit::None,
			},
			grayscale: style.grayscale,
		};
		self
	}

	/// These props for an SVG node that renders `document` in `color`.
	pub(crate) fn with_svg(mut self, document: SharedString, color: Hsla) -> Self {
		self.svg = document;
		self.text.color = rgba(color);
		self
	}

	pub(crate) fn clickable(&self) -> bool {
		self.clickable
	}

	/// These props with the ones a text node's content and resolved `style` decide replaced.
	pub(crate) fn with_text(&self, text: StyledText, style: &TextStyle) -> Self {
		Self {
			style: self.style,
			text: TextProps::lower(text, style),
			clickable: self.clickable,
			pointer_events: self.pointer_events,
			list_alignment: self.list_alignment,
			image: self.image.clone(),
			focusable: self.focusable,
			svg: self.svg.clone(),
		}
	}

	/// The entries of the `SetProps` that takes a node from `old` to these props, in prop id
	/// order. A prop that is back at its value in `default` is reset.
	pub(crate) fn changes_from<'new>(
		&'new self, old: &Self, default: &Self,
	) -> impl Iterator<Item = PropChange<'new>> {
		let others = iter::zip(old.props(), default.props());
		iter::zip(self.props(), others)
			.filter(|(new, (old, _))| new != old)
			.map(|(new, (_, default))| {
				if new == default {
					PropChange::Reset(new.id())
				} else {
					PropChange::Set(new)
				}
			})
	}

	fn props(&self) -> [Prop<'_>; 35] {
		let Self {
			style,
			text,
			clickable,
			pointer_events,
			list_alignment,
			image,
			focusable,
			svg,
		} = self;
		[
			Prop::Display(style.display),
			Prop::FlexDirection(style.flex_direction),
			Prop::FlexGrow(style.flex_grow),
			Prop::Width(style.width),
			Prop::Height(style.height),
			Prop::PaddingTop(style.padding_top),
			Prop::PaddingRight(style.padding_right),
			Prop::PaddingBottom(style.padding_bottom),
			Prop::PaddingLeft(style.padding_left),
			Prop::Background(style.background),
			Prop::Text(&text.text),
			Prop::TextColor(text.color),
			Prop::TextSize(text.size),
			Prop::Clickable(*clickable),
			Prop::PressedBackground(style.pressed_background),
			Prop::PointerEvents(*pointer_events),
			Prop::FlexShrink(style.flex_shrink),
			Prop::ListAlignment(*list_alignment),
			Prop::FontWeight(text.weight),
			Prop::FontItalic(text.italic),
			Prop::FontFamily(&text.family),
			Prop::LineHeight(text.line_height),
			Prop::TextAlign(text.align),
			Prop::TextWrap(text.wrap),
			Prop::TextEllipsis(text.ellipsis),
			Prop::LineClamp(text.line_clamp),
			Prop::Underline(text.underline),
			Prop::Strikethrough(text.strikethrough),
			Prop::TextBackground(text.background),
			Prop::TextRuns(text.runs.as_runs()),
			Prop::ImageSource(&image.source),
			Prop::ObjectFit(image.object_fit),
			Prop::Grayscale(image.grayscale),
			Prop::SvgDocument(svg),
			Prop::Focusable(*focusable),
		]
	}
}

impl Default for NodeProps {
	/// The value each prop has on the host until it is set, and again after it is reset.
	fn default() -> Self {
		Self {
			style: StyleProps::lower(&Style::default(), None),
			text: TextProps::lower(StyledText::new(""), &TextStyle::default()),
			clickable: false,
			pointer_events: wire::PointerEvents::None,
			list_alignment: wire::ListAlignment::Top,
			image: ImageProps {
				source: SharedString::default(),
				object_fit: wire::ObjectFit::Contain,
				grayscale: false,
			},
			focusable: false,
			svg: SharedString::default(),
		}
	}
}

impl StyleProps {
	fn lower(style: &Style, pressed_style: Option<&Style>) -> Self {
		let background = background(style.background.as_ref());
		let pressed_background = pressed_style
			.map(|pressed| self::background(pressed.background.as_ref()))
			.filter(|&pressed| pressed != background);
		Self {
			display: match style.display {
				Display::Block => wire::Display::Block,
				Display::Flex => wire::Display::Flex,
				Display::None => wire::Display::None,
			},
			flex_direction: match style.flex_direction {
				FlexDirection::Row => wire::FlexDirection::Row,
				FlexDirection::Column => wire::FlexDirection::Column,
				FlexDirection::RowReverse => wire::FlexDirection::RowReverse,
				FlexDirection::ColumnReverse => wire::FlexDirection::ColumnReverse,
			},
			flex_grow: style.flex_grow,
			flex_shrink: style.flex_shrink,
			width: length(style.size.width),
			height: length(style.size.height),
			padding_top: definite_length(style.padding.top),
			padding_right: definite_length(style.padding.right),
			padding_bottom: definite_length(style.padding.bottom),
			padding_left: definite_length(style.padding.left),
			background,
			pressed_background,
		}
	}
}

impl TextProps {
	fn lower(text: StyledText, style: &TextStyle) -> Self {
		let (text, runs, images) = text.into_runs(style);
		let size = dp(style.font_size);
		let mut props = Self {
			text,
			color: rgba(style.color),
			size,
			weight: style.font_weight.0,
			italic: style.font_style != FontStyle::Normal,
			family: style.font_family.clone(),
			line_height: match style.line_height {
				DefiniteLength::Fraction(fraction) => fraction,
				DefiniteLength::Absolute(_) if size == 0. => 0.,
				DefiniteLength::Absolute(height) => dp(height) / size,
			},
			align: match style.text_align {
				TextAlign::Left => wire::TextAlign::Start,
				TextAlign::Center => wire::TextAlign::Center,
				TextAlign::Right => wire::TextAlign::End,
			},
			wrap: style.white_space == WhiteSpace::Normal,
			ellipsis: style.text_overflow.is_some(),
			// A host counts lines in a signed integer.
			line_clamp: style
				.line_clamp
				.map(|lines| i32::try_from(lines).unwrap_or(i32::MAX).cast_unsigned()),
			underline: style.underline.is_some(),
			strikethrough: style.strikethrough.is_some(),
			background: text_background(style.background_color),
			runs: wire::TextRunsBuf::default(),
		};
		let own = [style.to_run(props.text.len())];
		props.runs = props.lower_runs(runs.as_deref().unwrap_or(&own), &images);
		props
	}

	/// The parts of `runs`, which are as long as the text together, that are not in the text's
	/// own style, each with what it has of another, and `images` in the place of the parts of the
	/// text they take. A part of a run that an image takes is not sent.
	fn lower_runs(
		&self, runs: &[TextRun], images: &[(Range<usize>, InlineImage)],
	) -> wire::TextRunsBuf {
		let mut lowered = wire::TextRunsBuf::default();
		// A host counts a text in UTF-16 code units. The offsets are asked for in order.
		let mut counted = (0, 0);
		let mut units = |byte: usize| {
			let (from, units) = &mut counted;
			let counting = self.text.get(*from..byte).expect(
				"a `StyledText` checks its runs, its highlights and its inline images against its text",
			);
			*units += u32::try_from(counting.encode_utf16().count())
				.expect("a text on the wire is shorter than 4 GiB");
			*from = byte;
			*units
		};
		let mut images = images.iter().peekable();
		let mut start = 0;
		for run in runs {
			let end = start + run.len;
			let unstyled = wire::TextRun::new(0, 0);
			let style = wire::TextRun {
				text_color: other_than(&self.color, rgba(run.color)),
				text_background: other_than(
					&self.background,
					text_background(run.background_color),
				),
				font_weight: other_than(&self.weight, run.font.weight.0),
				font_italic: other_than(&self.italic, run.font.style != FontStyle::Normal),
				font_family: other_than(&self.family.as_str(), run.font.family.as_str()),
				underline: other_than(&self.underline, run.underline.is_some()),
				strikethrough: other_than(&self.strikethrough, run.strikethrough.is_some()),
				..unstyled
			};
			let mut from = start;
			while from < end {
				match images.peek() {
					Some((range, image)) if range.start <= from => {
						if range.start == from {
							let source = image.source.location();
							lowered.push(&wire::TextRun {
								image: Some(wire::InlineImage {
									source: &source,
									width: image.size.width.into(),
									height: image.size.height.into(),
								}),
								..wire::TextRun::new(units(range.start), units(range.end))
							});
						}
						if range.end > end {
							break;
						}
						from = range.end;
						images.next();
					}
					next => {
						let to = next.map_or(end, |(range, _)| range.start.min(end));
						if style != unstyled {
							lowered.push(&wire::TextRun {
								start: units(from),
								end: units(to),
								..style
							});
						}
						from = to;
					}
				}
			}
			start = end;
		}
		lowered
	}
}

/// `of_run` if it is not what the text has, and `None` if it is, which leaves the run to the
/// text's own.
fn other_than<T: PartialEq>(own: &T, of_run: T) -> Option<T> {
	(of_run != *own).then_some(of_run)
}

fn text_background(color: Option<Hsla>) -> wire::Rgba {
	rgba(color.unwrap_or_else(transparent_black))
}

fn length(length: Length) -> wire::Length {
	match length {
		Length::Auto => wire::Length::Auto,
		Length::Definite(length) => definite_length(length).into(),
	}
}

fn definite_length(length: DefiniteLength) -> wire::DefiniteLength {
	match length {
		DefiniteLength::Absolute(length) => wire::DefiniteLength::Dp(dp(length)),
		DefiniteLength::Fraction(fraction) => wire::DefiniteLength::Fraction(fraction),
	}
}

fn dp(length: AbsoluteLength) -> f32 {
	length.to_pixels(REM_SIZE).into()
}

fn rgba(color: Hsla) -> wire::Rgba {
	let Rgba { r, g, b, a } = color.into();
	wire::Rgba(u32::from_be_bytes([r, g, b, a].map(channel)))
}

/// Rounds to the nearest of a channel's 256 steps. GPUI's `u32::from(Rgba)` truncates, which
/// darkens a color that was converted through `Hsla` by a step.
fn channel(value: f32) -> u8 {
	#[expect(
		clippy::cast_possible_truncation,
		clippy::cast_sign_loss,
		reason = "the value is clamped to 0..=255 first"
	)]
	let step = (value.clamp(0., 1.) * 255.).round() as u8;
	step
}

/// Only a solid color has a wire value. A gradient or a pattern is sent as no fill, which is the
/// same on the wire as a transparent one.
fn background(fill: Option<&Fill>) -> wire::Rgba {
	match fill {
		Some(Fill::Color(background)) if background.tag == BackgroundTag::Solid => {
			rgba(background.solid)
		}
		Some(Fill::Color(_)) | None => rgba(transparent_black()),
	}
}

#[cfg(test)]
mod tests {
	use gpui_native_wire::PropId;

	use super::*;

	#[test]
	fn the_default_style_lowers_to_the_wire_defaults() {
		let defaults = NodeProps::default();
		let wire_defaults: Vec<Prop<'_>> =
			PropId::ALL.iter().map(|id| id.default_value()).collect();
		assert_eq!(
			defaults.props().as_slice(),
			wire_defaults,
			"a host gives a new node the wire defaults, so the engine sends only what differs"
		);
	}
}
