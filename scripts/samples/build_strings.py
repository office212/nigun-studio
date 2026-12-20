"""Builds app/src/main/assets/samples/strings_ensemble.nsp from VS Chamber Orchestra: Community
Edition (VSCO-2-CE, Versilian Studios / Sam Gossner, CC0 1.0): Strings/Cello Section/susvib and
Strings/Violin Section/susVib, downloaded from https://github.com/sgossner/VSCO-2-CE (raw files).

usage: python3 build_strings.py <VSCO-2-CE dir> <out.nsp>

The library numbers octaves one lower than MIDI-standard C4 = 60 (its 'G2' violin is the open G3
string); this is corrected (+12) and checked by measuring each sample. Cellos play up to F3, violins
from G3. Two velocity layers (soft v1, loud v3/v2). Processing: mono average, 48 kHz (soxr), onset
trim, a 1.6-3 s sustain loop picked by waveform correlation with a baked 0.25 s equal-power
crossfade, tuning measured on a harmonic near 700 Hz and corrected, each note levelled so the sections
match (the cellos were recorded 13-15 dB louder than the violins), one global gain, Ogg Vorbis q3."""
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(__file__))
import nsp  # noqa: E402

src, out = sys.argv[1], sys.argv[2]
cello = os.path.join(src, "Strings/Cello Section/susvib")
violin = os.path.join(src, "Strings/Violin Section/susVib")
# (name, root midi, soft file, loud file)
notes = [(n, nsp.midi_of(n) + 12, f"{cello}/susvib_{n}_v1_1.wav", f"{cello}/susvib_{n}_v3_1.wav")
         for n in ("C1", "E1", "G1", "B1", "D2", "F2")]
notes += [(n, nsp.midi_of(n) + 12, f"{violin}/VlnEns_susVib_{n}_v1.wav", f"{violin}/VlnEns_susVib_{n}_v2.wav")
          for n in ("G2", "A2", "B2", "D3", "F#3", "A3", "C4", "E4", "G4", "B4", "D5")]
roots = [r for _, r, _, _ in notes]
layers = [(0, 84), (85, 127)]

audio, meta = [], []
for k, (name, root, soft, loud) in enumerate(notes):
    tune = None
    for li, f in enumerate((soft, loud)):
        x = nsp.load(f)
        x = x[nsp.onset(x, rel_db=-35):]
        env = nsp.envelope_db(x)
        # sustain: from 1 s to where the bow stops (level falls 10 dB under the sustain median)
        med = np.median(env[20:60]) if len(env) > 60 else np.median(env)
        sus = np.where(env > med - 10)[0]
        sus_end = min((sus[-1] * 0.05) - 0.4, 6.0)
        t = nsp.harmonic_cents(x, root, start_s=0.8, dur_s=min(3.0, sus_end - 0.8))
        tune = t if tune is None else tune  # the soft layer measures cleaner (less bow noise)
        loop = nsp.find_loop(x, root, 1.0, sus_end, min_len_s=1.6, xfade_s=0.25)
        y, ls, le, corr = loop
        y = nsp.fade_in(y, 0.003)
        rms = float(np.sqrt(np.mean(y[int(0.5 * nsp.SR): int(1.5 * nsp.SR)] ** 2)))
        audio.append(y)
        meta.append((k, root, li, ls, le, rms))
        print(f"{name:4s} midi {root} layer {li} tune {tune:+5.1f} c loop {ls / nsp.SR:.2f}-{le / nsp.SR:.2f} s corr {corr:.3f}", flush=True)
    for j in range(len(meta) - 2, len(meta)):
        meta[j] = meta[j] + (max(-25.0, min(25.0, tune)),)

# The cello and violin sections were recorded at very different levels (the cellos 13-15 dB louder):
# level each note so its loud layer sustains at the same RMS, keeping its soft/loud ratio.
target = float(np.median([m[5] for m in meta if m[2] == 1]))
for k in range(len(notes)):
    idx = [i for i, m in enumerate(meta) if m[0] == k]
    loud = [i for i in idx if meta[i][2] == 1][0]
    f = target / meta[loud][5]
    for i in idx:
        audio[i] = audio[i] * f
        meta[i] = meta[i][:5] + (meta[i][5] * f,) + meta[i][6:]
peak = max(float(np.abs(a).max()) for a in audio)
g = 0.9 / peak
samples, zones = [], []
for i, (a, (k, root, li, ls, le, rms, tune)) in enumerate(zip(audio, meta)):
    samples.append((nsp.encode_ogg(a * g, 3), ls, le))
    if li == 1:
        vel_lo = meta[i - 1][5] / rms
    else:
        vel_lo = rms / meta[i + 1][5]
    vel_lo = float(min(max(vel_lo, 0.3), 0.95))
    lo = 0 if k == 0 else (roots[k - 1] + root) // 2 + 1
    hi = 127 if k == len(roots) - 1 else (root + roots[k + 1]) // 2
    zones.append(nsp.Zone(i, lo, hi, root, *layers[li], tune=tune, vel_lo=vel_lo))
size = nsp.write_pack(out, samples, zones, gain=2.5)  # section samples are quiet next to a solo piano: +8 dB at playback
secs = sum(len(a) for a in audio) / nsp.SR
print(f"{len(samples)} samples, {secs:.0f} s ({secs * nsp.SR * 2 / 1e6:.1f} MB as 16-bit mono), pack {size / 1e6:.2f} MB")
