#!/usr/bin/env bash
# mut.sh ID FILE PERL_EXPR [TEST_CMD...]
# Applies one perl substitution to FILE (it must change the file), runs the tests, records the
# outcome in results.tsv and restores FILE. A run that takes over  5 minutes is a hang the tests
# caught; the test binaries it leaves running in $RT are stopped.
set -u
here=$(cd "$(dirname "$0")" && pwd)
cd "$RT" || exit 1
id=$1 file=$2 expr=$3
shift 3
if [ $# -eq 0 ]; then set -- cargo test -q --workspace --all-features; fi
perl -0pi -e "$expr" "$file"
if git diff --quiet -- "$file"; then
	printf '%s\tNOMATCH\t%s\n' "$id" "$file" | tee -a "$here/results.tsv"
	exit 1
fi
start=$(date +%s)
log="$here/logs/$id.log"
mkdir -p "$here/logs"
git diff -- "$file" > "$log"
timeout 300 "$@" >> "$log" 2>&1
code=$?
if [ $code -eq 124 ]; then
	target=$(cygpath -w "$RT/target")
	powershell -NoProfile -Command "Get-Process | Where-Object { \$_.Path -like '$target\\*' } | Stop-Process -Force"
fi
git checkout -q -- "$file"
secs=$(( $(date +%s) - start ))
if [ $code -eq 0 ]; then
	outcome=SURVIVED detail=""
elif [ $code -eq 124 ]; then
	outcome=KILLED detail="timed out"
elif grep -q 'could not compile' "$log"; then
	outcome=COMPILE detail=$(grep -m1 -E '^error' "$log")
else
	outcome=KILLED
	detail=$(grep -E '^---- .* stdout ----$' "$log" | sed 's/^---- //; s/ stdout ----$//' | head -3 | paste -sd ' ')
	[ -z "$detail" ] && detail=$(grep -m1 -E '^error' "$log")
fi
printf '%s\t%s\t%ss\t%s\n' "$id" "$outcome" "$secs" "$detail" | tee -a "$here/results.tsv"
