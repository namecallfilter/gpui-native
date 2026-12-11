//! Shows a gpui-native app's screen on a desktop, without Android: the app runs in a
//! [`TestApp`], and [`Preview::svg`] draws what it sent its host as an SVG document, which a
//! browser opens and a test can compare.
//!
//! The screen is laid out by the layout that the host runs, at one device pixel to the dp. Each
//! node's background, border, corners, opacity and text are drawn, and a node that is hidden or
//! not displayed is not. Text is measured with an average width for each character, so its lines
//! can break elsewhere than on a device, and it is drawn at the start of each line, upright, plain
//! and whole, in a sans-serif font. Images, SVGs, canvases, native views, list rows, overlays,
//! shadows, gradients, transforms and the runs of a text are not drawn, and a prop that a driven
//! value moves keeps the value it was set to.
//!
//! A debug build of the engine takes more stack than the 1 MiB that Windows gives a main thread,
//! so a preview runs on a spawned thread, as a test does and as Android runs the app.
//!
//! ```
//! use gpui::prelude::*;
//! use gpui::{Window, WindowOptions, div, rgb};
//! use gpui_native_preview::Preview;
//!
//! struct Screen;
//!
//! impl Render for Screen {
//! 	fn render(&mut self, _window: &mut Window, _cx: &mut Context<Self>) -> impl IntoElement {
//! 		div().size_full().bg(rgb(0x1e_1f22)).child("Hello")
//! 	}
//! }
//!
//! let svg = std::thread::spawn(|| {
//! 	let mut preview = Preview::new(200., 100.);
//! 	preview
//! 		.app()
//! 		.update(|cx| cx.open_window(WindowOptions::default(), |_, cx| cx.new(|_| Screen)))
//! 		.expect("the app has no window yet");
//! 	preview.svg()
//! })
//! .join()
//! .expect("the preview does not panic");
//! assert!(svg.contains(">Hello</text>"));
//! ```

mod look;
mod scene;

use gpui::native::{Environment, TestApp};
use gpui::{px, size};
use gpui_native_layout::Size;
use gpui_native_wire::Batch;

use crate::scene::Scene;

/// An app on a screen of a given size, whose screen can be drawn as an SVG document at any time.
pub struct Preview {
	app: TestApp,
	scene: Scene,
	screen: Size<f32>,
}

impl Preview {
	/// Creates an app with no window, on a screen `width` dp wide and `height` dp tall.
	#[must_use]
	pub fn new(width: f32, height: f32) -> Self {
		let mut app = TestApp::new();
		app.environment_changed(Environment {
			viewport_size: size(px(width), px(height)),
			..Environment::default()
		});
		Self {
			app,
			scene: Scene::default(),
			screen: Size { width, height },
		}
	}

	/// The app, to open a window in and to send host events to. Its batches are the preview's to
	/// take.
	pub fn app(&mut self) -> &mut TestApp {
		&mut self.app
	}

	/// Draws the screen as the app last left it, as an SVG document as large as the screen.
	///
	/// # Panics
	///
	/// Panics if the app sent a batch that is not well formed.
	#[must_use]
	pub fn svg(&mut self) -> String {
		for bytes in self.app.take_batches() {
			let batch = Batch::parse(&bytes).expect("the engine writes well-formed batches");
			self.scene.apply(&batch);
		}
		self.scene.svg(self.screen)
	}
}
