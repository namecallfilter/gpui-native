#!/usr/bin/env bash
# rkbatch.sh LIST: as kbatch.sh, but skips the IDs kresults.tsv already has, so a stopped run picks up where it was.
# It starts no entry after 100 minutes, so that it ends between entries before a 2-hour limit cuts one in half.
# The SUSPECT entries in kretry.tsv run once more after every other entry, each with the tests it first failed.
here=$(dirname "$0")
: "${ANDROID_SERIAL:?set ANDROID_SERIAL to the emulator the mutants run on}" "${WT:?set WT to the clean tree the mutants are applied in}"
touch "$here/kresults.tsv" "$here/kretry.tsv"
until=$(( $(date +%s) + 100 * 60 ))
if ! git -C "$WT" diff --quiet || ! git -C "$WT" diff --cached --quiet; then
	echo "KBATCH STOPPED: $WT has a change, which may be a mutation left applied"
	exit 4
fi
# A cold boot can bring the window and transition scales back to 1, so each start sets the scales that the results so
# far were taken with.
for setting in "animator_duration_scale ${ANIMATOR_SCALE:-1}" "transition_animation_scale 0" "window_animation_scale 0"; do
	# shellcheck disable=SC2086
	adb -s "$ANDROID_SERIAL" shell settings put global $setting
done
# run ID: runs that entry of LIST, and ends the batch where the entry says it must.
run() {
	if [ "$(date +%s)" -ge "$until" ]; then
		echo "KBATCH PAUSED: 100 minutes are up, before $1"
		exit 3
	fi
	IFS=$'\t' read -r _ file expr tasks < <(awk -F'\t' -v id="$1" '$1 == id' "$LIST")
	# shellcheck disable=SC2086
	bash "$here/kmut.sh" "$1" "$file" "$expr" $tasks < /dev/null
	case $? in
	2) echo "KBATCH STOPPED: the guest was never quiet"; exit 2 ;;
	5) echo "KBATCH STOPPED: no test of $1 failed of its own accord, so Gradle, adb or the device may be at fault"; exit 5 ;;
	esac
}
LIST=$1
while IFS=$'\t' read -r id _; do
	[ -z "$id" ] && continue
	cut -f1 "$here/kresults.tsv" "$here/kretry.tsv" | grep -qxF "$id" && continue
	run "$id"
done < "$LIST"
while IFS=$'\t' read -r id tests; do
	cut -f1 "$here/kresults.tsv" | grep -qxF "$id" && continue
	AGAIN=$tests run "$id"
done < "$here/kretry.tsv"
echo KBATCH DONE
