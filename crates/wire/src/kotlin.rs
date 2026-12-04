//! Generates the Kotlin host's copy of the wire constants and checks that the checked-in file is
//! current. To rewrite the file after changing a table:
//!
//! ```text
//! GPUI_NATIVE_BLESS=1 cargo test -p gpui-native-wire kotlin
//! ```

use std::fmt::Write;
use std::{env, fs};

use crate::batch::{NodeKind, OpCode, WIRE_VERSION};
use crate::click_source::ClickSource;
use crate::pointer_phase::PointerPhase;
use crate::prop::{self, PropChange, PropId};
use crate::value::{Display, FlexDirection, LengthTag, ListAlignment, PointerEvents, TextAlign};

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
	("PointerEvents", PointerEvents::VARIANTS),
	("ListAlignment", ListAlignment::VARIANTS),
	("TextAlign", TextAlign::VARIANTS),
	("ClickSource", ClickSource::VARIANTS),
	("PointerPhase", PointerPhase::VARIANTS),
];

/// How a value of one wire type crosses into Kotlin.
#[derive(Clone, Copy)]
enum Shape {
	Bool,
	/// A one-byte code, passed as an `Int`.
	Code,
	Float,
	/// A `LengthTag` and a number, which is 0 for an automatic length.
	Length,
	/// The color's `0xRRGGBBAA` bits, passed as an `Int`.
	Rgba,
	/// An [`Rgba`](Self::Rgba), or `null`.
	OptionalRgba,
	/// A `u32`, passed as an `Int`, or `null`.
	OptionalCount,
	Text,
}

impl Shape {
	fn of(value_type: &str) -> Self {
		match value_type {
			"bool" => Self::Bool,
			"Display" | "FlexDirection" | "PointerEvents" | "ListAlignment" | "TextAlign" => {
				Self::Code
			}
			"f32" => Self::Float,
			"Length" | "DefiniteLength" => Self::Length,
			"Rgba" => Self::Rgba,
			"Option<Rgba>" => Self::OptionalRgba,
			"Option<u32>" => Self::OptionalCount,
			"&'text str" => Self::Text,
			other => panic!("teach `Shape` how Kotlin takes a `{other}`"),
		}
	}

	fn parameters(self) -> &'static str {
		match self {
			Self::Bool => "value: Boolean",
			Self::Code => "value: Int",
			Self::Float => "value: Float",
			Self::Length => "tag: Int, value: Float",
			Self::Rgba => "rgba: Int",
			Self::OptionalRgba => "rgba: Int?",
			Self::OptionalCount => "value: Int?",
			Self::Text => "value: String",
		}
	}

	/// The Kotlin statement that reads a value from `buffer` and passes it to `method`.
	fn read(self, method: &str) -> String {
		match self {
			Self::Bool => format!("{method}(buffer.get().toInt() != 0)"),
			Self::Code => format!("{method}(buffer.get().toInt())"),
			Self::Float => format!("{method}(buffer.getFloat())"),
			Self::Length => format!("readLength(buffer) {{ tag, value -> {method}(tag, value) }}"),
			Self::Rgba => format!("{method}(buffer.getInt())"),
			Self::OptionalRgba | Self::OptionalCount => {
				format!("{method}(if (buffer.get().toInt() != 0) buffer.getInt() else null)")
			}
			Self::Text => format!("{method}(readString(buffer))"),
		}
	}

	/// The Kotlin arguments for the value encoded in `bytes`.
	fn arguments(self, bytes: &[u8]) -> String {
		let float = |bytes: &[u8]| {
			let bytes = bytes.try_into().expect("a float is four bytes");
			format!("{:?}f", f32::from_le_bytes(bytes))
		};
		match self {
			Self::Bool => (bytes[0] != 0).to_string(),
			Self::Code => bytes[0].to_string(),
			Self::Float => float(bytes),
			Self::Length => match bytes {
				[tag] => format!("{tag}, 0f"),
				[tag, number @ ..] => format!("{tag}, {}", float(number)),
				[] => panic!("a length starts with its tag"),
			},
			Self::Rgba => {
				let bits = u32::from_le_bytes(bytes.try_into().expect("a color is four bytes"));
				bits.cast_signed().to_string()
			}
			Self::OptionalRgba | Self::OptionalCount => match bytes {
				[0] => "null".to_owned(),
				[_, bits @ ..] => Self::Rgba.arguments(bits),
				[] => panic!("an option starts with whether it has a value"),
			},
			Self::Text => {
				let text = str::from_utf8(&bytes[4..]).expect("the encoder writes UTF-8");
				assert!(
					!text.contains(['$', '\\', '"']),
					"escape the default text for Kotlin"
				);
				format!("\"{text}\"")
			}
		}
	}
}

fn generate() -> String {
	let mut kotlin = format!(
		"// Generated from the tables in crates/wire. Do not edit: see crates/wire/src/kotlin.rs.\n\
		 package io.github.namecallfilter.gpui\n\n\
		 import java.nio.ByteBuffer\n\n\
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
	kotlin.push_str(&prop_reader());
	kotlin.push_str("}\n");
	kotlin
}

/// The Kotlin class a host extends to be given each prop's value with its own type. A prop the
/// host does not handle is then a compile error there.
fn prop_reader() -> String {
	let mut methods = Vec::new();
	let mut reads = Vec::new();
	let mut resets = Vec::new();
	let mut reset_all = Vec::new();
	for ((id, (variant, _)), value_type) in PropId::ALL
		.iter()
		.zip(PropId::VARIANTS)
		.zip(PropId::VALUE_TYPES)
	{
		let shape = Shape::of(value_type);
		let method = lower_camel_case(variant);
		let constant = screaming_snake_case(variant);
		let mut default = Vec::new();
		PropChange::Set(id.default_value()).write(&mut default);
		let default = shape.arguments(&default[2..]);

		methods.push(format!(
			"\t\tabstract fun {method}({})\n",
			shape.parameters()
		));
		reads.push(format!(
			"\t\t\t\tPropId.{constant} -> {}\n",
			shape.read(&method)
		));
		resets.push(format!(
			"\t\t\t\tPropId.{constant} -> {method}({default})\n"
		));
		reset_all.push(format!("\t\t\t{method}({default})\n"));
	}
	format!(
		"\n\t/**\n\
		 \t * Is given the value of each prop. A length is its [LengthTag] and its number, which is 0 \
		 for an\n\
		 \t * automatic one. A color is its `0xRRGGBBAA` bits, or null where a prop can have none.\n\
		 \t */\n\
		 \tabstract class PropReader {{\n\
		 {methods}\n\
		 \t\t/** Reads the value of prop [id] from [buffer], which is little-endian, and passes it \
		 on. */\n\
		 \t\tfun read(id: Int, buffer: ByteBuffer) {{\n\
		 \t\t\twhen (id) {{\n\
		 {reads}\
		 \t\t\t\telse -> throw IllegalArgumentException(\"unknown prop $id\")\n\
		 \t\t\t}}\n\
		 \t\t}}\n\n\
		 \t\t/** Passes on the default of prop [id]. */\n\
		 \t\tfun reset(id: Int) {{\n\
		 \t\t\twhen (id) {{\n\
		 {resets}\
		 \t\t\t\telse -> throw IllegalArgumentException(\"unknown prop $id\")\n\
		 \t\t\t}}\n\
		 \t\t}}\n\n\
		 \t\t/** Passes on the default of every prop, which is what a new node has. */\n\
		 \t\tfun resetAll() {{\n\
		 {reset_all}\
		 \t\t}}\n\
		 \t}}\n\n\
		 \tprivate fun readString(buffer: ByteBuffer): String {{\n\
		 \t\tval bytes = ByteArray(buffer.getInt())\n\
		 \t\tbuffer.get(bytes)\n\
		 \t\treturn String(bytes, Charsets.UTF_8)\n\
		 \t}}\n\n\
		 \tprivate inline fun readLength(buffer: ByteBuffer, take: (Int, Float) -> Unit) {{\n\
		 \t\tval tag = buffer.get().toInt()\n\
		 \t\ttake(tag, if (tag == LengthTag.AUTO) 0f else buffer.getFloat())\n\
		 \t}}\n",
		methods = methods.concat(),
		reads = reads.concat(),
		resets = resets.concat(),
		reset_all = reset_all.concat(),
	)
}

fn lower_camel_case(camel_case: &str) -> String {
	let mut name = camel_case.to_owned();
	name[..1].make_ascii_lowercase();
	name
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
