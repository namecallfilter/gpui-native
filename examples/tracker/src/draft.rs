//! What the user has entered of an entry so far, step by step, which the app keeps across process
//! death, and what is wrong with it.

use serde::{Deserialize, Serialize};

use crate::day::Day;
use crate::journal::{Entry, MINUTES_IN_DAY};
use crate::metric::Metric;

/// How many days back an entry can be.
const OLDEST: i64 = 365;

/// A step of the entry form.
#[derive(Debug, Clone, Copy, Default, PartialEq, Eq, Hash, Serialize, Deserialize)]
pub enum Step {
	#[default]
	Kind,
	When,
	Amount,
	Review,
}

impl Step {
	pub const ALL: [Self; 4] = [Self::Kind, Self::When, Self::Amount, Self::Review];

	/// Its place in the form, from 0.
	pub fn index(self) -> usize {
		match self {
			Self::Kind => 0,
			Self::When => 1,
			Self::Amount => 2,
			Self::Review => 3,
		}
	}

	pub fn next(self) -> Option<Self> {
		Self::ALL.get(self.index() + 1).copied()
	}

	pub fn previous(self) -> Option<Self> {
		self.index().checked_sub(1).map(|index| Self::ALL[index])
	}

	pub fn title(self) -> &'static str {
		match self {
			Self::Kind => "What are you logging?",
			Self::When => "When was it?",
			Self::Amount => "How much?",
			Self::Review => "Look it over",
		}
	}

	pub fn subtitle(self) -> &'static str {
		match self {
			Self::Kind => "Pick what to track, then the kind of entry.",
			Self::When => "Type the date and time, or pick them.",
			Self::Amount => "Add the amount and a note if you like.",
			Self::Review => "Save it to add it to your dashboard.",
		}
	}
}

/// The entry form's fields, as the user has filled them in.
#[derive(Debug, Clone, Default, PartialEq, Serialize, Deserialize)]
pub struct Draft {
	pub step: Step,
	pub metric: Option<Metric>,
	/// Which of the metric's categories the entry is.
	pub category: usize,
	/// The date as the masked field has it, `MM/DD/YYYY`.
	pub date: String,
	/// The time as the masked field has it, `HH:MM` on the 24-hour clock.
	pub time: String,
	/// The steps or the dollars, as digits.
	pub amount: String,
	/// The hours of sleep that the slider is at.
	pub hours: f32,
	pub note: String,
}

/// What is wrong with each field of a [`Draft`], if anything is.
#[derive(Debug, Clone, Copy, Default, PartialEq, Eq)]
pub struct Problems {
	pub metric: Option<&'static str>,
	pub date: Option<&'static str>,
	pub time: Option<&'static str>,
	pub amount: Option<&'static str>,
}

impl Problems {
	/// Whether one of the fields of `step` has a problem, or of any step for the review.
	pub fn block(self, step: Step) -> bool {
		match step {
			Step::Kind => self.metric.is_some(),
			Step::When => self.date.is_some() || self.time.is_some(),
			Step::Amount => self.amount.is_some(),
			Step::Review => self != Self::default(),
		}
	}
}

impl Draft {
	pub fn problems(&self, today: Day) -> Problems {
		Problems {
			metric: self
				.metric
				.is_none()
				.then_some("Choose what you're logging"),
			date: self.day(today).err(),
			time: minute(&self.time).err(),
			amount: self.metric.and_then(|metric| self.amount(metric).err()),
		}
	}

	/// The entry, if every field is filled in right.
	pub fn entry(&self, today: Day) -> Option<Entry> {
		let metric = self.metric?;
		Some(Entry {
			metric,
			category: self.category,
			day: self.day(today).ok()?,
			minute: minute(&self.time).ok()?,
			amount: self.amount(metric).ok()?,
			note: self.note.trim().to_owned(),
		})
	}

	/// The minute of the day that the time field names, if it names one.
	pub fn time_of_day(&self) -> Option<u16> {
		minute(&self.time).ok()
	}

	fn day(&self, today: Day) -> Result<Day, &'static str> {
		if self.date.len() < "MM/DD/YYYY".len() {
			return Err("Enter the date as MM/DD/YYYY");
		}
		let day = Day::from_typed(&self.date).ok_or("That date isn't on the calendar")?;
		if day > today {
			Err("That date hasn't happened yet")
		} else if day < today.minus(OLDEST) {
			Err("Pick a date within the last year")
		} else {
			Ok(day)
		}
	}

	fn amount(&self, metric: Metric) -> Result<f32, &'static str> {
		let amount = match metric {
			Metric::Sleep if self.hours > 0. => self.hours,
			Metric::Sleep => return Err("Slide to how long you slept"),
			Metric::Steps => number(&self.amount).ok_or("Enter how many steps")?,
			Metric::Spend => number(&self.amount).ok_or("Enter how many dollars")?,
		};
		if amount <= 0. {
			Err("Enter more than zero")
		} else if amount > metric.max() {
			Err("That's more than a day holds")
		} else {
			Ok(amount)
		}
	}
}

/// The minute of the day that `time`, as `HH:MM` on the 24-hour clock, names.
fn minute(time: &str) -> Result<u16, &'static str> {
	let (hour, minute) = time.split_once(':').ok_or("Enter the time as HH:MM")?;
	if hour.len() != 2 || minute.len() != 2 {
		return Err("Enter the time as HH:MM");
	}
	let not_a_time = "That isn't a time of day";
	let hour: u16 = hour.parse().map_err(|_| not_a_time)?;
	let minute: u16 = minute.parse().map_err(|_| not_a_time)?;
	if minute < 60 && hour * 60 < MINUTES_IN_DAY {
		Ok(hour * 60 + minute)
	} else {
		Err(not_a_time)
	}
}

/// The number that `text` is, if it is a finite one.
fn number(text: &str) -> Option<f32> {
	text.parse().ok().filter(|number: &f32| number.is_finite())
}

#[cfg(test)]
mod tests {
	use super::*;

	const TODAY: Day = Day(20_798);

	fn draft(metric: Metric) -> Draft {
		Draft {
			metric: Some(metric),
			time: "07:30".to_owned(),
			amount: "4200".to_owned(),
			date: TODAY.typed(),
			..Draft::default()
		}
	}

	#[test]
	fn a_whole_draft_makes_its_entry() {
		let entry = draft(Metric::Steps)
			.entry(TODAY)
			.expect("the draft is whole");
		assert_eq!((entry.day, entry.minute, entry.amount), (TODAY, 450, 4200.));
		assert_eq!(draft(Metric::Steps).problems(TODAY), Problems::default());
	}

	#[test]
	fn each_field_says_what_is_wrong_with_it() {
		let empty = Draft::default().problems(TODAY);
		assert!(empty.block(Step::Kind));
		assert_eq!(
			empty.amount, None,
			"there is no amount to check before a metric is chosen"
		);

		for (date, problem) in [
			("12/1", "Enter the date as MM/DD/YYYY"),
			("02/30/2026", "That date isn't on the calendar"),
			("12/12/2026", "That date hasn't happened yet"),
			("01/01/2024", "Pick a date within the last year"),
		] {
			let draft = Draft {
				date: date.to_owned(),
				..draft(Metric::Steps)
			};
			assert_eq!(draft.problems(TODAY).date, Some(problem), "{date}");
			assert!(draft.problems(TODAY).block(Step::When));
		}
		for (time, problem) in [
			("7:3", "Enter the time as HH:MM"),
			("24:00", "That isn't a time of day"),
			("12:60", "That isn't a time of day"),
		] {
			let draft = Draft {
				time: time.to_owned(),
				..draft(Metric::Steps)
			};
			assert_eq!(draft.problems(TODAY).time, Some(problem), "{time}");
		}
		let none = Draft {
			amount: String::new(),
			..draft(Metric::Spend)
		};
		assert_eq!(none.problems(TODAY).amount, Some("Enter how many dollars"));
		let unslept = draft(Metric::Sleep);
		assert_eq!(
			unslept.problems(TODAY).amount,
			Some("Slide to how long you slept")
		);
		assert!(!unslept.problems(TODAY).block(Step::When));
	}
}
