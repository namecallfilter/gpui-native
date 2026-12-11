#!/usr/bin/env bash
set -euo pipefail

# Prints upstream zed-industries/gpui commits that touch files adapted in UPSTREAM.md.
# Usage: bash scripts/upstream-diff.sh <from_ref> [to_ref]
# Example: bash scripts/upstream-diff.sh bec81195 v0.3.0
# Upstream has no tag for GPUI 0.2.2, which is bec81195; its first tag is v0.3.0.

from_ref="${1:-}"
to_ref="${2:-origin/main}"

if [[ -z "$from_ref" ]]; then
	echo "Usage: bash scripts/upstream-diff.sh <from_ref> [to_ref]" >&2
	echo "Example: bash scripts/upstream-diff.sh bec81195 v0.3.0" >&2
	exit 2
fi

repo_root=$(git rev-parse --show-toplevel)
upstream_md="$repo_root/UPSTREAM.md"
cache_dir="${XDG_CACHE_HOME:-${TMPDIR:-/tmp}}/gpui-native-upstream-gpui"

if [[ ! -d "$cache_dir/.git" ]]; then
	git clone --filter=blob:none --no-checkout https://github.com/zed-industries/gpui.git "$cache_dir"
else
	git -C "$cache_dir" fetch --tags origin
fi

# Extract upstream src/... paths from the GPUI section of UPSTREAM.md
mapfile -t raw_paths < <(
	awk '/^## Compose Material 3/{exit} /^\| `crates\/gpui\//{print}' "$upstream_md" |
		grep -oE 'src/[a-zA-Z0-9_./-]+\.rs' | sort -u
)

paths=()
for p in "${raw_paths[@]}"; do
	paths+=("crates/gpui/$p" "crates/gpui_util/$p")
done

echo "=== Upstream GPUI commits ($from_ref..$to_ref) touching adapted files (${#raw_paths[@]} tracked paths) ==="
git -C "$cache_dir" log --oneline "$from_ref..$to_ref" -- "${paths[@]}"

echo ""
echo "=== Upstream release notes changes ($from_ref..$to_ref) ==="
git -C "$cache_dir" log --oneline "$from_ref..$to_ref" -- "release_notes*" "CHANGELOG*" "docs/*" || true
