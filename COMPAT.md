# Compatibility with GPUI

What code written for [GPUI](https://crates.io/crates/gpui) 0.2.2 can expect from this crate today. An app
depends on the `gpui-native` crate under the name `gpui`, as `gpui = { package = "gpui-native", ... }`, so the same
`use` lines work. Its `components` feature adds `gpui-native-components` as `gpui::components`, and its
`material-symbols` feature adds `gpui-native-material-symbols` as `gpui::material_symbols`. This file is updated in the
pull request that changes what it describes.

## The same

These have GPUI's names, signatures and behavior. A type listed here can still lack some of GPUI's members:
the ones named under [Absent](#absent), and the ones [UPSTREAM.md](UPSTREAM.md) lists as removed from its file.

- **Value types:** the geometry types (`Pixels`, `Rems`, `Point`, `Size`, `Bounds`, `Edges`, `Corners`, the
  length types and their constructors `px`, `rems`, `relative`), the color types and constructors (`Rgba`,
  `Hsla`, `rgb`, `rgba`, `hsla`, the named colors), `Style`, `StyleRefinement`, `TextStyle`, `SharedString`
  and the font value types.
- **Styling:** `Styled` and every helper method on it, apart from the debug ones.
- **Elements:** `div()`, `ParentElement::child` and `children`, text from `&'static str`, `String` and
  `SharedString`, `StyledText` with `new`, `with_runs`, `with_highlights` and `with_default_highlights`,
  `InteractiveText` with `new` and `on_click`, whose taps are under [Different](#different), `Empty`,
  `FluentBuilder` (`when`, `when_else`, `when_some`, `when_none`, `map`) and `InteractiveElement::id` with `Stateful`.
  `InteractiveElement`'s `group`, `hover`, `on_mouse_down`, `on_mouse_up`, `on_mouse_up_out` and `on_mouse_move`, and
  `StatefulInteractiveElement::on_click`, `on_hover`, `active`, `group_active`, `overflow_scroll`, `overflow_x_scroll`,
  `overflow_y_scroll` and `track_scroll` have GPUI's signatures, and what they do is under [Different](#different).
  `img` with `ImageSource`, `Resource`, `SharedUri`, `Image`, `ImageFormat`, `RenderImage`, `ObjectFit` and `StyledImage`'s `grayscale`, `object_fit`, `with_loading` and
  `with_fallback` has GPUI's signatures, and what it shows is under [Different](#different), as is what `svg`
  with `path` shows. `uniform_list` with `UniformList::track_scroll`, `UniformListScrollHandle` with
  `new` and `scroll_to_item`, `ScrollStrategy`, `list`, `ListAlignment`, `ListOffset`,
  `ListScrollEvent` and `ListState` with `new`, `reset`, `item_count`, `splice`, `set_scroll_handler`,
  `logical_scroll_top`, `scroll_to` and `scroll_to_reveal_item` have GPUI's signatures, and what they
  do is under [Different](#different).
- **Animations:** `Animation` with `new`, `repeat` and `with_easing`, `AnimationExt` with `with_animation`
  and `with_animations`, `AnimationElement` with `map_element`, and the easings `linear`, `quadratic`,
  `ease_in_out`, `ease_out_quint`, `bounce` and `pulsating_between`. When an animation's frames come is
  under [Different](#different).
- **Input types:** `MouseDownEvent`, `MouseUpEvent`, `MouseMoveEvent`, `MouseButton`, `NavigationDirection`
  and `Modifiers`.
- **Focus:** `App::focus_handle`, `FocusHandle` with `focus`, `is_focused`, `contains_focused`,
  `within_focused`, `contains`, `tab_index`, `tab_stop` and `downgrade`, `WeakFocusHandle` with `upgrade`,
  `InteractiveElement::track_focus`, `focus_visible`, `tab_index`, `tab_stop` and `tab_group`,
  `StatefulInteractiveElement::focusable`, `Window::focused`, `focus`, `blur`, `focus_next`, `focus_prev` and
  `is_window_active`, and `Context::on_focus`, `on_blur` and `observe_window_activation` have GPUI's
  signatures, and what they do is under [Different](#different).
- **Window:** `Window::viewport_size`, `scale_factor`, `rem_size` and `appearance`, `WindowAppearance`, and
  `Context::observe_window_appearance` have GPUI's signatures, and what they return is under
  [Different](#different). `Window::use_keyed_state`, `use_state` and `with_id` have GPUI's signatures, and
  how long a state is kept is under [Different](#different).
- **Views and components:** `Render`, `RenderOnce`, `IntoElement`, and the `IntoElement` and `Render` derive
  macros. `Entity<V>` and `AnyView` are elements, so a view can be a child anywhere in what another view
  renders. `AnyView` has `From<Entity<V>>`, `entity_id`, `entity_type`, `downcast`, `Clone` and `Eq`. When a
  view is rendered again is under [Different](#different).
- **Entities:** `Entity`, `WeakEntity`, `AnyEntity`, `AnyWeakEntity`, `EntityId`, `AppContext::new`,
  `update_entity` and `read_entity`, and `Context::entity_id`, `entity`, `weak_entity`, `notify`,
  `listener` and `processor`. `WeakEntity::update` and `read_with` return an error once the entity is released, and
  `Flatten` is what gives them one `Result` in every context.
- **Observation:** `App::observe`, `subscribe`, `observe_release`, `defer` and `notify`,
  `Context::observe`, `observe_in`, `observe_self`, `subscribe`, `subscribe_in`, `subscribe_self`, `emit`,
  `on_release` and `observe_release`, `EventEmitter` and `Subscription`.
- **Globals:** `Global`, `ReadGlobal`, `UpdateGlobal`, `App::global`, `try_global`, `global_mut`,
  `default_global`, `set_global`, `has_global`, `remove_global` and `observe_global`,
  `Context::observe_global`, and `BorrowAppContext` with `set_global`, `update_global` and
  `update_default_global`. Changing a global tells its observers and does not render the window: a view that
  shows a global observes it and notifies. A global that is being updated is out of the app until the
  update returns: there `global` and `global_mut` panic, and `try_global` and `has_global` find none.
- **Events:** `App::stop_propagation` and `propagate`.
- **Platform services:** `App::write_to_clipboard`, `read_from_clipboard` and `open_url`, `ClipboardItem`,
  `ClipboardEntry` and `ClipboardString` have GPUI's signatures, and what they do is under
  [Different](#different).
- **Tasks:** `App::foreground_executor` and `background_executor`, `ForegroundExecutor::spawn`,
  `BackgroundExecutor::spawn` and `timer`, `AppContext::background_spawn`, and `Task` with `ready`, `detach`
  and `detach_and_log_err`. A task that is dropped is cancelled.
- **Async contexts:** `App::spawn` and `to_async`, `Context::spawn`, and `AsyncApp` with `update`, `spawn`,
  `subscribe`, `on_drop`, `refresh`, `background_executor`, `foreground_executor` and `background_spawn`,
  with `has_global`, `read_global`, `try_read_global`, `try_read_default_global` and `update_global` for the
  globals, and with `AppContext`'s `new`, `update_entity` and `read_entity`, which return a `Result` there:
  an error once the app is gone. It cannot leave the app thread. Its methods that reach the app panic when
  they are called from inside a callback that was given the app, apart from a read made inside a read:
  `read_entity`, `has_global`, `read_global` and `try_read_global` are the reads. So does dropping what
  `on_drop` returned. That is the `Deferred` that GPUI takes from `gpui_util`, which is
  `gpui::util::Deferred` here: at the root of GPUI that name is the `deferred` element's. What `refresh`
  does is under [Different](#different).
- **Windows:** `App::open_window` and `WindowHandle`.
- **Assets:** `AssetSource` with `load` and `list`, `Application::with_assets` and `App::asset_source`. An
  app that is given no source has `()`, which has no assets. The engine asks the source only for the SVGs
  that `svg` elements show.

## Accepted, with no effect yet

Every `Styled` method compiles and is stored in the element's style. Of what GPUI has in a style, the host is sent
only these:

| Style | Limits |
| --- | --- |
| `display` | |
| `flex_direction` | |
| `flex_wrap` | |
| `flex_grow` | |
| `flex_shrink` | |
| `flex_basis` | |
| `align_items`, `align_self` | `Baseline` lines up the bottom edges of the children, as in GPUI: a text gives the layout no baseline. |
| `align_content`, `justify_content` | `align_content` also places the children of a block element, where GPUI leaves them at its top. |
| `gap` | |
| `overflow` | `Scroll` scrolls, as [Scrolling](#different) says. `Hidden` and `Clip` cut off what is in the element, and what an `img` or an `svg` shows past it, as in GPUI: along both axes when either axis is not `Visible`, at the element's bounds inset by its border where the border has a color and is not an overlay, on the edges GPUI insets. An element whose overflow is visible, as by default, has what is in it, the shadows of what is in it, and what a transform moves, drawn past its bounds and past its ancestors', unless one of them cuts it off. A touch reaches an element only inside the bounds of each of its ancestors, as Android has it, its touch box too, so what is drawn past an ancestor takes no touch there. |
| `size.width`, `size.height` | |
| `min_size`, `max_size` | |
| `aspect_ratio` | |
| `grid_cols`, `grid_rows`, `grid_location` | An element with `Display::Grid` lays its children out in the grid that taffy computes, as in GPUI: `grid_cols` and `grid_rows` make that many tracks of an equal share of the room the gaps leave, and a child's `grid_location` places it by lines and spans. `justify_content`, `align_content`, `align_items` and `align_self` align the tracks and the children in them, and the gaps are between the tracks. |
| `padding` | |
| `margin` | The root and an item of a list are laid out inside their margins, and an item of a list takes its top and bottom margins in the list, where GPUI lays both out at their origin and leaves an item's margins out of its height. A host view that takes its size from what it shows leaves the root's margins out of it, so they cut the root. |
| `position`, `inset` | An element positioned `Absolute` is placed against the padding box of its parent, whatever the parent's position, as in GPUI. Inside an element that scrolls it is placed against the element's box before it scrolls, scrolls with the children, and what the element scrolls reaches as far as it does. An element positioned `Relative` is moved by its insets, and so are the root and an item of a list, which GPUI keeps at their origin. |
| `background` | A solid color, a linear gradient, placed as in GPUI, or a radial one, as [Radial gradients](#different) says. A gradient is mixed in sRGB whatever color space it was given, and one with a number that is infinite or not a number fills nothing. A pattern is shown as no fill. |
| `border_widths` | A border takes room in the layout and is drawn over what is in the element, as in GPUI, unless it is an overlay, as [Border overlays](#different) says. What an element scrolls, and what a list shows, pass under its border, where GPUI cuts what it scrolls inside a border that has a color, as an element whose overflow is hidden here does. |
| `border_color` | A dashed `border_style` is drawn solid. |
| `corner_radii` | A radius larger than half the shorter side of the element is drawn as that half, as in GPUI. The corners cut what is in the element, which GPUI paints past them, and an image or an SVG is cut to the corners of its element, where GPUI rounds the corners of the image as it is fitted. |
| `box_shadow` | Drawn by the host under the element, in their order, each the element's box with its corners moved by its offset and grown by its spread, and blurred with a standard deviation of its blur radius, as in GPUI. Android 10 draws the blurred edge about half a pixel further out than Android 17 does, as measured at density 1: 1.5 dp past the edge of a shadow blurred by 4 dp, the shadow covers 41% of what is under it, where Android 17 covers 35%. A shadow is drawn past the element's parent, as anything in the parent is, and cut off only where an ancestor cuts off what is in it: one whose overflow is hidden, one that scrolls, a list, and one with rounded corners, to its rounded box. |
| `opacity` | Each thing that the element and what is in it draw is faded on its own, as GPUI fades each thing it paints, so where they overlap, what is under shows through each, and what is drawn past the element is faded with it, not cut off. Its shadows are faded on their own, and show through it, as in GPUI. An opacity past 0 or 1 is that end. |
| `visibility` | An invisible element keeps its place in the layout, and it and what is in it are not drawn, take no touch and are not seen by accessibility services, as with Android's `View.INVISIBLE`. They take no focus either: making the element invisible takes focus from what in it has it, and focusing a handle that something in it tracks takes focus from every view, as `blur` does, where GPUI focuses the handle. |
| `text.color`, `text.font_size` | |
| `text.font_weight` | The nearest weight that Android has for the family. For a font that the app brings with a `wght` axis, the weight asked for within the axis's range, from API 29. The device's own families keep Android's handling of their weights. |
| `text.font_style` | `Oblique` is drawn as `Italic`. |
| `text.font_family` | A family the device has, such as `sans-serif`, `serif` or `monospace`, or a family of fonts that the app brings in its APK as `.ttf`, `.otf` or `.ttc` files under `assets/fonts/`, the one place the host reads them from: it does not read `res/font`. The host reads them on the main thread before its first view is laid out, and each font in a file is of the family that it names, its typographic family where it names one. A file that the host cannot read as a font is left out with a warning in the log that names it, and so is a font that Android cannot build or make a family of, as the font's family is first drawn. On an emulator, reading two small fonts took a median of 9.0 ms in a release build (3.0 to 62 ms over 13 cold starts) and 168 ms in a debug build (100 to 457 ms over 8), and with a 32 MB collection stored beside them 6.5 ms in release (2.1 to 26 ms over 13) and 126 ms in debug (90 to 529 ms over 8). What costs is a large font left compressed, as AGP compresses a `.ttf` by default: it is inflated to read its names and again to draw it, which took 0.3 to 0.7 s each for that collection in a debug build. An app should store its fonts uncompressed (`androidResources { noCompress += listOf("ttf", "otf", "ttc") }`), and the host names those it finds compressed in one warning in the log as it starts. Of a family of the app's, the font that Android picks for a weight is drawn at that weight along its `wght` axis, where it has one, from API 29, and past the axis's end at its end, which Android makes bold as it does a font of the end's weight: at 900 where the axis ends at 600. The host reads the axis from the font's `fvar` table. It warns in the log of a font whose `fvar` table does not read, and leaves that font's axis to Android, which draws it at its default instance up to Android 15. The host sets no other axis of a font: up to Android 15 an italic is the family's italic font, or faked, as minikin sets a font's `ital` or `slnt` axis from the style asked for only from Android 16's source on. A family of the app's is drawn in its own fonts alone, where the device has a family of the same name too. It is drawn only in its fonts of one width, by each font's `OS/2` `usWidthClass`, normal where a font gives none from 1 to 9: its fonts of normal width where it has any, else its widest narrower than normal, else its narrowest wider, as upstream picks a width before a weight and style ([font-kit's `find_best_match`](https://github.com/servo/font-kit/blob/master/src/matching.rs), after [CSS Fonts 3 § 5.2](https://drafts.csswg.org/css-fonts-3/#font-style-matching)). So a family of condensed and normal fonts is drawn in its normal ones, even at a weight that only a condensed one has. Of two of its fonts of one width, weight and style, the one whose path comes first is drawn, as upstream draws the first of two fonts added to a family. A family is the app's too once the app adds fonts of it with `add_fonts`, as **Fonts** under [Different](#different) says. Any other family is drawn in the device's default family. |
| `text.line_height` | |
| `text.text_align` | `Left` is the side a paragraph starts from and `Right` the side it ends at, so they are the other way around for text that is read right to left. |
| `text.white_space` | |
| `text.text_overflow` | Text that has one and no `line_clamp` is one line, cut at the width of its element. GPUI cuts it there only when all of it is wider than that, so there text with line breaks of its own keeps them. The ellipsis is Android's, whatever string `Truncate` is given. |
| `text.line_clamp` | No more lines than that are shown, counting the lines the text has of its own, where GPUI counts only the lines that wrapping makes and puts the rest of the text on the last. Text that is not wrapped is clamped too, and with an ellipsis it is one line. |
| `text.underline`, `text.strikethrough` | Whether the text has one. Android draws it in the color of the text and as thick as the font says, and never wavy. |
| `text.background_color` | |

Of the style given to `active` or `group_active`, only these are shown: the opacity, the translation,
the scale, the rotation, the background, the border color, the widths of a border, the gap in a border,
the elevation, the blur, the corner radii, the width and the height, the padding, the margin and the gaps. Of the backgrounds, only
a solid color is shown, over the element's own gradient if it has one. With a gradient there, the element
keeps the background it has.

Everything else that GPUI has in `Style` and `TextStyle` is ignored for now, including the width of a scrollbar, font
features and font fallbacks. What `gpui::native::StyledExt` adds to a style is sent too, as its entries under
[Different](#different) say.

## Different

- **Rendering:** an element becomes an Android view and not painted quads. There is no `paint` and no
  `Scene`, and the only custom drawing is a `canvas`'s.
- **`Element` is sealed.** Its only method is `into_any`, and app code cannot implement it. `AnyElement` has
  no methods. Compose with `RenderOnce` and views instead of writing an element.
- **One window.** The host Activity is the window, so `open_window` returns an error once the app has one,
  and `WindowOptions` has no fields. A process can hold several `GpuiView`s, in one Activity or in several, and the
  app shows in one at a time: a view takes it from the view that has it at its first layout in a window, the app
  renders for it, and the other is left empty. A view that lost the app takes it back once its Activity is started
  and no view in a started Activity has it: when the other view's Activity stops, as back closes it, when the other
  view leaves its window, as a fragment or a Compose destination that holds it is removed, or when its own Activity
  starts again. Of the views that can take it back, as of two Activities started at once in split screen, the one
  that had the app last takes it. The host keeps no view that has left its window.
- **The window's environment:** `viewport_size` is the size of the host's view, `scale_factor` the density of
  its screen, and `appearance` is `Dark` while the system is in dark mode and `Light` otherwise, never
  vibrant. `rem_size` is always 16 px and cannot be set. The host tells the app of them as it attaches and
  whenever its view or the screen changes, and every view is rendered again then. `gpui::native::WindowExt`
  adds `font_scale`, `safe_area_insets`, how far the system bars and the display cutout cover the host's view
  at each edge, and `keyboard_inset`, how far up from its bottom the keyboard covers it. The host measures
  them against its own view, which `GpuiActivity` draws edge to edge, under the system bars, the display
  cutout and the keyboard. It adds `animator_duration_scale` too, Android's animator duration scale, and
  `recommended_timeout`, which does what Android's `AccessibilityManager.getRecommendedTimeoutMillis` does with
  the timeouts that the user or an accessibility service asked for, for UI with controls and for UI with text
  or icons. The host reads them again each time they change from Android 13 on. Before that Android tells an
  app of no change of the timeouts, so the host reads them again each time its window gains focus, as when the user
  comes back from the system's settings, and it reads the scale as **Android's animator duration scale** says. Compose reads them as it shows the UI. `WindowExt` adds
  `is_touch_exploration_enabled` too, whether a touch exploration service such as TalkBack is on, as
  `AccessibilityManager.isTouchExplorationEnabled` says, which the host reads again each time Android tells
  it turned on or off. It adds
  `preferred_dialog_width` too, the platform's `config_prefDialogWidth` for the screen, 320 dp on a phone, at
  which Android first measures a dialog window that wraps its content, and which Material's dialogs are no
  wider than. The resource is not public, and on a device that has none by that name it is 320 dp.
  `gpui::native::SafeAreaElement` gives every interactive element `safe_area_padding`, which adds the safe
  area to the element's padding, and `safe_area_padding_at`, which adds it at the given `Sides` alone, as a
  bar at the bottom of the window takes it at its left, right and bottom: the host pads it as soon as the
  safe area moves, before the app renders again. An edge padded by a fraction is padded by the safe area
  alone where that covers it.
  `gpui::native::KeyboardAvoidingElement` gives every interactive element `avoid_keyboard`, which adds the
  keyboard's inset to the element's bottom padding, or, for one also padded by the safe area at its bottom,
  whichever of the two is more. From Android 11 on the host pads it in each frame as the keyboard slides, and
  before that once the keyboard has moved. The host's manifest gives `GpuiActivity` `adjustResize`, which no
  longer makes the view shorter, as the view is under the keyboard, but has Android tell the view how far the
  keyboard covers it as it slides rather than pan the window. `GpuiActivity` is not made again for a rotation,
  a resize, dark mode, a new density or a new font scale. For a new density or font scale its view attaches
  again, as a new activity's view does, so the host makes every view of the app again. Android does make it
  again for new locales, as it makes any Activity that does not say otherwise, so that its title and the
  resources it has read are in them. The host's view in an Activity whose manifest entry does take `locale` and
  `layoutDirection` attaches again for them instead. A subclass of
  `GpuiActivity` gets neither the keyboard's inset nor this unless its own manifest entry repeats the
  `windowSoftInputMode` and `configChanges` of the host's.
- **Right to left**, which GPUI lacks: the host shows the window from right to left where Android lays its view
  out so, which is where the first of the user's locales has a language that is written so and the app's
  manifest has `android:supportsRtl="true"`, which an app has to ask for. The app lays out and draws the same
  thing either way, and the host shows its mirror image: what GPUI names left is the edge that the window
  starts at, as Compose's and CSS's start is, and what it names right the edge it ends at. So paddings, margins,
  borders and their gaps, corners, insets, the safe area, rows, grids, anchored overlays, sideways scrolls and
  translations are mirrored, and each x that the app gives or is told, as of a mouse event, a `ScrollHandle`, a
  measured frame, a `Drag` or a `DrivenValue`, grows to the left from the right edge. A back gesture that comes
  from the right edge of the screen is then one from the left to a `DrivenValue::back`. Android lays a native
  view and a text input out from right to left too, and Tab and screen readers go through a row from its right.
  An image, an SVG or what a canvas draws is mirrored only if its element is given
  `gpui::native::StyledExt::auto_mirrored`, as an Android drawable is only if it is `autoMirrored`: an arrow that
  points back has to turn around, and a logo must not. Text is not mirrored: each paragraph runs the way its first
  letter with a direction does, and the window's way if it has none, and a line that a mirrored canvas writes moves
  to where it is mirrored to without turning around. Nor is a rotation, a gradient, the path that an element is cut
  to or a box shadow's offset. `gpui::native::WindowExt::layout_direction` tells an app which way
  the window is laid out, for what it draws differently. An element cannot be laid out another way than its window.
- **Locales**, which GPUI lacks: `gpui::native::WindowExt::locales` is the user's locales as BCP 47 language tags,
  the one they like best first. They are those of the host's view, so they follow the language that the user picks
  for the app in the system's settings from Android 13 on, before the system's own, and one that an app gives its
  Activity with `applyOverrideConfiguration`. Every view is rendered again when they change, and
  `gpui::native::ContextExt::observe_locales` registers a callback that runs before that, in which an app loads
  its translations again. `gpui::native::WindowExt::host_calendar` is the host's `gpui::native::HostCalendar` in the
  first of them: today in the user's time zone, the first day of the week, the names of the months and the days of the
  week, the short date pattern, the best patterns for a month and for a date, and the zero digit, as `java.time` and
  Android's `DateFormat` give them in the Gregorian calendar, which the components' date picker writes and reads
  dates with. Every view is rendered again when it changes, with the locales and when the date, the clock or the time
  zone changes. The engine translates and formats nothing of the app's. An app does that in Rust with a
  crate that takes the tags as they are, such as ICU4X's `icu`, whose `PluralRules` and formatters know each
  language's plurals, numbers and dates, or `fluent-bundle`, whose messages pick a plural themselves. Both bring
  their own data, where Android has its own on the device: an app that would not ship it calls Android's
  `getQuantityString` or `android.icu` through `GpuiHost`, as **The app's own Android code** says. Either
  way an app picks a plural by those rules and not by whether a count is 1: Arabic has six forms.
- **The system palette**, which GPUI lacks: `gpui::native::WindowExt::system_palette` is the system's tonal
  palettes from Android 12 on, and none before: accent 1, 2 and 3, neutral 1 and 2, and from Android 15 on
  error, each a `TonalPalette` with its colors at Android's shades 0 to 1000. They are the raw tones of
  `android.R.color.system_accent1_0` and the rest, and which of them an app uses for what is the app's to
  decide. The host reads them as its view attaches and on each configuration change. A new wallpaper or new
  colors from the user make Android create the Activity again, and its view attaches with the new palette.
- **The Activity's theme:** Android draws some parts of the window itself, in the colors of the Activity's theme:
  the window's background, which the starting window shows until the app's first frame, the scrollbars that the
  app gives no color, the glow
  at the end of a scroll before Android 12, the highlight over a focused element while a keyboard is in use, a
  text input's spelling suggestions, the toolbar over selected text on Android 10 but not on Android 17, and,
  until the app gives them some, whether the system bars' icons are dark. The autofill suggestions follow the
  system's dark mode instead. An element takes no color from the theme but how dark its shadow is, as elevation
  says. So an app gives its Activity a theme as light or as dark as its surface. `GpuiActivity` is not made again
  for dark mode, so a theme that follows dark mode gives the bars' icons the shade it has as the Activity is made.
  `gpui::native::WindowExt::set_status_bar_icons` and `set_navigation_bar_icons` give a bar dark or light icons
  for the rest of the window's life, in each Activity that shows it from the first batch its view applies; the
  starting window, and a new Activity until then, show the theme's. The host does not change them when dark
  mode changes: an app that follows dark mode gives them from `Window::appearance` and again in
  `observe_window_appearance`, as the gallery does.
- **Fullscreen, the screen's orientation and keeping it on:** `Window::toggle_fullscreen` hides the system bars and
  shows them again, and `is_fullscreen` says which the app last asked for. `toggle_fullscreen` takes `&mut self`,
  where GPUI's takes `&self`. While they are hidden the user swipes
  from an edge to see them over the app for a while. The safe area is then what the display cutout covers, and the
  bars that the user swipes in do not change it. The first time an app hides them, Android explains it in a window
  that takes input focus. `gpui::native::AppExt` adds `set_keep_screen_on` and `set_screen_orientation`, which
  locks the screen to `Portrait`, never upside down, or to `Landscape`, on either side unless the user locked the
  rotation, and with `None` leaves it as the Activity's manifest entry has it. Android ignores the lock in split
  screen and, from Android 16 on for an app that targets it, on a screen at least 600 dp across.
  - Each holds until the app asks again, in every Activity that shows the app, from before its first frame. An
    Activity keeps what the app never asked for as its manifest, its theme and its own code have it.
  - They go to the main thread as requests of the app's Android code do, after the batch of the turn they are
    asked in.
- **Element ids:** an id is also what keeps an element's view when it moves among its siblings. The engine
  compares each render with the views the host has. A child with an id is matched with the sibling that had
  it, a child that is a view with the sibling that showed that view, and the children that are neither are
  matched in order with each other. Siblings that share an id, or show the same view, all keep their Android
  views only while they all stay in place: when one of them does not, some of them get new ones. `ElementId`
  has only the `Integer`, `Name`, `NamedInteger` and `CodeLocation` variants and the conversions that build
  the first three: it has no `View` variant, and a view needs no id.
- **Element state:** `Window::use_keyed_state` keeps a state for the view that is being rendered, by its key,
  the ids of the elements it is in within that view, and its type, and `use_state` keys it by where it is
  called, as in GPUI. The view's node keeps it: it is the same in each render of the view that uses it and
  through the renders that skip the view, and it is dropped once a render of the view does not use it or the
  node is removed, even while the view's entity lives on. GPUI keeps it while each frame renders the element.
  As in GPUI, the state notifying renders again the view that was being rendered when it was made, and
  either method panics when no view is being rendered. That view observes the state, so a `DrivenValue` kept
  as the state is observed: the host tells the app of each of its frames and the view renders in each. A
  value kept inside a state of another type is not. `Window::with_id(id, f)` runs `f` as if inside an element
  with the id `id`, as in GPUI: the states that `f` uses are kept apart from those with the same keys outside
  it, and the elements it returns keep theirs where they are placed.
- **Views:** a view that keeps its place in the tree is rendered again only when its own entity notifies, when
  another entity that its last render read or updated notifies, when what it takes from the elements around it
  changes, which is the text style it inherits, the group that Android presses or focuses its elements with, and
  whether an element around it takes long presses, or when focus or the window's activation changes and its last
  render asked about them.
  What its components read counts as its render, and what a view inside it reads does not. Until then it keeps
  what it shows: `render` is not called, and its Android views, their properties and its listeners stay as
  they are, also while the views around it and inside it are rendered again. This goes for the root view too.
  A view that is shown in several places is rendered for each, and a view that is moved anywhere but among its
  siblings is rendered in its new place. The element a view renders takes the view's place, with no Android
  view for the view itself, so a view that another view renders with no element around it keeps its place when
  a different view comes to render it there, and a view that renders an element of another kind or with
  another id than before gets a new Android view. GPUI renders every view on each frame unless the app gives
  it to `AnyView::cached`, which this crate does not have, and a view that GPUI caches is not rendered again
  for an entity that it only read.
- **Why a view rendered:** `AppExt::last_renders` gives the views that the window's last render rendered, in
  order, each with its type name and a `RenderCause`: mounted, an inherited change, a focus change, or the
  entities that notified it, each with a `NotifySource` that names where `notify` was called and the entity,
  event emitter or global whose observer called it, or an animation frame, a refresh, the host or a change of a
  list or a scroll handle. `AppExt::log_renders(true)` logs each as it renders, at the info level with the target
  `gpui::render`. GPUI has neither. `App::notify` and `Context::notify` are `#[track_caller]` for it.
- **Elements with no view:** an element that only lays out what is in it has no Android view, and what is in it
  is in the view of the nearest element around it that has one. It gets a view once it is first given anything
  else, such as a background, an opacity, a listener, a focus handle, `display: none` or a prop that
  follows a driven value, or a child that is an overlay or has an exit or a `touch_target`, and keeps that view
  from then on. What is in it moves into the view and keeps its focus and its scroll, but a touch on it then is
  cancelled. As in GPUI, a touch goes to an element that is drawn past one with no view, and to what is under
  one where nothing in it is.
- **Clicks:** Android decides what a click is and which view it is on: a tap on the innermost click target under
  the finger, which is an element with a click, long press or double tap listener, or with a press of its own that an
  active style, a ripple or a pressed value shows, or an activation of the element that a keyboard has focused or an
  accessibility service names. The engine then runs the listeners from that element out, until one stops the
  propagation. `ClickEvent` is a struct, with no position, modifiers or click count. It has `is_keyboard`, and
  `source`, which GPUI lacks and which tells a touch, a keyboard and an accessibility service apart. A click
  that the host app's own code makes on a view counts as a touch. `ClickEvent::default()` is a keyboard click,
  as in GPUI. A click runs the listeners of the views the host had when it was made, which are those of the
  render before while the host has not applied the latest batch. A render that changes no view is not sent to
  the host, and its listeners take over at once. A listener that `cx.listener` made does nothing once its
  entity is released, so a click on a view that the app has dropped but the host still shows goes on to the
  listeners around it.
- **Long presses and double taps**, which GPUI lacks, are listened for with `on_long_press` and `on_double_tap`
  of `gpui::native::GestureElement`, on any element that takes mouse listeners. An element with either is a
  click target, as one with a click listener is, and only its own listeners run, not those of the elements
  around it. A long press on a click target that takes none and does not occlude, such as a button, goes to
  the nearest element around it that does, inside the overlay it is in and an element that occludes, and
  makes no click either; a text input keeps its own. Android decides what a long press is: a finger that stays down for the time that the user has set,
  Enter or Space held down, or an accessibility service that asks for one, which `LongPressEvent::source` tells
  apart. The listener runs while the finger is still down, with Android's haptic feedback, and no click follows.
  In a text input it runs in place of Android's selection of the word under the finger. The host decides what
  a double tap is, by Android's own times and distances: two taps of a finger on the element, which then make no
  click. So a tap on an element with a double tap listener is told of as a click only once 300 ms have passed
  with no second, or before that as another finger comes down elsewhere or another click is made, so that clicks
  are told of in the order they were made in. A second touch that scrolls, drags or is a long press leaves the
  first a click. A tap on an element with no double tap listener waits for nothing, and neither does a click of a
  keyboard or an accessibility service, which never makes a double tap. A finger that something around the
  element starts to scroll or drag with makes neither.
- **Focus:** an element that tracks a handle has a view that Android can focus, and Android decides where
  focus is. A handle that the app focuses is focused at once, and the host focuses the element's view at the
  end of the turn. In touch mode Android focuses only a view that a touch can focus, which of the elements' views
  only those of a text input and of an overlay that tracks a handle are, so there it refuses the others, and the app
  then has nothing focused. With a keyboard in use it moves focus among
  the views of the elements that track a handle, are clickable or scroll, and the app is told which handle
  has focus: none while the element that has it tracks none. Focusing a handle that no element tracks at the
  end of the turn, or that one tracks in an element with `display: none`, takes focus from every view, as
  `blur` does. When the focused element is removed, nothing has focus.
  When the element that tracks the focused handle gets a new view, such as when the Activity is
  created again, that view is focused, even if the user has just moved focus and the app has yet to hear of
  it. What the host says of focus before it has applied the batch that moves focus where the app last moved
  it is dropped. A released handle is not focused. Which element contains which is as the window was last
  rendered. The window is active while the Activity's window has input focus, which it does not while a
  dialog has it, and not while no host is attached. `on_focus` and `on_blur` are called after the other
  effects of the turn in which focus moved, so a move that is undone in that turn calls neither. GPUI calls
  them when it next draws the window. As in GPUI, nothing is focused for them while the window is not
  active.
  `focus_visible` shows its style while the element's view has focus out of touch mode, as after a key moved
  focus, where GPUI shows it while the element's handle is focused and the last input was a keyboard's. So it
  shows on any element whose view Android focuses, with or without a handle, and a text input that a tap
  focused shows it once a key leaves touch mode. Of its style, what `active` shows is shown, and the active
  style is shown over it while the element is pressed. Android draws its own highlight over a focused view out
  of touch mode, and none over the view of an element that has a focus style.
  `gpui::native::FocusWithinElement::on_focus_within`, which GPUI lacks, tells an element when the host's input
  focus moves into it and when it leaves it, whether or not the element that has focus tracks a handle, so an
  element around a button can tell what `contains_focused` tells only of handles. A move that the app makes is
  told of once the host has made it, and focus leaves every element when the host detaches. An element in an
  overlay is inside the element that the overlay is in, and an element that Android focuses only because it
  scrolls, and that has no listener, is inside none.
- **Tab order:** `Window::focus_next` and `focus_prev` move focus as in GPUI: through the elements whose handles
  are tab stops, by the indexes of the groups they are in and then their own, and in the order they are painted
  where those are the same. GPUI leaves the keys to the app. Here Android moves focus with no code of the app's:
  - Tab and Shift+Tab go through every element that Android can focus, as "Focus" says, in the order of the same
    indexes and groups, an element that has no index being at 0. Where the indexes are the same, they go as
    Android goes: from top to bottom, and in a row from its start, with what is in a group after what is in
    none, as in GPUI.
  - The arrow keys and a D-pad go to the nearest element that way, whatever its index.
  - `tab_stop(false)` keeps all of them from an element, a click target or an element that scrolls too. An
    element that tracks a handle and says nothing is no stop for `focus_next`, as in GPUI, and is one for the
    keys.
  - The first key after a touch gives focus to the first element in that order.

  What is in an overlay comes after what is beneath it, the rows of a list come together where the list is shown
  among the elements with its index, and while a modal overlay is shown only what is in it and above it is in the order. An element
  with a `tab_index` that tracks no handle has one of its own, as in GPUI, though it has no id. Where GPUI passes
  over the `tab_index` and `tab_stop` of an element that tracks a handle, here they count for what the handle was
  not given. The index and the stop of a `FocusHandle` are set by its methods and are not fields.
- **Keys and actions:** `actions!`, `register_action!`, the `Action` derive, `NoAction`, `App::bind_keys`,
  `clear_key_bindings`, `on_action` and `build_action`, `KeyBinding`, `Keystroke`, `KeyDownEvent`, `KeyUpEvent`, key
  contexts and their predicates, `InteractiveElement::key_context` and the listeners of actions and keys, and the
  order in which an action and a key reach their listeners are GPUI's. What differs is that Android has the
  keys too, and wants each back if the app does not use it:
  - The app is given the keys of a hardware keyboard, after the keyboard app has passed on them, and none that an
    on-screen keyboard sends. A key is named as GPUI names it on Linux: `ctrl`, `alt`, `shift`, `super` for the
    Meta key and `fn`. A letter has the name of the Latin key in its place. Back, volume and the other keys that
    GPUI has no name for, dead keys and the modifiers alone go to Android only.
  - The host gives the app only the keys that are part of a binding, in whatever context, and all of them while an
    element listens to keys with `on_key_down` and the like. Such a key waits for the app's thread, and those
    pressed after it wait with it, but for those that go to Android only. If no listener takes its action and none
    calls `stop_propagation` for the key, Android then has it, in order, as if the app had not: it is typed, clicks
    or moves focus. With nothing focused, Android has it once it is released. The other keys never wait. A key
    that could be the first of a longer binding waits for up to a second, as in GPUI.
  - Android does not act on the release of a key that the app used. `stop_propagation` for a key that comes up
    only keeps it from the app's other listeners.
  - A key that the app was given and does not use loses what the system falls back to, such as Back for Escape.
  - A key goes to the element whose handle has focus, or to the one whose view Android has focused, and outwards
    from there, out of overlays too. With nothing focused it reaches the window's outermost element, where in GPUI
    it reaches only the listeners of the app, so the shortcuts of the whole window belong there. The first Tab,
    arrow, Space, Enter or Escape after a touch, with no modifier, gives an element focus if one can have it, and
    the app is not given it.
  - `Window::dispatch_action` and `App::dispatch_action` run the listeners once the code that calls them has
    returned. With no window, only those of `App::on_action` run.

  `KeyBinding::new` panics with the text that does not parse. An action built by name is found among those that
  the macros registered, at each call.
- **Text inputs**, which GPUI lacks, are made with `gpui::native::text_input`, an Android `EditText` that
  shows and edits the text of a `TextInputState` entity. The state's text is what the host last said the
  input has, which counts what the keyboard is composing, or what the app set since. The state emits
  `TextInputEvent::Changed` when the user changes the text, and `Submit` with the text when the user
  presses the keyboard's action key, or Enter in an input of one line. The host counts the user's edits:
  `set_text` gives the input its text only if the user has not typed in it since the app last heard of
  its text, so that clearing an input after a submit keeps what the user typed meanwhile, and the app
  hears of that instead. `replace_text` gives it its text whatever the user typed, and the app does not
  hear of what the user typed before the input had it, nor of a submit of a text that the app has set
  since. `set_text` of the text that the state has already sends nothing, and setting another puts the
  cursor at its end. A set that the host takes gives the input the state's selection too, and leaves a text
  that the input has already alone, with what the keyboard is composing in it. `selection` is what is selected of the
  text as a range of its bytes, which the host tells of with each edit and each move of the cursor or the
  selection's handles, and `set_selection` selects a range, or puts the cursor at an empty one, by the rule
  of `set_text`: the host takes it only if the user has not typed since the app last heard of the text, so
  a selection based on an older text neither moves the cursor out of what the keyboard is composing nor
  drops a key typed meanwhile, and the app hears of the user's selection instead. A selection set after a
  text in the same turn selects in that text, and another text set after it puts the cursor at that text's end. An
  input is one line unless it is `multi_line`, where Enter starts a line, but for an input of a number or
  a phone number. A multi-line input grows and shrinks with its lines in the frame that shows the edit, up
  to its `max_lines`, past which it stays as high as that many lines and scrolls its text to keep the
  cursor in sight. Its text style's line clamp is not used. `highlights` draws ranges of its text
  in another style, as `StyledText::with_highlights` does. They are ranges of the text that the app
  renders the input with: the host moves them with what the user types until the app renders it again,
  and a character typed at the edge of one is not in it. `mask` formats the text as it is typed: each
  `#` of the mask takes a digit, each `A` a letter and each `*` either, and each other character is the
  mask's own, which the input shows up to the last place that is filled, also in an input of a number,
  whose keyboard types only digits. A character that fits no place left is dropped, and the cursor stays
  after the character typed before it. The host formats the text once the keyboard ends its batch of
  edits, as a keyboard puts the cursor after its edit once it has made it, and not while the keyboard
  composes a word. A text that the app sets is formatted too, and the app hears of the formatted text,
  with the mask's own characters, as of an edit. Compose's `OutputTransformation`, which formats only
  what is shown, has no counterpart: Android's `EditText` shows the text that it edits. `input_type`
  makes it an input of a password, an email address, a number, a phone number or a web address, which is
  the type of keyboard that shows for it, and
  `ime_action` names the keyboard's action key: `Next` and `Previous` also move focus, `Done` also hides
  the keyboard, and the others keep it. `read_only` lets the user select and copy its text but not edit
  it, and shows no keyboard for it. `disabled` keeps it from taking a touch or focus, and takes focus
  from it, which hides the keyboard. While the app's view is in a window that has focus, the host hides the
  keyboard whenever the view that has focus in that window is not a text editor, as Android's
  `onCheckIsTextEditor` tells, whoever showed it: a native text field beside the app's view keeps its
  keyboard, and a view of the host app's own that takes text without saying so there loses it. Under a
  parent that consumes the window's insets, or, on Android 10 or in an app that targets an Android before
  11, after an earlier sibling that consumes them, a keyboard that Android shows by itself stays up until
  focus next moves. `cursor_color` colors its cursor and the handles that select its text,
  which without it are in the input's text color, as CSS's `caret-color: auto` is, and `selection_color` the
  color behind the selected text, which without it is the input's text color at 40% of that color's opacity,
  as Material draws a selection in its handles' color. None of these takes the activity theme's accent, which
  need not show on the app's own surface: an app that wants its accent there gives it. `hint_color`
  colors its hint, which without it is the input's text color at 70% of that color's opacity, as Android's
  dark Material themes draw a hint. `autofill_hints` tells Android's autofill services what the input
  holds, such as a username or a password, which without it they make out for themselves, so that a
  password manager can fill it. An input is as
  wide as its text or its hint unless its style gives it a width, and its lines are as high as its line
  height, unless that is less than its font needs, with its text inside its padding and border. Of its text
  style, its color, size, weight, style, family, line height, letter spacing and alignment are used. It draws no background of
  its own. It tracks its state's focus handle unless it is given another. The keyboard shows when the app
  focuses an input, and hides when the app moves focus to an element that is not one or blurs. A new Activity
  shows each input with its state's text and selection, and focuses the one that had focus. A labelled input that is not a
  password has exactly the input's text as its node's text, and the label is told beside it, as the
  accessibility section says.
- **Accessibility:** GPUI tells accessibility services nothing of an element. Here
  `gpui::native::AccessibleElement` gives every interactive element `accessibility`, which takes a label, a
  role, whether it is checked, selected, expanded or disabled, a range with its value, a state description, a
  live region, a pane title, an error, whether it is hidden, whether it is a selectable group, and the labels of
  its click and its long press, and `on_range_action`, which a service's set or step of that range reaches, and
  `on_dismiss_action`, which a service's dismiss of the element reaches. A click that a service makes is a click
  whose `source` is `ClickSource::Accessibility`. On Android each is what the element's view tells in its
  `AccessibilityNodeInfo`:
  - The label is the view's content description, which a service reads in place of the text in the element.
    A labelled text input that is not a password keeps exactly what it holds as its node's text, since a
    screen reader measures an edit box by its node's text to select all of it, move the cursor to its end
    and insert into it. An input's label is told elsewhere in the node:
    - while the input is empty, in its hint text, followed by the input's own hint with ", " between them,
      and in the same words in place of the hint in the text of the view's events, which is what a screen
      reader reads as the input takes input focus;
    - once it has text, in its tooltip text, which the view does not have, so no tooltip shows on screen;
    - for a password, in its content description, which a screen reader reads before the count of its
      characters;
    - once it has text, in the content description of the view's input focus event too, after the text with
      ", " between them, or alone for a password, since a screen reader that does not move its own focus to
      an input that takes input focus reads only that event. The event's text stays the view's own.

    A service that reads only a node's text, content description and hint text does not get the label
    of an input that has text.
  - A role is the class name of the widget of that kind: `Button`, `CheckBox`, `Switch`, `RadioButton`,
    `SeekBar`, `ProgressBar` or `ImageView`. A heading is a node that is one. A tab has no class name, and the
    role description "Tab". A
    selected tab or radio button is not clickable and offers no click, and a tab that becomes selected sends
    `TYPE_VIEW_SELECTED`, as a view does, where a node of another role sends a content change.
  - Checked makes the node checkable, and checked or not. From API 36 on, one that is checked in part is told
    so. Before that it is told as not checked, with the state description below.
  - Selected, true or false, makes a tab's node one that can be selected, and true is its `isSelected`. It
    makes any other node checkable, and checked while selected, in place of what checked says, as Compose
    tells `selected`: of Android's own widgets only a tab is told as selected. Disabled makes the node
    not enabled, though its listeners still run for what a service asks of it.
  - Expanded gives a clickable element the action that collapses it or the one that expands it, either of
    which is a click, and is refused while the element is already as it asks. From API 36 on the node's
    expanded state is told too.
  - A range is a `RangeInfo` of floats. With a range listener the node offers `ACTION_SET_PROGRESS`, and
    scrolling forward while the value is below its end and backward while it is above its start, as Android's
    seek bar does, in place of the scrolling of an element that scrolls. These reach the listeners as
    `RangeAction::Set`, with the value clamped to the range, and as `Increment` and `Decrement`, whose step the
    app decides. A set that gives no value, or one that is not a number, is refused.
  - A state description is the node's state description, which a service reads in place of what it makes of
    the node's checked state or range. AndroidX's `AccessibilityNodeInfoCompat` sets it, and puts it in the
    node's extras before API 30. The view itself tells services of a change of it, as Android's views do.
    Where the app gives none, the host gives the one that Compose does: "Selected" or "Not selected" to a node
    that can be selected and is not a tab, "Partially checked" to one that is checked in part, "On" or "Off" to a
    switch, and "In progress" to a progress indicator that has no range. A service makes a percentage of a range
    itself, where Compose gives that too.
  - A live region is the view's polite or assertive live region. A change of a text in it, of its label or of
    its state is told to services, as Android's own views tell them.
  - A dismiss listener gives the node `ACTION_DISMISS`, which reaches the listeners as a `DismissAction`,
    as Compose's `dismiss` semantics is told. It has no label of its own, so a screen reader names it in
    the user's language, where Compose's can be given one. It is offered while the element is disabled
    too, as a range action is, where Compose offers it only on an enabled node. The view is important for
    accessibility, since from API 29 to 34 Android leaves out a view whose only claim is its delegate, but it
    is no stop for a screen reader for the action alone.
  - A pane title is the view's accessibility pane title. Android tells services that the pane appeared, with
    its title, when the view is shown or given the title, and that it went when the view goes, is hidden or
    loses the title.
  - An error makes the node's content not valid, and is the node's error, which a service reads with the node.
    One that is empty is told as "Invalid input". An element with an error describes itself, as one with a label
    does. The view itself tells services of a change of the error.
  - A hidden element's view is not important for accessibility, and neither is what is in it
    (`IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS`), whatever else the element tells: a service neither
    finds it nor reaches it. It is still drawn and still takes a touch.
  - A selectable group is a `CollectionInfo` of its items, and each item a `CollectionItemInfo` of its place
    among them and whether it is selected, as Compose's `selectableGroup` is told. Its items are the nearest
    nodes under it that tell services anything and can be selected, in order, as Compose's are: an element
    that tells them nothing, such as the box around a list item's container, is passed through, and one that
    scrolls, is a list or is a live region is not. They are one row where their middles are farther apart
    across than down, added up from each to the next, and one column otherwise. The group is important for
    accessibility but no stop for a screen reader.
  - The labels of a click and of a long press are those of the node's `ACTION_CLICK` and `ACTION_LONG_CLICK`,
    while it offers them, which a screen reader says in place of only that the node can be clicked or long
    pressed, as Compose's `onClickLabel` and `onLongClickLabel` are told. A click target inside an element that
    takes long presses, and that takes none itself, has that element's label for its long press, as its long
    press goes to that element's listeners.

  What the host says of its own, which is quoted above, is in the user's language: its strings are Compose UI's, with
  their translations, as Android resources whose names start with `gpui_`, which an app can replace with its own.
  `WindowExt::host_strings` gives the app more of them, Compose's and Material Components for Android's names for a
  sheet, a side sheet, a dialog, a snackbar, a rail, a drawer, a tooltip and its long press, a range slider's thumbs, an
  exposed dropdown menu's toggle, a search bar's field, a date picker's titles, buttons and errors, and their parts,
  which the components take where the app gives no name, and the words of a time picker, whose numbers the components
  put in place of `%1$d`.

  An element that describes itself is important for accessibility, and Android decides for one that does not.
  Such an element is also one stop for a screen reader, which reads the texts in it with what it is. A list
  takes only a label, a live region and a pane title: Android's list tells services of itself. A range action
  or a dismiss, like a click, reaches the listeners of the views the host had when it was made: those of the
  element alone, from the first added, until one stops the propagation.
- **Test tags**, which GPUI lacks: `AccessibleElement::test_tag` names an element for tests, in every build.
  - A headless test runs the app in a `gpui::native::TestApp`, of the `test-support` feature, whose `find_tag` gives the
    node that has the tag in the batches sent to the host, which the test can click or read the props of. A tag that
    two nodes have is a bug of the test, and `find_tag` panics on it.
  - Without Android, `gpui_native_preview::Preview` runs the app in a `TestApp` on a screen of a given size and draws
    the screen as an SVG: laid out by the host's layout, with each node's background, border, corners, opacity and
    text, and the text measured with an average width for each character and drawn at the start of each line, upright,
    plain and whole, in a sans-serif font. It draws no images, SVGs, canvases, native views, list rows, overlays,
    shadows, gradients, transforms or text runs, and a prop that a driven value moves keeps the value it was set to.
  - On Android the tag is the tag of the element's view, which Espresso's `withTagValue` and `View.findViewWithTag`
    match, and the resource name of the view's accessibility node, which UI Automator's `By.res` matches, as Compose's
    `testTag` is with `testTagsAsResourceId`. A tag tells services nothing else of the element. A list is found by its
    view's tag alone: Android's list tells services of itself, with no resource name.
  - A shot of a tagged element for a golden image is the part of `UiAutomation.takeScreenshot` in the bounds that UI
    Automator gives it, which shows the shadows and blurs that only the GPU draws, where `View.draw` leaves them out.
- **Layout Inspector**, which GPUI lacks: Android Studio's Layout Inspector shows the host's views, a class for each kind
  of node (`ContainerView`, `TextNodeView`, `ImageNodeView` and the rest), and two attributes on each: `gpuiNode`, the
  node's id, and `gpuiName`, the type of the view whose render made the element and the element's id after a `#`, such as
  `counter::Counter #add-one`. An element that only lays out what is in it has no view, so it is not shown. A debug build names its nodes and a release build does not, and
  `AppExt::name_nodes` turns it on or off from the next render. A `TestApp` names none until it is asked, so that its
  batches are the same in either build.
- **Layout:** the host lays elements out after the render, so an element knows its bounds only if it asks.
  `gpui::native::MeasuredElement` gives every interactive element `on_layout`, whose listener the host's
  report of the element's frame reaches once it has laid the element out, and again whenever the frame
  changes: a `Bounds<Pixels>` whose origin is where the element is in the element it is in, before that one
  scrolls it. For the root of a list's row it is where the root is in its row. Only the element's own
  listeners run, from the first added, until one stops the propagation. A render that a listener causes is
  shown a frame after the one it was laid out from. An app that is behind is not told of a frame of an
  element when the host's next report, with nothing between them, is of that element too. As with a click,
  the listeners are those of the views the host had. The report is of the element's node, so an element with
  no id that takes over the node of a sibling, as the other branch of an `if` does, is told of a frame only
  once that changes. GPUI gives every element its bounds on each frame.
- **Transforms**, which GPUI lacks for `div`: `gpui::native::StyledExt` gives every styled element
  `translate_x` and `translate_y`, each a length or a fraction of the element's own width or height, `scale`,
  `scale_x` and `scale_y`, and `rotate` in degrees clockwise. The element is scaled and turned about its
  center, or, if it is an anchored overlay or a child of one, about the point the overlay's `anchor` says, and
  then moved, and drawn so with what is in it and its shadows, while its layout and the frame
  that `on_layout` reports stay where they were. A touch goes to where the element is drawn, for clicks and
  for mouse events alike. Android gives a view no touch outside its parent, so an element that moves far
  is put in a parent that covers where it goes.
- **Elevation**, which GPUI lacks: `gpui::native::StyledExt::elevation` raises an element above its parent,
  and the host casts a shadow under it from its box's corners, as Android casts a raised view's: from a light
  above the window, as dark as the Activity's theme makes shadows, and black. The element keeps its place
  among its siblings, where Android draws a raised view over them by its height and gives it their touches:
  a sibling after it is drawn over it and its shadow. The shadow is faded with the element and the elements it
  is in, moved, scaled and turned with the element, and drawn past its parent and cut off where a box shadow
  is. There is none on a canvas that the GPU does not draw, as when a view is drawn into a bitmap. An
  elevation below 0 is 0.
- **Blur**, which GPUI lacks: `gpui::native::StyledExt::blur` draws an element blurred, with everything in it,
  its background and its border, with the radius as the standard deviation, as CSS's `blur` filter does. The
  blur spreads past the element's bounds and its corners, but what is drawn past its bounds is cut off there
  before it is blurred. Its shadows are not blurred, and its opacity fades it as one picture, where an element
  with no blur has each thing it draws faded on its own. A blur below 0 is 0, and one of half a pixel or less is
  not drawn. Android blurs a view from Android 12 (API 31) on, and only on a canvas that the GPU draws. On
  Android 10 and 11 the element is drawn as it is with no blur, and nothing else about it changes.
- **Border overlays**, which GPUI lacks: `gpui::native::StyledExt::border_overlay` makes an element's border
  take no room in the layout, as Compose's `Modifier.border` does, so its padding starts at its edges. The
  border is drawn as any other is, inside the element's bounds and over what is in it, with the same widths,
  color and corners, and its color moves and binds as one's does. An element whose overflow is hidden cuts
  what is in it at its bounds, not inside the overlay, which is drawn over what is cut.
- **Radial gradients**, which GPUI lacks: `gpui::native::radial_gradient(center, radius, from, to)` is a
  `Background` that goes out from a point in a circle, for an element or for a path in a canvas. The center
  is in fractions of the width and the height of what it fills, and the radius is a fraction of its shorter
  side.
- **Elements cut to a path**, which GPUI lacks: `gpui::native::ClippedElement` gives every interactive element
  `clip_path(path, view_box)`, which cuts everything the element draws to the inside of a path, by its fill
  rule: its background, its border, its ripple and what is in it. The path is drawn in a box of the size
  `view_box`, and stretched with that box to the element's. The shadows of the element's box are not cut, and
  the element takes touches in all of its bounds. No transition moves the path.
- **Border gaps**, which GPUI lacks: `gpui::native::StyledExt::border_gap(edge, start, length)` leaves a gap
  `length` long in an element's border along one `gpui::native::Edge`, `start` from the edge's left or top end
  whichever way the element's text runs, or from its right where the window is laid out from right to left, as the notch of an outlined text field's label does. The gap cuts the
  border across that edge's width and across the arc of a corner it reaches, but never across the straight part
  of another edge. A start or a length below 0 is 0. `Animated::BorderGap` moves the start and the length, and
  `Bound::border_gap_start` and `Bound::border_gap_length` bind them, along the edge that `border_gap_edge` gives.
- **Transitions**, which GPUI lacks: `gpui::native::TransitionElement` gives every interactive element and
  every canvas `transition`, which has the host move one of the ways it is drawn or laid out, an `Animated`, to
  each new value over time: its opacity, its translation, its scale, its rotation, its background, its border
  color, its border's widths, the gap in its border, its text color, its corner radii, its elevation, its blur, its size, which is its width and its height, its padding, its margin or its gaps,
  or a canvas's drawing, as said under Canvases. A border that takes room in the layout, which is not an
  overlay, moves what is in the element as its widths move, as a padding does. One that a render makes an
  overlay takes no room from then on, and one that a render makes take room again takes the room of its
  widths as they are drawn on their way. The text color is given on the element whose text style
  gives it, and moves the texts and text inputs in it that take their color from it, and an svg's own: a
  text or input in an element that gives a text color, a transition of it or a binding of it moves only as
  that element's transition or binding says, and changes at once with neither, and a run of styled text in
  a color of its own changes at once. A `Timing` says how: a tween, which takes a duration along a `CubicBezier` easing curve, or a spring
  of a stiffness and a damping ratio. The host runs the transition on its own frames, so it runs while the
  app's thread is busy, and the app sees only the values it gives. A change while a value moves starts from
  where it is drawn, and a spring keeps its speed. Where a spring overshoots, opacity and a color's channels
  stay from 0 to 1, and a radius, an elevation, a blur, a border's width, the start and length of its gap, a size, a
  padding and a gap stay at 0 or more, where a margin does not. A gradient changes at once, and where a
  background changes between a color and a gradient, the color fades in or out over what is there once the
  gradient has come or gone. A color moves through its alpha and its red, green and
  blue each times its alpha, so a color that goes to or from transparent keeps its own and only fades. A
  prop that goes back to the value it has with no style of its own, as when its style is removed, moves
  there like to any other value: opacity to 1, a translation, a scale and a rotation to none, a background
  or border color to transparent, a text color to the one that the text takes from around the element, and a
  radius, an elevation, a blur, a border's width, the start or length of its gap, a padding, a margin or a gap to 0. The values an element is created with
  apply at once, as does each change while the system's animations are off, a change of a translation, a
  size, a padding, a margin or a gap from a length to a fraction or back, unless it is drawn at 0 or goes
  to 0, which is a length in either, and a change to or from `auto` other than one of a width or a height
  from or to a length in pixels or rems or 0. Such a width or height that goes to `auto` moves to the size
  that `auto` gives it, which the host learns by laying the element out `auto` once before the frame is
  drawn, and is `auto` again once it gets there, so that it then follows what is in it; one that goes from
  `auto` moves from the size the element was laid out at, so an accordion's height opens and closes on its
  transition. A change in the same render as a change of the element's transitions is moved
  by the transitions it had before. Of the transitions given for one of the ways it is drawn, the last one
  counts. The element's active style moves the same way as the element is pressed and let go. A change to
  the element's own value while it is pressed shows once it is let go, and a change to its active style
  while it is pressed moves to the new one. While a size, a padding, a margin, a gap or the width of a border
  that takes room moves, the host lays its view out on each frame, so what is laid out around the element
  moves with it, and `on_layout` is told of each frame the element is laid out in, or of the last of them if
  the app is behind. The minimum and
  maximum sizes, the flex basis and the insets are not moved, and an element's coming and going only by its
  entrance and its exit.
- **Entrances**, which GPUI lacks: `TransitionElement::entrance` gives an element a style that a render that
  adds it starts it from. Its opacity, translation, scale, rotation, background, border color, corner radii,
  elevation, blur and the start and length of its border's gap start where that style has them, and move to its own as its transitions move them, on the host's frames.
  One that has no transition starts at its own value, as does a translation that the entrance gives in
  another unit than its own, unless one of the two is 0, and its layout is never moved. The window's first
  render runs no entrance, nor does a new Activity's, nor a list's row that the list had no node for, as one
  that comes into sight, where an element added in a row that the list shows already enters.
- **Exits**, which GPUI lacks: `TransitionElement::exit` gives an element a style that a render that removes
  it takes it to. The element and what is in it are gone from the app in that render, and their ids are
  free, but the host keeps drawing their views where they were, as Android draws a view that leaves, while
  the props that an entrance moves go where that style has them, by the same rules. One that has no
  transition goes there at once, and the views go once none moves. They take no touch or focus and are not
  shown to accessibility services, and they are drawn over the element's siblings, those that take its place
  included, not in its place among them, as an overlay that exits is drawn over the other overlays. Where a
  render removes nested elements, only the outermost one's exit runs and the others are drawn as they are in
  it, apart from an overlay declared in them, which goes at once, as does the view that a native view holds,
  and an image stops loading and a scroll stops. An overlay that goes on its own exits in the overlays'
  layer, where it was last placed. A native view has no exit, and a list's row none when the list lets go of
  it. An exit ends early when the element that it is drawn in goes, moves among its siblings or leaves a
  list's sight, or the Activity does.
- **Driven values**, which GPUI lacks: a `gpui::native::DrivenValue` is a number that lives on the host and
  moves props there on the frame it changes, without a render and whether or not the app thread is free.
  `DrivenValue::free(number, cx)` makes one that the app moves with `set`, which reaches the host at the end
  of the turn, and `DrivenValue::looping(period, repeat, cx)` one that the host runs from 0 to 1 over
  `period`, and then from 0 again or back down, as `gpui::native::Repeat` says, for as long as it exists.
  `DrivenValue::scroll_offset(&handle, axis, cx)` makes one that the host keeps at how far the element that
  tracks the `ScrollHandle` is scrolled along `axis`, in logical pixels, growing as the content moves up or
  left: the handle's `offset` negated. `DrivenValue::scroll_movement(&handle, axis, min..=max, cx)` makes one
  that the host moves by each distance that element scrolls, and keeps from `min` to `max`, and
  `DrivenValue::list_movement(&state, min..=max, cx)` the same for a list that shows the `ListState`.
  `DrivenValue::list_offset(&state, cx)` makes one that the host keeps at how far that list's items have
  scrolled up from where its first item is at its top, exact while the first item is in sight and
  `f32::MAX` while only later items are, as an observer of it is told too, so it is for props bound through
  stops that end within the first item's height and not for arithmetic. A first item that the list shows a
  blank for is measured with the blank. The host moves it to where the list is as the list is first laid out,
  before the list is drawn, and the list is given the views of the items it shows first with it, so it is
  measured with them from the list's first frame. A list whose first item is under its top, as a list aligned to
  its bottom has it while its items do not fill it, has it at 0.
  `DrivenValue::pressed(press, release, cx)` makes one that the host moves to 1 with the `Timing` `press`
  while an element that `gpui::native::DrivenElement::presses` it is pressed, or a drag that `Drag::presses` it
  holds a finger, and back to 0 with `release` once none does. `animate_to(target, timing, cx)` has the host move a free value to `target` with a transition's `Timing`,
  on every frame until it gets there, and returns a `Task<gpui::native::Settled>`. `set` and `animate_to`
  panic on a value that is neither free nor made by `DrivenValue::back`. `gpui::native::DrivenElement::bind` binds a prop of an interactive element to a value with a
  `gpui::native::Bound`: the opacity, a translation, a scale, the rotation, the background, border or text
  color, the width of its border along an edge, a corner's radius, the start or length of the gap in its
  border, its width or height, its padding or margin along an edge, or its gap along an axis, through stops that
  give the prop at numbers of the value, linear between them and
  clamped outside them, or whether the element is hidden, with `Bound::hidden_at`, which hides it while the
  value is at that number. A color between stops is mixed as a transition moves one, through its alpha and
  its red, green and blue each times its alpha. A size, a padding, a margin or a gap that a value moves is laid
  out again on each frame it moves, with what is laid out around the element. A binding without stops, with a
  stop's number not above the one before, or with lengths in two units, a length and a fraction, of which 0 is
  either, panics where it is made. One value can drive props of several elements, and a later
  binding of the same prop of an element replaces the earlier one.
  - A bound prop gets its value from the binding alone: no value of the element's own, none while it is
    pressed, hovered or focused, no transition, entrance or exit, and no length from a frame. A debug build
    panics when it renders an element that gives a bound prop a value in its style, its active, hover or
    focus style, its entrance or its exit, a transition, or a length from a frame.
  - An element hidden through a binding is hidden as `invisible` hides one, and the host decides the rest on
    the frame the value changes, as it does for `invisible`: the element and what is in it take no touch, hold
    no focus, are not shown to accessibility services, and no back handler in them counts. The keyboard of a
    text input in them that had focus goes, unless the focus ends in another input that can be edited.
  - A scroll-linked value is held by its handle or list state until that is dropped. It moves while an
    element that scrolls tracks the handle, or a list shows the state, and stands still while none does. A
    value made after the element is shown moves from the next batch. The offset form follows every change
    of the offset, also a jump to where the handle asks and one that a change in the content's size makes.
    The movement form follows the user's drags and flings, what accessibility services scroll and the scrolls
    that bring a focused view into sight, and not a jump or glide that the handle or `ListState::scroll_to` asks for,
    nor a splice or a change in the content's size: a message that comes in above the messages in sight
    leaves a bar that follows the list where it is. A range whose ends are not finite numbers, or whose start is after its
    end, panics where the value is made.
  - Several elements can press one value, which is then at 1 while any of them is pressed: it goes to 1
    when the first is pressed and back to 0 when the last is released, and an element that stops pressing
    it, or goes, while it is pressed counts as released. A press that comes before the value is back at 0, or
    a release before it gets to 1, moves it on from where it is, and a spring keeps its speed. Android
    presses the element as it does one with an `active` style, after a short wait inside a scroll
    container and not for a touch that scrolls, so an element that presses a value takes clicks. An element
    that presses a value that `DrivenValue::pressed` did not make panics when it renders.
  - The host has a value from the batch that first binds a prop to it, or that shows an element whose
    scrolls move it, that presses, drags or pinches it, or whose back gesture moves it, until a batch after its last handle is dropped, and a host that
    attaches later is given every value that is not dropped at the app's number. A looping or press-linked
    value starts at 0 on each host instead,
    and an offset value at how far its element is scrolled there. A movement value starts at the app's
    number while its element's scroll is restored, so one that the app does not observe starts again from
    the number it was made with.
  - A looping value runs on every frame while a node bound to it is shown and the Activity is started, and
    stands still otherwise. A node that the value hides through `Bound::hidden_at` counts as shown while what
    it is in is shown, so the value can show it again. The host asks for a frame only while a looping value
    runs or it has a number to tell the app of, so a screen where nothing moves takes none.
  - `set` and `animate_to` are commands, and the later of two takes over from an animation the earlier
    started. An animation moves from where the value is on the host, and a spring keeps the speed of the
    animation it takes over from. While Android's settings turn animations off, the value jumps to its
    target. The task resolves once:
    - as `Settled::Completed(target)` once the value gets there, which is also what a host that detaches
      does first to each animation;
    - as `Settled::Interrupted` at the number where the host stopped the value, once a later command reaches
      the host;
    - as `Settled::Interrupted` at `number` once a later command is given while no host has the
      animation, which then never moves the value, or once the app drops the value.

    A host is given an animation with the value, and a host that detaches before it has the animation never
    had it, so an animation that no host has waits for the next.
    `number` is the animation's target once it completes. While the value moves, the host tells the app of
    it as of any other change, once a frame while the app observes the value, and the end of the animation
    is the last it tells of.
  - `number` is the last number the app set or the host told of. The host tells the app of its own changes
    only while the app observes the value: while it has an `observe` of it, or while a view that the window
    shows read it, with `read` or `read_with`, in its last render. A render that only sets or animates the
    value updates it and does not observe it, though the view is rendered again when the value notifies,
    as under Views, which it does when one of its animations ends. Each
    report is a turn on the app thread: a running looping value that the app observes is one each frame.
    Bind props to a value, and read its number in a render only where the text or the tree changes with
    it.
- **Drags that the host runs**, which GPUI lacks: `gpui::native::DrivenElement::drag` has the host move a
  free value with a finger on the element, as a `gpui::native::Drag` says, whether or not the app thread is
  free, and settle it on a snap point when the finger lifts, after which the value emits `DragEnded`.
  `Drag::new` moves the value as far as the finger moves, `Drag::position` puts it where the finger is
  along the element, and `Drag::steps` puts it on the step nearest to there. A tap on the element sets the value of a
  position or steps drag too, and the value emits `DragEnded` for it, but the tap still clicks what is under the
  finger. `Drag::bounds` keeps the value in a range, 0 to 1 unless the drag is given another, and `Drag::travel` is
  how far the finger moves to take it from one end to the other, the element's own size unless the drag is given
  another, and a travel below 0 has the value rise as the finger moves left or up. A drag of a value that is not
  free, one in steps with no steps, and one with a snap point outside its bounds panic when an element shows it.
  `Drag::scrolls_content_at` has a list or a vertical scroll container in the element
  scroll while the value is at the `DragBound` it names, and move the value otherwise, as a sheet that holds a list
  does; the element is one around that content, and one that is itself a list or scrolls panics when it
  renders, as a horizontal drag given it does: content that scrolls sideways moves no value. `Drag::presses` has the drag press a press-linked value from when the finger takes the touch, before
  the elements under the finger are no longer pressed, until it lets its value go, so a value that the element
  presses too stays at 1 through the drag, as a slider's thumb that narrows under a finger needs.
  A released value settles, with the `Timing` of `Drag::settle`, a spring unless the drag is given another, on one of
  the snap points that `Drag::snap_points` gives, as Compose's anchored drags choose one: the nearest if the finger
  lifts at rest, the next if it flings the value at `Drag::velocity_threshold` or faster, and otherwise the next
  once the finger has moved the value `Drag::positional_threshold` past the one before, as Compose's sheet does
  at 125 dp a second and 56 dp. By default a fling is as fast as Android's minimum fling velocity, and the
  positional threshold is half the way, which is the nearest.
  - A released value with no snap points stays where the finger left it, unless its drag has
    `Drag::coast(friction)`, as a drag that follows movement can: it then coasts on from the speed the finger
    left it at, slowing exponentially as Android's `FlingAnimation` and Compose's `exponentialDecay` slow at a
    friction of 1, so that it goes its speed at the release divided by 4.2 × `friction`, until it comes to rest
    or to a bound of the drag, where it stops, and emits `DragEnded::Settled` there. Anything else that moves
    the value stops the coast where it is, which emits `DragEnded::Cancelled`: a command, or a finger that drags
    it again once it moves past touch slop, where Android's lists stop a fling as soon as a finger comes down. The
    coast follows Android's animator duration scale, and while the scale is 0 it goes to its end on the next
    frame. A drag that coasts and has snap points panics when an element shows it.
  - `Drag::across` has the finger run a second drag along the other axis, so that an element moves both ways at
    once: a touch that moves past touch slop either way starts both, and takes the touch from an element around
    it that scrolls either way. Each drag moves and settles a value of its own, which emits its own `DragEnded`,
    and something else that takes one value over leaves the other with the finger. Neither of the two has
    content scroll: either given it panics when an element shows it.
  - Only content that scrolls up and down moves a value this way, as Android's `HorizontalScrollView` tells
    the views around it nothing of its scrolls, and a horizontal drag given content scroll panics when an element
    shows it. Inside a horizontal drag a scroll container that scrolls sideways is left to the drag, which takes
    the touch first.
  - The content stretches at an end only with the movement that the value does not take. Android stretches
    content at an end from Android 12 on, and before that draws a glow there instead. So before Android 12, a
    finger that moves back from a pull at the content's end moves the value at once, where from Android 12 on
    it first takes the stretch back.
  - The content's fling moves the value on with what the content does not take, and so do the scrolls
    that accessibility services and a mouse wheel make, as Android's nested scrolling has them.
- **Pinches that the host runs**, which GPUI lacks: `gpui::native::DrivenElement::pinch` has the host move free
  values with two fingers on the element, as a `gpui::native::Pinch` says, whether or not the app thread is free:
  `Pinch::scale` how many times its size the element is, within bounds, `Pinch::rotate` how far it is turned, and
  `Pinch::pan` how far it is moved. The element that declares the pinch, or one centered in it, is drawn so by
  binding its props to the values. With a pan, what is between the fingers stays between them, and under each
  finger if the pinch scales and rotates too; without one, the element is scaled and turned about its middle.
  When the last finger lifts, each value stays where it is and emits `DragEnded`. `Pinch::new()` moves nothing until it
  is given what it moves, and a pinch that moves no value, one value twice or a value that is not free panics when an
  element shows it. While more than two fingers are down, the pinch follows the two that came down first.
  - The pinch takes the touch once the fingers have moved past touch slop toward, away from or around each other,
    which is before anything around or in the element scrolls with them. Two fingers that move side by side
    start a pinch that pans, and otherwise scroll what is around the element. An element that a first finger
    already scrolls, or another element that it drags, keeps the touch when a second comes down.
  - One finger starts no pinch. An element that one finger moves too declares a `Drag` of the same values, which
    a second finger turns into the pinch, and the last of two fingers moves the element on.
  - A pan has no bounds and no fling, and a scale stops at its bounds. An app that wants the element back within
    some bounds animates the values there once they emit `DragEnded`.
  - A screen reader's user cannot pinch, so an app gives them another way to what a pinch shows.
- **Android's animator duration scale**, which developer options and the accessibility setting that removes
  animations set, times all that the host animates: transitions, entrances and exits, an active style,
  `animate_to`, press-linked values and looping values, and `with_animation` too, which reads the scale that
  the host tells of as `WindowExt::animator_duration_scale`. Time passes for them at the real rate divided by
  the scale, for a tween and a spring alike. A change of the scale takes effect on the next frame and starts
  nothing again, where Compose starts an infinite transition again. While the scale is 0, a change that would
  move applies at once and is told of as it would be at its end, and a looping value stands at 1, which each
  indeterminate indicator of `gpui-native-components` draws as a still picture: the loading indicator stands
  still, where Compose's jumps to its next shape every 650 ms. The fling of a drag's content that moves the
  value on is Android's own and does not follow the scale, and the settle after it does. While the scale is 0,
  a `with_animation` stands at its end and asks for no frames: one that runs once, or a chain, at the end of
  its last animation, and one that repeats at the end of its run, which starts its next run at the next frame
  once the scale is above 0. `Window::request_animation_frame` on its own is not scaled: an app that draws
  from its own clock reads `animator_duration_scale` itself. Below Android 13, where Android tells an app of no
  change of the scale, the host hears of each change of the scale's setting and of battery saver, which turns
  animations off without changing the setting, and after each looks on each frame, for up to 2 s, for animations
  to turn on or off, which it then tells the app of. A
  setting of NaN, which Android lets through to its own animators and at which they take no time, counts as 0.
- **Animation frames:** `with_animation` renders the view it is in again for each frame that the host
  draws, on the app's thread, and its delta is the time of that frame, as Android's `Choreographer` gives it,
  since the frame the animation started at, divided by the animator duration scale, and not the time the
  render runs at. An animation starts at the first frame after the render that shows it: at the frame a render
  is for, or, for a render between frames, at the next frame, and until then it shows its start. The host is
  asked for a frame in a batch and tells of it once it has applied that batch, so a frame waits for the app's
  thread: while that thread is blocked an animation stands still, and the frame after shows it where the time
  says. While the Activity is stopped the host tells of no frame, and it tells of the first one once it is
  started again. An animation keeps its state by the ids of the elements it is in within its view and its own
  id, so two animations with one id in elements with other ids each keep their own, and two with the same ids
  share one, as in GPUI. One that a render does not show, or whose view does not keep its place, is forgotten,
  and starts again when a render shows it. An animation of no duration ends at its first frame.
  `Window::request_animation_frame` takes `&mut self`, where GPUI's takes `&self`, and renders again for the
  next frame the view that is being rendered, or the window's root view if none is.
- **Back**, which GPUI lacks: `gpui::native::BackHandlingElement` gives every interactive element `on_back`,
  which makes it a back handler. Back goes to the handler that was given its first back listener last, of
  those that are not hidden and are in no hidden element, and a handler keeps its place in that order while it
  keeps a listener, also when the Activity is created again. An element with no id that takes over the node of
  a sibling, as the other branch of an `if` does, takes over its place too. A row of a list that is out of
  sight counts as shown while the list is. Only the handler's own listeners run, from the first added,
  until one stops the propagation, with a `BackEvent` whose `gesture` says whether back came at the end of a
  predictive back gesture or at once, as from a key or a button. Before Android 14, which shows an app no
  gesture's progress, it is always at once. A handler can name a `DrivenValue::back` value with
  `back_value`, which the gesture then moves on the host, from Android 14 on and only from 0: toward 1 as it comes from
  the left edge of the screen and toward -1 from the right. The event's `settled` says whether the gesture
  moved it and the host settled it at 1 or -1 before the listeners run. A gesture that is cancelled settles the value
  at 0 again and runs no listener, and the value stays where a completed one settles it, so the app removes the
  element or sets the value to 0 again. The app sets and animates a back value as it does a free one. An element that
  names a back value with no back listener, or a value that `DrivenValue::back` did not make, panics when it renders. As with a click, the listeners are those of the views the host
  had. While no handler is shown, Android handles back as it would without the app, which leaves the
  Activity. From Android 13 on the host takes back from its window only while a handler is shown, which needs
  `android:enableOnBackInvokedCallback="true"` in the manifest. Before that the Activity hears of back in
  `onBackPressed`, and one that shows the host's view calls `GpuiView.onBackPressed` there, as `GpuiActivity`
  does. `gpui::native::WindowExt::finish_activity` finishes the Activity at the end of the turn, unless the
  Activity is gone before its host is sent the batch that finishes it.
- **Ripples**, which GPUI lacks: `gpui::native::RippleElement` gives every interactive element `ripple`,
  which has Android draw its ripple in the given color over the element while it is pressed, within the
  element's corners. Like an element with an active style, one with a ripple is pressed with no click
  listener. A touch does not press an element that scrolls. `group_ripple` has the ripple drawn while the
  element's group is pressed instead, as **Groups** says.
- **Boxes for touches**, which GPUI lacks: `gpui::native::TouchTargetElement` gives every interactive element
  `touch_target`, which has it take touches in a box at least that wide and tall, centered on it, where it is
  smaller, as Compose's `minimumInteractiveComponentSize` does for a small control. The box takes touches and
  draws nothing: the element's ripple, corners and pressed style are its own, and a touch in the box presses it
  at the nearest point of the element.
  - A touch in the box goes to the element only where it is in the bounds of none of the element's siblings,
    whether or not the sibling takes touches, where Compose passes over one that takes none. Where the boxes
    of siblings overlap, the touch goes to the element nearest it, as in Compose, and to the one drawn on top
    where two are as near. It goes into the element at the nearest point of its bounds, so what in the element
    is there takes it, and the pointer events that the app is told of go there too. An element of no width or
    no height takes no touches in a box.
  - The box is cut where the element's parent ends, as any touch is, so an element whose box is larger than it
    sits in a parent that leaves the box room, as Compose's control takes up the room in the layout.
  - Accessibility services are told the box, cut so, as the element's bounds, as Compose tells them a
    control's. Exploring by touch in the box outside the element finds its parent, and the box of a scaled
    element is told at the element's own scale.
- **Lengths from frames**, which GPUI lacks: `gpui::native::FrameHandle::new(cx)` names the frame of the
  element that `gpui::native::FrameElement::track_frame` gives it to, and `w_frame`, `translate_x_frame` and
  `border_gap_length_frame` give a prop of another element a length from that frame, as CSS's `anchor()` and
  `anchor-size()` take one from an anchor's box. The length is `handle.width()`, or `handle.left()`, how far
  right the frame's left edge is of the element's own, each where it is laid out, scaled with `times` and
  offset with `+ px(…)`. A width takes only a frame's width.
  - The host gives the prop its length in the layout that first lays out both elements, before it draws
    them, and again after each layout that moves the frame, as it shows a value from a render: a change moves
    under the prop's transition. Until then the prop shows the element's own value, its default if it gives
    none.
  - The frame is that of the element that the handle names: of the elements that track it and are laid out
    with the prop's, in the same window, overlay or row of a list, the last in tree order. While there is
    none, the prop shows its own value.
  - A width shows its own value too where it could move a frame that a handle names. It follows a frame only
    where the element or one around it is absolutely positioned, and the nearest such element neither is nor
    holds one that a handle names, so the layout again that the width takes moves none of those frames.
  - A handle made in each render names another frame each time, which the host is sent for both elements.
- **Overlays**, in place of GPUI's `deferred` and `anchored`: `gpui::native::overlay` is an element whose
  children are shown in a layer above the window's content, in the order overlays were mounted, the one
  mounted last on top. It is a child of the element it is declared in and goes with it, inherits its text
  style, and is shown only while that element is: not while it or an element it is in is hidden, and not in
  a row of a list that no view shows. Its parent's layout gives it no room: it is laid out on its own, as
  large as the window whatever its style says, and its style lays its children out there, with
  `safe_area_padding` and `avoid_keyboard` as on the root. A click inside it does not bubble out of it,
  though for focus it is inside the element it is declared in, as GPUI's `deferred` is.
  - `anchor(side, align)`, of a `gpui::native::AnchorSide` and an `AnchorAlign`, places what the overlay shows against that side of the element it is declared in,
    where the element is drawn through scrolls and transforms, and again in any frame in which that moves.
    The overlay's own transforms apply after that. As Compose's `DropdownMenu` places a menu, what it shows
    is kept inside the window's safe area, above the keyboard, and `edge_margin(x, y)` inside that: along
    each axis it goes to the first place that fits, or else to the last moved inside the margins, or
    centered if it is too big for them. Across the side, the places are against the side, against the
    opposite side, for the top and bottom centered on the element's top edge, and against the area's edge
    nearer the element, as Compose's `MenuAnchorPosition`s `Above`, `Below`, `Left` and `Right` list
    them. Along the side, they are lined up as `align` says, lined up by the other end for a start or an
    end, and against the nearer edge; Compose lines a menu up by its start, and has no centered one. The
    overlay and its children are scaled and turned about the point of what it shows that faces the element,
    as Compose's menu grows out of its anchor and shrinks back into it.
  - A touch on one of the overlay's children, where the child is drawn, is the overlay's, whether a child
    takes it or not. A touch on none of them reaches what is beneath, unless the overlay is `modal`.
  - An overlay that is not `modal` runs its `on_click_outside` listeners as a touch goes down on none of its
    children, or where an overlay above takes it, and the touch goes on to what it is on. Android reports a
    touch outside a window that watches for one in the same way, as it goes down, and Compose dismisses a
    popup that is not focusable with it.
  - A `modal` overlay takes every touch, and runs its `on_click_outside` listeners for one that starts and
    ends on none of its children. Accessibility services, the keys that move focus, a mouse and
    explore-by-touch see only it and what is above it. It takes focus when it is shown, unless an element in
    it is focused in the same turn, and when it is hidden, goes or stops being modal gives focus back to what had
    it, if focus is still in it or in an overlay in it. Modal overlays shown at once stack in the order they were
    mounted, and only the topmost takes focus. Focus that goes back from one goes to the one beneath it,
    passing over any that went while beneath it. One in a row of a list takes focus with the row, whether a
    view shows the row or not.
  - Back: while a modal overlay is shown, only the back handlers that are not beneath the topmost one count:
    those inside it and those in overlays above it. Of those, back goes to the one that was given its first back
    listener last, as **Back** says, so a menu opened from a dialog gets back before the dialog does.
- **The Activity's lifecycle**, which GPUI lacks: `gpui::native::WindowExt::is_activity_resumed` says whether an
  Activity shows the window and is resumed, from its `onResume` to its `onPause`, and
  `gpui::native::ContextExt::observe_activity_resumption` registers a callback for when that changes. The
  window is paused while no Activity shows it. The host's view hears of the resumes and pauses of the Activity it
  is made in from when it is made, so one made while that Activity is resumed takes it to be paused until it is
  next resumed. A view that asks while it renders is not rendered again when the answer changes.
  - `WindowExt::is_activity_started` says whether the Activity is started, from its `onStart` to its `onStop`,
    which it also is while another Activity in front of it or beside it has it paused, and
    `ContextExt::observe_activity_start` registers a callback for when that changes. A resumed window is started.
    Where one change starts and resumes the window, or pauses and stops it, as a host that attaches or detaches
    does, the observers hear of it in the order Android tells of it: a start before a resume, a pause before a stop.
  - `gpui::native::MemoryTrims` is a host stream of `MemoryTrim`s, one for each `ComponentCallbacks2.onTrimMemory`
    while it is open, in the order of Android's levels. From Android 14 on, Android tells only `UiHidden` and
    `Background`. `onLowMemory` is not told.
- **The mouse** is the first finger of a touch. It presses the left button when it goes down, moves only
  while it is down, and releases the button when it lifts. No other finger is reported, and a listener for
  another button never runs. An event has no modifiers, a click count of 1, and its position in dp from the
  top left of the host's view, or the top right where the window is laid out from right to left. It goes to the innermost element under the finger that has a mouse listener,
  and then out through the elements around that one, until one stops the propagation. Where elements overlap,
  only the topmost is under the finger, and GPUI tells every element whose bounds hold the mouse. A move is
  reported only while the finger is on an element with a move listener or inside one, and an app that is
  behind is told of the latest move and not of the ones before it. A touch that Android gives to something
  else, such as a list that starts to scroll, is a mouse up outside of every element. Stopping the
  propagation of a mouse event does not keep a click from any element, because Android makes the click. As
  with a click, the listeners are those of the views the host had. The host's view takes every touch that
  starts on it while it shows the app.

  A mouse and a stylus are the mouse as a finger is while they are down, and move with no button pressed while
  they hover. A finger hovers only for someone who explores the screen with a screen reader, which is no hover.
- **Hover:** `InteractiveElement::hover` and `StatefulInteractiveElement::on_hover` have GPUI's signatures. The
  host has an element hovered over while a mouse or a stylus hovers over its view, as Android would send a
  click there, and over the views around it, out to an overlay or an element that occludes: where elements
  overlap, only the topmost and those around it are, where GPUI has every element under the mouse hovered.
  Android ends a hover as a button or the stylus goes down, so nothing is hovered over while one is down, and
  `on_hover` is told that the hover ended, as GPUI tells it at the next move. An element that moves under a
  pointer that stays where it is, as a list scrolled by the wheel moves, is hovered over from the pointer's next
  move. `on_hover` is not told of the end of a hover over an element that is removed. The host shows the hover
  style without the app, from the values the element sends: the style of `active` over it, and it over that of
  `focus_visible`. Of the style, what `active` shows is shown.
- **Occluding:** `InteractiveElement::occlude` has GPUI's signature. As in GPUI, the mouse over an element
  that occludes is over none of the elements around it: their mouse listeners are not run for it, a finger
  that lifts there is up outside of them, and a click in the element does not go out of it to their click
  listeners. Without it, Android gives a touch that an element does not take to the elements drawn under it,
  which a tap there then clicks or presses and a drag scrolls, though their mouse listeners are not run, as
  **The mouse** says. An element that occludes takes every touch that starts on it, once what is in it has
  passed on the touch, so none of that reaches what is under it. An element around it that scrolls still
  scrolls when a finger drags on it, as it does from any element in it. A hover over it and a turn of the
  scroll wheel reach neither the elements under it nor those around it, as GPUI blocks both from every
  element behind it.
- **Active styles:** an element is active while Android has its view pressed, and the host shows the
  active style by itself, without a render. The press ends when the finger leaves the element, and starts
  a little later when the element or the app's view is inside something that scrolls. A finger on an element inside this
  one that is clickable, or has an active style of its own, presses that element only, where GPUI makes both
  active. An element with an active style is clickable to Android even if it has no click listener: a
  click on it runs the listeners of the elements around it.
- **Groups:** as in GPUI, `group` names an element, and an element inside it gives `group_active` a style to
  show while the group is pressed. `gpui::native::RippleElement::group_ripple` gives it a ripple to show then,
  which starts where the group was touched. An element with only group feedback is no click target: Android
  presses it with the click target it is in, so a navigation item's indicator shows the item's press. GPUI's
  group is pressed while the mouse is down anywhere in it, and ours while Android has the group pressed, as an
  active style says:
  - a touch on a click target inside the group presses that target and not the group;
  - the press ends when the finger leaves the group or something around it starts to scroll;
  - Enter and Space press the group when it has focus;
  - the group must be the nearest click target above the element, and the nearest element above it of that
    name. Where another click target would press the element instead, it is sent without its group feedback
    and a warning names the group, once. Where nothing presses it, as under a disabled item, the feedback is
    dropped without a warning. A text input, and an element in an overlay whose group is outside the overlay,
    show no group feedback, since Android does not press them with a view outside.

  `gpui::native::GroupFocusElement::group_focus`, which GPUI lacks, gives an element inside a group a style to
  show while the group's focus is visible, as `focus_visible` says. The group must be the nearest element above
  the element whose view Android focuses, and the nearest element above it of that name, within the overlay it
  is in, as for a press. Where another element would be focused instead, the element is sent without the style
  and a warning names the group, once, and where nothing around it is focused, the style is dropped without a
  warning. An element whose view Android focuses shows its own focus and not its group's. The element's view,
  and each view between it and the group's, takes the state of the view around it, as Android's
  `duplicateParentState` makes it: pressed while the group is, as it was already, and focused, hovered,
  selected and activated as the group's view is, so a ripple on one of them also shows Android's highlight
  while the group is focused or hovered. Android draws no highlight of its own over the group while an element
  in it shows the group's focus.

  An element given an active style, a ripple, a pressed value or click listeners of its own shows its own press
  and not its group's. `group_hover` is absent.
- **Scrolling:** an element that scrolls up and down is an AndroidX `NestedScrollView`, and one that
  scrolls sideways an Android `HorizontalScrollView`. Android scrolls it, flings it and draws its
  scrollbar and its edges, and the app is told how far it is scrolled
  afterwards. Android shows the scrollbar while the element scrolls and fades it out after, with its thumb in
  the color of the Activity's theme, or in the one that `gpui::native::StyledExt::scrollbar_color`, which GPUI
  lacks, gives it. A transparent one hides the scrollbar. A list shows no scrollbar, and its color is ignored. An element scrolls one way: one that is asked to scroll both ways scrolls up and down. An
  element that starts or stops scrolling gets a new view, and so does everything in it. What it scrolls ends
  where its children do, plus its padding. `ScrollHandle::offset` is what the host said last, or what the app
  set since, so it is behind a finger by a frame or more. `set_offset` and `scroll_to_bottom` are carried out
  when the host has laid out the views of that turn, they stop a fling, and the host then says where the
  element is, which is inside what it scrolls whatever was asked for, and on a whole pixel. A scroll that
  changes the offset of a handle notifies the view that gave the handle to its element, as GPUI does, and the
  app is not told of the others. What a handle is asked for while no element tracks it is carried out for the
  next element that does, wherever that element's view was scrolled to meanwhile. An element that starts to
  track a handle, whether it or another element tracked it before, is scrolled where the handle was last asked
  to scroll if that is still to be carried out, and otherwise to the handle's offset. The app decides that
  from the scrolls it has heard of when it renders: a view that is where the handle is, as far as the app has
  heard, is not moved, and a scroll of it that the app hears of after that stands, as the handle follows it.
  A new Activity is scrolled to where
  the last one was. `ScrollHandle` has `new`, `offset`, `set_offset` and `scroll_to_bottom` only.
  `gpui::native::ScrollHandleExt::animate_to`, which GPUI lacks, has the host glide the element from where it
  is to an offset, a frame at a time, with a transition's `Timing`, as Compose's `animateScrollTo` does, and
  say where the element is on each frame. A touch that goes down on the element stops the glide where it is,
  as do any other scroll, such as a drag or what an accessibility service scrolls, and a later `set_offset`
  and `scroll_to_bottom`. A later `animate_to` takes over from where the element is, and a spring at the speed
  it has. While the system's settings turn animations off, the element goes to the offset at once.
  `gpui::native::ScrollSnapElement::snap_offsets`, which GPUI lacks, has an element that scrolls sideways
  settle, once a finger lets it go, at one of the app's offsets or at either end of what it scrolls, with the
  spring that Compose's carousels snap with: after a fling at the next one the way it moved, however fast, as
  Compose's `CarouselDefaults.singleAdvanceFlingBehavior` does, and otherwise at the nearest. The values that
  its scrolls move follow the settle, as they follow a fling. An accessibility service's scrolls move it to the
  next offset right or left, and a view brought into sight in it, as one that takes the focus is, takes it to
  the nearest offset that shows the view. Any other scroll that a key or a wheel makes rests where it ends.
  `snap_offsets` panics on an offset that is not a finite number above the one before, and an element given offsets
  that does not scroll sideways alone panics when it renders.
- **Lists:** `uniform_list` and `list` are each an Android `RecyclerView`, which scrolls and flings it
  without the app. What follows is said of `uniform_list` and holds for `list` too, apart from what is said
  of `list` after it. The
  host asks for the items in sight and as many again before and after them, and the list's function is called
  for those and for every other item whose views the host still has: whenever the host asks for other items,
  and each time the view that renders the list is rendered, and what it reads counts as that view's render.
  Where the host has yet to ask, as when the list is first shown or gets its first items, it is called for the
  items the list will show first: those that fill the window at the height estimate, and as many again, from
  the list's start, or its end for `ListAlignment::Bottom`, or where its state is scrolled to. Their views
  come with the list, so its first frame shows them. Until the views of an item come, the list shows a blank
  in its place, as tall as the items it shows are on average, and before it has shown any as tall as the
  estimate, 48 dp unless `gpui::native::ListElement::row_height_estimate` sets it, which panics on a height that is
  not above 0. When the views
  come, the first item in sight that had its views stays where it is. Every item is laid
  out on its own, as wide as the list less its margins unless its style gives it a width, and as tall as what
  it shows, so the items need not be one height, where GPUI gives every item the height of the first. The
  list takes its size from its style and none from its items, so a list that is given no height shows
  nothing. A list has at most `i32::MAX` items. Padding on the list has no effect, and its border gives its
  items no room and is drawn over them. Of the listeners
  that an id lets the list itself take, the one for clicks runs only for a click on an item that has a click
  listener, and an active style of the list never shows. A list that is rendered with another number of items
  gains or loses its last ones. A new Activity shows the list where the last one had it scrolled to, with
  the views of the items that the last one asked for. The
  function panics if it does not return an element for each item it is asked for.

  Three ways to lay the items out are this engine's own, as GPUI has none of them.
  `gpui::native::ListElement::horizontal` lays them out side by side and scrolls the list sideways, from
  where a line of text starts, so the first item is at the right in a right-to-left locale: each item is laid
  out in the list's height, which its style can take with `h_full`, and is as wide as what it shows, and the
  estimate and the blanks are widths. `ListElement::lanes(n)` lays the items out in `n` columns, or rows of a
  horizontal list, that share the list's width, or height, evenly: the items fill a line of the lanes at a
  time, in order, each at the start of its lane, and each line is as tall, or as wide, as its tallest item.
  `lanes(0)` panics.
  `ListElement::staggered` instead puts each item in the lane that ends nearest the start, right after the
  last item in it, as a masonry grid does, so the lanes are not lined up. Android's `StaggeredGridLayoutManager`
  lays such a list out, and may move items to other lanes when one before them changes its length, or when
  the list is scrolled back to its start and its lanes do not start in line there.
  The host asks for the items in sight in every lane, and the list is first given as many in each. A list of
  more than one lane is laid out only from its start: one whose `ListState` aligns it to its bottom panics
  when it is rendered. `DrivenValue::list_offset` and `list_movement` follow a horizontal list along it.

  Pull to refresh is this engine's own as well. `ListElement::on_refresh(listener)` lets the user pull a
  vertical list down from its top: the host runs the pull on Android's UI thread, as the list's scroll past
  its top in place of its stretch, so it keeps up with the finger while the app's thread is busy. A pull
  that the user lets go of far enough down brings down the spinner of Android's `SwipeRefreshLayout`, in its
  circle and colors, and the listener is called with a `RefreshEvent`. The spinner stays until the app has
  handled the call, and then while `ListElement::refreshing(true)` says the list refreshes, which shows it
  without a pull as well. A list that shows it is not pulled again. A horizontal list that refreshes panics
  when it is rendered. Accessibility services are offered no action that refreshes a list.

  Sticky section headers are this engine's own too. `ListElement::sticky_headers(items)` makes the given
  items, in ascending order, the headers of sections that each run up to the next. The header of the section
  that the first item in sight is in stays at the top of the list, over the items that scroll under it, until
  the next header comes up to it and pushes it out. The host pins it as it scrolls the list on Android's UI
  thread, so a header keeps its place while the app's thread is busy. A host that asks for items from the
  middle of a section is given its header with them. Revealing or scrolling to an item puts it where it would
  be without the header, so an item brought to the top is under it. A header takes the list's width across
  all of its lanes. A horizontal or staggered list with sticky headers panics when it is rendered, and
  `sticky_headers` panics on items that are not in strictly ascending order.

  Pagers are this engine's own as well. `ListElement::paged` makes a list, vertical or `horizontal`, a pager:
  each item is laid out in the list's size, which its style can take with `size_full`, and has the list's
  length to itself, at its start, however long it is. A pager is first given the item that fills it and the one
  after it. A swipe or a fling that the user lets go of settles
  the list with one item filling it, as Android's `PagerSnapHelper` settles it: a
  fling goes on to the next item or back to the one before, and a slow swipe settles on the item that fills
  more of the list. The host settles it on Android's UI thread, so a swipe settles while the app's thread is
  busy. The page in sight is the start of the `visible_range` that the list's `ListState` tells its scroll
  handler. `scroll_to`, `scroll_to_reveal_item` and `scroll_to_item` move a pager at once, with no animation,
  and there is no event of its own for a new page. A pager in more than one lane or with sticky headers
  panics when it is rendered.

  Item animations are this engine's own too. `ListElement::animated` has the host animate the items as
  Android's `DefaultItemAnimator` does, on Android's UI thread: an item that a `splice` inserts, or that a
  `uniform_list` gains as it is rendered with more items, fades in, one that goes fades out where it was, and the
  items that a splice moves slide to their places, as do the items after one whose length changes. An item that a
  splice removes is drawn until it has faded out, though its elements are gone, and it takes no touch and is
  not shown to accessibility services meanwhile. An item that comes into sight or leaves it as others come
  and go before it fades in or out, as Android's list does without predictive animations, and an item whose
  elements change shows them at once. `gpui::native::ListStateExt::move_item(from, to)` moves an item of a
  `ListState`, with its views, from `from` to `to`, and the items between one place toward `from`, with
  theirs, and slides them there in an animated list. It moves where the list is, and an item that the host
  is to reveal, as a removal of the item and then its insertion at `to` would. `move_item` panics if the
  state has no such items.

  Drag to reorder is this engine's own too. `ListElement::on_reorder(listener)` lets the user press and
  hold an item, then drag it, as Android's `ItemTouchHelper` drags it: the item lifts and follows the
  finger, the items it passes make way, along the list or either way in more than one lane, and the list
  scrolls when the item nears its end. The host runs the drag on Android's UI thread, so it keeps up with
  the finger while the app's thread is busy. When the user lets go of the item away from where it was, the
  list's `ListState` moves it there, as `move_item` does, and the listener is called with a `ReorderEvent`
  of where it was and where it is, to move what the app shows in the items to match. No other item can be
  dragged until the app has had the drag. A drag that the app changes the list's items or asks it to
  scroll before it hears of is undone, and so is the part of one under way: the item stays under the
  finger. A blank, an item that fades out and a sticky header are not dragged, and no item is dragged past
  one, so an item stays in its section. A list
  that is reordered and is a `uniform_list`, which has no state, panics when it is rendered.

  `list` takes its items from a `ListState`, and its function renders one item. A `splice` takes the views of
  the items it replaces and leaves those of the items around it. The view that renders the list is rendered
  again at the end of the turn that spliced the state, whether or not it was notified. New items that come
  among the ones the host asked for, or right after them, get their views with the splice and show no blank,
  up to as many as the host asked for. A splice that leaves the host wanting none of the items it will show,
  as `reset` does or one that starts before them and replaces some, renders as many as it wanted where the
  list is then, and those get their views with the splice too. A list keeps the items in sight where they are
  as others come and go before them, unless it is at its start: its top, or its bottom for
  `ListAlignment::Bottom`, which also puts
  items that do not fill the list at its bottom. A list at its start stays there, so items that come before
  the first one of a list at its top, or after the last one of a list at its bottom, come in sight. `reset`
  brings the list back to its start. The `overdraw` of a state has no effect. A list is told apart from the
  elements beside it by its state: it keeps its place and the views of its items as those elements come and
  go, and a list that is given another state is another list, which starts with no views. `splice` panics if
  the list has no such items to replace.

  Android scrolls the list, so what a state says of where the list is comes from the host.
  `logical_scroll_top` is the first item in sight and how far the list is scrolled into it when the host last
  told, or what `scroll_to` asked for since, moved by each splice since as GPUI moves it. Of a list at its
  start it is the first item, or the number of items for a list at its bottom. `scroll_to` is run by the host
  with the next update of the screen, and an offset at an item that the list does not have is the end of the
  list. The host keeps the list there until it has the views of that item or the list is scrolled, and what
  it told of where the list was before is dropped. `scroll_to_reveal_item` is run by the host in the same
  way, once it has the views of the item, and moves the list as little as brings the item into full sight: an
  item that comes before the ones in sight, is cut off at the list's start or is longer than the list comes
  to its start, one that comes after them or is cut off at its end comes to its end, and one in full sight
  stays where it is. An index past the last item reveals the last, and an item that a splice removes before
  the host reveals it is the first that takes its place. Until the host tells where that took the list,
  `logical_scroll_top` says where the list was, where GPUI reckons at once where the item will be. A list
  that starts to show a state that was asked to reveal an item and has yet to hear where that took a list
  reveals it. `UniformListScrollHandle::scroll_to_item` is run the same way for the uniform list that tracks
  the handle, and puts an item that is not in full sight at the list's start, middle or end for `Top`,
  `Center` and `Bottom`, as near there as its items go, from where a line of text starts along a horizontal
  list. A handle that no list has taken an ask of yet keeps it for the first that is rendered tracking it.
  The scroll handler is called each time the app comes to hear from the host where the list is or which items
  are in sight, which is after a scroll and after anything else that moves the items, such as a splice. It
  can splice the state and set another handler. Its event's `count` is the number of items that the list has,
  and `is_scrolled` is false whenever the list is at its start, where GPUI keeps it true for a list at its
  top that has been scrolled. A list that is laid out with no height is taken to be scrolled, and is at its
  start when it has a height again. A list that starts to show a state is scrolled to where the state is. Of
  lists that show one state, each is scrolled where the state is asked to scroll to, and the state says where
  the one that the host told of last is.
- **Units:** a `px` is a density-independent pixel (dp). A rem is always 16 dp. Text sizes are sent in sp, so
  text follows the system font scale and geometry does not.
- **Default font:** `TextStyle::default()` names the family `sans-serif`, not `.SystemUIFont`.
- **Fonts:** `cx.text_system().add_fonts(...)` takes font bytes. The typeface is built from the buffer. Family
  names come from the font data. Fonts bundled in the APK are registered at startup. `add_fonts` builds each
  font, and a family of it alone, before it returns, so a font that Android cannot read or make a family of,
  such as one with no `cmap` table, is its error, and then none of the fonts given with it is added. Text in
  a family that gains a font is drawn in it: text that the app shows in the same
  turn from its first frame, and text that the host shows already once each text or input in the family is
  measured again, with the list row that holds it. Of two fonts of one family in one width, weight and style, the
  one added first is drawn, as upstream draws the first of two that match, and the APK's come before any
  that the app adds. Fonts that the app adds do not reach text in an SVG, which is not drawn. A host that
  draws no text, as a headless test's, adds them to nothing, as upstream does with no platform to draw text.
- **Line height:** a line height in pixels or rems is kept as a multiple of the font size, so it grows with
  the text under the system font scale, which Android does not apply evenly to every size. It is rounded
  to a device pixel and not to a `px`.
- **Letter spacing**, which GPUI lacks: `gpui::native::StyledExt::letter_spacing` sets `TextStyle`'s
  `letter_spacing`, the space added between the letters of a text, which cascades as the rest of a text
  style does. A fraction is that many times the font size. A length in pixels or rems is kept as a multiple
  of the font size, as a line height is, so it grows with the text under the system font scale. A text
  input is spaced too. A run or a highlight cannot space its part of a text apart from the rest.
- **Styled text:** a run or a highlight of a `StyledText` gives its part of the text a color, a background,
  a weight, a style, a family, an underline and a strikethrough, each with the limits the table above
  gives it for a whole text. Its font features and fallbacks are ignored. A part with another weight, style
  or family than its text is shaped apart from the letters around it, and a part that differs from its text
  in anything else is shaped with them, so a color can change inside a word of joined letters.
  `with_highlights` panics if its highlights overlap, are out of order or end past the text or inside a
  character, in every build: GPUI checks only that each starts and ends between characters, and only in a
  debug build.
- **Inline images**, which GPUI lacks, are given to a `StyledText` with
  `gpui::native::StyledTextExt::with_inline_images`, as a chat app shows emotes. Each image takes the place
  of its range of the text as one piece, which a line neither breaks nor cuts with its ellipsis, and the text
  of the range is what an accessibility service reads in its place. It is as wide and as high as its size in
  `px`, which does not follow the font scale, and is drawn as large as fits in that size, keeping its ratio,
  with its middle at the middle of its line. A line is as high as the highest image on it, also one that its
  ellipsis hides, with its letters in its middle. A run or a highlight styles only the text around an image:
  an image has no color, background, underline or strikethrough. The host loads an image with Coil, as it
  loads an `img`'s, from the sources that `img` shows, while the text is in a window, and plays an animated
  one as it plays an `img`'s, while some of the text is in sight. An image that a changed text still has is
  kept, and plays on. Nothing is drawn in an image's place until it is loaded, and the text is laid out before,
  so loading it changes nothing else.
- **Inline elements**, which GPUI lacks, are given to a `StyledText` with
  `gpui::native::StyledTextExt::with_inline_elements`, as Compose's `InlineTextContent` puts a button or a chip
  in a paragraph. Each element comes with a size in `px`, and takes the place of its range of the text as an
  inline image of that size does, in a box of that size. What `with_inline_elements` returns is an element that
  holds the text and the boxes, and the host moves each box to where the text draws its range after the layout:
  a length that follows the frame of an element in a box, with `track_frame`, follows the box under the text,
  where the layout puts it. A box is hidden while the text's ellipsis or line clamp cuts its range off. An
  element in a box takes touches and focus as one anywhere else does. An accessibility service reads the text
  of the range in its place and the element on its own, and a selection copies the text of the range. What
  `with_inline_elements` returns is not a `StyledText`, so an `InteractiveText` has no inline elements.
- **Clickable text:** the host finds which ranges of an `InteractiveText` a tap is on, where GPUI compares the
  indexes of the characters under a mouse down and a mouse up. A finger that comes down on a range and lifts
  within Android's touch slop clicks it, and `on_click`'s listener is called once for each range drawn where the
  finger came down: on any line that the range is broken over, on an inline image that the range covers, and in
  text that runs from right to left. A range is not under a point where the text's ellipsis or line clamp cuts
  it off. A touch that comes down on no range goes to the elements around the text, and one that comes down on
  a range is the text's alone, where GPUI also clicks an element around the text. A finger that moves past the
  slop clicks nothing, and the page it scrolls takes it. Accessibility services are told of each range as a link
  of the text, which TalkBack lists and clicks. `on_click` panics on a range that starts after it ends, ends past
  the text or starts or ends inside a character, in every build.
- **Selectable text**, which GPUI lacks, is a `StyledText` given `gpui::native::StyledTextExt::selectable`.
  A long press on it selects the word under the finger, in the theme's color for highlighted text, with
  Android's selection handles at its ends, which a finger drags to move them, and Android's floating menu over
  it: Copy puts the selection on the clipboard, Share sends it to an app the user picks, and Select all selects
  all of the text. A tap on the text, a copy, a share, a change of the text or its runs, or the text leaving
  the window ends the selection. An inline image is copied and shared as the text of its range, and what the
  text's ellipsis or line clamp cuts off is not selected. A selection is of one text and does not run on
  into the next. A selectable text takes every touch that comes down on it, as Android's selectable text
  does, so a tap on it clicks no element around it, but a finger that moves still scrolls the page it is in.
  Back goes to the app while a selection shows, accessibility services are not offered the selection's
  actions, and the menu has no Share on a device whose platform has no name for it.
- **Images:** an `img` is a view that accessibility services are told is an `ImageView`, and the host loads
  its image with [Coil](https://coil-kt.github.io/coil/).
  - A URI is one of the schemes `http`, `https`, `file`, `content`, `data` and, with the number of a resource,
    `android.resource`, and a URI that is only a path names a file, where GPUI gives every URI to its HTTP
    client. A path is the absolute path of a file, and any other path is not shown. An embedded resource, which is what a string that is not a
    URI names, is not shown yet, and neither is a path that is not UTF-8.
  - An `Image` or a `RenderImage` that the app has in memory is shown as one that is loaded, also as an inline
    image. The host copies it, off the main thread, once an element shows it, so the app need not keep it: the
    element does, for as long as it is shown. As in GPUI, two `Image`s with the same bytes are one image, and each
    `RenderImage` is its own. The host goes by an `Image`'s bytes and not by its `ImageFormat`. A `RenderImage` with
    more than one frame plays like an animated image, each frame for 16 ms at least. It is not scaled down as an
    image that is loaded is, and Android throws when a frame of more than 100 MB is drawn.
  - The formats are the ones Android decodes, which do not include SVG and TIFF. An image in another one cannot
    be loaded.
  - An animated GIF or WebP plays over and over, however often its file says to, as in GPUI, and so does an
    animated HEIF from Android 11 on. An animated PNG shows its first frame, as in GPUI. An image plays only
    while some of its element is in sight, its window is visible and the system's animators are on. It stops at
    the frame it is at, and starts over from its first frame when it plays again. An animated image is not kept
    in memory once no element shows it.
  - An image is loaded at the size it has, or at the largest size of the same shape that is no more than 4096
    pixels a side, and then that is the size it has. As in GPUI, a pixel of an image is a `px` where the
    element's style leaves its width or its height auto, and an element with one of the two in pixels or rems
    keeps the image's ratio. An image with no size of its own, which a drawable resource can be, gives its
    element none.
  - Until its image is loaded an element shows nothing and has only the size its style gives it, and it stays
    that way if the image cannot be loaded, unless `with_loading` or `with_fallback` give it another element to
    show. As in GPUI, that element is inside the `img`, which is as large as it where its style leaves its size
    auto, and the one of `with_loading` is shown once the image has been loading for 200 ms. Unlike in GPUI,
    it is also shown in an `img` that has no id. An `img` whose source the host is given nowhere to load from
    shows its fallback at once. An image that could not be loaded is loaded again when its element comes back
    to the window, as a list's row that scrolls back into sight does, and `with_loading`'s element takes the
    fallback's place if that takes 200 ms.
  - Coil keeps the images it has loaded in memory, and the ones from the network on disk too.
    `gpui::native::ImageElement::cache_policy` gives an `img` an `ImageCachePolicy` that has its image kept in
    only one of the two or in neither, and looked for only there. An inline image has none. `App::prefetch_image`,
    of `gpui::native::AppExt`, loads an image and keeps it for an element that shows it later. The host uses
    Coil's singleton image loader, which the app's Android code can set up with `SingletonImageLoader`, in place of GPUI's image caches. An
    image replaces what its element showed at once: the loader's transitions, such as a crossfade, are not run.
  - The host's manifest asks for the `INTERNET` permission, which an app that uses the host then has.
- **SVGs:** an `svg` shows an asset of the app's `AssetSource` in its own text color, as in GPUI, or in the
  color that a binding of its text color gives it, scaled to the element's width and in the element's
  middle.
  - The app thread keeps each asset it has loaded, by path, and asks again for one that it could not load
    each time the element is rendered, as GPUI asks each time it paints the element. The host renders an SVG
    on the main thread at the element's width in pixels, where GPUI renders it at twice that and scales it
    down.
  - Text in an SVG is not drawn, and an asset that is not UTF-8 text, which a compressed `.svgz` is not, is
    not shown.
  - `gpui-native-material-symbols`, which GPUI lacks, serves Material Symbols as assets: `MaterialSymbols` is an
    `AssetSource` of them, and each symbol's constant, such as `ARROW_BACK`, makes the `svg` that loads it, outlined
    or filled. They are built into the app's library, and are those that the crate's `symbols.txt` names. An app with
    assets of its own serves them from its source's `load` with `MaterialSymbols::get`.
- **Native views**, which GPUI lacks, are made by the app's own Android code: `gpui::native::native_view(name)`
  shows the view that the factory registered as `name` makes, as a video player is shown. The plugins
  `gpui-native-webview`, whose `web_view` shows a page in Android's `WebView`, and `gpui-native-video`, whose `Player`
  plays a video with Media3, show their views so.
  - The app registers a factory with `GpuiView.registerNativeView(name) { context -> view }` on the main
    thread before a view shows the app, as in `Application.onCreate` or a plugin's `GpuiPlugin`, as
    [PLUGINS.md](PLUGINS.md) says. A factory registered as a name that has one replaces it for the views made
    after. The host fails with an error that names a name with no factory, and shows no view for an empty name.
  - `NativeView::arguments` gives the view a JSON object, which a `NativeViewFactory` registered in place of
    the function gets in `update`: once after it makes each view, with an object with no members if the
    element gives none, and again each time the element gives other arguments. The host gives them to the
    view after it has set all the element's props of a render, with the view of a new name made first.
    Arguments that are not a JSON object panic.
  - The host calls the factory with the Activity's `Context` when it makes the element's view: when the
    element is first shown, again in each new Activity, and for a row of a list that comes back after the list
    let go of it. `GpuiActivity` is a `ComponentActivity`, so the view finds the Activity's lifecycle, saved state
    and view models through its window, and can be a Jetpack Compose `ComposeView`, as `fixtures/hybrid`'s is. An
    Activity of the app's own needs to be one too for that. A row that the list keeps while it is out of sight keeps its view, which leaves the window
    and comes back to it. An element given another name gets the view of that name's factory. The view
    belongs to the host from then on, so what the app keeps across views, such as the player of a video, it
    keeps outside of them, and a view takes it when it is attached to a window, as `plugins/video` does.
    What the view shows is for the app's Android code to say, which the app's Rust code reaches as the next
    point says.
  - The element is a leaf of the layout, as large as its style makes it, and the view is shown inside its
    padding and its border. Where its style and its parent leave its width or its height open, the layout
    asks the view how large it is with `View.measure`, in the room inside the padding and the border:
    `EXACTLY` the length that the layout has decided on an axis, `AT_MOST` the room there is on an open one,
    and `UNSPECIFIED` where the layout asks how long the view is with nothing around it. That length is the
    smallest the view can be, so a flex container does not shrink it below that.
    A view whose width and height the layout has both decided is not asked, but a flex container can still
    ask one that its style sizes how small it can be, as it does any element's content, and keeps the style's
    size. The view is asked again when it asks for a layout, as a `TextView` does when its text changes, but
    not for one that it asks for while it is being measured, which the layout of the same pass answers.
  - The view is drawn past the element as far as it draws past its own bounds, unless the element hides what
    overflows it, which cuts the view as it cuts what is in any element.
  - The box is drawn around and over the view as for any element. Opacity and the cut of rounded corners
    are not promised for what the view draws on a surface of its own, as a `SurfaceView` draws a video:
    before Android 14 a `SurfaceView` ignores an opacity between 0 and 1. A shadow that Android casts for the
    view's own elevation is not faded by the elements the view is in.
  - The element's mouse listeners are told of the touches on it as on any element, but the view is given
    each touch first, as in any Android view group, so the element is clicked only by a touch that the view
    does not take.
- **The app's own Android code**, which GPUI has none of, is reached from any `App` with
  `gpui::native::AppExt`: `call_host` calls a method of it and returns a future of the result, and
  `open_host_stream` opens a stream of what it tells the app.
  - A method is a `HostMethod`: a serializable struct of the arguments, with the method's name and the type of its
    output. The Android code registers it with `GpuiHost.registerMethod(name) { arguments -> value }`, a suspending
    function. A stream is a `HostStream`, registered with `GpuiHost.registerStream(name) { arguments -> flow }`.
    `HostItems`, which `open_host_stream` returns, is a `futures` `Stream` with a `next` of its own. They are
    registered from any thread before the app asks for them, as in `Application.onCreate`, and the last one
    registered as a name is the one used. Arguments, outputs and items cross as JSON: the arguments are an object,
    empty for a unit struct, and what the Android code gives is null, `Unit` or what `JSONObject.wrap` takes.
  - The app's thread never waits for the main thread, nor the main thread for it. A request goes out when the turn
    it is made in ends, and the Android code runs on the main thread, where requests start in the order they were
    made, and moves to another thread itself for work that would block. Every item of a stream is delivered, in
    order, however far behind the app is.
  - A request belongs to the app and not to an Activity: it goes on while the Activity is stopped, while there is
    none and while Android makes one again. Android code that needs the Activity takes it with
    `GpuiHost.withActivity { activity -> }`, which is cancelled when that Activity is destroyed, and the request
    then fails with `HostError::NoActivity` unless the Android code catches `NoActivityException`. It fails with the
    same error when no Activity has shown the app or all that did are destroyed.
  - Dropping a `HostCall` or a `HostItems` cancels the Android code's coroutine. What it still answers is dropped. A
    request also fails with `HostError::NotRegistered` for a name that nothing is registered as, `Failed` with the
    exception that the Android code threw, whose stack trace is in logcat, `Arguments` for arguments that have no
    JSON and `Value` for a value of another type. A stream ends with the error it fails with, but goes on after a
    `Value`.
  - `TestApp::take_host_requests` gives a test what the app asked for, which it answers with `HostEvent::Reply`,
    `StreamItem`, `StreamEnded` and `RequestFailed`.
  - Names that start with `gpui.` are the host's, which registers its own methods as the app does.
- **Running with no Activity**, as in a `WorkManager` worker, a service or a broadcast receiver, which GPUI has no form
  of: the app registers methods with `AppExt::register_method`, and its Android code calls them with the suspending
  function `GpuiHost.callApp(context, name, arguments)`.
  - A method is an `AppMethod`: a deserializable struct of the arguments, with the method's name and the type of its
    output. It is given the `App` on the app's thread and returns a `Task` of the result. The arguments are a
    `JSONObject`, or none for a unit struct, and what the method returns is given to the Android code as `org.json`
    reads it.
  - The first call starts the app if no Activity has. It is the one app that the process has: the function given to
    `Application::run` runs as it always does and opens the window, which is rendered once an Activity shows the app, with
    what the calls before changed. So that function registers the methods, as a call fails if its method is not registered
    by the time the function returns. What needs an Activity fails with `HostError::NoActivity` until there is one.
  - A call goes on across Activities. Android can end the process once no Activity, worker, service or receiver runs, so
    the one that makes a call waits for it. Cancelling the coroutine that does, as Android has it when it stops a worker,
    drops the method's `Task`.
  - A call fails with an `AppCallException`, whose message is the error that the `Task` returned, or says that the method is
    not registered or takes other arguments.
  - A push message is a call too: the app's `FirebaseMessagingService` calls the app in `onMessageReceived` and
    `onNewToken`, and waits there with `runBlocking`, as Firebase calls them off the main thread. The host does not depend
    on Firebase or `WorkManager`.
  - `TestApp::send` calls a method with a `HostEvent::MethodCalled`, and `take_host_requests` has the answer.
    `HostEvent::CallCancelled` gives the call up, as cancelling the coroutine does.
- **The clipboard** is Android's, which `write_to_clipboard` and `read_from_clipboard` reach before they return.
  - Only text is written and read: `ClipboardEntry` has no `Image`. What another app copied as an image, a file or a
    URI is no text, and the clipboard then reads as `None`.
  - It also reads as `None` while the app's window has no input focus, as Android lets no app read it then. From
    Android 12 on, the system tells the user when an app reads what another copied.
  - A written item is one clip of the text of all its entries, and the metadata of an item with one entry is in an
    extra of the clip that other gpui-native apps read too. A clip of several texts, which another app can write, is
    read as one entry with each text on a line of its own, as Android's text fields paste it.
  - Text that Android does not take, as it takes none of about a megabyte or more, is logged and leaves the clipboard
    as it was.
  - A `TestApp`, and any `Host` that gives no `Clipboard` of its own, has one that only the app sees.
- **URLs:** `open_url` starts the Activity that Android has for the URL with `ACTION_VIEW`, from the Activity that
  shows the app and once the turn ends. That is the default browser for most web pages, but a page that an installed
  app has claimed opens in that app. A URL that nothing opens, a `file:` one, and any while no Activity has the app
  are logged and open nothing.
- **Custom Tabs, haptic feedback and toasts**, which GPUI lacks, are on `gpui::native::AppExt`. Each is asked of the
  host once the turn ends and gives the app no answer, and one that fails is logged.
  - `open_custom_tab` opens a web page as `open_url` does, but over the app's Activity, in the default browser's
    Custom Tab with the browser's own look. A browser that has no Custom Tabs opens the page as `open_url` has it do.
  - `perform_haptic_feedback` gives a `HapticFeedback`, which has a variant for each of Android's
    `HapticFeedbackConstants`. Android 10 to 13 lack some of them and give the nearest they have. Android gives none
    if the device has no vibrator or the user turned touch feedback off, and none is given while no Activity has the
    app.
  - `show_toast` shows a text in Android's own toast, for a `ToastDuration`, and needs no Activity. Android queues an
    app's toasts, drops those past its limit and those of an app in the background that may not post notifications,
    and cuts a long text short.
- **Picture-in-picture**, which GPUI lacks, is on `gpui::native::AppExt`, for an Activity whose manifest entry sets
  `android:supportsPictureInPicture="true"`.
  - `enter_picture_in_picture` goes there now and returns whether Android did, which it does not on a device that has
    none or for a user who turned it off for the app. It fails for an Activity that is not in front or does not
    support it. `set_picture_in_picture_on_leave` goes there as the user leaves the app, until the app sets it to
    `None`, in every Activity that shows the app. One that does not support it logs that and is left as any is.
  - Both take the window's aspect ratio, and the nearest that Android allows is used, from 1:2.39 to 2.39:1. The
    window shows the whole root view at its size, so the app renders what fits there when
    `picture_in_picture_changes` gives `true`. An element that keeps its place in the tree keeps its Android view, as
    `fixtures/video` has its player do.
  - The Activity is paused there but not stopped. The stream gives `false` both as the user goes back to the app and
    as they close the window, which stops the Activity: an app whose media should stop then does that in its Android
    code, in `onActivityStopped`.
  - An Activity of the app's own that shows a `GpuiView` calls the view's `onPictureInPictureModeChanged` and
    `onUserLeaveHint` from its methods of the same names, as `GpuiActivity` does.
- **The media session**, which GPUI lacks, is Android's own `MediaSession`, which the app describes with
  `AppExt::set_media_session`: a title, an artist, a duration, whether it plays, where it is and at which speed.
  `media_actions` is a stream of what the user asks for with the buttons of the picture-in-picture window, a headset
  or another controller: play, pause, stop, next, previous and seek. The host only passes them on, and the app does
  them and describes the media again.
  - Play, pause and stop are always offered, seeking for media with a duration, and next and previous as the app says.
  - The host plays nothing, takes no audio focus, and has no media notification and no service, so playback in the
    background is the app's Android code's to keep alive. `GpuiHost.mediaSessionToken` is the session's token, for a
    notification's `MediaStyle`. An app whose player has a session of its own, as Media3's `MediaSession` is, needs
    none of this.
- **Permissions, pickers, sharing and links**, which GPUI has no Android form of, are methods and a stream of the host's
  own in `gpui::native`. They are called as the app's are, with `call_host` and `open_host_stream`, and fail as those do.
  - `CheckPermissions` and `RequestPermissions` return the `PermissionStatus` of each of Android's permissions they
    are given: `Granted`, `ShowRationale` if the user denied it and Android says to explain it before asking again, or
    `Denied`, which is also what a permission is before the user is first asked. The app's manifest names each
    permission. The user is asked nothing for permissions that the app has. `POST_NOTIFICATIONS` is granted before
    Android 13 unless the user turned the app's notifications off.
  - `PickMedia` opens Android's photo picker, or the document picker where a phone has none, and `PickFiles` the
    document picker. They return the `content` URIs of what was picked, or none if the user left the picker. An `img`
    shows such a URI. The app can read it until its Activity finishes, unless it keeps its access.
  - `AppExt::open_content` opens the file at such a URI for reading, as a `std::fs::File` whose descriptor
    `ContentResolver.openFileDescriptor` gave, so its bytes do not pass through the bridge. It opens the file on a thread
    of the background executor, as the app that has the file may fetch it first, and fails with an `io::Error` of
    `NotFound` where there is no such file and of `PermissionDenied` where the app may not read it, and in a `TestApp`,
    or any `Host` that gives no `ContentFiles` of its own, with one of `Unsupported`. `QueryContent`
    returns its `ContentInfo`: its name, its size and its MIME type, each of which the app that has the file can leave
    out.
  - `KeepContentAccess` keeps the app's access to a URI that a picker returned across Activities and restarts, which
    `ContentResolver.takePersistableUriPermission` does, and `ReleaseContentAccess` lets go of it. The app stores the URI
    itself, and `KeptContent` returns those it keeps. Android keeps up to 512 for an app, 128 before Android 11.
  - `CheckPermissions`, `RequestPermissions`, the pickers and `Share` need an Activity, and fail with
    `HostError::NoActivity` while none shows the app. A request for permissions or of a picker goes on while Android
    makes the Activity again, and fails with `HostError::NoActivity` if the Activity finishes first. Dropping it leaves open what it opened.
  - `Share` opens the share sheet with a text, or with the `content` URIs of files, which the app that the user picks
    can then read. It returns once the sheet is asked for, as Android does not say what the user does there.
  - `Intents` is a stream of the intents that the app is opened with, each an `Intent` with its action and the URI of
    its data, such as a link or the redirect of a sign-in. An intent that comes while no such stream is open, as the one
    that starts the app does, waits for the first that the app opens, and one that comes while some are open goes to
    each. None comes again when Android makes the Activity again or starts it from Recents. The app's manifest gives
    its Activity an `intent-filter` for its links, and `android:launchMode="singleTask"` to have them open the Activity
    there is and not another over it. `GpuiActivity` gives the app its intents, and an Activity of the app's own that
    shows a `GpuiView` gives them with `GpuiHost.deliverIntent`.
- **Notifications**, which GPUI lacks, are methods of the host's own too. They need no Activity, so a method that the app's
  Android code calls can post them.
  - `CreateNotificationChannel` creates a channel with a name, a description and a `NotificationImportance`, or renames
    it. The importance of a channel that was created before stays as the user has it. `DeleteNotificationChannel` deletes
    one.
  - `PostNotification` shows a title and a text in a channel, in place of the notification with the same id, and
    `CancelNotification` takes one away. It returns `NotificationStatus::Blocked`, and shows nothing, where Android drops
    it: without the `POST_NOTIFICATIONS` permission, which the app's manifest names and `RequestPermissions` asks for, or
    with the app's notifications or the channel turned off. It fails if the channel is not created.
  - A tap on a notification dismisses it and opens the Activity that the launcher starts. With a `link`, the app's
    `Intents` give an `Intent` whose `data` is the link, whether the tap starts the app or comes to the Activity it has.
    An app that posts links gives that Activity `android:launchMode="singleTask"`. Without it, once a link has started the
    Activity, the launcher's icon or a notification with no link opens another over it.
  - The app's manifest names the icon of its notifications in the `io.github.namecallfilter.gpui.notification_icon`
    meta-data of its `application`, without which `PostNotification` fails.
  - Notifications with more to them, such as buttons or progress, are for the app's own Android code.
- **Storage**, which GPUI lacks, is methods of the host's own too, which need no Activity. The host runs them off the
  main thread, one at a time in the order the app calls them, so a read returns what a write before it wrote.
  - `AppDirs` returns the app's `Dirs`: the paths of `Context`'s files, cache and no-backup directories, and of its
    external files and cache directories, which are `None` while shared storage is not mounted. The app reads and
    writes there with `std::fs`.
  - `ReadPreference` and `WritePreference` read and write the texts of the `SharedPreferences` named
    `io.github.namecallfilter.gpui.preferences`, which the app's Android code can read and write too. A write is on disk
    once the call returns. A preference that is not a text fails the read.
  - `ReadSecret` and `WriteSecret` read and write texts that are encrypted with AES-GCM under a key of the app's in
    Android's Keystore, one file each in the no-backup directory, so that they are not backed up: a backup could not be
    decrypted on another device, whose Keystore does not have the key. A secret that cannot be decrypted fails the read.
- **State across process death**, which GPUI lacks, is two methods of the host's own as well. `SaveState` keeps a text
  that each Activity that shows the app puts in its saved instance state, which Android keeps with the task while it
  kills the app's process in the background. `RestoredState` returns, in the process that Android starts again for the
  user to go back to the app, what the first Activity of that process was made with, once it is made, and `None` in a
  process started otherwise. Until the app keeps another state, the Activities save that one again.
  - Android asks for the state as the Activity stops, before the app hears of the stop, so an app keeps its state as
    it changes. A state too large for Android to take crashes the app as the Activity stops.
  - The host reads the state in `onActivityPostCreated`, so a `GpuiView` made after its Activity's `onCreate` restores
    nothing.
- **Navigation**, which GPUI lacks, is the `Navigator` of `gpui-native-components`: a stack of screens, each the view
  that a function of the app makes of a route, a value of the app's own such as a variant of an enum. It pushes,
  pops, replaces and pops to the first with Navigation 3's motion, and the top screen takes back and the predictive
  back gesture while the stack has more than one screen. `routes` lists the routes of the stack, and `set_stack` puts
  a stack in place at once, with no motion, keeping the screens of the routes that both stacks start with as they
  are.
  - A deep link opens a stack: `Links` matches a URL against patterns such as `app://inbox/{id}`, by scheme, host and
    path segments, and makes a route of the first that it matches whose function makes one. The function reads the
    segments that the pattern's `{name}`s matched, and the parameters of the query, percent-decoded, with
    `LinkParams::get`. `Route::stack` puts the route's parents, which
    `Route::parent` names, under it, so that back goes through them. The app finds the route of each link that
    `Intents` gives it.
  - `TabNavigator` holds a `Navigator` for each tab of a navigation bar or rail, which the app shows itself, with items
    that `select` a tab. Each tab keeps its stack, and its screens their state, such as how far they are scrolled and
    what their fields hold, while another tab is shown: the other tabs stay mounted, invisible, so they take no touch,
    no focus and no back. Back goes first to the selected tab's navigator, while its stack has more than one screen,
    and to its screens; while a tab other than the first is selected, back that nothing in it takes selects the first,
    as Android's Navigation goes back to the start destination of a navigation bar. `open` opens a deep link in the
    tab whose stack starts with the bottom of the link's stack, and returns `false` and changes nothing if no tab's
    does. Navigators nest: tabs or a navigator can be a screen of
    another navigator, and while a screen covers them they are hidden and take no back.
  - `push_for_result` pushes a screen and returns a task that finishes with what `pop_with_result` pops it with, or
    `None` once anything else, such as back or a replace, takes it off the stack. A screen that the navigator made
    again after process death returns its result to nothing.
  - The app keeps the routes of its stacks with `SaveState` as they change, and gives them to `set_stack` once
    `RestoredState` returns them. What a screen's views hold, such as a draft or how far a list is scrolled, is not
    kept across process death unless the app keeps it in the route or with the state.
- **Swipes that dismiss and pages that tabs go through**, which GPUI lacks, are the `SwipeToDismissBox` and the
  `TabPager` of `gpui-native-components`. The host moves a box's content, or the pages, with the finger and settles
  them whether or not the app thread is free, and the app's state hears where they settled.
  - A swipe-to-dismiss box settles its content back in the box or out of it at either side, by Compose's thresholds,
    and tells the app the side it was dismissed to. Its background content binds props to the content's offset, to
    differ on each side.
  - A tab pager is a tab row over pages that a tab or a swipe goes through, one at a time. All of its pages stay
    mounted, so each keeps its state, such as how far it is scrolled, while another is shown. A click on a tab scrolls
    the pages to its page with an animation, and a swipe settles on a page, whose tab the row then selects. It is not a
    paged `list`: a list moves to a page that the app scrolls it to with no animation.
- **Screens that lay out their bars and adapt to the window**, which GPUI lacks, are the `Scaffold`, the
  `NavigationSuite`, the `ListDetailPaneScaffold` and the `WindowSizeClass` of `gpui-native-components`.
  - A scaffold lays out a screen's top app bar over its content, its navigation bar or bottom bar under it or its rail
    beside it, its floating action button over the bottom of the content, at its end unless a `FabPosition` puts it
    at its start or its middle, and its snackbars above that, and pads
    each by the safe area only at the edges of the window that it reaches. While the keyboard is up it leaves out the
    bar at the bottom, which the keyboard covers, and keeps the content, the button and the snackbars above the
    keyboard. A top app bar beside a rail is still padded by the safe area at its left.
  - `WindowSizeClass::of` gives Material's classes of the window's width and height, compact, medium or expanded, at
    breakpoints of 600 and 840 dp wide and 480 and 900 dp tall. Every view renders again when the window's size changes,
    as it does when the window is resized, folded or turned, or the density changes, so what reads the classes follows
    them. A window that the host has not laid out yet is compact.
  - A navigation suite in a scaffold is a bar at the bottom of a window of compact width, a bar whose items have their
    icons at their start in a wider one of compact height, and a rail at the left otherwise, as Material recommends, or
    whichever the app sets. A window's posture, such as a half-folded tabletop, is not known, so it does not change the
    suite.
  - A list-detail pane scaffold shows the list 360 dp wide beside the detail in a window of expanded width, and one of
    them in a narrower one, the detail while there is one, with the list mounted, invisible, under it. It takes back
    while it shows the detail alone, for the app to close the detail.
- **Passkeys**, which GPUI lacks, are two methods of the host's own through Android's Credential Manager, which shows
  its sheet over the Activity that shows the app. `CreatePasskey` makes one from the JSON of WebAuthn's creation
  options and returns the JSON of its registration, or `None` if the user closed the sheet. `GetPasskey` signs in
  with one from the JSON of WebAuthn's request options and returns `PasskeySignIn`: `Signed` with the JSON of the
  signature, `Cancelled`, or `NoPasskey` where the Credential Manager has none to offer and shows no sheet. Another
  failure fails the call with the Credential Manager's exception.
  - The host starts the request in the Activity and waits for the answer outside it, so the user's choice comes back
    even if Android makes the Activity again while the sheet is up.
  - The website has to name the app in its Digital Asset Links. Before Android 14 the Credential Manager needs Google
    Play services, which the app's Android code brings in with `androidx.credentials:credentials-play-services-auth`;
    without it each call fails.
- **Canvases:** a `canvas` draws with `Window::paint_path`, `paint_quad`, `with_content_mask` and the text and
  images below in its closures, and what they draw is sent to the host, which draws it again whenever it shows the
  canvas. Painting outside of a canvas's closures panics.
  - The closures run as the canvas is rendered, not on each frame, and only once its size is known. A canvas
    whose style gives it an absolute width and height is drawn in the render that adds it. Any other is blank
    until the host lays it out and reports its size, which renders the view or the list row it is in again,
    a frame or more later. When the host lays a canvas out at another size than it was drawn at, it scales
    the drawing to that size and reports the size once, and the render that follows draws the canvas at it.
    A canvas whose style changes its absolute size is drawn at that size again.
  - The bounds the closures are given start at zero: a canvas draws in pixels from its own top left
    corner, where GPUI's are in the window's. A content mask is in those pixels too, and inside a transform
    in that transform's.
  - `PathBuilder` keeps the segments it is given, and the host draws them with an Android `Path`, where GPUI
    tessellates them with lyon. There is no tolerance. `FillOptions` and `StrokeOptions` are this crate's:
    a fill has a rule, even-odd unless it is given another as with lyon, and a stroke has a width, one cap
    for both ends, a join of `Miter`, `Round` or `Bevel` and a miter limit. `FillRule`, `LineCap` and
    `LineJoin` are exported from `gpui`. `build` fails with a `PathError` for a number that is infinite or
    not a number, a stroke narrower than nothing or a miter limit under 1, where GPUI's fails with lyon's
    errors.
  - An arc is four cubic Béziers, whatever it turns through, so that two paths built from the same calls
    have the same segments. A dash array with a negative length or lengths that add up to nothing is solid,
    where GPUI loops forever on the second.
  - A gradient spans the bounds of the path, as in GPUI, with a stroke's bounds those of its path
    widened by half its width, where GPUI's are those of its tessellation. It is mixed in sRGB whatever color
    space it was given. A pattern paints nothing.
  - `paint_quad` draws a quad as a div's box is drawn: its corners are no rounder than half its shorter side,
    where GPUI lets them reach past its bounds, a dashed border is drawn solid, and a gradient or a pattern
    fills nothing.
  - What GPUI lacks, under `gpui::native`: `TransformedDrawing::with_transform` draws a group in coordinates
    that are scaled, rotated and translated, and `StrokeTrim::trim` shows only part of a stroke.
  - GPUI's `shape_line` and `paint_image` are absent, as a canvas has no glyphs to measure and no texture to hold.
    In their place `gpui::native::TextDrawing::paint_text` writes a line in bounds, in the middle of their height
    and against the side that its style's `text_align` names, in the style's font, size, weight, italic, letter
    spacing, color, underline and strikethrough. The host lays the line out as it draws it, in the fonts the app
    has added by then, at a size in sp that follows the system font scale. It is one line, neither wrapped nor
    cut to its bounds, with no background. `gpui::native::ImageDrawing::paint_image_source` draws an
    `ImageSource`, as `img` loads it, in bounds, fit to them as an image element is, cut to them and to the corner
    radii it is given, and in grayscale if asked. The host loads each image at its own size while the canvas is
    in a window, draws nothing in its place until it has loaded or where it cannot, and plays an animated one. An
    image in memory is kept for as long as a canvas draws it.
  - A transition of `Animated::Drawing` has the host move a canvas's drawing to each new one that a render
    draws, on its own frames, so it moves while the app's thread is busy. It moves each number of the old
    drawing to the new one's, and each color as a background's moves, when the two match: when they have the
    same commands in the same order with the same structure, the same path verbs, fill or stroke, cap, join,
    number of dashes, kind of paint, nesting of clips and transforms, and text, font family, image source, fit and
    flags. A drawing that does not match the one shown, or that was drawn at another size, applies at once. Where a
    spring overshoots, a color's channels stay from 0 to 1, a stroke's width and miter limit, a dash, a clip's size,
    a quad's size, radii and border widths, the size of text and an image's size and radii stay at 0 or more, and the
    other numbers go past their ends. A stroke held at no width is not drawn, and a line whose dashes and gaps are
    all held at 0 is drawn solid, as one painted with dashes of no length is. Every number and color a canvas draws
    with is in what it sends the host, and two canvases that draw with the same calls send the same commands.
  - `gpui::native::driven_canvas(&value, stops, prepaint, paint)` makes a canvas whose drawing follows a driven
    value on the host, as a bound prop does. `stops` builds from the canvas's size the `DrawingStops`: numbers of
    the value, each with what the canvas draws there, and the `CubicBezier` easing of each interval between
    neighboring stops. So a stop can be where a shape a length from an edge comes or goes, as a slider's track
    has, and the size can be zero along either axis. `DrawingStops` panics where it is made, which can be in a
    render, on a number that is not finite or not above the one before. The closures run in each
    render of the canvas once its size is known, `stops` once and the others twice for each interval: `prepaint`
    is given an `IntervalEnd`, the stop at that end and its neighbor at the other, so a stop between two intervals
    is drawn once beside each and neighboring intervals need not match. A render at a new size builds the stops
    again and sends their drawings, and a value in the middle of a move goes on moving. Until its size is known
    the canvas builds no stops and draws nothing but follows the value all the same, so a looping value runs from
    the first frame that shows it.
    Within an interval the host moves the canvas from one end's drawing to the other's along the easing when the
    two match, as a transition does, and otherwise shows the first for the first half of the eased interval and the
    second for the rest, as CSS animates a property that does not interpolate. Before the first stop it shows the
    first drawing, and after the last the last. The drawing has no transition: a debug build panics on a canvas
    bound to a value that has a transition of `Animated::Drawing`.
  - `gpui::native::driven_canvas2(&along, &across, stops, prepaint, paint)` makes a canvas whose drawing follows
    two driven values, as a wavy progress indicator's does its progress and its wave's phase, and is drawn again on
    the frame either moves. `stops` builds from the size a `DrawingStops` for each value. Their intervals make a
    grid of cells, and `prepaint` is given the `IntervalEnd` of each value at each corner of each cell, so the
    closures run four times a cell. Within a cell the host moves the canvas between its four corners' drawings,
    bilinearly along each interval's easing, when the four match, and otherwise shows the corner that each eased
    interval is nearer. Before a value's first stop the canvas is drawn as at that stop, and after its last as at
    the last. Otherwise it is as a `driven_canvas`, whose drawing, as any bound prop, follows one value.
- **Colors** are rounded to 8 bits a channel, where GPUI's `u32::from(Rgba)` truncates.
- **Entry point:** `Application::new`, `with_assets` and `run` have GPUI's signatures. `new` takes the host that
  `gpui::native::connect` connected to its thread and panics on a thread with none. `run` returns when the
  host is gone. `Application`'s other methods are absent. On Android the app has no `main`: the function it
  gives to `gpui::native::android_entry!` is run on the app thread, and makes the `Application` there, once the first
  Activity shows the app or its Android code first calls it. The app's manifest names its library in the
  `io.github.namecallfilter.gpui.library` meta-data of its `application`. The
  engine sends the `log` crate's records to logcat.
- **Panics**, which GPUI leaves to Rust's default hook: on Android a panic on any thread is logged, then given to
  the Kotlin `GpuiHost.onPanic` on that thread as a `RustPanic`, and the process aborts once that returns. A
  `RustPanic` is an `Error` whose message is Rust's, `thread 'worker' panicked at src/lib.rs:3:5:` and the
  panic's own, and whose stack trace is the Rust stack that panicked, down to where the thread started. Each
  element's class is the library that the frame's code is in, such as `libapp.so`, and its method the offset of
  the frame's call in the library, in hex. In a debug build whose library has its symbols, the method is the
  function that they name, with its file and line, and the stack starts where Rust's short backtraces do, a
  frame or two of `core::panicking` above the code that panicked. Android's
  Gradle plugin strips the symbols of the libraries it packages when it has the NDK of its `ndkVersion`, and the
  NDK's `llvm-symbolizer --obj=<library> <offset>` names an offset with the library that Cargo built, whose
  files and lines a release build has only if its profile sets `debug`. By default `onPanic` makes the panic the
  thread's uncaught exception: crash reporters such as Crashlytics and Sentry, which wrap that handler, report it
  as a crash of the app, and Android's handler ends the process. An app that would rather a reporter of native
  crashes report the abort sets `onPanic` to one that returns.
- **When rendering happens:** only while a host is attached and has applied the last batch it was sent.
  Changes made in between are rendered once, as the window is when the host is ready. A host that attaches
  later is sent the whole window. GPUI renders a window in the frame that draws it. Here a render runs on the
  app's thread, and the Android host applies its batch at the start of the first frame that begins after the
  batch reaches the main thread, before that frame is laid out and drawn. A batch that comes while the click
  of a touch that just lifted has yet to be reported waits for it, so that the click runs the listeners of
  the views it was made on. The app's first render for a new window follows the window's first layout, which
  gives the app its size, and the window is not drawn until that render's batch is applied, so its first frame
  shows the app and the starting window stays up until then. An app that takes more than a second to send the
  batch has its window drawn empty first. An Activity that Android makes again in the window it had, as
  `Activity.recreate` does, draws that window empty until the batch comes.
- **Notifying** an entity renders again the views that read or updated it when they were last rendered, as
  said under Views, and no other. A `notify` of an entity that no such view is shown for renders nothing and
  sends the host nothing. Its observers are told as in GPUI. Reading a global is not recorded, as in GPUI. A
  `notify` made while the window is rendering tells no observer and is followed by no other render,
  whichever entity it names, where GPUI drops it only for an entity that a view read while rendering. Here
  it reaches the views that this render has yet to come to, and no other: a view that updates a view inside
  it and notifies it while rendering shows that view as the update left it, and a view that the render has
  passed keeps what it shows.
- **When effects run:** observers, subscribers and deferred calls run when the code that started the turn
  has returned, which is `Application::run`'s callback or the listeners of one event from the host, and
  before the window is rendered. GPUI runs them at the end of the outermost update, so in `run`'s callback
  it runs them after each call that updates an entity, and this crate once after the callback. A turn runs
  at most 100,000 effects and leaves the rest to the next turns. Before they run the window is rendered, and
  the listeners of an event the host sent meanwhile run first, so effects that cause each other without end
  keep the app busy but do not stop it responding.
- **What a future changes:** a future of the foreground executor is polled in a turn of its own, and what
  it changes through its `AsyncApp` is flushed and rendered when that turn ends, which is when the future
  next waits or returns. GPUI flushes the effects each time `AsyncApp::update` or `update_global`, or an
  entity update made with an `AsyncApp`, returns, so there an observer has run by the next line of the
  future, and here it has not.
- **Refreshing:** `App::refresh_windows` and `AsyncApp::refresh` put every view that the window shows out
  of date, so the end of the turn renders them all again and sends the host what that changed. GPUI draws
  every window again. `Window::refresh` is absent.
- **The background executor** is a pool of threads that the app owns: one for each core the process may use,
  and one more that keeps the timers. It has no dispatcher of the platform under it and no test double, so
  a timer always takes real time. `timer` panics on a duration that reaches past what an `Instant` holds. A
  timer whose task is dropped is forgotten only when it is due.

## Absent

Nothing below exists yet. Using it is a compile error, never a silent no-op.

- Input: every method of `InteractiveElement` but `id`, `group`, `track_focus`, `focus_visible`, the three of
  the tab order, `key_context`, the three that listen to actions, the four that listen to keys, `hover`, `occlude`
  and the four mouse listeners,
  and of `StatefulInteractiveElement` but `on_click`, `on_hover`, `active`, `group_active`, `focusable`, `track_scroll` and
  the three that make it scroll,
  the methods of `Interactivity`, `group_hover`, tooltips, drag and drop, the scroll wheel and the other
  input events.
- Keys and actions: `on_modifiers_changed`, `Window::modifiers` and `capslock`, `observe_keystrokes`,
  `intercept_keystrokes`, `dispatch_keystroke` and what tells of the keys that wait, `Keymap` with
  `App::key_bindings`, `all_action_names`, `is_action_available` and whatever else looks a binding or an action up,
  `KeyBinding::load` and a binding's `KeyBindingMetaIndex`, `KeybindingKeystroke` and the keyboard layouts and
  mappers, `KeyContext::new_with_defaults`, and `KeyBindingContextPredicate::is_superset`.
- Focus: the focus styles that `InteractiveElement::focus` shows while the element is focused and `in_focus`
  while something in it is, whether or not a key moved focus there, `FocusHandle::dispatch_action`,
  `FocusId`, the `Focusable` and `ManagedView` traits,
  `Window::disable_focus`, `Context::focus_view` and `focus_self`, and `on_focus_in`, `on_focus_out` and
  `on_focus_lost` with `FocusOutEvent`.
- Scrolling: `ScrollHandle`'s `max_offset`, `bounds`, `bounds_for_item`, `top_item`, `bottom_item`,
  `scroll_to_item`, `scroll_to_top_of_item`, `logical_scroll_top`, `logical_scroll_bottom` and
  `children_count`, `ScrollAnchor` and `anchor_scroll`.
- Views: `AnyView::cached`, because every view is kept as GPUI keeps a cached one, `AnyView::downgrade` with
  `AnyWeakView`, and `EmptyView`.
- Observation: `observe_new`, `Context::on_drop`, the quit and restart callbacks, and the variants that
  are given the window but `observe_in` and `subscribe_in` (`observe_global_in`, `defer_in` and the like).
- Globals: `AppContext::read_global` and `App::clear_globals`.
- Async: `AsyncWindowContext`, `spawn_in` and whatever else is given the window, `AsyncApp::open_window`,
  and `BackgroundExecutor`'s `block`, `block_with_timeout`, `scoped`, `now`, `num_cpus`, `is_main_thread`,
  `spawn_labeled` with `TaskLabel`, and the methods that tests use to run tasks and move time by hand.
- Entity access outside `read` and `update`: `Entity::as_mut` and `update_in`, and `WeakEntity::update_in`.
- Elements: `anchored` and `deferred`, which overlays take the place of, `InteractiveText`'s `on_hover`
  and `tooltip`, `StyledText::layout` with `TextLayout`, and `Svg::with_transformation` with `Transformation`.
- Drawing: `PathBuilder::transform` with lyon's `Transform`, `relative_arc_to`, `build_path` and the
  conversions from lyon's types, `Path::new`, `scale` and the methods that build a `Path` by hand,
  `ContentMask::scale` and `intersect`, and `Window`'s other paint methods.
- Images: `ImageSource`'s `Custom` variant and what converts into it, `Image`'s `use_render_image`,
  `get_render_image`, `remove_asset` and `to_image_data`, `drop_image` of `App` and `Window`,
  `Img::image_cache` and `extensions`, `LOADING_DELAY`, and `StatefulInteractiveElement` for an `img` with
  no id.
- Lists: `UniformList`'s `with_sizing_behavior`, `with_horizontal_sizing_behavior`,
  `with_width_from_item`, `with_decoration` and `y_flipped`, `UniformListScrollHandle`'s other methods
  and its field, and with them `UniformListScrollState`, `DeferredScrollToItem`, `ItemSize`,
  `UniformListDecoration`, `ListSizingBehavior` and `ListHorizontalSizingBehavior`.
  `List::with_sizing_behavior`, and `ListState`'s `measure_all`, `splice_focusable`, `scroll_by`,
  `bounds_for_item`, `viewport_bounds` and scrollbar methods, and with them `ListMeasuringBehavior`.
- Assets: the `Asset` trait with `App::fetch_asset` and `remove_asset` and `Window::use_asset` and
  `get_asset` and the image caches.
- The clipboard's images: `ClipboardEntry::Image` and `ClipboardItem::new_image`.
- The text system but `add_fonts`, menus and the other platform services, such as `App::open_with_system`.
- `Window`'s other methods, `WindowHandle`'s methods and comparisons, `Bounds::centered` and `maximized`,
  `VisualContext` and the `gpui::test` macro.
