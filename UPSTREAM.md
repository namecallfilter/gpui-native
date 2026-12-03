# Upstream sources

The files below are adapted from [GPUI](https://crates.io/crates/gpui) 0.2.2 and its support crate
`gpui_util` 0.2.2, both by Zed Industries and licensed under Apache-2.0. Each file names its upstream path in
a header comment and is reformatted with this repository's `rustfmt.toml`.

Common to every file: `schemars` / `JsonSchema` derives and impls are removed, and `serde` derives and impls
are kept.

| File | Upstream | Removed or changed |
| --- | --- | --- |
| `crates/gpui/src/app.rs` | `gpui` 0.2.2, `src/gpui.rs` and `src/app.rs` | Only the `AppContext` trait, cut down to `new`, `update_entity` and `read_entity`, and the signature of `App::open_window`, `stop_propagation` and `propagate` are upstream's. The rest of the file is written for this engine. |
| `crates/gpui/src/app/context.rs` | `gpui` 0.2.2, `src/app/context.rs` | Only `entity_id`, `entity`, `weak_entity`, `notify`, `listener` and the `AppContext` impl are kept. The context holds its entity's id, not a weak handle. |
| `crates/gpui/src/app/entity_map.rs` | `gpui` 0.2.2, `src/app/entity_map.rs` | Removed leak detection, the record of accessed entities, `Slot` and `Lease` (`reserve` returns the handle and `lease` the boxed value), `EntityId::as_non_zero_u64`, `Entity::as_mut` and `Entity::update_in`, `WeakEntity::update`, `update_in` and `read_with`, `AnyWeakEntity::assert_released` and the unit tests of `EntityMap`. `take_dropped` is `release_dropped`, which drops the released entities itself. `atomic_incr_if_not_zero` from `src/util.rs` is inlined. Follows this repository's lints. |
| `crates/gpui/src/arc_cow.rs` | `gpui_util` 0.2.2, `src/arc_cow.rs` | Unchanged. |
| `crates/gpui/src/color.rs` | `gpui` 0.2.2, `src/color.rs` | Removed `swap_rgba_pa_to_bgra`. |
| `crates/gpui/src/element.rs` | `gpui` 0.2.2, `src/element.rs` | Only `Element`, `IntoElement`, `Render`, `RenderOnce`, `ParentElement`, `AnyElement`, `Component` and `Empty` are kept. `Element` is sealed and its only method is `into_any`. `AnyElement` is an enum over the element kinds, not a boxed trait object, and has no methods. `Component` is rendered when the tree is updated, and `Empty` is a container with the default style. |
| `crates/gpui/src/element_id.rs` | `gpui` 0.2.2, `src/window.rs` | Only `ElementId` is taken, with its `Integer`, `Name` and `NamedInteger` variants, `named_usize` and the `From` impls that build those variants. It is `#[non_exhaustive]`, and has no `Display` or conversion back to a string. |
| `crates/gpui/src/elements/div.rs` | `gpui` 0.2.2, `src/elements/div.rs` | Only `InteractiveElement::id`, `StatefulInteractiveElement::on_click`, `Interactivity` as an opaque type that holds the id and the click listeners, and `Stateful` are upstream's. `div`, `Div` and the element impls are written for this engine. |
| `crates/gpui/src/geometry.rs` | `gpui` 0.2.2, `src/geometry.rs` | Removed `Bounds::centered` and `Bounds::maximized` (they take a display and `App`), `GridLocation`, `GridPlacement` and the `taffy` conversion. The `Rems` docs no longer link to `Window::set_rem_size`. |
| `crates/gpui/src/interactive.rs` | `gpui` 0.2.2, `src/interactive.rs` | Only the name `ClickEvent` is taken. It is an empty struct, where upstream's is an enum over mouse and keyboard clicks. |
| `crates/gpui/src/platform.rs` | `gpui` 0.2.2, `src/platform.rs` | Only `CursorStyle` is kept. |
| `crates/gpui/src/prelude.rs` | `gpui` 0.2.2, `src/prelude.rs` | Re-exports only the items that exist here: `AppContext`, `Context`, `Element`, `InteractiveElement`, `IntoElement`, `ParentElement`, `Refineable`, `Render`, `RenderOnce`, `StatefulInteractiveElement`, `Styled` and `FluentBuilder`. |
| `crates/gpui/src/scene.rs` | `gpui` 0.2.2, `src/scene.rs` | Only `BorderStyle` is kept. |
| `crates/gpui/src/shared_string.rs` | `gpui` 0.2.2, `src/shared_string.rs` | `ArcCow` is imported from this crate instead of `gpui_util`. |
| `crates/gpui/src/style.rs` | `gpui` 0.2.2, `src/style.rs` | Removed `Style::paint`, `Style::overflow_mask`, `DebugBelow` and the `debug` / `debug_below` fields, the grid fields and `StyleRefinement::grid_location_mut`, `Display::Grid`, the grid-only aliases `JustifyItems` and `JustifySelf`, and the `taffy` conversions. `TextStyle::default()` uses the font family `sans-serif` instead of `.SystemUIFont`. The tests use `#[test]` instead of `#[perf]`. |
| `crates/gpui/src/styled.rs` | `gpui` 0.2.2, `src/styled.rs` | Removed the inspector reflection attribute, `grid`, the `grid_*`, `col_*` and `row_*` methods, `debug` and `debug_below`. Unused `mut` bindings are dropped. |
| `crates/gpui/src/text_system.rs` | `gpui` 0.2.2, `src/text_system.rs` | Only `FontWeight`, `FontStyle`, `TextRun`, `Font` and `font` are kept. The `TextRun` docs no longer link to `TextLayout`. |
| `crates/gpui/src/text_system/font_fallbacks.rs` | `gpui` 0.2.2, `src/text_system/font_fallbacks.rs` | Unchanged apart from the common removals. |
| `crates/gpui/src/text_system/font_features.rs` | `gpui` 0.2.2, `src/text_system/font_features.rs` | Unchanged apart from the common removals. |
| `crates/gpui/src/util.rs` | `gpui` 0.2.2, `src/util.rs` | Only `FluentBuilder` is kept. |

`crates/gpui/src/elements/text.rs`, `view.rs` and `window.rs` are written for this engine.
They take their module and item names, their public signatures and some doc comments from the upstream files
of the same names. `crates/gpui/src/application.rs` is also ours, and takes `Application`'s name and the
signatures of `new` and `run` from upstream's `src/app.rs`.

The `Styled` helper methods and the `IntoElement` and `Render` derives come from upstream's `gpui-macros`
0.2.2, which is used as a dependency and not vendored, as are `gpui_refineable` 0.2.2 and
`gpui_collections` 0.2.2.
