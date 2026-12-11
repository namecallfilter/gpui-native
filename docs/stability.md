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

The library and the host must come from the same commit. They share a binary format, and `GpuiView.load` refuses a
library whose [wire version](#wire-version) differs from the host's. That version changes only at a release, so it
catches a library and a host from different releases, not from two commits of `master`. If you depend on the crates by
git and the host by a different checkout, the app can start and then misread what the library sends.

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
3. Run `cargo test` and the app's device tests. A host from another release fails at load with the
   [wire-version](#wire-version) message, not with a corrupt screen.

## What you can rely on now

- **COMPAT.md is current.** Any PR that changes GPUI-facing behavior updates it in the same PR.
- **Missing means a compile error.** The GPUI surface follows one upstream release (GPUI 0.2.2 today). Anything not
  implemented is absent from the API, a compile error rather than a silent no-op.
- **A host from another release fails loudly.** `GpuiView.load` checks the [wire version](#wire-version).

Nothing in the repository yet decides how published versions will be numbered. Cargo's rules for `0.x` versions would
make a minor bump (`0.1` → `0.2`) the breaking one. Because of the wire-version check, the crates, the host AAR and the
Gradle plugin would have to be released together.

## Wire version

The engine sends the host batches of ops in one binary format, which `crates/wire` defines; its crate docs give the
grammar. The format covers the op codes and their bodies, node kinds, prop ids and how each prop's value is encoded,
display-list commands, and the codes that the host sends back with its events, such as click sources, pointer phases
and accessibility actions. `gpui_native_wire::WIRE_VERSION` numbers it. The host's `Wire.VERSION` and every other code in
`Wire.kt` are generated from `crates/wire`, and a test there fails when the checked-in `Wire.kt` is out of date, so the
Rust side and the host of one commit always agree.

The first release's wire version is 19. Builds from before it say 1 to 18, so none of them loads with a release.

- **A host reads only its own version.** Nothing converts between versions, so upgrade the crates, the host AAR and the
  Gradle plugin together.
- **A mismatch fails at load, before the app starts.** `GpuiView.load` throws an `IllegalStateException`:
  "libapp.so speaks version 18 of the wire format and this host speaks version 19: build both from the same release of
  gpui-native". In Rust, `Batch::parse` refuses a batch of another version with
  `DecodeErrorKind::UnsupportedVersion`: "batch has wire version 18 and this library reads version 19".
- **It changes at a release, not in each PR.** A release raises it by one when the format, any of its codes or the
  natives of the host's `Bridge` changed since the previous release, and keeps it when none did. Between releases
  `master` keeps the last release's number while the format moves, so the number does not tell a `master` build from
  that release.
- **Ids are never reused.** A prop id, node kind or op code that is removed stays retired, as prop id 15 is, so an old
  number never takes a new meaning.

To raise it for a release, change `WIRE_VERSION` in `crates/wire/src/batch.rs`, regenerate `Wire.kt` with
`GPUI_NATIVE_BLESS=1 cargo test -p gpui-native-wire kotlin`, and update the version that `crates/wire/tests/golden.rs`
and the host's `WireVersionTest` pin.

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
