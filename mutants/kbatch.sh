#!/usr/bin/env bash
# kbatch.sh LIST: runs kmut.sh for each tab-separated line ID FILE PERL_EXPR TASKS of LIST.
here=$(dirname "$0")
while IFS=$'\t' read -r id file expr tasks; do
	[ -z "$id" ] && continue
	# shellcheck disable=SC2086
	bash "$here/kmut.sh" "$id" "$file" "$expr" $tasks < /dev/null
done < "$1"
echo KBATCH DONE
