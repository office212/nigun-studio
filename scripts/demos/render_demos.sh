#!/bin/bash
# Renders docs/audio/before-after: the same passages (SoundDemoSpec) played by v0.1.9's engine and
# presets ("before") and by this tree's ("after"), encoded to 96 kbps MP3, and prints the measurement
# table for docs/SOUND.md. Needs cmake, a C++17 compiler, ffmpeg (libmp3lame), python3 + numpy.
#
#   ./gradlew :app:testDebugUnitTest --tests 'studio.nigun.sound.SoundDemoExportTest'   # writes app/build/sound-demos/after.spec
#   scripts/demos/render_demos.sh [work dir]
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/../.." && pwd)
WORK=${1:-$ROOT/build/sound-demos}
OUT=$ROOT/docs/audio/before-after
mkdir -p "$WORK/v019" "$WORK/before" "$WORK/after" "$OUT"
# v0.1.9 = commit 92efa36
git -C "$ROOT" archive 92efa36 app/src/main/cpp/engine | tar -x -C "$WORK/v019"
cmake -S "$ROOT/scripts/demos" -B "$WORK/build-old" -DENGINE_DIR="$WORK/v019/app/src/main/cpp/engine" > /dev/null
cmake --build "$WORK/build-old" -j4 > /dev/null
cmake -S "$ROOT/scripts/demos" -B "$WORK/build-new" -DENGINE_DIR="$ROOT/app/src/main/cpp/engine" > /dev/null
cmake --build "$WORK/build-new" -j4 > /dev/null
"$WORK/build-old/render_spec" "$ROOT/scripts/demos/specs/before.spec" "$WORK/before"
"$WORK/build-new/render_spec" "$ROOT/app/build/sound-demos/after.spec" "$WORK/after" "$ROOT/app/src/main/assets"
for side in before after; do
  for w in "$WORK/$side"/*.wav; do
    name=$(basename "$w" .wav)
    ffmpeg -v error -y -i "$w" -c:a libmp3lame -b:a 96k -map_metadata -1 "$OUT/$name-$side.mp3"
  done
done
python3 -I "$ROOT/scripts/demos/measure.py" "$WORK"/before/*.wav "$WORK"/after/*.wav
