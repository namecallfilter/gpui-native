//! A gpui-native app with three lists that lay their items out other than one under another: a
//! strip of cards that scrolls sideways, from where a line of text starts, under it a grid of tiles
//! in three lanes, and under that a staggered grid of notes in three lanes. The tiles and the notes
//! are not one height. Each line of the grid is as tall as its tallest tile, and each note goes in
//! the lane that ends nearest the top, right after the note above it.

use std::ops::Range;

use gpui::native::{ListElement, SafeAreaElement};
use gpui::prelude::*;
use gpui::{
	App, Application, Div, Result, Window, WindowHandle, WindowOptions, div, px, rgb, uniform_list,
	white,
};

/// How many cards the strip has.
const CARDS: usize = 1_000;
/// How many tiles the grid has, and how many notes the staggered grid has.
const TILES: usize = 1_000;
/// How many lanes each grid has.
const LANES: u16 = 3;
/// The width in dp of a card.
const CARD: f32 = 120.;
/// The gap in dp after a card.
const CARD_GAP: f32 = 8.;
/// The height in dp of the strip, which each card takes.
const STRIP: f32 = 96.;
/// The margin in dp around a tile or a note.
const TILE_MARGIN: f32 = 4.;

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// The height in dp of the tile or note `index`: 40, 60, 80 or 100, so the tiles of a line
/// differ, and so do the lines.
fn tile_height(index: usize) -> f32 {
	const HEIGHTS: [f32; 4] = [40., 60., 80., 100.];
	HEIGHTS[index % HEIGHTS.len()]
}

/// The app's one screen.
#[derive(Debug)]
pub struct Lanes;

impl Render for Lanes {
	fn render(&mut self, _window: &mut Window, _cx: &mut Context<Self>) -> impl IntoElement {
		let cards = |items: Range<usize>, _: &mut Window, _: &mut App| items.map(card).collect();
		let tiles = |items: Range<usize>, _: &mut Window, _: &mut App| {
			items.map(|index| tile("Tile", index)).collect()
		};
		let notes = |items: Range<usize>, _: &mut Window, _: &mut App| {
			items.map(|index| tile("Note", index)).collect()
		};
		div()
			.flex()
			.flex_col()
			.size_full()
			.safe_area_padding()
			.bg(rgb(0x1e_1f22))
			.text_color(white())
			.child(
				uniform_list("cards", CARDS, cards)
					.horizontal()
					.flex_none()
					.h(px(STRIP)),
			)
			.child(uniform_list("tiles", TILES, tiles).lanes(LANES).flex_grow())
			.child(
				uniform_list("notes", TILES, notes)
					.lanes(LANES)
					.staggered()
					.flex_grow(),
			)
	}
}

fn card(index: usize) -> Div {
	div()
		.w(px(CARD))
		.h_full()
		.mr(px(CARD_GAP))
		.p(px(12.))
		.bg(rgb(0x58_65f2))
		.child(format!("Card {index}"))
}

fn tile(name: &str, index: usize) -> Div {
	div()
		.h(px(tile_height(index)))
		.m(px(TILE_MARGIN))
		.p(px(8.))
		.bg(rgb(0x3b_3d44))
		.child(format!("{name} {index}"))
}

/// Opens the app's window.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Lanes>> {
	cx.open_window(WindowOptions::default(), |_, cx| cx.new(|_| Lanes))
}
