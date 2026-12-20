"""Builds app/src/main/assets/samples/piano_grand.nsp from the Salamander Grand Piano V3
(Alexander Holm, CC BY 3.0; 44.1 kHz/16-bit edition from https://freepats.zenvoid.org/Piano/).

usage: python3 build_piano.py <dir with 44.1khz16bit/*.wav> <out.nsp>

Selection: all 30 sampled notes (minor thirds A0..C8) x 4 of the 16 velocity layers (v5, v9, v12,
v15). Processing: averaged to mono, resampled to 48 kHz (soxr), start trimmed to the onset, tail cut
where it falls below -60 dB or at a per-register length (2.5-9 s) with a cosine fade, one global gain
(levels between notes and layers are the recording's own), each note's tuning measured by
autocorrelation and stored in its zone (capped at +-25 cents), Ogg Vorbis q3. Notes from F#6 up have
no dampers on a grand piano and are flagged to ring through note-off."""
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(__file__))
import nsp  # noqa: E402

src, out = sys.argv[1], sys.argv[2]
names = ["A0", "C1", "D#1", "F#1"] + [f"{n}{o}" for o in range(1, 8) for n in ("A", "C", "D#", "F#") if not (n != "A" and o == 1)]
names = sorted(set(names + ["C8"]), key=nsp.midi_of)
layers = [(5, 0, 48), (9, 49, 80), (12, 81, 106), (15, 107, 127)]


def max_len(root):
    for lim, s in ((36, 9.0), (48, 7.0), (60, 5.5), (72, 4.5), (84, 3.5)):
        if root < lim:
            return s
    return 2.5


audio, info = [], []
for name in names:
    root = nsp.midi_of(name)
    tune = None
    for li, (v, lo, hi) in enumerate(layers):
        x = nsp.load(os.path.join(src, f"{name}v{v}.wav"))
        x = x[nsp.onset(x):]
        if tune is None or v == 12:
            t = nsp.pitch_cents(x, root, start_s=0.3, dur_s=0.5)
            tune = t if v == 12 or tune is None else tune
        x = nsp.trim_tail(x, max_len(root) * (0.8 if li == 0 else 1.0), floor_db=-60)
        x = nsp.fade_in(x, 0.0005)
        rms = float(np.sqrt(np.mean(x[: int(0.3 * nsp.SR)] ** 2)))
        audio.append(x)
        info.append((name, root, li, lo, hi, rms))
    print(name, root, f"tune {tune:+.1f} c", flush=True)
    tune = max(-25.0, min(25.0, tune))  # the treble's stretch is measured on inharmonic partials: cap it
    for k in range(len(info) - 4, len(info)):
        info[k] = info[k] + (tune,)

peak = max(float(np.abs(a).max()) for a in audio)
g = 0.95 / peak
samples, zones = [], []
for i, (a, (name, root, li, lo, hi, rms, tune)) in enumerate(zip(audio, info)):
    samples.append((nsp.encode_ogg(a * g, 3), 0, 0))
    below = info[i - 1][5] if li > 0 else None
    vel_lo = (below / rms) if below else None
    if vel_lo is None:
        nxt = info[i + 1][5] / rms
        vel_lo = 1.0 / nxt  # extrapolate the step from this layer to the next one downwards
    vel_lo = float(min(max(vel_lo, 0.2), 0.95))
    k = names.index(name)
    klo = 0 if k == 0 else root - 1
    khi = 127 if k == len(names) - 1 else root + 1
    flags = nsp.UNDAMPED if root >= 90 else 0
    zones.append(nsp.Zone(i, klo, khi, root, lo, hi, tune=tune, vel_lo=vel_lo, flags=flags))
size = nsp.write_pack(out, samples, zones, gain=1.0)
secs = sum(len(a) for a in audio) / nsp.SR
print(f"{len(samples)} samples, {secs:.0f} s of audio ({secs * nsp.SR * 2 / 1e6:.1f} MB as 16-bit mono), pack {size / 1e6:.2f} MB")
