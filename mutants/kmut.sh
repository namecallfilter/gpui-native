#!/usr/bin/env bash
# kmut.sh ID FILE PERL_EXPR GRADLE_ARGS...
# Applies one perl substitution to FILE (it must change the file), runs the device tests on the
# emulator that ANDROID_SERIAL names, records the outcome in kresults.tsv and restores FILE.
# With AGAIN set to the tests a first run failed (", " between them), this is that SUSPECT entry's one run again.
set -u
: "${ANDROID_SERIAL:?set ANDROID_SERIAL to the emulator the mutants run on}" "${WT:?set WT to the clean tree the mutants are applied in}"
here=$(cd "$(dirname "$0")" && pwd)
cd "$WT" || exit 1
id=$1 file=$2 expr=$3
shift 3
# A test process that crashes leaves the scales its test set, so each mutant starts from the ones the batch's results
# were taken with.
for setting in "animator_duration_scale ${ANIMATOR_SCALE:-1}" "transition_animation_scale 0" "window_animation_scale 0"; do
	# shellcheck disable=SC2086
	adb -s "$ANDROID_SERIAL" shell settings put global $setting
done
# The guest is quiet once its CPU is at least 90% idle over ten seconds. One that is not within five minutes is
# degraded, and the batch stops.
idle=0
for _ in $(seq 1 30); do
	idle=$(adb -s "$ANDROID_SERIAL" shell top -b -d 10 -n 2 | grep '%idle' | tail -1 | grep -oE '[0-9]+%idle' | tr -dc '0-9')
	[ "${idle:-0}" -ge 360 ] && break
done
load=$(adb -s "$ANDROID_SERIAL" shell cat /proc/loadavg | cut -d' ' -f1)
if [ "${idle:-0}" -lt 360 ]; then
	printf '%s\tNOTQUIET\t-\tidle=%s load=%s\n' "$id" "$idle" "$load"
	exit 2
fi
perl -0pi -e "$expr" "$file"
if git diff --quiet -- "$file"; then
	printf '%s\tNOMATCH\t%s\n' "$id" "$file" | tee -a "$here/kresults.tsv"
	exit 1
fi
start=$(date +%s)
log="$here/logs/$id${AGAIN+.again}.log"
mkdir -p "$here/logs"
git diff -- "$file" > "$log"
(cd android && ./gradlew --console=plain -Pabis=x86_64 "$@" >> "$log" 2>&1)
git checkout -q -- "$file"
secs=$(( $(date +%s) - start ))
if grep -q 'BUILD SUCCESSFUL' "$log"; then
	outcome=SURVIVED detail=""
elif grep -qE '^e: |error\[E[0-9]+\]|^error:' "$log"; then
	outcome=COMPILE detail=$(grep -m1 -E '^e: |error\[E[0-9]+\]|^error:' "$log" | cut -c1-160)
else
	result=$(uv run --no-project -q python -I "$here/failures.py" "$log" "$WT" HEAD)
	outcome=$(head -1 <<< "$result")
	failed=$(tail -n +2 <<< "$result")
	detail=$(head -3 <<< "$failed" | paste -sd " ")
	if [ "$outcome" = NONE ]; then
		# Gradle, adb or the device failed the run, not a test, so it stays out of the results and runs again.
		why=$(tr '\r' '\n' < "$log" | grep -m1 -A1 'What went wrong' | tail -1 | cut -c1-160)
		printf '%s\tBROKEN\t%ss\t%s\tidle=%s load=%s\n' "$id" "$secs" "$why" "$idle" "$load" | tee -a "$here/kbroken.tsv"
		exit 5
	fi
	if [ "$outcome" = SUSPECT ] && [ -z "${AGAIN+x}" ]; then
		printf '%s\tSUSPECT\t%ss\t%s\tidle=%s load=%s\n' "$id" "$secs" "$detail" "$idle" "$load"
		printf '%s\t%s\n' "$id" "$(sed 's/$/, /' <<< "$failed" | tr -d '\n' | sed 's/, $//')" >> "$here/kretry.tsv"
		exit 0
	fi
	if [ -n "${AGAIN+x}" ]; then
		again=KILLED
		while read -r test; do
			grep -qxF "$test" <<< "$failed" || again=$outcome
		done < <(sed 's/, /\n/g' <<< "$AGAIN")
		outcome=$again detail="again: $detail"
	fi
fi
printf '%s\t%s\t%ss\t%s\tidle=%s load=%s\n' "$id" "$outcome" "$secs" "$detail" "$idle" "$load" | tee -a "$here/kresults.tsv"
