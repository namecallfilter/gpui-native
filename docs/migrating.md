# Coming from Jetpack Compose, Flutter or React Native

How the concepts you know map onto gpui-native. [guide.md](guide.md) has the details for each one.

## What's different

- **The UI is real Android views.** The engine draws nothing itself. Each element becomes a `View` that Android lays out
  and draws, so Layout Inspector, accessibility services, autofill, the IME and the ripple work through Android's own
  view machinery. Compose and Flutter draw with their own renderers. React Native also produces native views, driven
  from JavaScript.
- **Your code runs on its own thread.** State, `render` and diffing run on the `gpui-app` thread. The main thread only
  applies the batch of changes, then lays out and draws. Transitions, driven values, list scrolling, sticky headers and
  the predictive back gesture run on the main thread, so they keep going while your code is busy. Compose and Flutter
  run your UI code on their UI thread; React Native's split between a JS thread and a UI thread is the closest match.
- **Re-rendering is explicit.** There is no snapshot state or `setState`. You change an entity and call `cx.notify()`,
  and views that read it during their last render render again. Globals don't trigger this; observe them.
- **It's GPUI's API, not a new one.** The API follows GPUI 0.2.2. [COMPAT.md](../COMPAT.md) lists what is the same,
  what differs, and what is absent. Absent APIs are a compile error, never a silent no-op.

## Concept map

| Concept | Jetpack Compose | Flutter | React Native | gpui-native |
| --- | --- | --- | --- | --- |
| UI unit | `@Composable` function | `Widget` | component | a type that implements `Render`, held in an `Entity` |
| Local state | `remember { mutableStateOf() }` | `StatefulWidget` + `setState` | `useState` | fields of the view, then `cx.notify()` |
| Shared state | `ViewModel`, `StateFlow` | `InheritedWidget`, Provider | Context, Redux | `Entity<T>` read in `render`, `cx.observe`, `Global` |
| Events up the tree | lambda parameters | callbacks | callback props | `EventEmitter<E>` + `cx.emit` / `cx.subscribe`, or `cx.listener` |
| Layout | `Row`, `Column`, `Box`, `Modifier` | `Row`, `Column`, `Stack` | flexbox styles | `div().flex().flex_col()`: flexbox and grid (Taffy), Tailwind-style methods |
| Safe areas, keyboard | `WindowInsets`, `imePadding()` | `SafeArea`, `viewInsets` | `SafeAreaView`, `KeyboardAvoidingView` | `SafeAreaElement::safe_area_padding`, `KeyboardAvoidingElement::avoid_keyboard` |
| Lazy lists | `LazyColumn`, `LazyVerticalGrid`, `LazyVerticalStaggeredGrid`, `stickyHeader`, `HorizontalPager` | `ListView.builder`, `GridView`, slivers, `PageView` | `FlatList`, `SectionList` | `list` / `uniform_list` with `ListElement`: `lanes`, `staggered`, `sticky_headers`, `paged` |
| Pull to refresh, reorder | `PullToRefreshBox`, third-party libraries | `RefreshIndicator`, `ReorderableListView` | `RefreshControl`, third-party libraries | `ListElement::on_refresh`, `on_reorder` |
| Text field | `TextField` | `TextField` | `TextInput` | `gpui::native::text_input`, or `gpui_native_components::TextField` |
| Images | Coil `AsyncImage` | `Image.network` | `<Image>` | `img(uri)`, which the host loads with Coil |
| Overlays | `Popup`, `Dialog` | `Overlay`, `showDialog` | `Modal` | `gpui::native::overlay()`, `AlertDialog`, `ModalBottomSheet` |
| Navigation | Navigation 3 / `NavHost` | `Navigator`, go_router | React Navigation | `Navigator<R>`, `TabNavigator<R>`, `Links<R>` |
| Back | `BackHandler` | `PopScope` | `BackHandler` | `BackHandlingElement::on_back` (a `Navigator` handles back for its own stack) |
| Process death | `rememberSaveable`, `SavedStateHandle` | `RestorationMixin` | — | `SaveState` / `RestoredState` |
| Side effects, async | `LaunchedEffect`, coroutines | `Future`, `async` | `useEffect`, promises | `cx.spawn`, `cx.background_spawn`, `Task` (dropped = cancelled) |
| Animation | `animate*AsState`, `AnimatedVisibility` | `AnimationController`, implicit animations | `Animated`, Reanimated | `with_animation`, `TransitionElement` (`transition`, `entrance`, `exit`), `DrivenValue`: the latter two run on the main thread |
| Gestures | `pointerInput`, `combinedClickable` | `GestureDetector` | Gesture Handler | `on_click`, `GestureElement::on_long_press` / `on_double_tap`, `Drag`, `Pinch` |
| Theming | `MaterialTheme` | `ThemeData` | — | `gpui_native_components::Theme`, a `Global` |
| Platform code | — (it is native) | `MethodChannel`, `EventChannel` | Native Modules, TurboModules | `HostMethod`, `HostStream`, `AppMethod` |
| Embedding a platform view | `AndroidView` | `AndroidView` (platform views) | native components | `native_view(name)` + `GpuiView.registerNativeView` |
| Test IDs | `Modifier.testTag` | `Key` | `testID` | `.test_tag("…")`: a `TestApp` node, the view's tag, the accessibility resource name |
| Headless tests | `createComposeRule` | `WidgetTester` | React Native Testing Library | `gpui::native::TestApp` |
| Previews | `@Preview` | — | — | `gpui-native-preview`, which draws an SVG on the desktop |

## Moving over a screen at a time

You don't have to convert the whole app at once:

- **Compose inside gpui-native.** Register a factory that returns a `ComposeView`, then show it with
  `native_view(name)`. `examples/hybrid` does this, and `GpuiActivity` provides the lifecycle that Compose needs.
- **gpui-native inside your Activity.** A `GpuiView` can live in an Activity of your own. Call `GpuiView.load(context)`
  before showing it, and pass each intent to `GpuiHost.deliverIntent` (in `onCreate` without saved state, and in
  `onNewIntent`). `examples/hybrid`'s tests move the app between two `GpuiView`s in one Activity.
- **Existing Android code** stays where it is. Expose it to Rust as `HostMethod`s and `HostStream`s; services, workers
  and push handlers can call into Rust with `GpuiHost.callApp`.

## Habits to drop

- **Avoiding re-renders by hand.** Each view renders only when an entity it read was notified, when its inherited state
  or focus changed, or when it was mounted. Find out why it rendered with `cx.log_renders(true)` before you restructure.
- **Doing work in `render`.** It runs on the app thread for every view that re-renders. Do I/O and heavy work in
  `cx.background_spawn` or on your own runtime ([networking.md](networking.md)), and store the result in an entity.
- **Holding views or Activities.** The host recreates views for each Activity and each recycled row. Keep state in
  entities on the Rust side, or, on the Android side, outside the `View`.
