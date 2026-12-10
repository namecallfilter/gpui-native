//! The Rust half of the Android host: the natives of the `Bridge` class in the host AAR.
//!
//! The first host to attach or the first call of one of the app's methods starts the app thread, which
//! lives as long as the process does. From then on a panic on any thread is written to logcat and aborts
//! the process.

mod app_thread;
mod bridge;
mod turn_times;
