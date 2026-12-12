"""Builds both apps' release APKs for one ABI and prints, as Markdown, what each takes: the APK, its dex and its native
libraries, and, on the connected device unless `--sizes-only`, the app's memory and views after it flings its feed.
See README.md.

    uv run --no-project python benchmarks/footprint.py [--abi x86_64] [--sizes-only]
"""

import argparse
import os
import re
import subprocess
import time
import zipfile
from pathlib import Path

BENCHMARKS = Path(__file__).resolve().parent
APPS = {
    "gpui": ("io.github.namecallfilter.gpui.bench.gpui",
             BENCHMARKS / "gpui/app/build/outputs/apk/release/gpui-release.apk"),
    "Compose": ("io.github.namecallfilter.gpui.bench.compose",
                BENCHMARKS / "compose/build/outputs/apk/release/compose-release.apk"),
}
MB = 2**20
FLINGS = 4


def build(abi):
    gradlew = BENCHMARKS.parent / "android" / ("gradlew.bat" if os.name == "nt" else "gradlew")
    subprocess.run([gradlew, "-p", BENCHMARKS, "--quiet", f"-Pabis={abi}", ":gpui:assembleRelease",
                    ":compose:assembleRelease"], check=True)


def sizes(apk):
    """The APK, and its dex and native libraries uncompressed, in MB."""
    with zipfile.ZipFile(apk) as entries:
        files = entries.infolist()
    dex = sum(entry.file_size for entry in files if entry.filename.endswith(".dex"))
    native = sum(entry.file_size for entry in files if entry.filename.startswith("lib/"))
    return [f"{apk.stat().st_size / MB:.2f}", f"{dex / MB:.2f}", f"{native / MB:.2f}"]


def adb(*args):
    return subprocess.run(["adb", *args], check=True, capture_output=True, text=True).stdout


def memory(package, apk):
    """Installs the app, opens its feed, flings it down and back up, and reads the process's PSS, the graphics buffers
    in it, its RSS and peak RSS (which leave those buffers out), all in MB, and how many views its window has."""
    adb("install", "-r", apk)
    adb("shell", "am", "force-stop", package)
    adb("shell", "am", "start", "-W", "-a", "android.intent.action.VIEW", "-d", "bench://news", package)
    time.sleep(2)
    width, height = map(int, re.search(r"(\d+)x(\d+)", adb("shell", "wm", "size")).groups())
    x, low, high = str(width // 2), str(height * 3 // 4), str(height // 4)
    for start, end in [(low, high)] * FLINGS + [(high, low)] * FLINGS:
        adb("shell", "input", "swipe", x, start, x, end, "100")
        time.sleep(1.5)
    time.sleep(2)
    pid = adb("shell", "pidof", package).strip()
    text = adb("shell", "dumpsys", "meminfo", package) + adb("shell", "cat", f"/proc/{pid}/status")

    def megabytes(label):
        return f"{int(re.search(label + r'\s+(\d+)', text).group(1)) / 1024:.1f}"

    hierarchy = adb("shell", "dumpsys", "activity", package).partition("View Hierarchy:")[2].partition("Looper")[0]
    views = len(re.findall(r"^\s+\S+\{[0-9a-f]+ ", hierarchy, re.MULTILINE))
    return [megabytes("TOTAL PSS:"), megabytes("Graphics:"), megabytes("VmRSS:"), megabytes("VmHWM:"), str(views)]


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("--abi", default="arm64-v8a",
                        help="the one ABI to build for: arm64-v8a, or x86_64 for an emulator")
    parser.add_argument("--sizes-only", action="store_true", help="build and measure the APKs, without a device")
    args = parser.parse_args()
    if not args.sizes_only:
        device = adb("shell", "getprop", "ro.product.cpu.abi").strip()
        if device != args.abi:
            parser.error(f"the device's ABI is {device}; pass --abi {device}")
    build(args.abi)
    header = ["App", "APK MB", "Dex MB", f"Native ({args.abi}) MB"]
    if not args.sizes_only:
        header += ["PSS MB", "Graphics in PSS MB", "RSS MB", "Peak RSS MB", "Views"]
    rows = []
    for name, (package, apk) in APPS.items():
        rows.append([name, *sizes(apk), *([] if args.sizes_only else memory(package, apk))])
    print("| " + " | ".join(header) + " |")
    print("|" + " --- |" * len(header))
    for row in rows:
        print("| " + " | ".join(row) + " |")


main()
