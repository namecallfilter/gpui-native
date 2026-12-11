//! What the catalog shows: Material's component categories, each component in them, and the
//! search that finds them.

use gpui::components::MaterialShape;
use gpui::material_symbols::{self as symbols, Symbol};

/// A group of components, as Material's guidelines group them.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub(crate) enum Category {
	Actions,
	Containment,
	Selection,
	Communication,
	Navigation,
	TextInputs,
	Foundations,
}

impl Category {
	/// The categories, in the catalog's order.
	pub(crate) const ALL: [Self; 7] = [
		Self::Actions,
		Self::Containment,
		Self::Selection,
		Self::Communication,
		Self::Navigation,
		Self::TextInputs,
		Self::Foundations,
	];

	/// The category's name.
	pub(crate) fn name(self) -> &'static str {
		match self {
			Self::Actions => "Actions",
			Self::Containment => "Containment",
			Self::Selection => "Selection",
			Self::Communication => "Communication",
			Self::Navigation => "Navigation",
			Self::TextInputs => "Text inputs",
			Self::Foundations => "Foundations",
		}
	}

	pub(crate) fn icon(self) -> Symbol {
		match self {
			Self::Actions => symbols::PLAY_ARROW,
			Self::Containment => symbols::INBOX,
			Self::Selection => symbols::CHECK,
			Self::Communication => symbols::MAIL,
			Self::Navigation => symbols::LOCATION_ON,
			Self::TextInputs => symbols::CONTENT_PASTE,
			Self::Foundations => symbols::SETTINGS,
		}
	}
}

/// A component, or a foundation of the theme, that the catalog has a screen for.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub(crate) enum Component {
	Buttons,
	SplitButtons,
	ToggleButtons,
	ButtonGroups,
	Fabs,
	IconButtons,
	Cards,
	Dialogs,
	BottomSheets,
	SideSheets,
	Dividers,
	Lists,
	Carousels,
	Checkboxes,
	RadioButtons,
	Switches,
	Chips,
	Sliders,
	RangeSliders,
	DatePickers,
	TimePickers,
	Menus,
	ExposedDropdowns,
	Badges,
	Progress,
	Loading,
	Snackbars,
	Tooltips,
	TopAppBars,
	Toolbars,
	NavigationBar,
	NavigationRail,
	NavigationDrawer,
	Tabs,
	Search,
	TextFields,
	Color,
	Typography,
	Shapes,
}

/// What the catalog shows of a component.
struct Info {
	name: &'static str,
	category: Category,
	icon: Symbol,
	summary: &'static str,
	/// Other words that find the component.
	keywords: &'static str,
}

/// The shapes that the components' tiles take in turn, in the catalog's order.
const SHAPES: [MaterialShape; 12] = [
	MaterialShape::Cookie9Sided,
	MaterialShape::Clover4Leaf,
	MaterialShape::Sunny,
	MaterialShape::Pentagon,
	MaterialShape::Flower,
	MaterialShape::Gem,
	MaterialShape::SoftBurst,
	MaterialShape::Puffy,
	MaterialShape::Cookie6Sided,
	MaterialShape::Arch,
	MaterialShape::Clover8Leaf,
	MaterialShape::PuffyDiamond,
];

impl Component {
	/// Every component, in the catalog's order.
	pub(crate) const ALL: [Self; 39] = [
		Self::Buttons,
		Self::SplitButtons,
		Self::ToggleButtons,
		Self::ButtonGroups,
		Self::Fabs,
		Self::IconButtons,
		Self::Cards,
		Self::Dialogs,
		Self::BottomSheets,
		Self::SideSheets,
		Self::Dividers,
		Self::Lists,
		Self::Carousels,
		Self::Checkboxes,
		Self::RadioButtons,
		Self::Switches,
		Self::Chips,
		Self::Sliders,
		Self::RangeSliders,
		Self::DatePickers,
		Self::TimePickers,
		Self::Menus,
		Self::ExposedDropdowns,
		Self::Badges,
		Self::Progress,
		Self::Loading,
		Self::Snackbars,
		Self::Tooltips,
		Self::TopAppBars,
		Self::Toolbars,
		Self::NavigationBar,
		Self::NavigationRail,
		Self::NavigationDrawer,
		Self::Tabs,
		Self::Search,
		Self::TextFields,
		Self::Color,
		Self::Typography,
		Self::Shapes,
	];

	/// The component's name.
	pub(crate) fn name(self) -> &'static str {
		self.info().name
	}

	/// The category the component is in.
	pub(crate) fn category(self) -> Category {
		self.info().category
	}

	pub(crate) fn icon(self) -> Symbol {
		self.info().icon
	}

	/// A line on what the component is for.
	pub(crate) fn summary(self) -> &'static str {
		self.info().summary
	}

	/// The shape of the component's tile.
	pub(crate) fn shape(self) -> MaterialShape {
		SHAPES[self as usize % SHAPES.len()]
	}

	/// Whether the component is found by `query`: whether each of its words starts a word of the
	/// component's name, its category's or its keywords, whatever their case and the punctuation
	/// between them.
	pub(crate) fn matches(self, query: &str) -> bool {
		let info = self.info();
		let words = [info.name, info.category.name(), info.keywords];
		let words = words.iter().flat_map(|text| words_of(text));
		words_of(query).all(|term| {
			let term = term.to_lowercase();
			words
				.clone()
				.any(|word| word.to_lowercase().starts_with(&term))
		})
	}

	#[expect(
		clippy::too_many_lines,
		reason = "one table of what the catalog says of each component"
	)]
	fn info(self) -> Info {
		use Category::{
			Actions, Communication, Containment, Foundations, Navigation, Selection, TextInputs,
		};
		let info = |name, category, icon, summary, keywords| Info {
			name,
			category,
			icon,
			summary,
			keywords,
		};
		match self {
			Self::Buttons => info(
				"Buttons",
				Actions,
				symbols::THUMB_UP,
				"Prompt the most important actions, in five sizes",
				"elevated filled tonal outlined text",
			),
			Self::SplitButtons => info(
				"Split buttons",
				Actions,
				symbols::EXPAND_MORE,
				"An action with a menu of related ones",
				"dropdown",
			),
			Self::ToggleButtons => info(
				"Toggle buttons",
				Actions,
				symbols::FAVORITE,
				"Buttons that switch an option on and off",
				"connected segmented selected",
			),
			Self::ButtonGroups => info(
				"Button groups",
				Actions,
				symbols::MORE_HORIZ,
				"Rows of buttons that react to each other",
				"standard connected",
			),
			Self::Fabs => info(
				"FABs & FAB menus",
				Actions,
				symbols::ADD,
				"The primary action of a screen, and its menu",
				"floating action button extended menu",
			),
			Self::IconButtons => info(
				"Icon buttons",
				Actions,
				symbols::STAR,
				"Compact actions shown as an icon",
				"standard filled tonal outlined",
			),
			Self::Cards => info(
				"Cards",
				Containment,
				symbols::DESCRIPTION,
				"Content and actions about a single subject",
				"filled elevated outlined",
			),
			Self::Dialogs => info(
				"Dialogs",
				Containment,
				symbols::INFO,
				"Ask for a decision or show critical information",
				"alert basic modal",
			),
			Self::BottomSheets => info(
				"Bottom sheets",
				Containment,
				symbols::EXPAND_LESS,
				"Secondary content anchored to the bottom",
				"modal drag handle",
			),
			Self::SideSheets => info(
				"Side sheets",
				Containment,
				symbols::CHEVRON_LEFT,
				"Supplementary content at the edge of a screen",
				"modal standard",
			),
			Self::Dividers => info(
				"Dividers",
				Containment,
				symbols::REMOVE,
				"Thin lines that group content",
				"horizontal vertical separator",
			),
			Self::Lists => info(
				"Lists",
				Containment,
				symbols::SORT,
				"Continuous columns of text and images",
				"list items swipe dismiss",
			),
			Self::Carousels => info(
				"Carousels",
				Containment,
				symbols::IMAGE,
				"Browse a collection of items that scroll",
				"hero multi browse",
			),
			Self::Checkboxes => info(
				"Checkboxes",
				Selection,
				symbols::DONE_ALL,
				"Select one or more options from a list",
				"check",
			),
			Self::RadioButtons => info(
				"Radio buttons",
				Selection,
				symbols::CHECK_CIRCLE,
				"Select one option from a set",
				"radio",
			),
			Self::Switches => info(
				"Switches",
				Selection,
				symbols::VISIBILITY,
				"Turn a single setting on or off",
				"toggle",
			),
			Self::Chips => info(
				"Chips",
				Selection,
				symbols::LABEL,
				"Enter information, filter, or trigger actions",
				"assist filter input suggestion",
			),
			Self::Sliders => info(
				"Sliders",
				Selection,
				symbols::VOLUME_UP,
				"Pick a value from a range",
				"slider stops",
			),
			Self::RangeSliders => info(
				"Range sliders",
				Selection,
				symbols::FILTER_LIST,
				"Pick a span of values from a range",
				"slider",
			),
			Self::DatePickers => info(
				"Date pickers",
				Selection,
				symbols::CALENDAR_TODAY,
				"Pick a date from a calendar or type it",
				"calendar",
			),
			Self::TimePickers => info(
				"Time pickers",
				Selection,
				symbols::SCHEDULE,
				"Pick a time on a dial or type it",
				"clock",
			),
			Self::Menus => info(
				"Menus",
				Selection,
				symbols::MORE_VERT,
				"A list of choices on a temporary surface",
				"dropdown overflow",
			),
			Self::ExposedDropdowns => info(
				"Exposed dropdowns",
				Selection,
				symbols::ARROW_DROP_DOWN,
				"A text field that opens a menu of choices",
				"menu autocomplete combo",
			),
			Self::Badges => info(
				"Badges",
				Communication,
				symbols::NOTIFICATIONS,
				"Counts and status on navigation and icons",
				"badge count",
			),
			Self::Progress => info(
				"Progress indicators",
				Communication,
				symbols::DOWNLOAD,
				"Linear, circular and wavy progress",
				"wavy linear circular",
			),
			Self::Loading => info(
				"Loading indicators",
				Communication,
				symbols::REFRESH,
				"Morphing shapes while content loads",
				"spinner",
			),
			Self::Snackbars => info(
				"Snackbars",
				Communication,
				symbols::CHAT,
				"Brief updates at the bottom of the screen",
				"toast message",
			),
			Self::Tooltips => info(
				"Tooltips",
				Communication,
				symbols::HELP,
				"Brief labels and rich explanations",
				"plain rich",
			),
			Self::TopAppBars => info(
				"Top app bars",
				Navigation,
				symbols::KEYBOARD_ARROW_UP,
				"Titles and actions above scrolling content",
				"small medium large flexible",
			),
			Self::Toolbars => info(
				"Toolbars",
				Navigation,
				symbols::CONTENT_CUT,
				"Floating and docked rows of actions",
				"floating docked bottom app bar",
			),
			Self::NavigationBar => info(
				"Navigation bar",
				Navigation,
				symbols::HOME,
				"Switch between destinations on a phone",
				"bottom short",
			),
			Self::NavigationRail => info(
				"Navigation rail",
				Navigation,
				symbols::APPS,
				"Destinations at the side of larger screens",
				"wide modal",
			),
			Self::NavigationDrawer => info(
				"Navigation drawer",
				Navigation,
				symbols::MENU,
				"A sheet of destinations from the edge",
				"modal dismissible permanent",
			),
			Self::Tabs => info(
				"Tabs",
				Navigation,
				symbols::FOLDER,
				"Organize content across screens and views",
				"primary secondary pager",
			),
			Self::Search => info(
				"Search",
				Navigation,
				symbols::SEARCH,
				"Find content with a docked search bar",
				"search bar",
			),
			Self::TextFields => info(
				"Text fields",
				TextInputs,
				symbols::EDIT,
				"Let people enter and edit text",
				"filled outlined input password",
			),
			Self::Color => info(
				"Color roles",
				Foundations,
				symbols::DARK_MODE,
				"The scheme every component is colored by",
				"scheme palette dynamic theme",
			),
			Self::Typography => info(
				"Type scale",
				Foundations,
				symbols::BOOKMARK,
				"Display, headline, title, body and label",
				"typography font emphasized",
			),
			Self::Shapes => info(
				"Shapes & morphs",
				Foundations,
				symbols::CLOUD,
				"Expressive shapes and the morphs between them",
				"polygon morph corner",
			),
		}
	}
}

/// The words of `text`: its runs of letters and digits.
fn words_of(text: &str) -> impl Iterator<Item = &str> + Clone {
	text.split(|c: char| !c.is_alphanumeric())
		.filter(|word| !word.is_empty())
}
