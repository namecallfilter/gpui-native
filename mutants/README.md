# Milestone 13 mutation pass (#158)

This branch is the cut (5643bc26) plus this folder. It is never a PR, and it is deleted when the pass ends.

- `rust.txt`: the headless Rust list, 357 mutants.
- `device-b.txt`: one half of the device list, 235 mutants. The other half runs elsewhere, and no file is in both.
- `device-api29.txt`: 12 mutants in code that runs only below Android 11 or 13, for an API 29 emulator.
- `rest.txt`: the 95 mutants of `device-b.txt`, from K296-4 on, that had not run when its first run stopped. One stream
  runs them from the top down, and the others from the bottom up, until they meet. `rest-ends.tsv` records which end
  each row was run from, by whom, and its result.

  Each stream claims its next rows before running them: 20 from the top, or 10 from the bottom, while at least 40 rows
  are unclaimed. With fewer, the top takes the upper half of what is left, rounded up, and the bottom the rest. A claim
  counts once it is in `rest-ends.tsv` on the remote, or once its stream has told the list's keeper.
- `api29-tests.txt`: the 7 mutants that survived only for want of an API 29 test, each to be kill-checked on API 29 by
  the test written for it.

## Needs

- Git Bash on Windows. `mut.sh` stops hung test binaries through `cygpath` and PowerShell.
- `perl`, `timeout` and `uv`.
- `RT` (Rust) or `WT` (device): a clean checkout of this branch. Its sources are the cut's, and the scripts write their
  results into this folder, which `git diff` does not see.
- For the device list, `ANDROID_SERIAL` names the emulator. Run `CARGO_BUILD_JOBS=6` if the machine is shared.

## Run

```sh
RT=$PWD bash mutants/rbatch.sh mutants/rust.txt
ANDROID_SERIAL=<serial> WT=$PWD bash mutants/rkbatch.sh mutants/device-b.txt
ANDROID_SERIAL=<serial> ANIMATOR_SCALE=0 WT=$PWD bash mutants/rkbatch.sh mutants/device-api29.txt
```

Each skips the IDs its results already have, so the same command picks up a stopped run. Run the API 29 list from a
checkout of its own: `rkbatch.sh` reruns every SUSPECT entry in its folder's `kretry.tsv`, on the emulator and at the
scale it is given.

`rkbatch.sh` exits with:
- 3 after 100 minutes, between two mutants;
- 2 when the guest is never quiet;
- 4 when the tree has a change, which may be a mutation left applied;
- 5 when Gradle, adb or the device failed a run (in `kbroken.tsv`).

It sets the scales (animator `ANIMATOR_SCALE`, 1 unless set; transition 0; window 0) before every mutant. The API 29
list runs at animator 0, as CI's API 29 job does: its mutants show only where a test turns animators on. The rules for KILLED, SUSPECT and NONE are
in `failures.py`'s docstring. SUSPECT entries go to `kretry.tsv` and run once more at the end, with the tests they first
failed.

## Report

- Rust: `results.tsv`.
- Device: `kresults.tsv`, `kretry.tsv` and `kbroken.tsv`, and the output of
  `uv run --no-project -q python -I mutants/killscan.py mutants`.
