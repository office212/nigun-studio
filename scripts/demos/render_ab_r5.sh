#!/bin/bash
# Round 5 A/B, loudness-matched: the same passages as round 4 (docs/AB.md: the R4 passages of
# R4DemoSpec and the oriental phrases of OrientalDemoSpec), played by three versions, each through its
# own engine, sample packs, presets and default master chain:
#   v0112 = release v0.1.12 (c8dcafe), presets frozen in specs/r4-before.spec and specs/oriental-before.spec
#   v0116 = release v0.1.16 (0328bdd), presets frozen in specs/r4-v0116.spec and specs/oriental-v0116.spec
#   after = this tree (app/build/sound-demos/r4.spec and oriental.spec, written by the export tests)
# then every side of a passage is brought to the same integrated loudness (-18 LUFS, BS.1770 gated;
# lowered together if a side would peak above -1 dBTP: scripts/demos/loudmatch.py) and encoded to
# 192 kbps MP3 in docs/audio/r5-ab/<passage>-<side>.mp3, with the measurements in
# docs/audio/r5-ab/levels.md. Needs cmake, a C++17 compiler, ffmpeg (libmp3lame), python3 + numpy + scipy.
#
# One command (from the repository root):
#   scripts/demos/render_ab_r5.sh [output dir]
# (runs the two export tests through Gradle first; set NIGUN_SKIP_EXPORT=1 to reuse their specs)
# Round 6: the output directory is an argument (default docs/audio/r5-ab), and WITH_V0119=1 adds a
# fourth side, v0119 = release v0.1.19 (a0fb241, round 5 merged), presets frozen in
# specs/r4-v0119.spec and specs/oriental-v0119.spec (scripts/demos/render_ab_r6.sh does both).
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/../.." && pwd)
WORK=${WORK:-$ROOT/build/r5-ab}
OUT=${1:-${OUT:-$ROOT/docs/audio/r5-ab}}
WITH_V0119=${WITH_V0119:-0}
TARGET=${TARGET:--18}
if [ -z "${NIGUN_SKIP_EXPORT:-}" ]; then
  (cd "$ROOT" && ./gradlew --no-daemon -q :app:testDebugUnitTest --tests 'studio.nigun.sound.R4DemoExportTest' \
     --tests 'studio.nigun.sound.OrientalDemoExportTest' --rerun)
fi
rm -rf "$WORK"; mkdir -p "$WORK" "$OUT"
build() {   # <name> <revision or "tree">
  local src=$WORK/src-$1
  if [ "$2" = tree ]; then src=$ROOT; else mkdir -p "$src"; git -C "$ROOT" archive "$2" app/src/main/cpp/engine app/src/main/assets/samples | tar -x -C "$src"; fi
  cmake -S "$ROOT/scripts/demos" -B "$WORK/build-$1" -DENGINE_DIR="$src/app/src/main/cpp/engine" > /dev/null
  cmake --build "$WORK/build-$1" -j2 > /dev/null
  mkdir -p "$WORK/$1"
  echo "$src/app/src/main/assets"
}
A=$(build v0112 c8dcafe)
"$WORK/build-v0112/render_spec" "$ROOT/scripts/demos/specs/r4-before.spec" "$WORK/v0112" "$A" > /dev/null
"$WORK/build-v0112/render_spec" "$ROOT/scripts/demos/specs/oriental-before.spec" "$WORK/v0112" "$A" > /dev/null
A=$(build v0116 0328bdd)
"$WORK/build-v0116/render_spec" "$ROOT/scripts/demos/specs/r4-v0116.spec" "$WORK/v0116" "$A" > /dev/null
"$WORK/build-v0116/render_spec" "$ROOT/scripts/demos/specs/oriental-v0116.spec" "$WORK/v0116" "$A" > /dev/null
SIDES="v0112=$WORK/v0112 v0116=$WORK/v0116"
if [ "$WITH_V0119" = 1 ]; then
  A=$(build v0119 a0fb241)
  "$WORK/build-v0119/render_spec" "$ROOT/scripts/demos/specs/r4-v0119.spec" "$WORK/v0119" "$A" > /dev/null
  "$WORK/build-v0119/render_spec" "$ROOT/scripts/demos/specs/oriental-v0119.spec" "$WORK/v0119" "$A" > /dev/null
  SIDES="$SIDES v0119=$WORK/v0119"
fi
A=$(build after tree)
"$WORK/build-after/render_spec" "$ROOT/app/build/sound-demos/r4.spec" "$WORK/after" "$A" > /dev/null
"$WORK/build-after/render_spec" "$ROOT/app/build/sound-demos/oriental.spec" "$WORK/after" "$A" > /dev/null
python3 -I "$ROOT/scripts/demos/loudmatch.py" "$TARGET" "$WORK/matched" $SIDES after="$WORK/after" | tee "$OUT/levels.md"
rm -f "$OUT"/*.mp3
for w in "$WORK"/matched/*.wav; do
  ffmpeg -v error -y -i "$w" -c:a libmp3lame -b:a 192k -map_metadata -1 "$OUT/$(basename "$w" .wav).mp3"
done
(cd "$WORK/matched" && python3 -I "$ROOT/scripts/oriental/clicks.py" *.wav) | tee -a "$OUT/levels.md"
