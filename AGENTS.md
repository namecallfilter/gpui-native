# AGENTS.md

## Repo Layout

- `crates/gpui-native` — `gpui-native`, the crate apps depend on as `gpui`: re-exports the engine, with `components`, `material-symbols` and `test-support` features
- `crates/gpui` — `gpui-native-core`: core Rust UI engine, reconciler, and JNI bridge
- `crates/layout` — Taffy layout wrapper
- `crates/wire` — Rust <-> Android wire protocol
- `crates/components` — Material 3 UI components
- `crates/cli` — `gpui-native new`, which makes an app outside this repo from `crates/cli/template`
- `android/host` — Kotlin Android view host and runtime
- `android/fixtures` & `fixtures/*` — test apps (Cargo packages `fixture_<name>`) and their instrumented Android tests
- `benchmarks/` — the Jetpack Macrobenchmark suite against Compose: the same screens as a gpui-native app (Cargo package `bench_gpui`) and a Compose app, the benchmarks, the baseline-profile generator, `footprint.py` and `analyze.py`; `benchmarks/README.md` has how to run it
- `BENCHMARKS.md` — earlier release benchmark results against Compose
- `COMPAT.md` — GPUI compatibility surface (update in the same PR that changes behavior)
- `SPEC.md` — local design spec (gitignored)
- `REVIEW.md` — code review policy (always read from `master`)

## Local Verification Commands

Run the same checks as CI before marking a PR ready:

```bash
# Rust checks (matches .github/scripts/rust-checks.sh)
bash .github/scripts/rust-checks.sh
# Equivalent individual commands:
# cargo +nightly fmt --all -- --check
# cargo clippy --workspace --all-targets --all-features -- -D warnings
# cargo clippy --workspace -- -D warnings
# cargo clippy --workspace --target aarch64-linux-android -- -D warnings -A clippy::missing_const_for_thread_local
# RUSTDOCFLAGS="-D warnings" cargo doc --no-deps --workspace
# cargo test --workspace --all-features

# Android host checks (matches .github/scripts/host-checks.sh)
bash .github/scripts/host-checks.sh
# Equivalent individual commands (from android/):
# ./gradlew :host:testDebugUnitTest :gradle-plugin:test
# ./gradlew :host:lintDebug :fixtures:lintDebug :fixtures:compileDebugAndroidTestKotlin --continue --quiet

# Local emulator tests (when touching android/host, JNI, or UI behavior)
cd android && ./gradlew :fixtures:connectedAndroidTest -Pabis=x86_64
```

## Review Pushback & Scope Control

- **Author pushback rule:** Evaluate every review finding skeptically. Reject contrived edge cases, style nits, or out-of-scope requests with a 1-line `Left as is: <reason>` note instead of blindly editing code.
- **Diff-bloat circuit breaker:** If addressing review comments would grow the PR diff by **>30%** or add **>200 LOC** of non-spec defensive code/tests, stop and reject the finding or escalate to the user.
- **Mutation testing scope:** Keep mutation testing strictly scoped to core engine invariants (reconciler, layout, wire protocol, Android lifecycle). Do not run exhaustive mutant-kill passes on Material UI component wrappers (`crates/components`).

## Branching, Stacking & Merging

- Default to small (~100–400 LOC), independent PRs off `master` in parallel worktrees.
- Never use branch prefixes (e.g., use `fix-focus-leak`, not `fix/focus-leak`). Use conventional commits and never add AI attribution (`Generated with ...`, `Co-Authored-By`, etc.).
- Fill out every section of `.github/pull_request_template.md` in the PR body (`gh pr create --body` does not apply it); `lint-pr` fails a PR missing a section or a checked Risk Tier box.
- Only stack PRs (max 2–3 deep) when PR #2 strictly depends on PR #1. Add `Depends-On: #<pr>` to the dependent PR body so the merge queue enforces bottom-up merge order.
- Merging uses the in-repo merge queue (`.github/workflows/merge-queue.yml` + `.github/scripts/merge_queue.py`) triggered by GitHub native Auto-Merge: once review has converged, click **Enable auto-merge** or run `gh pr merge <pr> --auto --merge` to enter the queue; disable auto-merge (`gh pr merge <pr> --disable-auto`) to dequeue. The queue waits for PR CI without polling, fast-paths PRs already up to date with `master`, batches up to 5 PRs with parallel `rust`/`host` checks and automatic bisection on failure, retargets stacked PRs before branch deletion, and closes linked issues.

## CI Emulator Discipline

- Rely on local emulator runs and the nightly API 29 / API 37 scheduled CI run instead of manually dispatching 30-minute Android CI runs (`gh workflow run ci.yml -f android=true`) on routine PRs.

## Thread & Emulator Hygiene

- Retire worker threads every 1 milestone or ~5–8 PRs to avoid context rot.
- Store durable state in GitHub issues, `SPEC.md`, and `COMPAT.md` — not in thread history.
- Coordinate shared local emulators with a disk lockfile rather than inter-agent chat pings.

## Issues & Upstream GPUI Sync

- **Filing issues:** Always use `bash .github/scripts/new-issue.sh` (never raw `gh issue create`). Every issue must have a conventional title, a `type:*` label, at least one `area:*` label (except `type:docs`), a milestone or `--backlog`, and `## Problem`/`## Scope` + `## Acceptance Criteria`.
- **Tracking status:** Use GitHub Projects v2 workflows (linking PRs with `Closes #<n>`) rather than status labels.
- **Syncing upstream GPUI:** Sync per upstream release (not per commit) using `bash scripts/upstream-diff.sh <from_ref> [to_ref]`, updating `UPSTREAM.md` and `COMPAT.md` alongside any ported APIs.
