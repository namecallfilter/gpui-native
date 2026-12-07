"""failures.py LOG REPO REV [-v]: reads a Gradle log of one mutation's run, made with REPO's tests at REV, and prints its
verdict on the first line:

- NONE: no test failed of its own accord. Only the test runner's word that the instrumentation or the device went, or no
  test at all, so Gradle, adb or the device is at fault.
- SUSPECT: every test that failed did so by its own wait running out, and those failures are the last tests of the run
  with none passing between them, or more than half of its tests: the shape a wedged or slow device leaves.
- KILLED: otherwise.

The tests that failed of their own accord follow, one "Class > test" a line. -v prints each failure's kind and place.
Tests of one class run in JUnit 4's default order, by the hash of their names, and each device run here is one class.
"""

import os
import re
import subprocess
import sys

sys.stdout.reconfigure(encoding="utf-8")
log, repo, rev = sys.argv[1:4]
verbose = "-v" in sys.argv[4:]

FAILED = re.compile(r"^(\S+) > (\S+?)(\[.*\])? FAILED")
RUNNER = re.compile(r"Test failed to run to completion|Instrumentation run failed|ddmlib|DeviceException")
FRAME = re.compile(r"^\s*at \S+\((\w+\.kt):(\d+)\)")
TIMED_OUT = re.compile(r"test timed out after|never becomes requested state")


def git(*args):
    return subprocess.run(["git", "-C", repo, *args], capture_output=True, encoding="utf-8", check=True).stdout


def jhash(name):
    h = 0
    for unit in name.encode("utf-16-be").hex(" ", 2).split():
        h = (31 * h + int(unit, 16)) & 0xFFFFFFFF
    return h - (1 << 32) if h >= 1 << 31 else h


paths = {}
for path in git("ls-tree", "-r", "--name-only", rev, "--", "android/examples/src").split("\n"):
    if "/androidTest" in path and path.endswith(".kt"):
        paths.setdefault(os.path.basename(path), path)
texts = {}


def source(file):
    if file not in texts:
        texts[file] = git("show", f"{rev}:{paths[file]}") if file in paths else None
    return texts[file]


def source_line(file, line):
    text = source(file)
    lines = text.split("\n") if text else []
    return lines[line - 1] if 0 < line <= len(lines) else ""


def tests_of(cls):
    text = source(cls + ".kt")
    if text is None:
        return None
    names = re.findall(r"@Test\b[^\n]*\n(?:\s*@[^\n]*\n)*\s*fun\s+`?(\w+)", text)
    return sorted(names, key=lambda n: (jhash(n), n))


text = open(log, encoding="utf-8", errors="replace").read().replace("\r", "\n")
lines = [re.sub(r"\x1b\[[0-9;]*m", "", x).rstrip() for x in text.split("\n")]
started = [int(m.group(1)) for m in (re.search(r"Starting (\d+) tests on", x) for x in lines) if m]
failures = []
for i, line in enumerate(lines):
    m = FAILED.match(line)
    if not m:
        continue
    cls, test, on_device = m.group(1).rsplit(".", 1)[-1], m.group(2), m.group(3) is not None
    rest = [x for x in lines[i + 1:i + 8] if x.strip()]
    message = rest[0].strip() if rest else ""
    if RUNNER.search(message):
        continue
    frame = next((FRAME.match(x) for x in rest[1:3] if FRAME.match(x)), None)
    timeout = on_device and bool(
        TIMED_OUT.search(message)
        or message.startswith("java.lang.IllegalStateException")
        and frame
        and "deadline" in source_line(frame.group(1), int(frame.group(2)))
    )
    failures.append((cls, test, on_device, timeout, message))

verdict = "NONE" if not failures else "KILLED"
waits = bool(failures) and all(f[3] for f in failures)
notes = []
for cls in dict.fromkeys(f[0] for f in failures if f[2]) if waits or verbose else ():
    order = tests_of(cls)
    failed = [f[1] for f in failures if f[0] == cls]
    if order is None or not set(failed) <= set(order):
        notes.append(f"{cls}: its tests are not in the sources at {rev}")
        verdict = "SUSPECT" if waits else verdict
        continue
    if len(order) not in started:
        notes.append(f"{cls}: {len(order)} tests in the sources at {rev}, and the run started {started}")
    at = [order.index(t) + 1 for t in failed]
    notes.append(f"{cls}: failed at {at} of {len(order)}{'' if at == sorted(at) else ', not in the order of the log'}")
    if waits and (set(failed) == set(order[-len(failed):]) or 2 * len(failed) > len(order)):
        verdict = "SUSPECT"

print(verdict)
for name in sorted({f"{f[0]} > {f[1]}" for f in failures}):
    print(name)
if verbose:
    for cls, test, on_device, timeout, message in failures:
        print(f"  {'timeout' if timeout else 'other  '} {cls} > {test}: {message[:110]}")
    for n in notes:
        print("  " + n)
