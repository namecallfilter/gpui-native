//! The example's buttons bring a post before the ones the feed has, and hide the one at the top
//! of those in sight. The other posts stay the posts they were.

use feed::START;
use gpui::native::{NodeId, TestApp};
use gpui_native_wire::{Batch, Op, Prop, PropChange};

// The root is node 0. Before the list come a text in an element, and two buttons with a text
// each in an element.
const NEW_BUTTON: NodeId = NodeId(4);
const HIDE_BUTTON: NodeId = NodeId(6);
const LIST: NodeId = NodeId(8);

/// What the batches submitted since the last call did: the texts they set, the splices of the
/// list and how many rows they gave the host.
fn changes(app: &mut TestApp) -> Vec<String> {
	let mut changes = Vec::new();
	for bytes in app.take_batches() {
		let batch = Batch::parse(&bytes).expect("the engine writes well-formed batches");
		for op in batch.ops() {
			match op {
				Op::SetProps { props, .. } => {
					for change in props {
						if let PropChange::Set(Prop::Text(text)) = change {
							changes.push(text.to_owned());
						}
					}
				}
				Op::ListSplice {
					start,
					removed,
					inserted,
					..
				} => changes.push(format!("{removed} rows out and {inserted} in at {start}")),
				Op::ListRows { start, rows, .. } => {
					changes.push(format!("{} rows from {start}", rows.len()));
				}
				_ => {}
			}
		}
	}
	changes
}

#[test]
fn a_new_post_comes_before_the_ones_the_feed_has() {
	let mut app = TestApp::new();
	app.update(feed::open).expect("the app has no window yet");
	assert_eq!(changes(&mut app), [
		format!("{START} posts"),
		"New".to_owned(),
		"Hide".to_owned(),
		format!("0 rows out and {START} in at 0"),
	]);
	app.list_range(LIST, 1, 0..2);
	assert_eq!(changes(&mut app), [
		format!("Post {}", START - 1),
		format!("Post {}", START - 2),
		"2 rows from 0".to_owned(),
	]);

	app.click(NEW_BUTTON);
	assert_eq!(changes(&mut app), [
		format!("{} posts", START + 1),
		"0 rows out and 1 in at 0".to_owned(),
		format!("Post {START}"),
		"1 rows from 0".to_owned(),
	]);

	app.click(NEW_BUTTON);
	assert_eq!(changes(&mut app), [
		format!("{} posts", START + 2),
		"0 rows out and 1 in at 0".to_owned(),
		format!("Post {}", START + 1),
		"1 rows from 0".to_owned(),
	]);
}

#[test]
fn the_post_at_the_top_of_those_in_sight_is_hidden() {
	let mut app = TestApp::new();
	app.update(feed::open).expect("the app has no window yet");
	app.list_range(LIST, 1, 40..42);
	app.take_batches();

	app.list_scroll(LIST, 1, 40..42, 3.);
	app.click(HIDE_BUTTON);
	assert_eq!(
		changes(&mut app),
		[
			format!("{} posts", START - 1),
			"1 rows out and 0 in at 40".to_owned(),
			format!("Post {}", START - 43),
			"1 rows from 41".to_owned(),
		],
		"the post that comes into sight comes with the splice"
	);

	app.list_range(LIST, 2, 39..41);
	assert_eq!(changes(&mut app), [
		format!("Post {}", START - 40),
		"1 rows from 39".to_owned(),
	]);
}
