"""Reads what `bench.sh capture` wrote into a folder and prints its numbers as Markdown, which it also writes to
`report.md` in the folder. See BENCHMARKS.md.

    uv run --no-project --with perfetto python scripts/bench/analyze.py <folder>
"""

import re
import statistics
import sys
import zipfile
from pathlib import Path

from perfetto.trace_processor import TraceProcessor

MS = 1e6


def table(header, rows):
    lines = ["| " + " | ".join(header) + " |", "|" + " --- |" * len(header)]
    lines += ["| " + " | ".join(str(cell) for cell in row) + " |" for row in rows]
    return "\n".join(lines)


def spread(values):
    """The median of `values`, and their least and greatest."""
    if not values:
        return "-"
    return f"{statistics.median(values):.0f} ({min(values)}–{max(values)})"


def percentile(values, fraction):
    ordered = sorted(values)
    return ordered[min(len(ordered) - 1, int(fraction * len(ordered)))]


def startup(folder):
    rows = []
    for file in sorted((folder / "startup").glob("*.txt")):
        times = {}
        for state, time in re.findall(r"LaunchState: (\w+)\s+TotalTime: (\d+)", file.read_text()):
            times.setdefault(state, []).append(int(time))
        rows.append([file.stem, spread(times.get("COLD", [])), spread(times.get("WARM", [])),
                     ", ".join(f"{state} {len(t)}" for state, t in sorted(times.items()))])
    return table(["App", "Cold ms", "Warm ms", "Starts"], rows)


def scroll(folder):
    rows = []
    for file in sorted((folder / "scroll").glob("*.txt")):
        text = file.read_text()

        def number(label):
            found = re.search(label + r":\s*([\d.]+)", text)
            return found.group(1) if found else "-"

        janky = re.search(r"Janky frames: \d+ \(([\d.]+)%\)", text)
        rows.append([file.stem, number("Total frames rendered"), janky.group(1) if janky else "-",
                     number("50th percentile"), number("90th percentile"), number("95th percentile"),
                     number("99th percentile")])
    return table(["App", "Frames", "Janky %", "p50 ms", "p90 ms", "p95 ms", "p99 ms"], rows)


def memory(folder):
    rows = []
    for file in sorted((folder / "memory").glob("*.txt")):
        text = file.read_text()

        def megabytes(pattern):
            found = re.search(pattern + r"\s+(\d+)", text)
            return f"{int(found.group(1)) / 1024:.1f}" if found else "-"

        views = len(re.findall(r"^\s+\S+\{[0-9a-f]+ ", text, re.MULTILINE))
        rows.append([file.stem, megabytes(r"TOTAL PSS:"), megabytes(r"Graphics:"), megabytes(r"VmRSS:"),
                     megabytes(r"VmHWM:"), views])
    return table(["App", "PSS MB", "Graphics in PSS MB", "RSS MB", "Peak RSS MB", "Views"], rows)


def sizes(folder):
    """Each APK, its dex, and its native libraries for the device's ABI, each as large as it is uncompressed."""
    abi = re.search(r"ro.product.cpu.abi=(\S+)", (folder / "device.txt").read_text()).group(1)
    rows = []
    for apk in sorted((folder / "apks").glob("*.apk")):
        with zipfile.ZipFile(apk) as entries:
            libraries = [entry for entry in entries.infolist() if entry.filename.startswith(f"lib/{abi}/")]
            dex = sum(entry.file_size for entry in entries.infolist() if entry.filename.endswith(".dex"))
        native = ", ".join(f"{Path(entry.filename).name} {entry.file_size / 2**20:.2f}" for entry in libraries)
        rows.append([apk.stem, f"{apk.stat().st_size / 2**20:.2f}", f"{dex / 2**20:.2f}", native or "-"])
    return table(["App", "APK MB", "Dex MB", "Native libraries MB"], rows)


def package(trace):
    """The package of the app that a trace named `<what>-<gpui or compose>-<screen>` is of."""
    _, kind, screen = trace.stem.split("-")
    return f"io.github.namecallfilter.gpui.{screen}" if kind == "gpui" else f"io.github.namecallfilter.gpui.compose.{screen}"


def process(app):
    """SQL true of the process `p` that is the app. A process that the trace saw start keeps zygote's name, and its
    main thread has the last 15 characters of the package, which is as much of a thread's name as Linux keeps."""
    return f"""(p.name = '{app}' or exists (select 1 from thread m where m.upid = p.upid and m.tid = p.pid
        and m.name = '{app[-15:]}'))"""


def rows(processor, sql):
    return list(processor.query(sql))


def slices(app, where):
    """The app's slices that `where` picks, with `main` true of those on its main thread."""
    return f"""
        select s.id, s.ts, s.dur, s.name, s.depth, s.track_id, p.upid, t.tid = p.pid as main
        from slice s join thread_track tt on s.track_id = tt.id join thread t using (utid) join process p using (upid)
        where {process(app)} and ({where})"""


def sections(processor, app):
    named = """s.name like 'gpui:%' or s.name in ('traversal', 'measure', 'layout', 'draw', 'Record View#draw()')
        or s.name like 'Choreographer#doFrame%' or s.name like 'DrawFrame%'"""
    found = rows(processor, f"""
        select case when name like 'Choreographer#doFrame%' then 'Choreographer#doFrame'
            when name like 'DrawFrame%' then 'DrawFrame' else name end as section,
            count(*) as n, avg(dur) as mean, max(dur) as longest
        from ({slices(app, named)}) group by section order by section""")
    return table(["Section", "Count", "Mean ms", "Max ms"],
                 [[row.section, row.n, f"{row.mean / MS:.2f}", f"{row.longest / MS:.2f}"] for row in found])


def started(processor, app):
    """For each start, from the app's `bindApplication` to the end of its first frame's draw, and of the first draw after
    its first batch, which for gpui can be later: that frame is the first with the app's views."""
    draws = rows(processor, slices(app, "s.name like 'DrawFrame%'") + " order by s.ts")
    applies = rows(processor, slices(app, "s.name = 'gpui:apply'") + " order by s.ts")
    first, shown = [], []
    for bound in rows(processor, slices(app, "s.name = 'bindApplication'")):
        drawn = [draw for draw in draws if draw.upid == bound.upid]
        applied = next((apply for apply in applies if apply.upid == bound.upid), None)
        if drawn:
            first.append(round((drawn[0].ts + drawn[0].dur - bound.ts) / MS))
        with_batch = applied and next((draw for draw in drawn if draw.ts > applied.ts + applied.dur), None)
        if with_batch:
            shown.append(round((with_batch.ts + with_batch.dur - bound.ts) / MS))
    line = f"After `bindApplication`, over {len(first)} starts: first frame drawn {spread(first)} ms"
    return line + (f", first with the app's batch {spread(shown)} ms ({len(shown)} starts)." if shown else ".")


def frames(processor, app):
    found = rows(processor, f"""
        select f.dur, f.jank_type from actual_frame_timeline_slice f join process p using (upid)
        where {process(app)} and f.layer_name like '%{app}/%'""")
    if not found:
        return "No frames in the frame timeline."
    durations = [row.dur / MS for row in found]
    late = sum("App Deadline Missed" in row.jank_type for row in found)
    return (f"{len(found)} frames, {late} past the app's deadline; p50 {percentile(durations, 0.5):.1f} ms, "
            f"p90 {percentile(durations, 0.9):.1f} ms, p99 {percentile(durations, 0.99):.1f} ms")


def layouts(processor, app):
    """How many frames laid the app's tree out how many times, not counting the rows of lists."""
    found = rows(processor, f"""
        select f.id, count(l.id) as n, coalesce(sum(l.dur), 0) as took
        from ({slices(app, "s.name like 'Choreographer#doFrame%' and s.depth = 0")}) f
        left join slice l on l.track_id = f.track_id and l.ts >= f.ts and l.ts < f.ts + f.dur
            and l.name in ('gpui:layout', 'gpui:layout again')
        where f.main group by f.id""")
    counts = {}
    for row in found:
        counts.setdefault(row.n, []).append(row.took / MS)
    return table(["Layouts in a frame", "Frames", "Their layouts' longest total ms"],
                 [[n, len(took), f"{max(took):.2f}"] for n, took in sorted(counts.items())])


def inputs(processor, app):
    """For each input the main thread took that the app rendered for before the next input, the frames until the main
    thread applied what it rendered. A tap's down is followed at once by its up, so this is mostly of the ups."""
    taken = rows(processor, slices(app, "s.name like 'deliverInputEvent%'") + " and t.tid = p.pid order by s.ts")
    if not taken:
        return "No inputs."
    renders = sorted(row.ts for row in rows(processor, slices(app, "s.name = 'gpui:render'")))
    applies = rows(processor, slices(app, "s.name = 'gpui:apply'") + " order by s.ts")
    starts = [row.ts for row in rows(processor, slices(app, "s.name like 'Choreographer#doFrame%' and s.depth = 0"))
              if row.main]
    counts = []
    for event, following in zip(taken, [*taken[1:], None]):
        render = next((ts for ts in renders if ts > event.ts), None)
        if render and following and render > following.ts:
            continue
        applied = render and next((row for row in applies if row.ts > render), None)
        if applied:
            counts.append(sum(event.ts < start <= applied.ts for start in starts))
    if not counts:
        return "No input changed the app."
    histogram = {count: counts.count(count) for count in sorted(set(counts))}
    return "Frames from an input to the frame that applies what it changed: " + ", ".join(
        f"{count} frames ×{times}" for count, times in histogram.items())


def traces(folder):
    parts = []
    for trace in sorted((folder / "traces").glob("*.pftrace")):
        app = package(trace)
        processor = TraceProcessor(trace=str(trace))
        try:
            parts.append(f"### {trace.stem}\n\n{frames(processor, app)}\n\n{sections(processor, app)}")
            if trace.stem.startswith("start-"):
                parts.append(started(processor, app))
            if ".compose." not in app:
                parts.append(layouts(processor, app))
            if trace.stem.startswith("tap-"):
                parts.append(inputs(processor, app))
        finally:
            processor.close()
    return "\n\n".join(parts)


def main():
    sys.stdout.reconfigure(encoding="utf-8")
    folder = Path(sys.argv[1])
    report = "\n\n".join([
        "# Benchmarks", (folder / "device.txt").read_text().strip().replace("\n", "  \n"),
        "## Startup (TotalTime of `am start -W`)", startup(folder),
        "## Scrolling (`dumpsys gfxinfo`)", scroll(folder),
        "## Memory after scrolling", memory(folder),
        "## Sizes", sizes(folder),
        "## Traces", traces(folder),
    ]) + "\n"
    (folder / "report.md").write_text(report, encoding="utf-8")
    print(report)


main()
