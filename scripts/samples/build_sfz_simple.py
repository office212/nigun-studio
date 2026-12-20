"""Builds a single-layer pack from a simple SFZ instrument of the FreePats project (CC0 1.0):
the Spanish classical guitar (roberto@zenvoid.org, 2008/2019) and the Clarinet (Tyler Dence and
Kaili Dence, 2017/2019), from https://freepats.zenvoid.org/.

usage: python3 build_sfz_simple.py <file.sfz> <out.nsp> <max seconds> [min_key]

Each region's key center is checked against the recording's measured pitch (YIN / spectrum). Looped regions
(clarinet) get a new loop near the SFZ's loop points, found again at 48 kHz with a baked 0.15 s
crossfade; unlooped ones (guitar) ring out to -60 dB or `max seconds` with a cosine fade. Mono,
48 kHz (soxr), note-to-note level evened out (at most +-6 dB), one global gain, Ogg Vorbis q3. Regions whose root is below min_key are left out
(the guitar's detuned bass strings)."""
import os
import re
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(__file__))
import nsp  # noqa: E402

sfz, out, max_s = sys.argv[1], sys.argv[2], float(sys.argv[3])
min_key = int(sys.argv[4]) if len(sys.argv) > 4 else 0
base = os.path.dirname(sfz)
text = re.sub(r"//.*", "", open(sfz).read())
regions = []
for chunk in text.split("<region>")[1:]:
    op = dict(re.findall(r"(\w+)=(\S+)", chunk))
    key = int(op["key"]) if "key" in op else None
    lo = int(op.get("lokey", key)); hi = int(op.get("hikey", key))
    root = int(op.get("pitch_keycenter", key if key is not None else lo))
    if root < min_key:
        continue
    regions.append(dict(lo=lo, hi=hi, root=root, sample=op["sample"], ls=int(op.get("loop_start", 0)), le=int(op.get("loop_end", 0))))
regions.sort(key=lambda r: r["root"])
regions[0]["lo"] = 0
regions[-1]["hi"] = 127
for a, b in zip(regions, regions[1:]):  # close gaps left by dropped regions
    if b["lo"] > a["hi"] + 1:
        b["lo"] = a["hi"] + 1

audio, meta = [], []
for r in regions:
    path = os.path.join(base, r["sample"].replace("\\", "/"))
    x = nsp.load(path)
    import wave
    sr = wave.open(path).getframerate()
    o = nsp.onset(x, rel_db=-35)
    x = x[o:]
    cands = [f for f in (nsp.yin_f0(x, start_s=0.3, dur_s=0.4), nsp.ltas_f0(x, start_s=0.2, dur_s=1.0, rel=0.2)) if f > 0]
    meas = min((69 + 12 * np.log2(f / 440) for f in cands), key=lambda m: abs(m - r["root"]), default=r["root"])
    assert abs(meas - r["root"]) < 0.6, f"{r['sample']}: measured {meas:.2f}, SFZ says {r['root']}"
    tune = float(np.clip(nsp.harmonic_cents(x, r["root"], start_s=0.3, dur_s=1.2), -25, 25))
    ls = le = 0
    if r["le"] > r["ls"] > 0:
        s0 = r["ls"] * 48000 / sr - o
        e0 = r["le"] * 48000 / sr - o
        y, ls, le, corr = nsp.find_loop(x, r["root"], max(0.3, s0 / nsp.SR - 0.3), min(e0 / nsp.SR + 0.1, len(x) / nsp.SR - 0.05),
                                        min_len_s=min(1.5, 0.6 * (e0 - s0) / nsp.SR), xfade_s=0.15)
        x = y
    else:
        x = nsp.trim_tail(x, max_s * (0.7 if r["root"] > 72 else 1.0), floor_db=-60)
    x = nsp.fade_in(x, 0.001)
    audio.append(x)
    meta.append((r, tune, ls, le))
    print(f"{os.path.basename(path):10s} root {r['root']} measured {meas:6.2f} tune {tune:+5.1f} c keys {r['lo']}-{r['hi']}"
          + (f" loop {ls / nsp.SR:.2f}-{le / nsp.SR:.2f}" if le else f" len {len(x) / nsp.SR:.1f} s"), flush=True)

# even out the recording level from note to note (attack and first half second), smoothly
lv = np.array([np.sqrt(np.mean(a[: int(0.5 * nsp.SR)] ** 2)) for a in audio])
med = float(np.median(lv))
for i in range(len(audio)):
    audio[i] = audio[i] * float(np.clip(med / lv[i], 0.5, 2.0))
peak = max(float(np.abs(a).max()) for a in audio)
g = 0.9 / peak
samples, zones = [], []
for i, (a, (r, tune, ls, le)) in enumerate(zip(audio, meta)):
    samples.append((nsp.encode_ogg(a * g, 3), ls, le))
    zones.append(nsp.Zone(i, r["lo"], r["hi"], r["root"], 0, 127, tune=tune, vel_lo=0.3))
size = nsp.write_pack(out, samples, zones)
secs = sum(len(a) for a in audio) / nsp.SR
print(f"{len(samples)} samples, {secs:.0f} s ({secs * nsp.SR * 2 / 1e6:.1f} MB as 16-bit mono), pack {size / 1e6:.2f} MB")
