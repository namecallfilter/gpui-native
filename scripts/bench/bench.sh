#!/usr/bin/env bash
# Release benchmarks of the examples against the same screens written in Jetpack Compose, on the one device that adb
# sees, or the one that ANDROID_SERIAL names. See BENCHMARKS.md.
#
#   bench.sh build [abi]     builds the release APKs for the device's ABI: arm64-v8a, or x86_64 for an emulator
#   bench.sh capture [dir]   installs and measures them, into dir, by default target/bench/<date and time>. Into a folder
#                            that an earlier capture stopped short in, it measures only the apps that one had not.
set -euo pipefail

# Git Bash would rewrite the device's paths as Windows ones, so the host's are given as Windows ones (`pwd -W`).
export MSYS_NO_PATHCONV=1
folder() { (cd "$1" && { pwd -W 2>/dev/null || pwd; }); }

root=$(folder "$(dirname "$0")/../..")

# The screens written both ways, and the examples that only the traces use.
both=(hello chat feed form)
traced=(counter fields focus transition values bars)

case ${1:-} in
build)
	tasks=(:compose:assembleRelease)
	for example in "${both[@]}" "${traced[@]}"; do tasks+=(":examples:assemble${example^}Release"); done
	cd "$root/android"
	exec ./gradlew --quiet "-Pabis=${2:-arm64-v8a}" "${tasks[@]}"
	;;
capture) ;;
*)
	echo "usage: $0 build [abi] | capture [dir]" >&2
	exit 2
	;;
esac

dir=${2:-$root/target/bench/$(date +%Y%m%d-%H%M%S)}
starts=${STARTS:-10}
flings=${FLINGS:-8}
mkdir -p "$dir"/{apks,startup,scroll,memory,traces,done}
dir=$(folder "$dir")
echo "capturing into $dir"

# Sets the APK, package and launcher activity of the screen $2 written with $1, gpui or compose.
app() {
	if [[ $1 == gpui ]]; then
		apk=$root/android/examples/build/outputs/apk/$2/release/examples-$2-release.apk
		package=io.github.namecallfilter.gpui.$2
		component=$package/io.github.namecallfilter.gpui.GpuiActivity
	else
		apk=$root/android/compose/build/outputs/apk/$2/release/compose-$2-release.apk
		package=io.github.namecallfilter.gpui.compose.$2
		component=$package/io.github.namecallfilter.gpui.compose.MainActivity
	fi
}

shell() { adb shell "$@" | tr -d '\r'; }

{
	for prop in ro.product.model ro.build.fingerprint ro.build.version.sdk ro.product.cpu.abi; do
		echo "$prop=$(shell getprop $prop)"
	done
	echo "animator_duration_scale=$(shell settings get global animator_duration_scale)"
} >"$dir/device.txt"
cat "$dir/device.txt"

stayon=$(shell settings get global stay_on_while_plugged_in)
trap 'shell "settings put global stay_on_while_plugged_in $stayon; rm -f /data/local/tmp/bench.xml"' EXIT
shell svc power stayon true
shell input keyevent KEYCODE_WAKEUP
shell wm dismiss-keyguard
read -r width height < <(shell wm size | tail -1 | sed 's/.*: //; s/x/ /')

install() {
	app "$@"
	cp "$apk" "$dir/apks/$1-$2.apk"
	adb install -r "$apk" >/dev/null
	# All of the app's code is compiled ahead of time, so that neither side is measured while the JIT warms up.
	shell cmd package compile -m speed -f "$package" >/dev/null
}

# Starts the app $starts times cold, after it is stopped, and as many times warm, with its process alive and its task
# cleared.
startup() {
	for _ in $(seq "$starts"); do
		shell am force-stop "$package"
		shell am start -W -n "$component" | grep -E '^(LaunchState|TotalTime):'
		sleep 1
		shell am start -W --activity-clear-task -n "$component" | grep -E '^(LaunchState|TotalTime):'
		sleep 1
	done >"$dir/startup/$1-$2.txt"
}

launch() {
	shell am force-stop "$package"
	shell am start -W -n "$component" >/dev/null
	sleep 2
}

# Flings the screen $2 times with the finger going $1, up or down, along its right side, where `form` has its fields.
fling() {
	local from=$((height * 3 / 4)) to=$((height / 4))
	if [[ $1 == down ]]; then read -r from to <<<"$to $from"; fi
	for _ in $(seq "$2"); do
		shell input swipe $((width * 3 / 4)) $from $((width * 3 / 4)) $to 100
		sleep 0.5
	done
}

# Flings the app's screen each way, as frames are counted, and then reads its memory. A list that starts at its end
# does not move for the first flings.
scroll() {
	launch
	shell dumpsys gfxinfo "$package" reset >/dev/null
	fling up "$flings"
	fling down "$flings"
	fling up "$flings"
	sleep 2
	shell dumpsys gfxinfo "$package" >"$dir/scroll/$1-$2.txt"
	{
		shell dumpsys meminfo "$package"
		shell cat "/proc/$(shell pidof "$package")/status" | grep -E '^Vm(HWM|RSS):'
		shell dumpsys activity "$package" | sed -n '/View Hierarchy:/,/Looper/p'
	} >"$dir/memory/$1-$2.txt"
}

# The middle of the first element on screen whose line in uiautomator's dump matches the pattern $1, as "x y".
middle() {
	shell uiautomator dump /data/local/tmp/bench.xml >/dev/null
	adb exec-out cat /data/local/tmp/bench.xml | tr '>' '\n' | grep -m1 -E "$1" |
		sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/' |
		awk '{ print int(($1 + $3) / 2), int(($2 + $4) / 2) }'
}

# Taps the point "$1" $2 times, $3 seconds apart.
taps() {
	for _ in $(seq "$2"); do
		shell input tap $1
		sleep "$3"
	done
}

# Records a system trace named $1 while the rest of the arguments run, and for a second on each side of them.
trace() {
	local name=$1
	shift
	config | adb shell perfetto --txt -c - -o "/data/misc/perfetto-traces/$name.pftrace" >>"$dir/traces/perfetto.log" 2>&1 &
	local tracing=$!
	sleep 1
	"$@"
	sleep 1
	shell pkill -INT -x -u shell perfetto
	wait $tracing
	adb pull "/data/misc/perfetto-traces/$name.pftrace" "$dir/traces/" >/dev/null
	shell rm "/data/misc/perfetto-traces/$name.pftrace"
}

# The trace's config: the scheduler, the apps' and the framework's sections, and the compositor's frame timeline. Its
# duration only ends a trace that a capture which stopped short left running.
config() {
	cat <<EOF
buffers { size_kb: 65536 fill_policy: RING_BUFFER }
data_sources { config { name: "linux.ftrace" ftrace_config {
	ftrace_events: "sched/sched_switch"
	ftrace_events: "sched/sched_waking"
	atrace_categories: "gfx"
	atrace_categories: "view"
	atrace_categories: "input"
	atrace_categories: "am"
	atrace_categories: "dalvik"
	atrace_apps: "*"
} } }
data_sources { config { name: "linux.process_stats" } }
data_sources { config { name: "android.surfaceflinger.frametimeline" } }
duration_ms: 60000
EOF
}

# Starts the app $starts times cold.
cold() {
	for _ in $(seq "$starts"); do
		shell am start -W -n "$component" >/dev/null
		sleep 1
		shell am force-stop "$package"
	done
}

fling_both() { fling up 4; fling down 4; fling up 4; }

# Runs the rest of the arguments unless a capture into this folder ran them to their end.
once() {
	local name=$1
	shift
	[[ -e $dir/done/$name ]] && return
	echo "$name"
	"$@"
	touch "$dir/done/$name"
}

# Measures the screen $2 written with $1.
compare() {
	install "$1" "$2"
	startup "$1" "$2"
	if [[ $2 != hello ]]; then scroll "$1" "$2"; fi
	shell am force-stop "$package"
	if [[ $2 == hello || $2 == chat ]]; then trace "start-$1-$2" cold; fi
	if [[ $2 == chat || $2 == feed ]]; then
		launch
		trace "scroll-$1-$2" fling_both
	fi
	shell am force-stop "$package"
}

# Traces the example $1.
example() {
	install gpui "$1"
	launch
	"$1"
	shell am force-stop "$package"
}

counter() { trace tap-gpui-counter taps "$(middle 'text="Add one"')" 10 0.5; }

fields() {
	local code other
	code=$(middle 'class="android.widget.EditText"')
	other=$(middle 'text="Other"')
	slide_keyboard() {
		for _ in 1 2 3 4; do
			taps "$code" 1 1.2
			shell input keyevent KEYCODE_BACK
			sleep 1.2
		done
	}
	trace keyboard-gpui-fields slide_keyboard
	# With the keyboard up already, a tap on an input only moves the focus from the other.
	taps "$code" 1 1
	move_focus() {
		for _ in 1 2 3 4 5; do
			taps "$other" 1 0.8
			taps "$code" 1 0.8
		done
	}
	trace tap-gpui-fields move_focus
}

focus() {
	tab() {
		for _ in $(seq 12); do
			shell input keyevent KEYCODE_TAB
			sleep 0.4
		done
	}
	trace focus-gpui-focus tab
}

transition() { trace move-gpui-transition taps "$(middle 'text="Move"')" 3 2.5; }

values() {
	local slide close
	slide=$(middle 'text="Slide in"')
	close=$(middle 'text="Close"')
	slide_and_close() {
		for _ in 1 2 3; do
			taps "$slide" 1 2.5
			taps "$close" 1 1
		done
	}
	trace slide-gpui-values slide_and_close
}

# The page scrolls under a fling within it, and "Top" jumps it back, which has a bound length laid out again.
bars() {
	local from to top
	from=$(middle 'text="Line 5"')
	to=$(middle 'text="Line 3"')
	top=$(middle 'text="Top"')
	scroll_page() {
		for _ in 1 2 3 4 5; do
			shell input swipe $from $to 100
			sleep 1
			taps "$top" 1 1
		done
	}
	trace scroll-gpui-bars scroll_page
}

# A screen's two apps follow each other, so that the device is about as warm for one as for the other.
for screen in "${both[@]}"; do
	for kind in gpui compose; do once "$kind-$screen" compare $kind "$screen"; done
done
for screen in "${traced[@]}"; do once "gpui-$screen" example "$screen"; done
