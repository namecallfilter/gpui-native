use std::{panic, process, thread};

use android_logger::Config;
use jni::objects::{Global, JClass};
use jni::{JValue, JavaVM, jni_sig, jni_str};
use log::LevelFilter;

use crate::native::{self, EventSender, Host};

// SAFETY: `android_entry!` is what defines this symbol, as a safe function of this signature.
unsafe extern "Rust" {
	safe fn gpui_native_android_main();
}

/// The Kotlin `Bridge` class, as the app thread reaches it.
struct Bridge {
	vm: JavaVM,
	class: Global<JClass<'static>>,
}

impl Host for Bridge {
	fn submit(&mut self, batch: Vec<u8>) {
		self.vm
			.attach_current_thread(|env| {
				let batch = env.byte_array_from_slice(&batch)?;
				env.call_static_method(&self.class, jni_str!("submit"), jni_sig!("([B)V"), &[
					JValue::Object(&batch),
				])
				.map(drop)
			})
			.expect("`Bridge.submit` only posts the batch to the main thread");
	}
}

/// Starts the app thread and returns the sender of its queue. `class` is the Kotlin `Bridge`.
pub(super) fn start(vm: JavaVM, class: Global<JClass<'static>>) -> EventSender {
	android_logger::init_once(
		Config::default()
			.with_max_level(LevelFilter::Info)
			.with_tag("gpui"),
	);
	panic::set_hook(Box::new(|panic| {
		log::error!("{panic}");
		process::abort();
	}));

	let (sender, queue) = native::event_queue();
	thread::Builder::new()
		.name("gpui-app".to_owned())
		.spawn(move || {
			native::connect(Bridge { vm, class }, queue);
			gpui_native_android_main();
			panic!("the function given to `android_entry!` returned without running an app");
		})
		.expect("the process can start one more thread");
	sender
}
