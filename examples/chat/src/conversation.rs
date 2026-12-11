//! A conversation: its people, its messages, and the rows of its thread.

use std::fmt;
use std::time::{Duration, Instant};

use gpui::prelude::*;
use gpui::{EventEmitter, ListAlignment, ListState, SharedString, SharedUri, Task, px};

use crate::people::Person;
use crate::sent::Sent;

/// How long after the user sends a message the other side starts typing.
const READ: Duration = Duration::from_millis(900);
/// How long the other side types a reply.
const TYPING: Duration = Duration::from_millis(1800);

/// Names a conversation in links and in notifications.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub struct ConversationId(pub u32);

impl fmt::Display for ConversationId {
	fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
		self.0.fmt(f)
	}
}

/// Who wrote a message.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Author {
	Me,
	/// The member of the conversation at this index.
	Member(usize),
}

/// What a message shows.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum Body {
	Text(SharedString),
	Photo(SharedUri),
	/// An animated image shown on its own, without a bubble.
	Sticker(SharedUri),
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Message {
	pub author: Author,
	pub body: Body,
	pub sent: Sent,
	/// The emoji the user reacted with.
	pub reaction: Option<&'static str>,
}

/// A row of a thread: a day's header, or a message by its index.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Row {
	Day(i16),
	Message(usize),
}

/// What a [`Conversation`] emits.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum ConversationEvent {
	/// The user sent a message.
	Sent,
	/// A member sent a message.
	Received,
}

/// A reply that a member sends after the user writes.
pub type Reply = (usize, &'static str);

pub struct Conversation {
	id: ConversationId,
	title: SharedString,
	/// The people the user talks to here: one, or the members of a group.
	members: Vec<Person>,
	messages: Vec<Message>,
	rows: Vec<Row>,
	/// The state of the thread's list, which has an item for each row.
	list: ListState,
	unread: usize,
	/// The member who is typing a reply.
	typing: Option<usize>,
	replies: &'static [Reply],
	next_reply: usize,
	replying: Option<Task<()>>,
}

impl EventEmitter<ConversationEvent> for Conversation {}

impl Conversation {
	/// A conversation of `messages`, the last `unread` of which the user has not read, and whose
	/// members answer the user with `replies` in turn.
	///
	/// # Panics
	///
	/// Panics if it has no members or no messages.
	#[must_use]
	pub fn new(
		id: ConversationId, title: impl Into<SharedString>, members: Vec<Person>,
		messages: Vec<Message>, unread: usize, replies: &'static [Reply],
	) -> Self {
		assert!(!members.is_empty(), "a conversation has someone to talk to");
		assert!(
			!messages.is_empty(),
			"the inbox shows a conversation's last message"
		);
		let mut rows = Vec::new();
		for (index, message) in messages.iter().enumerate() {
			push_row(&mut rows, &messages[..index], index, message);
		}
		Self {
			id,
			title: title.into(),
			members,
			list: ListState::new(rows.len(), ListAlignment::Bottom, px(0.)),
			messages,
			rows,
			unread,
			typing: None,
			replies,
			next_reply: 0,
			replying: None,
		}
	}

	#[must_use]
	pub fn id(&self) -> ConversationId {
		self.id
	}

	#[must_use]
	pub fn title(&self) -> &SharedString {
		&self.title
	}

	#[must_use]
	pub fn members(&self) -> &[Person] {
		&self.members
	}

	#[must_use]
	pub fn is_group(&self) -> bool {
		self.members.len() > 1
	}

	#[must_use]
	pub fn messages(&self) -> &[Message] {
		&self.messages
	}

	#[must_use]
	pub fn rows(&self) -> &[Row] {
		&self.rows
	}

	#[must_use]
	pub fn list(&self) -> &ListState {
		&self.list
	}

	#[must_use]
	pub fn unread(&self) -> usize {
		self.unread
	}

	/// The member who is typing a reply, if one is.
	#[must_use]
	pub fn typing(&self) -> Option<&Person> {
		self.typing.map(|member| &self.members[member])
	}

	#[must_use]
	pub fn last(&self) -> &Message {
		self.messages
			.last()
			.expect("a conversation has a message from the start")
	}

	/// The members' first names, which mentions use.
	#[must_use]
	pub fn names(&self) -> Vec<&'static str> {
		self.members.iter().map(Person::first_name).collect()
	}

	/// The last message, as the inbox previews it.
	#[must_use]
	pub fn preview(&self) -> SharedString {
		let last = self.last();
		let what: SharedString = match &last.body {
			Body::Text(text) => text.clone(),
			Body::Photo(_) => "📷 Photo".into(),
			Body::Sticker(_) => "Sent a sticker".into(),
		};
		match last.author {
			Author::Me => format!("You: {what}").into(),
			Author::Member(member) if self.is_group() => {
				format!("{}: {what}", self.members[member].first_name()).into()
			}
			Author::Member(_) => what,
		}
	}

	/// Sends `body` from the user, which a member answers a moment later.
	pub fn send(&mut self, body: Body, cx: &mut Context<Self>) {
		self.push(Author::Me, body, cx);
		cx.emit(ConversationEvent::Sent);
		self.reply_later(cx);
	}

	/// Has `member` send `body`, which the user has yet to read.
	pub fn receive(&mut self, member: usize, body: Body, cx: &mut Context<Self>) {
		self.push(Author::Member(member), body, cx);
		self.unread += 1;
		cx.emit(ConversationEvent::Received);
	}

	pub fn mark_read(&mut self, cx: &mut Context<Self>) {
		if self.unread > 0 {
			self.unread = 0;
			cx.notify();
		}
	}

	/// Reacts to the message at `index` with `emoji`, or takes the reaction back if it was the
	/// user's already.
	pub fn react(&mut self, index: usize, emoji: &'static str, cx: &mut Context<Self>) {
		let reaction = &mut self.messages[index].reaction;
		*reaction = (*reaction != Some(emoji)).then_some(emoji);
		cx.notify();
	}

	fn push(&mut self, author: Author, body: Body, cx: &mut Context<Self>) {
		let message = Message {
			author,
			body,
			sent: Sent::Now(Instant::now()),
			reaction: None,
		};
		let start = self.rows.len();
		push_row(
			&mut self.rows,
			&self.messages,
			self.messages.len(),
			&message,
		);
		self.messages.push(message);
		self.list.splice(start..start, self.rows.len() - start);
		cx.notify();
	}

	/// Has the next member in the replies type and then send theirs. A reply that is coming
	/// makes way for this one.
	fn reply_later(&mut self, cx: &mut Context<Self>) {
		if self.replies.is_empty() {
			return;
		}
		let (member, text) = self.replies[self.next_reply % self.replies.len()];
		self.next_reply += 1;
		let timer = cx.background_executor().clone();
		self.replying = Some(cx.spawn(async move |conversation, cx| {
			timer.timer(READ).await;
			let typing = conversation.update(cx, |conversation, cx| {
				conversation.typing = Some(member);
				cx.notify();
			});
			if typing.is_err() {
				return;
			}
			timer.timer(TYPING).await;
			// A conversation that is gone gets no reply.
			let _ = conversation.update(cx, |conversation, cx| {
				conversation.typing = None;
				conversation.receive(member, Body::Text(text.into()), cx);
			});
		}));
	}
}

/// Adds the row of `message`, the message at `index` after `earlier`, to `rows`, after the header
/// of its day if it is the first of its day.
fn push_row(rows: &mut Vec<Row>, earlier: &[Message], index: usize, message: &Message) {
	let day = message.sent.day();
	if earlier.last().is_none_or(|last| last.sent.day() != day) {
		rows.push(Row::Day(day));
	}
	rows.push(Row::Message(index));
}
