//! The conversations the app starts with.

use gpui::prelude::*;
use gpui::{App, Entity, SharedUri};

use crate::conversation::{Author, Body, Conversation, ConversationId, Message, Reply};
use crate::people::{Person, Tone};
use crate::sent::Sent;

/// A photo in the app's assets.
const LAKE: &str = "file:///android_asset/lake.jpg";
/// An animated GIF in the app's assets.
const HEART: &str = "file:///android_asset/heart.gif";

const MAYA: Person = Person {
	name: "Maya Chen",
	tone: Tone::Blue,
};
const LEO: Person = Person {
	name: "Leo Martins",
	tone: Tone::Orange,
};
const PRIYA: Person = Person {
	name: "Priya Raman",
	tone: Tone::Purple,
};
const SAM: Person = Person {
	name: "Sam Okafor",
	tone: Tone::Green,
};
const ELENA: Person = Person {
	name: "Elena Rossi",
	tone: Tone::Pink,
};
const JONAS: Person = Person {
	name: "Jonas Weber",
	tone: Tone::Teal,
};

/// Messages that come in when the user asks for a notification, in turn: the conversation, and
/// the text its first member sends.
pub const INCOMING: [(ConversationId, &str); 3] = [
	(
		ConversationId(6),
		"Are you free tonight? I have news about the apartment 🏡",
	),
	(
		ConversationId(5),
		"Dinner Thursday? I found a great ramen place 🍜",
	),
	(
		ConversationId(7),
		"Package arrived, thanks for grabbing it!",
	),
];

const ME: Author = Author::Me;
const FIRST: Author = Author::Member(0);
const SECOND: Author = Author::Member(1);
const THIRD: Author = Author::Member(2);

/// The conversations, each in an entity of its own.
pub fn conversations(cx: &mut App) -> Vec<Entity<Conversation>> {
	let mut conversation = |id: u32,
	                        title: &'static str,
	                        members: Vec<Person>,
	                        messages: Vec<Message>,
	                        unread: usize,
	                        replies: &'static [Reply]| {
		cx.new(|_| {
			Conversation::new(
				ConversationId(id),
				title,
				members,
				messages,
				unread,
				replies,
			)
		})
	};
	vec![
		conversation(1, "Weekend hike", vec![MAYA, LEO, PRIYA], hike(), 3, &[
			(1, "Ha, love it 😄"),
			(0, "Noted! @Leo don't forget the stove"),
			(2, "Sounds good to me"),
		]),
		conversation(2, MAYA.name, vec![MAYA], maya(), 1, &[
			(0, "Yay! See you there in 20"),
			(0, "Ha, I knew you'd say that"),
			(0, "Okay okay, tell me everything"),
		]),
		conversation(3, LEO.name, vec![LEO], leo(), 0, &[(
			0,
			"Saturday is going to be great",
		)]),
		conversation(4, PRIYA.name, vec![PRIYA], priya(), 0, &[(
			0,
			"Thanks! Will do 🙌",
		)]),
		conversation(5, SAM.name, vec![SAM], sam(), 0, &[(0, "Deal 🤝")]),
		conversation(6, ELENA.name, vec![ELENA], elena(), 0, &[(
			0,
			"I'll call you after 8!",
		)]),
		conversation(7, JONAS.name, vec![JONAS], jonas(), 0, &[(
			0,
			"Got it, thanks!",
		)]),
	]
}

fn text(author: Author, sent: Sent, text: &'static str) -> Message {
	message(author, sent, Body::Text(text.into()))
}

fn message(author: Author, sent: Sent, body: Body) -> Message {
	Message {
		author,
		body,
		sent,
		reaction: None,
	}
}

fn hike() -> Vec<Message> {
	vec![
		text(
			THIRD,
			Sent::at(-1, 18, 2),
			"Is everyone still up for Saturday?",
		),
		text(
			SECOND,
			Sent::at(-1, 18, 4),
			"Yes! Forecast says sunny and 18°",
		),
		text(
			ME,
			Sent::at(-1, 18, 10),
			"Count me in. Which trail are we doing?",
		),
		text(
			FIRST,
			Sent::at(-1, 18, 15),
			"Scouted Eagle Ridge last weekend, this is the view from the top",
		),
		message(
			FIRST,
			Sent::at(-1, 18, 15),
			Body::Photo(SharedUri::from(LAKE)),
		),
		text(SECOND, Sent::at(-1, 18, 16), "Okay that's unreal 😍"),
		text(
			THIRD,
			Sent::at(-1, 18, 20),
			"Eagle Ridge it is. About four hours round trip",
		),
		text(
			ME,
			Sent::at(-1, 18, 31),
			"I'll bring snacks and the first aid kit",
		),
		text(
			FIRST,
			Sent::at(0, 8, 12),
			"Morning! I booked a parking spot at the trailhead 🚗",
		),
		text(
			THIRD,
			Sent::at(0, 8, 15),
			"@Leo can you bring the camping stove? Coffee at the summit ☕",
		),
		text(SECOND, Sent::at(0, 8, 21), "On it. @Maya are you driving?"),
		text(FIRST, Sent::at(0, 8, 22), "Yep, I can fit four"),
		text(ME, Sent::at(0, 9, 5), "Perfect. Meet at 7 at my place?"),
		text(THIRD, Sent::at(0, 9, 30), "7 works 👍"),
		message(
			SECOND,
			Sent::at(0, 9, 41),
			Body::Sticker(SharedUri::from(HEART)),
		),
		text(FIRST, Sent::at(0, 9, 44), "See you all Saturday!"),
	]
}

fn maya() -> Vec<Message> {
	vec![
		text(
			FIRST,
			Sent::at(-3, 19, 2),
			"I left the book on your desk 📚",
		),
		text(
			FIRST,
			Sent::at(-3, 19, 3),
			"Don't read the last page first this time",
		),
		text(ME, Sent::at(-3, 19, 40), "No promises 😇"),
		text(ME, Sent::at(-3, 19, 40), "Thank you! Starting it tonight"),
		text(FIRST, Sent::at(-1, 12, 30), "So? Did you finish it?"),
		text(
			ME,
			Sent::at(-1, 12, 47),
			"Two chapters left! The twist in part three though 🤯",
		),
		text(
			FIRST,
			Sent::at(-1, 12, 48),
			"RIGHT?? I had to put it down for a minute",
		),
		text(
			FIRST,
			Sent::at(-1, 12, 48),
			"Tell me when you're done, I have theories",
		),
		text(
			ME,
			Sent::at(-1, 21, 15),
			"Okay, finished. We need to talk about that ending",
		),
		text(
			ME,
			Sent::at(-1, 21, 16),
			"I did not see the lighthouse thing coming",
		),
		text(
			FIRST,
			Sent::at(-1, 21, 30),
			"Nobody does! That's the best part",
		),
		text(
			FIRST,
			Sent::at(0, 7, 58),
			"Coffee at Ritual before work? I'll tell you my theory ☕",
		),
	]
}

fn leo() -> Vec<Message> {
	vec![
		text(
			ME,
			Sent::at(-1, 19, 50),
			"Made you a road trip playlist for Saturday",
		),
		text(
			FIRST,
			Sent::at(-1, 20, 14),
			"Thanks for the playlist! Track 6 is on repeat 🎧",
		),
	]
}

fn priya() -> Vec<Message> {
	vec![
		text(ME, Sent::at(0, 8, 40), "How did the client call go?"),
		text(
			FIRST,
			Sent::at(0, 9, 12),
			"Really well! I'll send the slides for Thursday after lunch",
		),
	]
}

fn sam() -> Vec<Message> {
	vec![
		text(
			FIRST,
			Sent::at(-2, 10, 3),
			"Happy birthday!! 🎉 Dinner's on me next week",
		),
		text(
			ME,
			Sent::at(-2, 11, 26),
			"Thank you Sam!! Holding you to that",
		),
	]
}

fn elena() -> Vec<Message> {
	vec![text(
		FIRST,
		Sent::at(-3, 17, 45),
		"The viewing went great, the landlord loved us!",
	)]
}

fn jonas() -> Vec<Message> {
	vec![
		text(
			FIRST,
			Sent::at(-5, 20, 2),
			"Can you send me the Wi-Fi password again?",
		),
		text(
			ME,
			Sent::at(-5, 20, 9),
			"It's on the fridge, under the dinosaur magnet 🦕",
		),
	]
}
