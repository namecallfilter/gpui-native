//! The entries the user has logged, after two months of sample entries, the goals they aim for,
//! and what the dashboard shows of the entries over a period.

use std::cmp::Reverse;

use gpui::Context;
use serde::{Deserialize, Serialize};

use crate::day::Day;
use crate::metric::Metric;

/// The minutes in a day.
pub const MINUTES_IN_DAY: u16 = 24 * 60;

/// How many minutes apart the points of a day's chart are.
pub const MINUTES_PER_POINT: u16 = 3 * 60;

/// How many days of sample entries the journal has: a month, and the month before it that the
/// dashboard compares it with.
const SAMPLE_DAYS: i64 = 62;

/// Something that the user did, or that the sample has them do.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct Entry {
	pub metric: Metric,
	/// Which of the metric's [categories](Metric::categories) it is.
	pub category: usize,
	pub day: Day,
	/// The minute of the day that it happened at, from 0 at midnight.
	pub minute: u16,
	pub amount: f32,
	pub note: String,
}

impl Entry {
	pub fn category_name(&self) -> &'static str {
		self.metric.categories()[self.category]
	}

	/// Whether each of its numbers is one that the entry form takes.
	pub fn is_valid(&self) -> bool {
		self.category < self.metric.categories().len()
			&& self.minute < MINUTES_IN_DAY
			&& self.amount > 0.
			&& self.amount <= self.metric.max()
	}
}

/// `minute` of a day as a clock shows it, as "6:45 AM".
pub fn clock(minute: u16) -> String {
	let (hour, minute) = (minute / 60, minute % 60);
	let half = if hour < 12 { "AM" } else { "PM" };
	let hour = match hour % 12 {
		0 => 12,
		hour => hour,
	};
	format!("{hour}:{minute:02} {half}")
}

/// What the user aims for each day: hours of sleep and steps to reach, and dollars to stay under.
#[derive(Debug, Clone, Copy, PartialEq, Serialize, Deserialize)]
pub struct Goals {
	pub sleep: f32,
	pub steps: f32,
	pub budget: f32,
}

impl Default for Goals {
	fn default() -> Self {
		Self {
			sleep: 8.,
			steps: 10_000.,
			budget: 60.,
		}
	}
}

impl Goals {
	pub fn of(self, metric: Metric) -> f32 {
		match metric {
			Metric::Sleep => self.sleep,
			Metric::Steps => self.steps,
			Metric::Spend => self.budget,
		}
	}
}

/// The days that the dashboard shows, which end today.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize)]
pub enum Period {
	Day,
	Week,
	Month,
}

impl Period {
	pub const ALL: [Self; 3] = [Self::Day, Self::Week, Self::Month];

	pub fn name(self) -> &'static str {
		match self {
			Self::Day => "Day",
			Self::Week => "Week",
			Self::Month => "Month",
		}
	}

	pub fn days(self) -> u8 {
		match self {
			Self::Day => 1,
			Self::Week => 7,
			Self::Month => 30,
		}
	}

	/// The first day of the period that ends on `last`.
	pub fn first_day(self, last: Day) -> Day {
		last.minus(i64::from(self.days()) - 1)
	}

	/// How many points its chart has: one every three hours of today, from midnight to
	/// midnight, or one for each day.
	pub fn points(self) -> usize {
		match self {
			Self::Day => usize::from(MINUTES_IN_DAY / MINUTES_PER_POINT) + 1,
			Self::Week | Self::Month => usize::from(self.days()),
		}
	}

	/// The period before it, which the dashboard compares it with.
	pub fn before(self) -> &'static str {
		match self {
			Self::Day => "yesterday",
			Self::Week => "last week",
			Self::Month => "last month",
		}
	}
}

/// Every entry, and the goals.
#[derive(Debug)]
pub struct Journal {
	today: Day,
	sample: Vec<Entry>,
	/// The entries that the user logged, which the app keeps across process death.
	logged: Vec<Entry>,
	goals: Goals,
}

impl Journal {
	/// A journal of two months of sample entries up to `today`, which stop at noon today.
	pub fn sample(today: Day) -> Self {
		Self {
			today,
			sample: sample(today),
			logged: Vec::new(),
			goals: Goals::default(),
		}
	}

	pub fn today(&self) -> Day {
		self.today
	}

	/// Moves the journal on to `today`, with the sample entries up to it.
	pub fn set_today(&mut self, today: Day, cx: &mut Context<Self>) {
		if today != self.today {
			self.today = today;
			self.sample = sample(today);
			cx.notify();
		}
	}

	pub fn goals(&self) -> Goals {
		self.goals
	}

	pub fn logged(&self) -> &[Entry] {
		&self.logged
	}

	pub fn set_goal(&mut self, metric: Metric, goal: f32, cx: &mut Context<Self>) {
		let goals = &mut self.goals;
		*match metric {
			Metric::Sleep => &mut goals.sleep,
			Metric::Steps => &mut goals.steps,
			Metric::Spend => &mut goals.budget,
		} = goal;
		cx.notify();
	}

	pub fn log(&mut self, entry: Entry, cx: &mut Context<Self>) {
		self.logged.push(entry);
		cx.notify();
	}

	/// Puts back the goals and the logged entries that the app kept across process death.
	pub fn restore(&mut self, goals: Goals, logged: Vec<Entry>, cx: &mut Context<Self>) {
		self.goals = goals;
		self.logged = logged;
		cx.notify();
	}

	/// The points of the chart of `metric` over `period`: today's total at each point of the day,
	/// or the total of each day.
	pub fn series(&self, metric: Metric, period: Period) -> Vec<f32> {
		let mut points = vec![0.; period.points()];
		match period {
			Period::Day => {
				for entry in self.between(metric, self.today, self.today) {
					let first = usize::from(entry.minute / MINUTES_PER_POINT) + 1;
					for point in &mut points[first..] {
						*point += entry.amount;
					}
				}
			}
			Period::Week | Period::Month => {
				let first = period.first_day(self.today);
				for entry in self.between(metric, first, self.today) {
					let index = usize::try_from(entry.day.0 - first.0)
						.expect("an entry of the period is on or after its first day");
					points[index] += entry.amount;
				}
			}
		}
		points
	}

	/// How much of `metric` there was each day of `period`, on average.
	pub fn summary(&self, metric: Metric, period: Period) -> f32 {
		self.average(metric, period, self.today)
	}

	/// What [`summary`](Self::summary) was for the period before `period`.
	pub fn previous_summary(&self, metric: Metric, period: Period) -> f32 {
		self.average(metric, period, self.today.minus(i64::from(period.days())))
	}

	/// How much of `metric` each of its categories had over `period`.
	pub fn breakdown(&self, metric: Metric, period: Period) -> Vec<f32> {
		let mut totals = vec![0.; metric.categories().len()];
		for entry in self.between(metric, period.first_day(self.today), self.today) {
			totals[entry.category] += entry.amount;
		}
		totals
	}

	/// The latest `count` entries of `metric`, the latest first.
	pub fn recent(&self, metric: Metric, count: usize) -> Vec<&Entry> {
		let mut entries: Vec<&Entry> = self
			.entries()
			.filter(|entry| entry.metric == metric)
			.collect();
		entries.sort_by_key(|entry| Reverse((entry.day, entry.minute)));
		entries.truncate(count);
		entries
	}

	fn average(&self, metric: Metric, period: Period, last: Day) -> f32 {
		let total: f32 = self
			.between(metric, period.first_day(last), last)
			.map(|entry| entry.amount)
			.sum();
		total / f32::from(period.days())
	}

	fn entries(&self) -> impl Iterator<Item = &Entry> {
		self.sample.iter().chain(&self.logged)
	}

	/// The entries of `metric` from `first` to `last`.
	fn between(&self, metric: Metric, first: Day, last: Day) -> impl Iterator<Item = &Entry> {
		self.entries()
			.filter(move |entry| entry.metric == metric && (first..=last).contains(&entry.day))
	}
}

/// Two months of entries up to `today`, the same each time for the same day, as someone who sleeps
/// a little longer and naps more at weekends, walks to work and at lunch, runs some evenings and hikes some
/// weekends would log them. Today's stop at noon.
fn sample(today: Day) -> Vec<Entry> {
	let mut entries = Vec::new();
	for ago in 0..SAMPLE_DAYS {
		let day = today.minus(ago);
		let weekday = day.weekday();
		let weekend = weekday >= 5;
		let noise = |salt| noise(day, salt);
		let mut add = |metric, category, minute: u16, amount: f32| {
			if ago > 0 || minute < 12 * 60 {
				entries.push(Entry {
					metric,
					category,
					day,
					minute,
					amount,
					note: String::new(),
				});
			}
		};

		let lie_in = if weekend { 0.6 } else { 0. };
		let night = 6.1 + 2.1 * noise(1) + lie_in;
		add(
			Metric::Sleep,
			0,
			6 * 60 + 15 + spread(day, 2, 60),
			quarters(night),
		);
		let naps = if weekend { 0.6 } else { 0.2 };
		if noise(3) < naps {
			add(
				Metric::Sleep,
				1,
				14 * 60 + 20,
				quarters(0.5 + 0.5 * noise(4)),
			);
		}

		add(
			Metric::Steps,
			0,
			8 * 60 + spread(day, 5, 40),
			hundreds(1400. + 1800. * noise(6)),
		);
		add(
			Metric::Steps,
			0,
			12 * 60 + 10 + spread(day, 7, 30),
			hundreds(900. + 1700. * noise(8)),
		);
		if !weekend && noise(9) > 0.45 {
			add(
				Metric::Steps,
				1,
				18 * 60 + 15,
				hundreds(4200. + 2600. * noise(10)),
			);
		}
		if weekend && noise(11) > 0.3 {
			add(
				Metric::Steps,
				2,
				10 * 60 + 30,
				hundreds(6000. + 4000. * noise(12)),
			);
		}

		add(Metric::Spend, 0, 8 * 60 + 25, cents(4.25 + 2.5 * noise(13)));
		if !weekend {
			add(Metric::Spend, 1, 8 * 60 + 5, 2.9);
			add(
				Metric::Spend,
				0,
				12 * 60 + 35,
				cents(10.5 + 6.5 * noise(14)),
			);
			add(Metric::Spend, 1, 17 * 60 + 50, 2.9);
		}
		if noise(15) > 0.55 {
			add(Metric::Spend, 0, 19 * 60 + 10, cents(14. + 26. * noise(16)));
		}
		if weekday >= 4 && noise(17) > 0.35 {
			add(Metric::Spend, 2, 20 * 60 + 30, cents(18. + 32. * noise(18)));
		}
		if weekday == 6 {
			add(Metric::Spend, 3, 11 * 60, cents(35. + 55. * noise(19)));
		}
	}
	entries
}

/// A number from 0 to 1 that is the same for each `day` and `salt`.
fn noise(day: Day, salt: u64) -> f32 {
	f32::from(bits(day, salt)) / 65_536.
}

/// A number of minutes from 0 to `span` that is the same for each `day` and `salt`.
fn spread(day: Day, salt: u64, span: u16) -> u16 {
	bits(day, salt) % span
}

/// Sixteen bits that are the same for each `day` and `salt`, from `SplitMix64`'s mixing function.
fn bits(day: Day, salt: u64) -> u16 {
	let mut z = day.0.cast_unsigned() ^ salt.wrapping_mul(0x9e37_79b9_7f4a_7c15);
	z = (z ^ (z >> 30)).wrapping_mul(0xbf58_476d_1ce4_e5b9);
	z = (z ^ (z >> 27)).wrapping_mul(0x94d0_49bb_1331_11eb);
	z ^= z >> 31;
	u16::try_from(z >> 48).expect("the top 16 bits of a u64 fit in a u16")
}

fn quarters(hours: f32) -> f32 {
	(hours * 4.).round() / 4.
}

fn hundreds(steps: f32) -> f32 {
	(steps / 100.).round() * 100.
}

fn cents(dollars: f32) -> f32 {
	(dollars * 100.).round() / 100.
}

#[cfg(test)]
mod tests {
	use super::*;

	fn entry(metric: Metric, ago: i64, minute: u16, amount: f32) -> Entry {
		Entry {
			metric,
			category: 0,
			day: Day(100 - ago),
			minute,
			amount,
			note: String::new(),
		}
	}

	fn journal(logged: Vec<Entry>) -> Journal {
		Journal {
			today: Day(100),
			sample: Vec::new(),
			logged,
			goals: Goals::default(),
		}
	}

	#[test]
	fn a_day_adds_up_through_the_day_and_longer_periods_by_day() {
		let journal = journal(vec![
			entry(Metric::Steps, 0, 7 * 60, 1000.),
			entry(Metric::Steps, 0, 13 * 60, 500.),
			entry(Metric::Steps, 1, 9 * 60, 4000.),
			entry(Metric::Steps, 8, 9 * 60, 9000.),
			entry(Metric::Sleep, 0, 7 * 60, 8.),
		]);
		assert_eq!(journal.series(Metric::Steps, Period::Day), [
			0., 0., 0., 1000., 1000., 1500., 1500., 1500., 1500.
		]);
		assert_eq!(journal.series(Metric::Steps, Period::Week), [
			0., 0., 0., 0., 0., 4000., 1500.
		]);
		assert_eq!(journal.summary(Metric::Steps, Period::Day), 1500.);
		assert_eq!(journal.previous_summary(Metric::Steps, Period::Day), 4000.);
		assert_eq!(journal.summary(Metric::Steps, Period::Week), 5500. / 7.);
		assert_eq!(journal.series(Metric::Steps, Period::Month).len(), 30);
	}

	#[test]
	fn the_sample_is_the_same_each_time_and_stops_at_noon_today() {
		let today = Day(20_798);
		let sample = sample(today);
		assert_eq!(sample, super::sample(today));
		assert!(sample.iter().all(Entry::is_valid));
		assert!(
			sample
				.iter()
				.filter(|entry| entry.day == today)
				.all(|entry| entry.minute < 12 * 60)
		);
		for metric in Metric::ALL {
			assert!(
				sample
					.iter()
					.any(|entry| entry.metric == metric && entry.day == today),
				"today has some {metric:?}"
			);
		}
	}
}
