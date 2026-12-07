"""reconcile.py RESULTS HANDLED KCHECKS TREE

Lists each mutant whose last outcome in RESULTS is not KILLED against HANDLED (ID, test|reason|removed, what), and
prints every ID that is on one side only. For a test, it also checks that each named test is in TREE's test sources,
and gives the last kill check of ID-k in KCHECKS. Exits 1 if any ID is on one side only or a named test is missing.
"""
import glob
import os
import re
import sys

results, handled_path, kchecks, tree = sys.argv[1:5]


def rows(path):
    with open(path, encoding='utf-8') as f:
        # A result's detail can run onto lines of its own, which start with no ID.
        return [line.rstrip('\n').split('\t') for line in f if re.match(r'K\d+-\d+(-k)?\t', line)]


last = {}
for row in rows(results):
    last[row[0]] = row[1]
open_ids = {mutant for mutant, outcome in last.items() if outcome != 'KILLED'}
handled = {row[0]: (row[1], row[2]) for row in rows(handled_path)}
checks = {}
for row in rows(kchecks):
    checks[row[0].removesuffix('-k')] = (row[1], row[3] if len(row) > 3 else '')

sources = ''
for path in glob.glob(os.path.join(tree, 'android', '**', 'src', '*[Tt]est*', '**', '*.kt'), recursive=True):
    with open(path, encoding='utf-8') as f:
        sources += f.read()

bad = False
key = lambda mutant: (re.sub(r'-\d+$', '', mutant), int(mutant.rsplit('-', 1)[1]))
for mutant in sorted(open_ids | set(handled), key=key):
    if mutant not in handled:
        print(f'{mutant}\t{last[mutant]}\tNOT HANDLED')
        bad = True
        continue
    kind, what = handled[mutant]
    if mutant not in open_ids:
        print(f'{mutant}\t{last.get(mutant, "not in the results")}\tHANDLED BUT NOT OPEN\t{kind}')
        bad = True
        continue
    note = ''
    if kind == 'test':
        missing = [name for name in what.split(', ') if f'fun {name.split(".", 1)[1]}(' not in sources]
        if missing:
            note = f'\tMISSING {", ".join(missing)}'
            bad = True
        if mutant in checks:
            note += f'\tcheck {checks[mutant][0]} {checks[mutant][1]}'
    print(f'{mutant}\t{last[mutant]}\t{kind}\t{what[:90]}{note}')
print(f'{len(open_ids)} not killed, {len(handled)} handled', 'MISMATCH' if bad else 'OK')
sys.exit(1 if bad else 0)
