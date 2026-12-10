//! What the app asks of Android's picture-in-picture. The host registers the methods and the stream
//! here itself.

use serde::Serialize;

use crate::native::{HostMethod, HostStream};

#[derive(Serialize)]
pub(super) struct EnterPictureInPicture {
	pub(super) aspect_ratio: f32,
}

impl HostMethod for EnterPictureInPicture {
	type Output = bool;

	const NAME: &'static str = "gpui.enter_picture_in_picture";
}

#[derive(Serialize)]
pub(super) struct SetPictureInPictureOnLeave {
	pub(super) aspect_ratio: Option<f32>,
}

impl HostMethod for SetPictureInPictureOnLeave {
	type Output = ();

	const NAME: &'static str = "gpui.set_picture_in_picture_on_leave";
}

#[derive(Serialize)]
pub(super) struct PictureInPictureChanges;

impl HostStream for PictureInPictureChanges {
	type Item = bool;

	const NAME: &'static str = "gpui.picture_in_picture_changes";
}
