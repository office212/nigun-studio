"""Builds app/src/main/assets/samples/piano_grand.nsp from the Salamander Grand Piano V3
(Alexander Holm, CC BY 3.0; 48 kHz/24-bit edition from https://freepats.zenvoid.org/Piano/).

usage: python3 build_piano.py <dir with 48khz24bit/*.wav (or 44.1khz16bit)> <out.nsp> [--stereo] [--layers 2,4,...]

Selection (round 4): all 30 sampled notes (minor thirds A0..C8, so no note is shifted by more than
1.5 semitones) x 8 of the 16 velocity layers: v1, v3, v5, v7, v9, v11, v13, v16 (round 3 had 4:
v5, v9, v12, v15). The app's velocity ranges follow the original SFZ's own layer boundaries.

Processing: averaged to mono (--stereo keeps the AB pair: twice the memory); 48 kHz; start trimmed
to the onset; DC removed; the tail kept until it falls 62 dB under the note's peak or a
per-register length (12 s in the bass down to 4 s at the top, round 3 cut at 2.5-9 s while the
notes were still 30-40 dB up), then an exponential fade over the last 35 % that continues the
note's own decay instead of a short cosine (a long tail that ends without a cut); one global gain
(levels between notes and layers are the recording's own); each note's tuning measured by
autocorrelation and stored in its zone (capped at +-25 cents); Ogg Vorbis q5 (the long soft decays are
where a lower quality shows first).
Notes from F#6 up have no dampers on a grand piano and are flagged to ring through note-off.

Not packed (format has no place for them yet, see docs/SAMPLE_SOURCES.md): the 88 release
(damper) noises rel1..rel88, the string-resonance releases harmL/harmS/harmV3 and the pedal noises."""
import os
import sys
from multiprocessing import Pool

import numpy as np

sys.path.insert(0, os.path.dirname(__file__))
import nsp  # noqa: E402

argv = list(sys.argv[1:])
STEREO = "--stereo" in argv
LAYERS = [1, 3, 5, 7, 9, 11, 13, 16]
if "--layers" in argv:
    i = argv.index("--layers")
    LAYERS = [int(v) for v in argv[i + 1].split(",")]
    del argv[i: i + 2]
src, out = [a for a in argv if not a.startswith("--")][:2]
sub = "48khz24bit" if os.path.isdir(os.path.join(src, "48khz24bit")) else "44.1khz16bit"
# the original SFZ's lowest velocity of each of the 16 layers
SFZ_LOVEL = [1, 27, 35, 37, 44, 47, 51, 57, 65, 73, 81, 89, 97, 105, 113, 121]
names = ["A0"] + [f"{n}{o}" for o in range(1, 8) for n in ("C", "D#", "F#", "A")] + ["C8"]
names = sorted(set(names), key=nsp.midi_of)
assert len(names) == 30


def vel_ranges(layers):
    """Contiguous app velocity ranges (0..127): each chosen layer takes over at the midpoint between its
    own SFZ lower bound and that of the chosen layer below."""
    los = [0]
    for a, b in zip(layers, layers[1:]):
        los.append((SFZ_LOVEL[a - 1] + SFZ_LOVEL[b - 1]) // 2 + 1)
    return [(lo, (los[i + 1] - 1) if i + 1 < len(los) else 127) for i, lo in enumerate(los)]


def max_len(root):
    for lim, s in ((36, 12.0), (48, 10.0), (60, 8.5), (72, 7.0), (84, 5.5)):
        if root < lim:
            return s
    return 4.0


def tail_fade(x, max_s, floor_db=-62.0, frac=0.35, depth_db=-36.0):
    """Cut where the level stays under floor_db (relative to the loudest 50 ms) or at max_s; fade the last
    `frac` exponentially by depth_db, ending in a 30 ms cosine to exact zero."""
    env = nsp.envelope_db(x)
    above = np.where(env > floor_db)[0]
    end = (above[-1] + 1) * int(0.05 * nsp.SR) if len(above) else len(x)
    end = min(end, int(max_s * nsp.SR), len(x))
    y = x[:end].copy()
    f = int(frac * end)
    g = 10 ** (np.linspace(0, depth_db, f) / 20)
    z = min(int(0.03 * nsp.SR), f)
    g[-z:] *= np.cos(np.linspace(0, np.pi / 2, z)) ** 2
    if y.ndim == 1:
        y[end - f:] *= g
    else:
        y[end - f:] *= g[:, None]
    return y


def process(job):
    name, v, li = job
    root = nsp.midi_of(name)
    x = nsp.load(os.path.join(src, sub, f"{name}v{v}.wav"), channels=2 if STEREO else 1)
    o = nsp.onset(x)
    x = x[o:]
    # DC: remove the mean of the whole note (Salamander has a few hundred microvolts on some files)
    x = x - x.mean(axis=0)
    tune = nsp.pitch_cents(x, root, start_s=0.3, dur_s=0.5) if li == len(LAYERS) * 2 // 3 else None
    x = tail_fade(x, max_len(root) * (0.85 if li == 0 else 1.0))
    x = nsp.fade_in(x, 0.0005)
    m = x if x.ndim == 1 else x.mean(axis=1)
    rms = float(np.sqrt(np.mean(m[: int(0.3 * nsp.SR)] ** 2)))
    return name, root, li, x, rms, tune


if __name__ == "__main__":
    ranges = vel_ranges(LAYERS)
    jobs = [(n, v, li) for n in names for li, v in enumerate(LAYERS)]
    with Pool(3) as pool:
        res = pool.map(process, jobs)
    tunes = {}
    for name, root, li, x, rms, tune in res:
        if tune is not None:
            tunes[name] = max(-25.0, min(25.0, tune))  # the treble's stretch is measured on inharmonic partials: cap it
    peak = max(float(np.abs(r[3]).max()) for r in res)
    g = 0.95 / peak
    rms_of = {(r[0], r[2]): r[4] for r in res}
    samples, zones = [], []
    with Pool(3) as pool:
        oggs = pool.starmap(nsp.encode_ogg, [(r[3] * g, 5) for r in res])
    for i, ((name, root, li, x, rms, _), ogg) in enumerate(zip(res, oggs)):
        samples.append((ogg, 0, 0))
        lo, hi = ranges[li]
        if li > 0:
            vel_lo = rms_of[(name, li - 1)] / rms
        else:
            vel_lo = rms / rms_of[(name, 1)]  # extrapolate the step to the next layer downwards
        vel_lo = float(min(max(vel_lo, 0.2), 0.97))
        k = names.index(name)
        klo = 0 if k == 0 else root - 1
        khi = 127 if k == len(names) - 1 else root + 1
        flags = nsp.UNDAMPED if root >= 90 else 0
        zones.append(nsp.Zone(i, klo, khi, root, lo, hi, tune=tunes.get(name, 0.0), vel_lo=vel_lo, flags=flags))
    size = nsp.write_pack(out, samples, zones, gain=1.0)
    secs = sum(len(r[3]) for r in res) / nsp.SR
    ch = 2 if STEREO else 1
    print(f"layers {LAYERS} -> velocity {ranges}")
    print(f"{len(samples)} samples, {secs:.0f} s of audio ({secs * nsp.SR * 2 * ch / 1e6:.1f} MB as 16-bit), pack {size / 1e6:.2f} MB")
