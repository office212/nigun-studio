#!/bin/bash
# Round 7 A/B (docs/audio/r7-ab, docs/SOUND_R7.md): one short passage per preset this round changed,
# played by two versions, each through its own engine and presets, the app's default chain:
#   v0132 = v0.1.32 (25b479c), presets frozen in specs/r7-before-ab.spec
#   r7    = this tree (app/build/sound-r7/ab.spec, written by R7SpecExportTest)
# every side brought to -18 LUFS (loudmatch.py), 192 kbps MP3: docs/audio/r7-ab/<preset>-<side>.mp3,
# levels in docs/audio/r7-ab/levels.md. Also renders the probes of both sides and measures them
# (r7audit.py) into docs/audio/r7-ab/audit-<side>.tsv. Needs cmake, a C++17 compiler, ffmpeg,
# python3 + numpy + scipy.
#   scripts/demos/render_ab_r7.sh            (set NIGUN_SKIP_EXPORT=1 to reuse the exported specs)
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/../.." && pwd)
WORK=${WORK:-$ROOT/build/r7-ab}
OUT=${1:-$ROOT/docs/audio/r7-ab}
TARGET=${TARGET:--18}
PRESETS=${PRESETS:-"piano.grand piano.bright str.ensemble str.slow str.violin str.cello world.oud oud.turkish world.qanun qanun.recorded ney.recorded wind.clarinet.sampled wind.clarinet klezmer.clarinet wind.accordion bass.finger bass.upright gtr.nylon"}
if [ -z "${NIGUN_SKIP_EXPORT:-}" ]; then
  (cd "$ROOT" && ./gradlew --no-daemon -q :app:testDebugUnitTest --tests 'studio.nigun.sound.R7SpecExportTest' --rerun)
fi
rm -rf "$WORK"; mkdir -p "$WORK" "$OUT"
sub() {   # <spec> <out spec> : only the demos of $PRESETS (and their probes)
  python3 -I - "$1" "$2" $PRESETS <<'EOF'
import sys
src, dst, ids = sys.argv[1], sys.argv[2], set(sys.argv[3:])
out, keep = [], False
for l in open(src):
    if l.startswith('demo '): keep = l.split()[1].split('__')[0] in ids
    if keep: out.append(l)
open(dst, 'w').write(''.join(out))
EOF
}
build() {   # <name> <revision or "tree">
  local src=$WORK/src-$1
  if [ "$2" = tree ]; then src=$ROOT; else mkdir -p "$src"; git -C "$ROOT" archive "$2" app/src/main/cpp/engine app/src/main/assets/samples | tar -x -C "$src"; fi
  cmake -S "$ROOT/scripts/demos" -B "$WORK/build-$1" -DENGINE_DIR="$src/app/src/main/cpp/engine" > /dev/null
  cmake --build "$WORK/build-$1" -j4 > /dev/null
  mkdir -p "$WORK/$1" "$WORK/probes-$1"
  echo "$src/app/src/main/assets"
}
A=$(build v0132 25b479c)
sub "$ROOT/scripts/demos/specs/r7-before-ab.spec" "$WORK/v0132.spec"
"$WORK/build-v0132/render_spec" "$WORK/v0132.spec" "$WORK/v0132" "$A" > /dev/null
A=$(build r7 tree)
sub "$ROOT/app/build/sound-r7/ab.spec" "$WORK/r7.spec"
"$WORK/build-r7/render_spec" "$WORK/r7.spec" "$WORK/r7" "$A" > /dev/null
python3 -I "$ROOT/scripts/demos/loudmatch.py" "$TARGET" "$WORK/matched" v0132="$WORK/v0132" r7="$WORK/r7" | tee "$OUT/levels.md"
rm -f "$OUT"/*-v0132.mp3 "$OUT"/*-r7.mp3
for w in "$WORK"/matched/*.wav; do
  ffmpeg -v error -y -i "$w" -c:a libmp3lame -b:a 192k -map_metadata -1 "$OUT/$(basename "$w" .wav).mp3"
done
# the probes, measured on both sides (v0.1.32's probes: its presets, i.e. the probe spec written from them)
if [ -f "$ROOT/scripts/demos/specs/r7-before-probes.spec" ]; then
  "$WORK/build-v0132/render_spec" "$ROOT/scripts/demos/specs/r7-before-probes.spec" "$WORK/probes-v0132" "$WORK/src-v0132/app/src/main/assets" > /dev/null
  python3 -I "$ROOT/scripts/demos/r7audit.py" "$WORK/probes-v0132" > "$OUT/audit-v0132.tsv"
fi
"$WORK/build-r7/render_spec" "$ROOT/app/build/sound-r7/probes.spec" "$WORK/probes-r7" "$ROOT/app/src/main/assets" > /dev/null
python3 -I "$ROOT/scripts/demos/r7audit.py" "$WORK/probes-r7" > "$OUT/audit-r7.tsv"
# second pass: every bowed preset and the four ouds (app/build/sound-r7/ab2.spec; their parameters are
# v0.1.32's but for GAIN, which the loudness match removes, so one spec drives both engines)
if [ -f "$ROOT/app/build/sound-r7/ab2.spec" ]; then
  mkdir -p "$WORK/v0132-2" "$WORK/r7-2"
  "$WORK/build-v0132/render_spec" "$ROOT/app/build/sound-r7/ab2.spec" "$WORK/v0132-2" "$WORK/src-v0132/app/src/main/assets" > /dev/null
  "$WORK/build-r7/render_spec" "$ROOT/app/build/sound-r7/ab2.spec" "$WORK/r7-2" "$ROOT/app/src/main/assets" > /dev/null
  python3 -I "$ROOT/scripts/demos/loudmatch.py" "$TARGET" "$WORK/matched2" v0132="$WORK/v0132-2" r7="$WORK/r7-2" | tee "$OUT/levels-pass2.md"
  for w in "$WORK"/matched2/*.wav; do
    ffmpeg -v error -y -i "$w" -c:a libmp3lame -b:a 192k -map_metadata -1 "$OUT/$(basename "$w" .wav).mp3"
  done
fi
