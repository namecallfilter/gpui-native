//! A gpui-native app that uses what Android offers through intents: it asks for the permission to read
//! the user's contacts, lets the user pick photos and a file in the system's pickers, shares the photos
//! that were picked, or a text if none were, and shows the last link that opened it. The example's
//! manifest names the permission and has links of the scheme `gpui-intents` open the app.

use std::collections::BTreeMap;

use gpui::native::{
	AppExt, CheckPermissions, HostCall, HostError, Intents, MediaKind, PermissionStatus, PickFiles,
	PickMedia, RequestPermissions, SafeAreaElement, Share,
};
use gpui::prelude::*;
use gpui::{
	App, Application, ClickEvent, Result, SharedString, Task, Window, WindowHandle, WindowOptions,
	black, div, img, px, rgb, white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// The permission that the app asks for.
pub const CONTACTS: &str = "android.permission.READ_CONTACTS";

/// The app's one screen.
pub struct Screen {
	contacts: SharedString,
	photos: Vec<String>,
	photos_line: SharedString,
	file: SharedString,
	shared: SharedString,
	links: usize,
	link: SharedString,
}

impl Screen {
	fn new(cx: &mut Context<Self>) -> Self {
		let check = cx.call_host(&CheckPermissions {
			permissions: &[CONTACTS],
		});
		show(cx, check, Self::show_contacts);
		follow_links(cx);
		Self {
			contacts: "Contacts".into(),
			photos: Vec::new(),
			photos_line: "Photos: not picked".into(),
			file: "File: not picked".into(),
			shared: "Nothing shared".into(),
			links: 0,
			link: "No link".into(),
		}
	}

	fn ask_for_contacts(cx: &mut Context<Self>) {
		let request = cx.call_host(&RequestPermissions {
			permissions: &[CONTACTS],
		});
		show(cx, request, Self::show_contacts);
	}

	fn show_contacts(&mut self, statuses: Result<BTreeMap<String, PermissionStatus>, HostError>) {
		self.contacts = match statuses.map(|statuses| statuses[CONTACTS]) {
			Ok(PermissionStatus::Granted) => "Contacts: granted".into(),
			Ok(PermissionStatus::ShowRationale) => "Contacts: denied, and to be explained".into(),
			Ok(PermissionStatus::Denied) => "Contacts: denied".into(),
			Err(error) => format!("Contacts: {error}").into(),
		};
	}

	fn pick_photos(cx: &mut Context<Self>) {
		let pick = cx.call_host(&PickMedia {
			kind: MediaKind::Images,
			limit: 3,
		});
		show(cx, pick, |screen, photos| match photos {
			Ok(photos) => {
				screen.photos_line = format!("Photos: {} picked", photos.len()).into();
				screen.photos = photos;
			}
			Err(error) => screen.photos_line = format!("Photos: {error}").into(),
		});
	}

	fn pick_file(cx: &mut Context<Self>) {
		let pick = cx.call_host(&PickFiles {
			mime_types: &["text/*", "application/pdf"],
			multiple: false,
		});
		show(cx, pick, |screen, files| {
			screen.file = match files.as_deref() {
				Ok([file, ..]) => format!("File: {file}").into(),
				Ok([]) => "File: none picked".into(),
				Err(error) => format!("File: {error}").into(),
			};
		});
	}

	fn share(&self, cx: &mut Context<Self>) {
		let uris: Vec<&str> = self.photos.iter().map(String::as_str).collect();
		let share = cx.call_host(&if uris.is_empty() {
			Share::Text("Shared from gpui-native")
		} else {
			Share::Files {
				uris: &uris,
				mime_type: "image/*",
			}
		});
		show(cx, share, |screen, shared| {
			screen.shared = match shared {
				Ok(()) => "Share sheet opened".into(),
				Err(error) => format!("Share: {error}").into(),
			};
		});
	}
}

/// Gives the screen what `call` returns with `show`.
fn show<T: 'static>(
	cx: &mut Context<Screen>, call: HostCall<T>,
	show: impl FnOnce(&mut Screen, Result<T, HostError>) + 'static,
) where
	HostCall<T>: Future<Output = Result<T, HostError>>,
{
	cx.spawn(async move |screen, cx| {
		let result = call.await;
		screen.update(cx, |screen, cx| {
			show(screen, result);
			cx.notify();
		})
	})
	.detach_and_log_err(cx);
}

/// Shows each link that opens the app, from the one that started it.
fn follow_links(cx: &mut Context<Screen>) {
	let mut intents = cx.open_host_stream(&Intents);
	let followed: Task<Result<()>> = cx.spawn(async move |screen, cx| {
		while let Some(intent) = intents.next().await {
			let Some(link) = intent?.data else {
				continue;
			};
			screen.update(cx, |screen, cx| {
				screen.links += 1;
				screen.link = format!("Link {}: {link}", screen.links).into();
				cx.notify();
			})?;
		}
		Ok(())
	});
	followed.detach_and_log_err(cx);
}

impl Render for Screen {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let photos = self
			.photos
			.iter()
			.map(|photo| img(photo.clone()).size(px(64.)));
		div()
			.flex()
			.flex_col()
			.items_start()
			.gap_y(px(8.))
			.size_full()
			.safe_area_padding()
			.p(px(16.))
			.bg(white())
			.text_color(black())
			.child(self.link.clone())
			.child(self.contacts.clone())
			.child(button(cx, "Ask for contacts", |_, cx| {
				Self::ask_for_contacts(cx);
			}))
			.child(self.photos_line.clone())
			.child(button(cx, "Pick photos", |_, cx| Self::pick_photos(cx)))
			.child(self.file.clone())
			.child(button(cx, "Pick a file", |_, cx| Self::pick_file(cx)))
			.child(self.shared.clone())
			.child(button(cx, "Share", Self::share))
			.child(div().flex().gap_x(px(8.)).children(photos))
	}
}

/// A button labelled `label` that has the screen do `click`.
fn button(
	cx: &mut Context<Screen>, label: &'static str, click: fn(&Screen, &mut Context<Screen>),
) -> impl IntoElement + use<> {
	div()
		.id(label)
		.p(px(12.))
		.bg(rgb(0x58_65f2))
		.text_color(white())
		.child(label)
		.on_click(cx.listener(move |screen: &mut Screen, _: &ClickEvent, _, cx| click(screen, cx)))
}

/// Opens the app's window, which shows whether the app can read the contacts and follows links.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Screen>> {
	cx.open_window(WindowOptions::default(), |_, cx| cx.new(Screen::new))
}
