// The name `ClickEvent` is GPUI 0.2.2's, from `src/interactive.rs`.

/// A click event, generated when an element is tapped, or is activated from a keyboard or by an
/// accessibility service.
///
/// Android reports a click without where or how it was made, so there is nothing to read from
/// the event yet.
#[derive(Debug, Clone, Default)]
#[non_exhaustive]
pub struct ClickEvent {}
