//! A story's artwork, as the feed and the chat's sheet show it.

use gpui::components::ColorScheme;
use gpui::native::{ImageCachePolicy, ImageElement};
use gpui::prelude::*;
use gpui::{Div, Img, ObjectFit, div, img};

use crate::content::Story;

/// The story's artwork, covering its element, on a placeholder color until it loads. The
/// artwork is in the APK, so the image loader keeps it in memory only.
pub fn picture(story: &Story, scheme: &ColorScheme) -> Img {
	img(story.image())
		.object_fit(ObjectFit::Cover)
		.cache_policy(ImageCachePolicy::Memory)
		.bg(scheme.surface_container_highest)
}

/// The story's artwork in a box as wide as its element and `aspect` times less tall. An image is
/// as tall as its picture is, so the box keeps the aspect and the image fills it.
pub fn framed(story: &Story, aspect: f32, scheme: &ColorScheme) -> Div {
	let mut frame = div()
		.relative()
		.overflow_hidden()
		.child(picture(story, scheme).absolute().inset_0().size_full());
	frame.style().aspect_ratio = Some(aspect);
	frame
}
