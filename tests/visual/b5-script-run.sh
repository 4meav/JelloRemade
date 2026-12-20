#!/usr/bin/env bash
# Script modules (beta 5 script lane): runs a scenario with script files in the capture client's jello/modules.
# Files named in BEFORE go in before the client starts; files in AFTER once the world exists, so the folder
# watcher picks them up live. Usage:
#   BEFORE="auto_apple" AFTER="apple_watch" bash tests/visual/b5-script-run.sh <scenario> <w> <h> <scale> <out>
set -u
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
SRC="$ROOT/tests/visual/scenarios/b5-script"
STAMP="$(mktemp)"
(
  # new-client-run.sh writes options.txt after it copies the fixture jello/: then the folder is the run's own.
  until [ "$ROOT/run/options.txt" -nt "$STAMP" ]; do sleep 0.2; done
  mkdir -p "$ROOT/run/jello/modules"
  for f in ${BEFORE:-}; do cp "$SRC/$f.jello" "$ROOT/run/jello/modules/"; done
  until [ -f "$ROOT/run/saves/capture/level.dat" ]; do sleep 0.5; done
  sleep 3
  for f in ${AFTER:-}; do cp "$SRC/$f.jello" "$ROOT/run/jello/modules/"; done
) &
DROP=$!
bash "$ROOT/tests/visual/new-client-run.sh" "$@"
CODE=$?
kill "$DROP" 2>/dev/null
rm -f "$STAMP"
exit $CODE
