#!/bin/bash
# Round 6 A/B (docs/audio/r6-ab): the round-5 passages, loudness-matched (-18 LUFS), four sides:
# v0112, v0116, v0119 (round 5's release) and after (this tree). See render_ab_r5.sh.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/../.." && pwd)
WORK=${WORK:-$ROOT/build/r6-ab} WITH_V0119=1 exec "$ROOT/scripts/demos/render_ab_r5.sh" "${1:-$ROOT/docs/audio/r6-ab}"
