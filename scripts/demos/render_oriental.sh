#!/bin/bash
# Renders docs/audio/oriental: the fixed phrases of OrientalDemoSpec (oud, qanun, ney, Arabic violin,
# kamancheh, santur, buzuq) played by this tree's engine and presets ("after") and by an older
# release ("before", default v0.1.12 = c8dcafe, whose presets are frozen in
# scripts/demos/specs/oriental-before.spec), each through its default master chain, encoded to
# 128 kbps MP3, then measured (loudness, true peak, clicks). Needs cmake, a C++17 compiler, ffmpeg
# (libmp3lame), python3 + numpy + scipy.
#
#   ./gradlew :app:testDebugUnitTest --tests 'studio.nigun.sound.OrientalDemoExportTest'   # writes app/build/sound-demos/oriental.spec
#   scripts/demos/render_oriental.sh [before revision] [work dir]
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/../.." && pwd)
REV=${1:-c8dcafe}
WORK=${2:-$ROOT/build/oriental-demos}
OUT=$ROOT/docs/audio/oriental
mkdir -p "$WORK/old" "$WORK/before" "$WORK/after" "$OUT"
git -C "$ROOT" archive "$REV" app/src/main/cpp/engine | tar -x -C "$WORK/old"
cmake -S "$ROOT/scripts/demos" -B "$WORK/build-old" -DENGINE_DIR="$WORK/old/app/src/main/cpp/engine" > /dev/null
cmake --build "$WORK/build-old" -j2 > /dev/null
cmake -S "$ROOT/scripts/demos" -B "$WORK/build-new" -DENGINE_DIR="$ROOT/app/src/main/cpp/engine" > /dev/null
cmake --build "$WORK/build-new" -j2 > /dev/null
"$WORK/build-old/render_spec" "$ROOT/scripts/demos/specs/oriental-before.spec" "$WORK/before" "$ROOT/app/src/main/assets"
"$WORK/build-new/render_spec" "$ROOT/app/build/sound-demos/oriental.spec" "$WORK/after" "$ROOT/app/src/main/assets"
for side in before after; do
  for w in "$WORK/$side"/*.wav; do
    name=$(basename "$w" .wav)
    ffmpeg -v error -y -i "$w" -c:a libmp3lame -b:a 128k -map_metadata -1 "$OUT/$name-$side.mp3"
  done
done
python3 -I "$ROOT/scripts/demos/measure.py" "$WORK"/before/*.wav "$WORK"/after/*.wav
python3 -I "$ROOT/scripts/oriental/clicks.py" "$WORK"/before/*.wav "$WORK"/after/*.wav
