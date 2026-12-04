#!/usr/bin/env bash
set -euxo pipefail

cargo +nightly fmt --all -- --check
cargo clippy --workspace --all-targets --all-features -- -D warnings
cargo clippy --workspace -- -D warnings
# Clippy does not see that a `const` thread local is one on a target without native thread locals.
cargo clippy --workspace --target aarch64-linux-android -- -D warnings -A clippy::missing_const_for_thread_local
RUSTDOCFLAGS="-D warnings" cargo doc --no-deps --workspace
cargo test --workspace --all-features
