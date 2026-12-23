#!/usr/bin/env bash
# new-client-run.sh <scenario.txt> <width> <height> <guiScale> <out-dir>
# Runs a scenario in the NEW client (Loom runClient from this checkout) in capture mode
# (jello/debug/capture/CaptureRunner). Writes <out-dir>/<name>.png, manifest.jsonl, env.json and client.log.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
SC="$(cd "$(dirname "$1")" && pwd)/$(basename "$1")"; W="$2"; H="$3"; GS="$4"; OUT="$5"
rm -rf "$OUT"; mkdir -p "$OUT"; OUT="$(cd "$OUT" && pwd)"
# the capture world is created fresh each run (same as the old fork, which copies a clean run dir)
rm -rf "$ROOT/run/saves/capture"
# Jello's state comes from the fixtures every run (configs, alts, waypoints), as the old fork copies its fixture run dir.
# baritone/settings.txt exists so Baritone doesn't print "settings file not found, resetting." into the chat.
rm -rf "$ROOT/run/sigma5" "$ROOT/run/jello" "$ROOT/run/baritone"
mkdir -p "$ROOT/run"
cp -r "$ROOT/tests/visual/fixtures/run/jello" "$ROOT/tests/visual/fixtures/run/baritone" "$ROOT/run/"
# CAPTURE_FRESH_PROFILE=1: no jello/config.json, as in a launcher profile that has never run.
if [ "${CAPTURE_FRESH_PROFILE:-}" = "1" ]; then rm -f "$ROOT/run/jello/config.json"; fi
# CAPTURE_UX='{...}': this run's jello/ux.json in place of the fixture's (for example a remembered mode).
if [ -n "${CAPTURE_UX:-}" ]; then printf '%s' "$CAPTURE_UX" > "$ROOT/run/jello/ux.json"; fi
# CAPTURE_OLD_FOLDER=1: the folders as before beta 5 (all but the maps in sigma5/), which the client moves when it starts.
if [ "${CAPTURE_OLD_FOLDER:-}" = "1" ]; then
  mkdir "$ROOT/run/sigma5"
  find "$ROOT/run/jello" -mindepth 1 -maxdepth 1 ! -name maps -exec mv {} "$ROOT/run/sigma5/" \;
fi
# Fixed options: GUI scale, no first-launch onboarding, English, silent, no "Saving world" indicator
# (26.x draws it even with the HUD hidden when a pausing screen saves the world; 1.16 has none). The vignette is
# switched off by CaptureRunner, and so are clouds (26.3 re-applies the graphics preset at startup, which would turn
# both back on). pauseOnLostFocus:false as in the old fixture. inactivityFpsLimit: a capture sends no real input, and the
# default (AFK) draws 30 frames a second after a minute of that and 10 after ten.
printf '%s\n' "guiScale:$GS" "onboardAccessibility:false" "lang:en_us" "fullscreen:false" "tutorialStep:none" \
  "joinedFirstServer:true" "skipMultiplayerWarning:true" "narrator:0" "soundCategory_master:0.0" \
  "showAutosaveIndicator:false" "pauseOnLostFocus:false" 'inactivityFpsLimit:"minimized"' > "$ROOT/run/options.txt"
export SIGMA_CAPTURE_SCENARIO="$(cygpath -w "$SC")" SIGMA_CAPTURE_OUT="$(cygpath -w "$OUT")"
cd "$ROOT"
# Fixed user: the old fork's name, and a UUID that picks the same default skin as 1.16. The old fork's "Capture" has
# an offline UUID with an odd hash, so 1.16 draws slim Alex; 26.x picks DEFAULT_SKINS[floorMod(hash, 18)], and index 0
# is slim Alex (hash 18). Without these, every run is a random "Player###" with a random skin (the first-person hand).
# -PcaptureOffline asks build.gradle's client run to start the JVM with the network off (dead local proxy), as the old
# fork's run.sh does; Gradle ignores it until build.gradle defines that switch.
# CAPTURE_GRADLE_ARGS: extra Gradle switches, e.g. -PwithViaFabric.
# CAPTURE_BACKEND: vulkan or opengl, passed as --graphicsBackend (26.4+ tries Vulkan first, then OpenGL, by default).
BACKEND_ARGS=""; if [ -n "${CAPTURE_BACKEND:-}" ]; then BACKEND_ARGS=" --graphicsBackend $CAPTURE_BACKEND"; fi
# CAPTURE_ONLINE=1: the network stays on (Tell Jello's model), and the repository's git-ignored .env is loaded, for
# JELLO_DEV_ANTHROPIC_KEY (development runs only). Nothing from it is printed.
OFFLINE="-PcaptureOffline"
if [ "${CAPTURE_ONLINE:-}" = "1" ]; then
  OFFLINE=""
  if [ -f "$ROOT/.env" ]; then set -a; . "$ROOT/.env"; set +a; fi
  # Tell Jello on, Haiku, the $1 cap, the first-use note seen.
  mkdir -p "$ROOT/run/jello/ai"
  printf '%s\n' '{"enabled":true,"provider":"anthropic","model":"claude-haiku-5-5","spendCap":1.0,"firstUseSeen":true}' \
    > "$ROOT/run/jello/ai/tell.json"
fi
./gradlew runClient --console=plain $OFFLINE ${CAPTURE_GRADLE_ARGS:-} \
  --args="--width $W --height $H --username Capture --uuid 00000000-0000-0000-0000-000000000012$BACKEND_ARGS" \
  > "$OUT/client.log" 2>&1 || true
echo "captured=$(grep -ac '\[capture\] captured' "$OUT/client.log") finished=$(grep -ac '\[capture\] scenario finished' "$OUT/client.log") skipped=$(grep -ac '\[capture\] SKIPPED' "$OUT/client.log")"
