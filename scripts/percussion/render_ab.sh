#!/bin/bash
# Renders docs/audio/percussion: the same grooves with v0.1.12's engine (commit c8dcafe, "before") and this
# tree's ("after"), synthesised strokes only (no sample pack), oriental kit, the presets' small room and the
# default master chain; each file brought to -18 LUFS (so the comparison is not about level) and encoded to
# 96 kbps MP3. Needs cmake, a C++17 compiler, ffmpeg (libmp3lame), python3.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/../.." && pwd)
WORK=${1:-$ROOT/build/percussion-ab}
OUT=$ROOT/docs/audio/percussion
mkdir -p "$WORK/v0112" "$WORK/wav" "$OUT"
git -C "$ROOT" archive c8dcafe app/src/main/cpp/engine | tar -x -C "$WORK/v0112"
cmake -S "$ROOT/scripts/percussion" -B "$WORK/build-old" -DENGINE_DIR="$WORK/v0112/app/src/main/cpp/engine" > /dev/null
cmake --build "$WORK/build-old" -j4 > /dev/null
cmake -S "$ROOT/scripts/percussion" -B "$WORK/build-new" -DENGINE_DIR="$ROOT/app/src/main/cpp/engine" > /dev/null
cmake --build "$WORK/build-new" -j4 > /dev/null
python3 -I "$ROOT/scripts/percussion/grooves.py" "$WORK/build-old/perc_render" "$WORK/build-new/perc_render" "$ROOT/app/src/main/assets" "$WORK/wav"
for w in "$WORK"/wav/*.wav; do
  I=$(ffmpeg -hide_banner -nostats -i "$w" -af ebur128 -f null - 2>&1 | grep -E "^\s+I:" | head -1 | awk '{print $2}')
  g=$(python3 -c "print(round(-18-($I),2))")
  ffmpeg -v error -y -i "$w" -af "volume=${g}dB,alimiter=limit=0.89:level=false" -c:a libmp3lame -b:a 96k -map_metadata -1 "$OUT/$(basename "$w" .wav).mp3"
done
