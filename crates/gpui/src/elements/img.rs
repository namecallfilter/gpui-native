// Adapted from gpui 0.2.2, `src/elements/img.rs`.

use std::path::{Path, PathBuf};
use std::str::FromStr;
use std::sync::Arc;

use http::Uri;

use crate::element::seal::Sealed;
use crate::element::{ElementKind, NodeElement};
use crate::{
	AnyElement, Element, InteractiveElement, Interactivity, IntoElement, ObjectFit, Resource,
	SharedString, SharedUri, Stateful, StyleRefinement, Styled,
};

/// A source of image content.
#[derive(Debug, Clone, PartialEq, Eq, Hash)]
#[non_exhaustive]
pub enum ImageSource {
	/// The image content will be loaded from some resource location.
	Resource(Resource),
}

impl ImageSource {
	/// What the host loads the image from: the URI or the path of its resource. It is empty,
	/// which is no image, for a resource that is embedded and for a path that is not UTF-8.
	pub(crate) fn location(&self) -> &str {
		match self {
			Self::Resource(Resource::Uri(uri)) => uri,
			Self::Resource(Resource::Path(path)) => path.to_str().unwrap_or(""),
			Self::Resource(Resource::Embedded(_)) => "",
		}
	}
}

fn is_uri(uri: &str) -> bool {
	Uri::from_str(uri).is_ok()
}

impl From<SharedUri> for ImageSource {
	fn from(value: SharedUri) -> Self {
		Self::Resource(Resource::Uri(value))
	}
}

impl<'a> From<&'a str> for ImageSource {
	fn from(s: &'a str) -> Self {
		if is_uri(s) {
			Self::Resource(Resource::Uri(s.to_owned().into()))
		} else {
			Self::Resource(Resource::Embedded(s.to_owned().into()))
		}
	}
}

impl From<String> for ImageSource {
	fn from(s: String) -> Self {
		if is_uri(&s) {
			Self::Resource(Resource::Uri(s.into()))
		} else {
			Self::Resource(Resource::Embedded(s.into()))
		}
	}
}

impl From<SharedString> for ImageSource {
	fn from(s: SharedString) -> Self {
		s.as_ref().into()
	}
}

impl From<&Path> for ImageSource {
	fn from(value: &Path) -> Self {
		Self::Resource(value.to_path_buf().into())
	}
}

impl From<Arc<Path>> for ImageSource {
	fn from(value: Arc<Path>) -> Self {
		Self::Resource(value.into())
	}
}

impl From<PathBuf> for ImageSource {
	fn from(value: PathBuf) -> Self {
		Self::Resource(value.into())
	}
}

/// The style of an image element.
#[derive(Debug)]
pub struct ImageStyle {
	pub(crate) grayscale: bool,
	pub(crate) object_fit: ObjectFit,
}

impl Default for ImageStyle {
	fn default() -> Self {
		Self {
			grayscale: false,
			object_fit: ObjectFit::Contain,
		}
	}
}

/// Style an image element.
pub trait StyledImage: Sized {
	/// Get a mutable [`ImageStyle`] from the element.
	fn image_style(&mut self) -> &mut ImageStyle;

	/// Set the image to be displayed in grayscale.
	#[must_use]
	fn grayscale(mut self, grayscale: bool) -> Self {
		self.image_style().grayscale = grayscale;
		self
	}

	/// Set the object fit for the image.
	#[must_use]
	fn object_fit(mut self, object_fit: ObjectFit) -> Self {
		self.image_style().object_fit = object_fit;
		self
	}
}

impl StyledImage for Img {
	fn image_style(&mut self) -> &mut ImageStyle {
		&mut self.style
	}
}

impl StyledImage for Stateful<Img> {
	fn image_style(&mut self) -> &mut ImageStyle {
		&mut self.element.style
	}
}

/// An image element.
///
/// It becomes an image view on the host, which loads the image, keeps the images it has loaded
/// and shows nothing until it has this one. An image that fails to load shows nothing either.
///
/// The image is as large as its style makes it. Where that leaves its width or its height auto,
/// it is as many pixels wide or high as the image is once the host has loaded it, and nothing
/// before. If only one of the two is auto and the other is a length in pixels or rems, the image
/// keeps its ratio.
#[derive(Debug)]
pub struct Img {
	interactivity: Interactivity,
	source: ImageSource,
	style: ImageStyle,
}

/// Create a new image element.
///
/// A host loads an image from a URI, which on Android is one of the schemes `http`, `https`,
/// `file`, `content`, `android.resource` and `data`, or from a path in the file system. A string
/// is a URI if it has a scheme and a host, or is a path that starts with a slash, and names an
/// embedded resource otherwise: give a URI with no host, such as
/// `file:///android_asset/cat.png`, as a [`SharedUri`].
#[must_use]
pub fn img(source: impl Into<ImageSource>) -> Img {
	Img {
		interactivity: Interactivity::default(),
		source: source.into(),
		style: ImageStyle::default(),
	}
}

impl Styled for Img {
	fn style(&mut self) -> &mut StyleRefinement {
		&mut self.interactivity.base_style
	}
}

impl InteractiveElement for Img {
	fn interactivity(&mut self) -> &mut Interactivity {
		&mut self.interactivity
	}
}

impl Sealed for Img {}

impl Element for Img {
	fn into_any(self) -> AnyElement {
		AnyElement(ElementKind::Node(NodeElement::Img {
			interactivity: self.interactivity,
			source: self.source,
			style: self.style,
		}))
	}
}

impl IntoElement for Img {
	type Element = Self;

	fn into_element(self) -> Self::Element {
		self
	}
}
