import sys, re, os, collections
sys.stdout.reconfigure(encoding="utf-8")
here = sys.argv[1]
ansi = re.compile(r"\x1b\[[0-9;]*m")
failed = re.compile(r"^\S+ > (\S+?)(\[.*\])? FAILED")
infra = re.compile(r"Test run failed to complete|Instrumentation run failed|Process crashed|DeviceException|ShellCommandUnresponsive|device offline|INSTALL_FAILED|Unable to install|No connected devices|com\.android\.ddmlib|EOF|Connection reset")
results = [l.rstrip("\n").split("\t") for l in open(os.path.join(here, "kresults.tsv"), encoding="utf-8") if re.match(r"K\d+-\d+	", l)]
kinds = collections.Counter()
odd = []
for r in results:
    if r[1] != "KILLED":
        continue
    log = os.path.join(here, "logs", r[0] + ".log")
    if not os.path.exists(log):
        kinds["no log"] += 1; odd.append((r[0], "no log", "")); continue
    lines = [ansi.sub("", x).rstrip() for x in open(log, encoding="utf-8", errors="replace").read().replace("\r", "\n").split("\n")]
    fails = []
    for i, l in enumerate(lines):
        m = failed.match(l)
        if m:
            nxt = next((x.strip() for x in lines[i + 1:i + 6] if x.strip()), "")
            fails.append((m.group(1), nxt))
    device = [l for l in lines if infra.search(l)]
    if not fails:
        kind = "no failed test"
    elif all(infra.search(n) for _, n in fails):
        kind = "only instrumentation or device failures"
    else:
        kind = "a test's own failure"
    if kind == "a test's own failure" and device:
        kind = "a test's own failure, and device lines too"
    kinds[kind] += 1
    if kind != "a test's own failure":
        odd.append((r[0], kind, (fails[0][1] if fails else (device[0] if device else lines[-1] if lines else ""))[:160]))
for k, v in kinds.most_common():
    print(f"{v:4}  {k}")
for o in odd:
    print("  ", *o, sep=" | ")
types = collections.Counter()
for r in results:
    if r[1] != "KILLED":
        continue
    log = os.path.join(here, "logs", r[0] + ".log")
    lines = [ansi.sub("", x).rstrip() for x in open(log, encoding="utf-8", errors="replace").read().replace("\r", "\n").split("\n")]
    for i, l in enumerate(lines):
        if failed.match(l):
            nxt = next((x.strip() for x in lines[i + 1:i + 6] if x.strip()), "")
            types[re.split(r"[: ]", nxt)[0]] += 1
print(types.most_common())
