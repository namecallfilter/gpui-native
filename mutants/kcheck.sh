#!/usr/bin/env bash
# kmut.sh ID FILE PERL_EXPR GRADLE_ARGS...
# Applies one perl substitution to FILE (it must change the file), runs the device tests on the
# emulator that ANDROID_SERIAL names, records the outcome in kchecks.tsv and restores FILE.
set -u
: "${ANDROID_SERIAL:?set ANDROID_SERIAL to the emulator the mutants run on}" "${WT:?set WT to the clean tree the mutants are applied in}"
here=$(cd "$(dirname "$0")" && pwd)
cd "$WT" || exit 1
id=$1 file=$2 expr=$3
shift 3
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
	printf '%s\tNOMATCH\t%s\n' "$id" "$file" | tee -a "$here/kchecks.tsv"
	exit 1
fi
start=$(date +%s)
log="$here/checklogs/$id.log"
mkdir -p "$here/checklogs"
git diff -- "$file" > "$log"
(cd android && ./gradlew --console=plain -Pabis=x86_64 "$@" >> "$log" 2>&1)
git checkout -q -- "$file"
secs=$(( $(date +%s) - start ))
if grep -q 'BUILD SUCCESSFUL' "$log"; then
	outcome=SURVIVED detail=""
elif grep -qE '^e: |error\[E[0-9]+\]|^error:' "$log"; then
	outcome=COMPILE detail=$(grep -m1 -E '^e: |error\[E[0-9]+\]|^error:' "$log" | cut -c1-160)
else
	outcome=KILLED
	detail=$(grep -oE "[A-Za-z]+Test > [A-Za-z]+" "$log" | sort -u | head -3 | paste -sd " ")
fi
printf '%s\t%s\t%ss\t%s\tidle=%s load=%s\n' "$id" "$outcome" "$secs" "$detail" "$idle" "$load" | tee -a "$here/kchecks.tsv"
