use std::fmt::{self, Debug, Formatter};
use std::marker::PhantomData;

use gpui_native_wire::{BatchWriter, Header, NodeId};

use crate::app::RenderState;
use crate::event_targets::EventTargets;
use crate::focus::WindowFocus;
use crate::native::{Base, Environment};
use crate::node_props::REM_SIZE;
use crate::subscription::SubscriberSet;
use crate::tree::{ListScrolled, Tree};
use crate::{AnyView, App, FocusHandle, Pixels, Size};

/// The variables that can be configured when creating a new window.
///
/// GPUI's options describe a desktop window: its bounds, titlebar, decorations and display. On
/// Android the window is the host Activity's and those have no effect, so there are no options
/// yet.
#[derive(Debug, Default, Clone)]
pub struct WindowOptions {}

/// The appearance of the window, as defined by the operating system.
///
/// On Android the window is light, or dark while the system is in dark mode. It is never vibrant.
#[derive(Copy, Clone, Debug, Default, PartialEq, Eq)]
pub enum WindowAppearance {
	/// A light appearance.
	#[default]
	Light,
	/// A light appearance with vibrant colors.
	VibrantLight,
	/// A dark appearance.
	Dark,
	/// A dark appearance with vibrant colors.
	VibrantDark,
}

pub(crate) type AppearanceObserver = Box<dyn FnMut(&mut Window, &mut App) -> bool>;

/// Holds the state for a specific window.
pub struct Window {
	root: Option<AnyView>,
	focus: WindowFocus,
	environment: Environment,
	appearance_observers: SubscriberSet<(), AppearanceObserver>,
}

impl Window {
	/// A window that has input focus if `active`, in `environment`.
	pub(crate) fn new(active: bool, environment: Environment) -> Self {
		Self {
			root: None,
			focus: WindowFocus::new(active),
			environment,
			appearance_observers: SubscriberSet::new(),
		}
	}

	pub(crate) fn set_root(&mut self, root: AnyView) {
		self.root = Some(root);
	}

	/// Obtain the currently focused [`FocusHandle`]. If no elements are focused, returns `None`.
	///
	/// A handle that is released is not focused. A view that asks this while it renders is
	/// rendered again when focus moves.
	#[must_use]
	pub fn focused(&self, _cx: &App) -> Option<FocusHandle> {
		self.focus.focused()?.upgrade()
	}

	/// Move focus to the element associated with the given [`FocusHandle`].
	///
	/// The handle is focused at once, and the host is asked to focus the element's view at the end
	/// of the turn. If no element tracks the handle then, nothing is focused instead. Android can
	/// refuse to focus the view, and moves focus as the user acts, and the window then follows
	/// what the host says has focus.
	///
	/// In touch mode Android focuses only a view that a touch can focus, which no element is yet.
	/// With a keyboard in use it focuses any element that tracks a handle or is clickable.
	///
	/// When the element that has focus is removed, nothing has focus. When it is shown by a new
	/// view, such as after the Activity is created again, that view is focused.
	pub fn focus(&mut self, handle: &FocusHandle) {
		self.focus.focus(handle);
	}

	/// Remove focus from all elements within this context's window.
	///
	/// The host takes focus from the view that has it at the end of the turn, whether or not
	/// that view's element tracks a handle.
	pub fn blur(&mut self) {
		self.focus.blur();
	}

	/// Returns whether this window is focused by the operating system (receiving key events).
	///
	/// A view that asks this while it renders is rendered again when it changes.
	#[must_use]
	pub fn is_window_active(&self) -> bool {
		self.focus.is_active()
	}

	/// The size of the host's view, which is what the root view fills.
	///
	/// It is empty until the host has laid its view out. Every view is rendered again when it
	/// changes.
	#[must_use]
	pub fn viewport_size(&self) -> Size<Pixels> {
		self.environment.viewport_size
	}

	/// The number of device pixels to a pixel. A pixel is Android's density-independent pixel.
	///
	/// Every view is rendered again when it changes.
	#[must_use]
	pub fn scale_factor(&self) -> f32 {
		self.environment.scale_factor
	}

	/// The size of a rem, which is always 16 pixels: it does not follow the system font scale.
	#[must_use]
	pub fn rem_size(&self) -> Pixels {
		REM_SIZE
	}

	/// The appearance the system gives the window: [`WindowAppearance::Dark`] while it is in dark
	/// mode, and [`WindowAppearance::Light`] otherwise.
	///
	/// Every view is rendered again when it changes.
	#[must_use]
	pub fn appearance(&self) -> WindowAppearance {
		self.environment.appearance
	}

	pub(crate) fn environment(&self) -> &Environment {
		&self.environment
	}

	pub(crate) fn appearance_observers(&self) -> &SubscriberSet<(), AppearanceObserver> {
		&self.appearance_observers
	}

	/// Records what the host told of its view and its screen. A change renders every view again,
	/// and a change of the appearance tells the appearance observers.
	pub(crate) fn set_environment(&mut self, environment: Environment, cx: &mut App) {
		if environment == self.environment {
			return;
		}
		let appearance_changed = environment.appearance != self.environment.appearance;
		self.environment = environment;
		cx.refresh_windows();
		if appearance_changed {
			let observers = self.appearance_observers.clone();
			observers.retain((), |observer| observer(self, cx));
		}
	}

	pub(crate) fn focus_state(&self) -> &WindowFocus {
		&self.focus
	}

	/// Records whether the host's window has input focus, and tells the activation observers if
	/// that changed.
	pub(crate) fn set_active(&mut self, active: bool, cx: &mut App) {
		if self.focus.set_active(active) {
			let observers = self.focus.activation_observers().clone();
			observers.retain((), |observer| observer(self, cx));
		}
	}

	/// Tells the focus listeners how focus moved since they were last told, and returns whether
	/// it had moved.
	pub(crate) fn dispatch_focus_event(&mut self, cx: &mut App) -> bool {
		let Some(event) = self.focus.take_event() else {
			return false;
		};
		let listeners = self.focus.listeners().clone();
		listeners.retain((), |listener| listener(&event, self, cx));
		true
	}
}

impl Debug for Window {
	fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result {
		f.debug_struct("Window")
			.field("root", &self.root)
			.field("focus", &self.focus)
			.field("environment", &self.environment)
			.finish_non_exhaustive()
	}
}

/// A window together with the tree the host shows for it.
///
/// The tree is beside the window and not in it, because updating the tree renders components,
/// which are given the window.
#[derive(Debug)]
pub(crate) struct Presentation {
	window: Window,
	tree: Tree,
}

/// What takes a host to the window as it was last rendered.
#[derive(Debug)]
pub(crate) struct Rendered {
	pub(crate) batch: Vec<u8>,
	/// The event targets of what the host shows until it applies `batch`, or `None` if they are
	/// the window's: the batch changes no node.
	pub(crate) shown: Option<EventTargets>,
	/// Whether `batch` moves input focus, so that where the host has it until it applies the
	/// batch is not where the app has it.
	pub(crate) moves_focus: bool,
}

impl Presentation {
	pub(crate) fn new(window: Window) -> Self {
		Self {
			window,
			tree: Tree::new(),
		}
	}

	pub(crate) fn window_mut(&mut self) -> &mut Window {
		&mut self.window
	}

	/// The window, and the event targets of it as it was last rendered.
	pub(crate) fn window_and_event_targets(&mut self) -> (&mut Window, &EventTargets) {
		(&mut self.window, self.tree.event_targets())
	}

	/// The tree, for what a host tells of its views to be recorded in.
	pub(crate) fn tree_mut(&mut self) -> &mut Tree {
		&mut self.tree
	}

	/// Records that the host has input focus on the view of `node`, or on none of its views,
	/// unless the app has moved focus since and has yet to tell the host.
	///
	/// The handle that has focus is the one the element of `node` tracks as the window was last
	/// rendered, even if the host has yet to apply that render: once it does, the view of `node`
	/// shows that element, or is gone and has no focus.
	pub(crate) fn focus_moved_on_host(&mut self, node: Option<NodeId>) {
		let handle = node.and_then(|node| self.tree.event_targets().focus_handle(node));
		self.window.focus.moved_on_host(handle);
	}

	/// Records in the tree where the host has the list `node`, and tells the scroll handler of
	/// the state that the list shows.
	pub(crate) fn list_scrolled(&mut self, cx: &mut App, node: NodeId, scrolled: ListScrolled) {
		let Self { window, tree } = self;
		if let Some((state, event)) = tree.list_scrolled(node, scrolled) {
			state.scrolled(&event, window, cx);
		}
	}

	/// Renders the views that are out of date if the window was invalidated or focus changed, and
	/// returns the batch that takes a host from `base` to what was rendered, scrolls what a
	/// handle was asked to, and moves focus. Returns `None` if the host already shows all of it.
	///
	/// The batch focuses the view of the element that tracks the focused handle when the app
	/// moved focus, when that element has a view the host has not focused, and when the host has
	/// no views yet. When the app moved focus to a handle that no element tracks, or blurred the
	/// window, the batch takes focus from every view. A host with no views yet has none focused
	/// until a batch focuses one, so when no element tracks the focused handle, nothing has focus.
	pub(crate) fn batch(&mut self, cx: &mut App, header: Header, base: Base) -> Option<Rendered> {
		let Self { window, tree } = self;
		for view in tree.views_of_spliced_lists() {
			cx.notified.insert(view);
			cx.render_state = RenderState::Invalidated;
		}
		let focus_changed = window.focus.take_changed();
		if focus_changed {
			cx.render_state = RenderState::Invalidated;
		}
		if base == Base::LastBatch
			&& cx.render_state == RenderState::UpToDate
			&& !tree.has_scroll_requests()
			&& !window.focus.has_request()
		{
			return None;
		}
		let tracking = |window: &Window, tree: &Tree| {
			let handle = window.focus.target()?;
			tree.event_targets().node_tracking(handle)
		};
		let tracked_before = tracking(window, tree);
		let mut writer = BatchWriter::new(Vec::new(), header);
		let mut shown = None;
		if cx.render_state == RenderState::Invalidated {
			cx.render_state = RenderState::Rendering;
			// The handle is the element's own, as a view's is that a render puts in its tree.
			let root = window
				.root
				.clone()
				.expect("`open_window` sets the root view before the window can be drawn");
			shown = Some(tree.update(root, window, cx, &mut writer, focus_changed));
			window.focus.rendered(tree.event_targets().focusables());
			cx.notified.clear();
			cx.render_state = RenderState::UpToDate;
		}
		if base == Base::Nothing {
			// The ops so far change a tree this host does not have. The ops that build the tree
			// as it now is take their place, and this host has no view to touch until it applies
			// them.
			writer = BatchWriter::new(writer.finish(), header);
			tree.snapshot(&mut writer, cx);
			shown = Some(EventTargets::default());
		}
		tree.take_scroll_requests(&mut writer);
		let requested = window.focus.take_request();
		let tracked = tracking(window, tree);
		let moves_focus = match tracked {
			Some(node) if requested || base == Base::Nothing || tracked != tracked_before => {
				writer.focus(node);
				true
			}
			None if requested => {
				writer.blur(tree.root().expect("a window that was rendered has a root"));
				true
			}
			None if base == Base::Nothing => {
				window.focus.moved_on_host(None);
				false
			}
			_ => false,
		};
		(!writer.is_empty()).then(|| Rendered {
			batch: writer.finish(),
			shown,
			moves_focus,
		})
	}
}

/// A handle to a window with a specific root view type.
/// Note that this does not keep the window alive on its own.
pub struct WindowHandle<V> {
	state_type: PhantomData<fn(V) -> V>,
}

impl<V> WindowHandle<V> {
	pub(crate) fn new() -> Self {
		Self {
			state_type: PhantomData,
		}
	}
}

impl<V> Copy for WindowHandle<V> {}

impl<V> Clone for WindowHandle<V> {
	fn clone(&self) -> Self {
		*self
	}
}

impl<V> Debug for WindowHandle<V> {
	fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result {
		f.debug_struct("WindowHandle").finish()
	}
}
