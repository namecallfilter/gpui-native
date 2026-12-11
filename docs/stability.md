# Stability, versioning and upstream sync

## Where things stand

gpui-native is early work (see [README.md](../README.md)). Every crate in `crates/` is version `0.0.0` and unpublished.
The host AAR and the Gradle plugin `io.github.namecallfilter.gpui` aren't published to a Maven repository either, and
the repository has no release tags. **There is no semver promise yet**: any merge to `master` can change the public API,
behavior or the wire format.

The `v0.1: Docs, Stabilization & Release` milestone tracks the first release.

## Depending on it today

Treat a commit as the version. `gpui-native new` sets an app up this way: the app's `Cargo.toml` depends on
`crates/gpui-native` by path, and its Gradle settings `includeBuild` the same checkout's `android/` (for the host) and
`android/gradle-plugin`. Keep that checkout next to your app and move it to a known commit on purpose.

The library and the host must come from the same commit. The Rust side and the host each write and read a binary batch
format that carries a version: `gpui_native_wire::WIRE_VERSION` in Rust and `Wire.VERSION` in Kotlin. `GpuiView.load`
refuses a library built for another version: "build both from the same release of gpui-native". If you depend on the
crates by git and the host by a different checkout, the app fails at start whenever the two disagree.

| | Today |
| --- | --- |
| Android | `minSdk` 29 (the host's). Nightly CI runs the device tests on API 29 and API 37 emulators |
| ABIs | `arm64-v8a` and `x86_64` by default. `armeabi-v7a` builds but nothing tests it ([release.md](release.md#32-bit-armeabi-v7a)) |
| NDK | r28 or later, the first that links for 16 KB pages |
| Rust | stable, edition 2024 (nightly only for `rustfmt`) |

## Upgrading

1. Move your gpui-native checkout to the new commit.
2. Read what changed. `COMPAT.md` changes in the same PR as any behavior it describes, so
   `git diff <old>..<new> -- COMPAT.md` lists behavior changes and `git log --oneline <old>..<new>` lists the PRs. Commit
   titles are conventional commits, so `feat`, `fix` and `perf` entries are the ones that touch apps.
3. Run `cargo test` and the app's device tests. A mismatched host fails at load with the wire-version message above, not
   with a corrupt screen.

## What you can rely on now

- **COMPAT.md is current.** Any PR that changes GPUI-facing behavior updates it in the same PR.
- **Missing means a compile error.** The GPUI surface follows one upstream release (GPUI 0.2.2 today). Anything not
  implemented is absent from the API, a compile error rather than a silent no-op.
- **A mismatched host fails loudly.** `GpuiView.load` checks the wire version, as above.

Nothing in the repository yet decides how published versions will be numbered. Cargo's rules for `0.x` versions would
make a minor bump (`0.1` → `0.2`) the breaking one. Because of the wire-version check, the crates, the host AAR and the
Gradle plugin would have to be released together.

## Upstream GPUI sync

[UPSTREAM.md](../UPSTREAM.md) lists every adapted file with its upstream path and what changed. The GPUI part comes from
`gpui` 0.2.2 and `gpui_util` 0.2.2. `gpui-macros`, `gpui_refineable` and `gpui_collections` 0.2.2 are dependencies in
the workspace `Cargo.toml`, not vendored. Sync once per upstream release, not per commit (AGENTS.md):

1. List what changed upstream in the files that UPSTREAM.md tracks:

   ```sh
   bash scripts/upstream-diff.sh <from_ref> [to_ref]
   ```

   The script clones [zed-industries/gpui](https://github.com/zed-industries/gpui) without blobs into
   `${XDG_CACHE_HOME:-${TMPDIR:-/tmp}}/gpui-native-upstream-gpui`, or fetches it if it is already there. It prints the
   commits in the range that touch the upstream files named in UPSTREAM.md's GPUI table, then the commits that touch
   release notes, changelogs or docs.
2. Port what applies. Update UPSTREAM.md's rows and COMPAT.md in the same PR, and bump the `0.2.2` dependencies in the
   workspace `Cargo.toml` to the same release.

### Refs

The standalone upstream repository's only tag is `v0.3.0`. GPUI 0.2.2 predates that repository's releases: it is commit
`bec81195` ("chore: Bump gpui to 0.2.2 (#40856)"). The next sync is therefore:

```sh
bash scripts/upstream-diff.sh bec81195 v0.3.0
```

### What the script covers

Checked against UPSTREAM.md on 11 December 2026:

- It reads the `src/….rs` paths from the 44 rows of UPSTREAM.md's GPUI table: 47 distinct paths, covering every upstream
  file the table names. It looks for each under upstream's `crates/gpui/` and `crates/gpui_util/`. A few paths are this
  repository's own file names (`element_id.rs`, `focus.rs`, `deferred.rs`, `tab_order.rs`). They match nothing upstream
  and do no harm.
- For `bec81195..v0.3.0` it lists 474 commits that touch tracked files, plus 7 that touch release notes or docs.
- It misses three things, so check them by hand in the script's clone:
  - `crates/gpui/src/elements/list.rs` and `uniform_list.rs` are written for this engine, but they take their names and
    signatures from upstream's files of the same names. Those files aren't in the table, and 42 upstream commits touch
    them in `bec81195..v0.3.0`.
  - `shared_string.rs` moved upstream to `crates/gpui_shared_string/gpui_shared_string.rs` (commit `053fc009`). The
    script sees the move commit, then nothing after it: 10 more commits before `v0.3.0` and 2 since.
  - `arc_cow.rs`, from `gpui_util`, was at `crates/util/src/arc_cow.rs` at `bec81195`. The script misses its 1 commit
    there before the move into `crates/gpui_util`.

  ```sh
  cache="${XDG_CACHE_HOME:-${TMPDIR:-/tmp}}/gpui-native-upstream-gpui"
  git -C "$cache" log --oneline bec81195..v0.3.0 -- \
  	crates/gpui/src/elements/list.rs crates/gpui/src/elements/uniform_list.rs \
  	crates/gpui_shared_string crates/util/src/arc_cow.rs
  ```

When a sync moves UPSTREAM.md's rows to upstream's new paths, rows that cite a path outside `src/` (such as
`gpui_shared_string.rs`) drop out of the script's tracking. Check the script's output against the table after updating
the table.
