#!/usr/bin/env bash
# batch.sh LIST: runs mut.sh for each tab-separated line ID FILE PERL_EXPR of LIST.
here=$(dirname "$0")
while IFS=$'\t' read -r id file expr; do
	[ -z "$id" ] && continue
	case $file in
		crates/layout/*) pre="-p gpui-native-layout" ;;
		crates/wire/*) pre="-p gpui-native-wire" ;;
		*) pre="" ;;
	esac
	if [ -n "$pre" ]; then
		bash "$here/mut.sh" "$id" "$file" "$expr" sh -c "cargo test -q $pre && cargo test -q --workspace --all-features" < /dev/null
	else
		bash "$here/mut.sh" "$id" "$file" "$expr" < /dev/null
	fi
done < "$1"
echo BATCH DONE
