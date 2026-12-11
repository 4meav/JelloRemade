#!/usr/bin/env bash
# diff-new.sh <scenario> [configs="1280x720-s2 1280x720-s4 1920x1080-s2 1920x1080-s4"] [gpu-id=nvidia-rtx4060ti-610.88]
# Captures <scenario> (tests/visual/scenarios/<scenario>.txt) in the new client for each config and diffs it against the
# old-client references. Captures go to tests/visual/output/new/<scenario>/<config>/; heatmaps and report.json go to
# tests/visual/output/<config>/. Exit status 1 if any shot fails.
set -uo pipefail
V="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
S="$1"; CONFIGS="${2:-1280x720-s2 1280x720-s4 1920x1080-s2 1920x1080-s4}"; GPU="${3:-nvidia-rtx4060ti-610.88}"
# shot-name prefixes this scenario captures, e.g. "gallery/" or "world/,clickgui/,screens/"
ONLY="$(grep -E '^capture ' "$V/scenarios/$S.txt" | awk '{split($2,p,"/"); print p[1]"/"}' | sort -u | paste -sd, -)"
# skip what the new client cannot do yet (logged as [capture] SKIPPED; the shots it affects then fail the diff)
export SIGMA_CAPTURE_LENIENT="${SIGMA_CAPTURE_LENIENT:-1}"
status=0
for c in $CONFIGS; do
  res="${c%-s*}"; gs="${c##*-s}"
  out="$V/output/new/$S/$c"
  echo "== $S $c: $(bash "$V/new-client-run.sh" "$V/scenarios/$S.txt" "${res%x*}" "${res#*x}" "$gs" "$out")"
  python -I "$V/compare.py" --ref "$V/reference/$GPU" --config "$c" --new "$out" --only "$ONLY" | tail -1 || status=1
done
exit $status
