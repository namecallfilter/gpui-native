//! Generates the Kotlin host's copy of the wire constants and checks that the checked-in file is
//! current. To rewrite the file after changing a table:
//!
//! ```text
//! GPUI_NATIVE_BLESS=1 cargo test -p gpui-native-wire kotlin
//! ```

use std::fmt::Write;
use std::{env, fs};

use crate::batch::{NodeKind, OpCode, WIRE_VERSION};
use crate::prop::{self, PropId};
use crate::value::{Display, FlexDirection, LengthTag};

const PATH: &str = concat!(
	env!("CARGO_MANIFEST_DIR"),
	"/../../android/host/src/main/kotlin/io/github/namecallfilter/gpui/Wire.kt"
);

const TABLES: &[(&str, &[(&str, u16)])] = &[
	("OpCode", OpCode::VARIANTS),
	("NodeKind", NodeKind::VARIANTS),
	("PropId", PropId::VARIANTS),
	("LengthTag", LengthTag::VARIANTS),
	("Display", Display::VARIANTS),
	("FlexDirection", FlexDirection::VARIANTS),
];

fn generate() -> String {
	let mut kotlin = format!(
		"// Generated from the tables in crates/wire. Do not edit: see crates/wire/src/kotlin.rs.\n\
		 package io.github.namecallfilter.gpui\n\n\
		 internal object Wire {{\n\
		 \tconst val VERSION = {WIRE_VERSION}\n\
		 \tconst val PROP_END = {}\n\
		 \tconst val PROP_RESET = {:#x}\n",
		prop::END,
		prop::RESET,
	);
	for (table, variants) in TABLES {
		write!(kotlin, "\n\tobject {table} {{\n").expect("writing to a String cannot fail");
		for (variant, code) in *variants {
			let name = screaming_snake_case(variant);
			writeln!(kotlin, "\t\tconst val {name} = {code}")
				.expect("writing to a String cannot fail");
		}
		kotlin.push_str("\t}\n");
	}
	kotlin.push_str("}\n");
	kotlin
}

fn screaming_snake_case(camel_case: &str) -> String {
	let mut name = String::new();
	for (index, letter) in camel_case.char_indices() {
		if index > 0 && letter.is_ascii_uppercase() {
			name.push('_');
		}
		name.push(letter.to_ascii_uppercase());
	}
	name
}

#[test]
fn the_checked_in_kotlin_constants_match_the_tables() {
	let generated = generate();
	if env::var_os("GPUI_NATIVE_BLESS").is_some() {
		fs::write(PATH, &generated).unwrap();
	}
	let checked_in = fs::read_to_string(PATH).unwrap();
	assert!(
		checked_in == generated,
		"Wire.kt is out of date with the wire tables. If the change is meant, give it a new \
		 `WIRE_VERSION` when a built host could read it, and rerun this test with \
		 GPUI_NATIVE_BLESS=1.\n\nExpected:\n{generated}"
	);
}
