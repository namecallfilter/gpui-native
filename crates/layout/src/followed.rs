use gpui_native_wire::{DefiniteLength, FrameLength, Length, NodeId, Prop, PropChange, PropId};

use crate::apply_error::ApplyError;

/// A prop of a node that takes its length from another node's laid-out frame.
#[derive(Debug)]
pub(crate) struct Followed {
	pub(crate) length: FrameLength,
	prop: Following,
	/// The value that the batches give the prop, which it shows while it follows no frame. The
	/// engine gives a prop that follows a frame its default.
	own: Prop<'static>,
	/// The value that the host was last told the prop shows.
	shown: Prop<'static>,
}

/// A prop that can follow a frame.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Following {
	Width,
	TranslateX,
	BorderGapLength,
}

impl Followed {
	/// Whether the prop is laid out, so that its length can move frames.
	pub(crate) fn lays_out(&self) -> bool {
		self.prop == Following::Width
	}

	/// Records that the prop shows `length` dp, or its own value while it has none, and returns
	/// what it shows if that changed.
	pub(crate) fn show(&mut self, length: Option<f32>) -> Option<Prop<'static>> {
		let shown = length.map_or(self.own, |dp| self.prop.at(dp));
		(shown != self.shown).then(|| {
			self.shown = shown;
			shown
		})
	}
}

impl Following {
	fn of(prop: PropId) -> Option<Self> {
		match prop {
			PropId::Width => Some(Self::Width),
			PropId::TranslateX => Some(Self::TranslateX),
			PropId::BorderGapLength => Some(Self::BorderGapLength),
			_ => None,
		}
	}

	/// `prop`, if it is this prop, with nothing borrowed from a batch.
	fn own(self, prop: Prop<'_>) -> Option<Prop<'static>> {
		match (self, prop) {
			(Self::Width, Prop::Width(length)) => Some(Prop::Width(length)),
			(Self::TranslateX, Prop::TranslateX(length)) => Some(Prop::TranslateX(length)),
			(Self::BorderGapLength, Prop::BorderGapLength(length)) => {
				Some(Prop::BorderGapLength(length))
			}
			_ => None,
		}
	}

	/// The prop at `dp` dp.
	fn at(self, dp: f32) -> Prop<'static> {
		match self {
			Self::Width => Prop::Width(Length::Dp(dp)),
			Self::TranslateX => Prop::TranslateX(DefiniteLength::Dp(dp)),
			Self::BorderGapLength => Prop::BorderGapLength(dp),
		}
	}
}

/// Applies `change`, one of a batch's changes to the props of `node`, which follows frames as
/// `follows` says. A change to a prop that follows a frame is what the host shows for it from then
/// on, until a layout resolves the frame again. The prop of a length that goes shows its own value
/// again, and is pushed with it to `restores` if it showed another.
///
/// # Errors
///
/// Fails if a length is for a prop that cannot follow a frame, or for one that another of the
/// node's lengths is for.
pub(crate) fn refollow(
	node: NodeId, follows: &mut Vec<Followed>, change: PropChange<'_>,
	restores: &mut Vec<(NodeId, Prop<'static>)>,
) -> Result<(), ApplyError> {
	let prop = match change {
		PropChange::Set(prop) => prop,
		PropChange::Reset(prop) => prop.default_value(),
		PropChange::Bind(_) => return Ok(()),
	};
	let lengths = match prop {
		Prop::FrameLengths(lengths) => lengths,
		Prop::Width(_) | Prop::TranslateX(_) | Prop::BorderGapLength(_) => {
			if let Some(followed) = follows.iter_mut().find(|f| f.length.prop == prop.id()) {
				followed.own = followed
					.prop
					.own(prop)
					.expect("the change is to the followed prop");
				followed.shown = followed.own;
			}
			return Ok(());
		}
		_ => return Ok(()),
	};
	let mut parsed = Vec::with_capacity(lengths.iter().len());
	for length in lengths.iter() {
		let prop = length.prop;
		let following =
			Following::of(prop).ok_or(ApplyError::FollowsFrameUnfollowable { node, prop })?;
		if parsed.iter().any(|&(earlier, _)| earlier == following) {
			return Err(ApplyError::FollowsFrameTwice { node, prop });
		}
		parsed.push((following, length));
	}
	follows.retain(|followed| {
		let kept = parsed.iter().any(|&(prop, _)| prop == followed.prop);
		if !kept && followed.shown != followed.own {
			restores.push((node, followed.own));
		}
		kept
	});
	for (prop, length) in parsed {
		if let Some(followed) = follows.iter_mut().find(|followed| followed.prop == prop) {
			followed.length = length;
		} else {
			let own = length.prop.default_value();
			let own = prop.own(own).expect("a prop's default is a value of it");
			follows.push(Followed {
				length,
				prop,
				own,
				shown: own,
			});
		}
	}
	Ok(())
}
