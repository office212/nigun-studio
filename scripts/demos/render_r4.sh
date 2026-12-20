#!/bin/bash
# Renders docs/audio/r4-ab: the round-4 A/B passages of R4DemoSpec (piano, strings, drums, and four band
# passages - Hasidic wedding, Mizrahi wedding in Rast, classical takht, dabke - arranged by the native
# band engine over a fixed chord timeline with a fixed lead on top).
#   before = release v0.1.12 (c8dcafe): its engine, its sample packs (app/src/main/assets), and the band
#            its arranger played with its styles and presets, frozen in scripts/demos/specs/r4-before.spec
#   after  = this tree: engine + assets + app/build/sound-demos/r4.spec (written by R4DemoExportTest)
# Each through its default master chain, encoded to 128 kbps MP3 (<name>-before.mp3 / <name>-after.mp3),
# then measured (loudness, true peak, LRA, crest; clicks). Needs cmake, a C++17 compiler, ffmpeg
# (libmp3lame), python3 + numpy + scipy.
#
#   ./gradlew --no-daemon :app:testDebugUnitTest --tests 'studio.nigun.sound.R4DemoExportTest'
#   scripts/demos/render_r4.sh [before revision] [work dir] [mp3 out dir]
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/../.." && pwd)
REV=${1:-c8dcafe}
WORK=${2:-$ROOT/build/r4-demos}
OUT=${3:-$ROOT/docs/audio/r4-ab}
AFTER_SPEC=$ROOT/app/build/sound-demos/r4.spec
BEFORE_SPEC=$ROOT/scripts/demos/specs/r4-before.spec
[ -f "$AFTER_SPEC" ] || { echo "missing $AFTER_SPEC: run R4DemoExportTest first" >&2; exit 1; }
rm -rf "$WORK/old" "$WORK/before" "$WORK/after"
mkdir -p "$WORK/old" "$WORK/before" "$WORK/after" "$OUT"
# the old release's engine sources and sample packs
git -C "$ROOT" archive "$REV" app/src/main/cpp/engine app/src/main/assets/samples | tar -x -C "$WORK/old"
cmake -S "$ROOT/scripts/demos" -B "$WORK/build-old" -DENGINE_DIR="$WORK/old/app/src/main/cpp/engine" > /dev/null
cmake --build "$WORK/build-old" -j2 > /dev/null
cmake -S "$ROOT/scripts/demos" -B "$WORK/build-new" -DENGINE_DIR="$ROOT/app/src/main/cpp/engine" > /dev/null
cmake --build "$WORK/build-new" -j2 > /dev/null
"$WORK/build-old/render_spec" "$BEFORE_SPEC" "$WORK/before" "$WORK/old/app/src/main/assets"
"$WORK/build-new/render_spec" "$AFTER_SPEC" "$WORK/after" "$ROOT/app/src/main/assets"
for side in before after; do
  for w in "$WORK/$side"/*.wav; do
    name=$(basename "$w" .wav)
    ffmpeg -v error -y -i "$w" -c:a libmp3lame -b:a 128k -map_metadata -1 "$OUT/$name-$side.mp3"
  done
done
python3 -I "$ROOT/scripts/demos/measure.py" "$WORK"/before/*.wav "$WORK"/after/*.wav
python3 -I "$ROOT/scripts/oriental/clicks.py" "$WORK"/before/*.wav "$WORK"/after/*.wav
