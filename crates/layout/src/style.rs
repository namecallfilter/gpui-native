use gpui_native_wire::{self as wire, DefiniteLength, Length, Prop};
use taffy::{Dimension, Display, FlexDirection, LengthPercentage, Style};

/// What a prop means to layout.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub(crate) enum Effect {
	/// Layout does not depend on the prop.
	None,
	/// The prop is part of the node's style.
	Style,
	/// The prop changes what a measured node measures.
	Content,
	/// The prop says which image an image node shows.
	Image,
}

/// Sets `prop` in `style` if it is a layout prop, and says which kind of prop it is.
///
/// Lengths in dp become pixels at `density` pixels to the dp.
pub(crate) fn apply(style: &mut Style, prop: Prop<'_>, density: f32) -> Effect {
	match prop {
		Prop::Display(display) => {
			style.display = match display {
				wire::Display::Block => Display::Block,
				wire::Display::Flex => Display::Flex,
				wire::Display::None => Display::None,
			};
		}
		Prop::FlexDirection(direction) => {
			style.flex_direction = match direction {
				wire::FlexDirection::Row => FlexDirection::Row,
				wire::FlexDirection::Column => FlexDirection::Column,
				wire::FlexDirection::RowReverse => FlexDirection::RowReverse,
				wire::FlexDirection::ColumnReverse => FlexDirection::ColumnReverse,
			};
		}
		Prop::FlexGrow(grow) => style.flex_grow = grow,
		Prop::FlexShrink(shrink) => style.flex_shrink = shrink,
		Prop::Width(width) => style.size.width = dimension(width, density),
		Prop::Height(height) => style.size.height = dimension(height, density),
		Prop::PaddingTop(padding) => style.padding.top = length_percentage(padding, density),
		Prop::PaddingRight(padding) => style.padding.right = length_percentage(padding, density),
		Prop::PaddingBottom(padding) => style.padding.bottom = length_percentage(padding, density),
		Prop::PaddingLeft(padding) => style.padding.left = length_percentage(padding, density),
		Prop::Text(_)
		| Prop::TextSize(_)
		| Prop::FontWeight(_)
		| Prop::FontItalic(_)
		| Prop::FontFamily(_)
		| Prop::LineHeight(_)
		| Prop::TextWrap(_)
		| Prop::TextEllipsis(_)
		| Prop::LineClamp(_)
		| Prop::TextRuns(_) => return Effect::Content,
		Prop::ImageSource(_) => return Effect::Image,
		Prop::Background(_)
		| Prop::TextColor(_)
		| Prop::Clickable(_)
		| Prop::PressedBackground(_)
		| Prop::PointerEvents(_)
		| Prop::ListAlignment(_)
		| Prop::TextAlign(_)
		| Prop::Underline(_)
		| Prop::Strikethrough(_)
		| Prop::TextBackground(_)
		| Prop::ObjectFit(_)
		| Prop::Grayscale(_)
		| Prop::SvgDocument(_)
		| Prop::Focusable(_) => return Effect::None,
	}
	Effect::Style
}

fn dimension(length: Length, density: f32) -> Dimension {
	match length {
		Length::Auto => Dimension::auto(),
		Length::Dp(dp) => Dimension::length(dp * density),
		Length::Fraction(fraction) => Dimension::percent(fraction),
	}
}

fn length_percentage(length: DefiniteLength, density: f32) -> LengthPercentage {
	match length {
		DefiniteLength::Dp(dp) => LengthPercentage::length(dp * density),
		DefiniteLength::Fraction(fraction) => LengthPercentage::percent(fraction),
	}
}
