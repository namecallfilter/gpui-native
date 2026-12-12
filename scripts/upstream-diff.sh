#!/usr/bin/env bash
set -euo pipefail

# Prints upstream zed-industries/gpui commits that touch the files that crates/gpui-native-core adapts. Each adapted
# file names its upstream files in its header comment, such as "Adapted from gpui 0.2.2, `src/app.rs`".
# Usage: bash scripts/upstream-diff.sh [from_ref] [to_ref]
# from_ref defaults to bec81195, GPUI 0.2.2, which upstream did not tag; its first tag is v0.3.0. Sync once per upstream
# release: port what applies, update the header comments, and bump the 0.2.2 dependencies in the workspace Cargo.toml.

from_ref="${1:-bec81195}"
to_ref="${2:-origin/main}"

repo_root=$(git rev-parse --show-toplevel)
cache_dir="${XDG_CACHE_HOME:-${TMPDIR:-/tmp}}/gpui-native-upstream-gpui"

if [[ ! -d "$cache_dir/.git" ]]; then
	git clone --filter=blob:none --no-checkout https://github.com/zed-industries/gpui.git "$cache_dir"
else
	git -C "$cache_dir" fetch --tags origin
fi

mapfile -t raw_paths < <(
	git -C "$repo_root" grep -l -E '(gpui|gpui_util) [0-9]+\.[0-9]+\.[0-9]+' -- crates/gpui-native-core/src |
		while read -r file; do
			awk '/^\/\/($|[^!\/])/ { print; next } { exit }' "$repo_root/$file"
		done |
		grep -oE '`src/[a-zA-Z0-9_./-]+\.rs`' | tr -d '`' | sort -u
)

paths=()
for p in "${raw_paths[@]}"; do
	paths+=("crates/gpui/$p" "crates/gpui_util/$p")
done
# Upstream moved two of them after 0.2.2: shared_string.rs to crates/gpui_shared_string (053fc009), and arc_cow.rs from
# crates/util/src to crates/gpui_util.
paths+=("crates/gpui_shared_string" "crates/util/src/arc_cow.rs")

echo "=== Upstream GPUI commits ($from_ref..$to_ref) touching adapted files (${#raw_paths[@]} tracked paths) ==="
git -C "$cache_dir" log --oneline "$from_ref..$to_ref" -- "${paths[@]}"

echo ""
echo "=== Upstream release notes changes ($from_ref..$to_ref) ==="
git -C "$cache_dir" log --oneline "$from_ref..$to_ref" -- "release_notes*" "CHANGELOG*" "docs/*" || true
