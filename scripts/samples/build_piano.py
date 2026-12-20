"""Builds app/src/main/assets/samples/piano_grand.nsp from the Salamander Grand Piano V3
(Alexander Holm, CC BY 3.0; 48 kHz/24-bit edition from https://freepats.zenvoid.org/Piano/).

usage: python3 build_piano.py <dir with 48khz24bit/*.wav (or 44.1khz16bit)> <out.nsp> [--stereo] [--layers 2,4,...]

Selection (round 4b, pack format 2): all 30 sampled notes (minor thirds A0..C8, so no note is shifted by
more than 1.5 semitones) x 12 of the 16 velocity layers: v1, v2, v4, v6, v7, v8, v9, v10, v11, v12, v14,
v16 (round 3 had 4, round 4 had 8). 12 rather than 16 to keep the decoded pack under ~250 MB (16 layers
at these tail lengths would be ~330 MB); the four left out (v3, v5, v13, v15) are the narrowest velocity
bands of the original mapping. The app's velocity ranges follow the original SFZ's own layer boundaries,
and neighbouring layers overlap by up to +-8 velocity units with explicit crossfades (xf_in_hi/xf_out_lo).

Processing: averaged to mono (--stereo keeps the AB pair: twice the memory); 48 kHz; start trimmed
to the onset; DC removed; the tail kept until it falls 62 dB under the note's peak or a per-register
length (11 s in the bass down to 4 s at the top; the three softest layers 15 % shorter), then an
exponential fade over the last 35 % that continues the note's own decay; one global gain (levels between
notes and layers are the recording's own); each note's tuning measured by autocorrelation and stored in its
zone (capped at +-25 cents); Ogg Vorbis q5. Notes from F#6 up have no dampers on a grand piano and are
flagged to ring through note-off. Pack flag PACK_DAMPERS (sympathetic strings with the pedal down).

Release zones (TRIG_RELEASE, played at note-off or when the pedal lets the note go): per note and two
velocity bands, the string-stop sound as the damper falls (harmS for velocity < 45, harmL at -4 dB above)
mixed with that key's hammer/key release noise (rel1..rel88 at -37 dB), with the original mapping's
rt_decay (6-9 dB quieter per second held); above D#6 (no dampers) the key noise alone (rt_decay 2).
The harmV3 resonance group is not used (the engine plays one release zone per note-off). Pedal noises:
pedalD1/D2 (TRIG_PEDAL_DOWN, -20 dB) and pedalU1/U2 (TRIG_PEDAL_UP, -19 dB) as round robins."""
import os
import sys
from multiprocessing import Pool

import numpy as np

sys.path.insert(0, os.path.dirname(__file__))
import nsp  # noqa: E402

argv = list(sys.argv[1:])
STEREO = "--stereo" in argv
LAYERS = [1, 2, 4, 6, 7, 8, 9, 10, 11, 12, 14, 16]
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
    for lim, s in ((36, 11.0), (48, 9.5), (60, 8.5), (72, 7.0), (84, 5.5)):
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
    x = tail_fade(x, max_len(root) * (0.85 if li <= 2 else 1.0))  # the three softest layers fade sooner anyway
    x = nsp.fade_in(x, 0.0005)
    m = x if x.ndim == 1 else x.mean(axis=1)
    rms = float(np.sqrt(np.mean(m[: int(0.3 * nsp.SR)] ** 2)))
    return name, root, li, x, rms, tune


def overlaps(ranges):
    """Explicit velocity crossfades: each boundary between neighbouring layers becomes an overlap of
    +-w velocity units (w = 8, or less so that each layer keeps a full-level middle), across which the engine fades one layer
    out and the next in (equal power, corrected by their measured correlation)."""
    ws = []
    for (lo0, hi0), (lo1, hi1) in zip(ranges, ranges[1:]):
        ws.append(max(1, min(8, (hi0 - lo0) // 2, (hi1 - lo1) // 2)))
    out = []
    for i, (lo, hi) in enumerate(ranges):
        wb = ws[i - 1] if i > 0 else 0
        wt = ws[i] if i < len(ws) else 0
        out.append((max(0, lo - wb), min(127, hi + wt), lo + wb if wb else 0, hi - wt if wt else 0))
    return out


def rel_load(path):
    x = nsp.load(path)
    x = x[nsp.onset(x, rel_db=-40, pre=0.002):]
    x = x - x.mean()
    return x


def release_mix(name, root, kind):
    """The release of a note: the strings' sound as the damper falls (harmL for loud notes, harmS for soft
    ones; none above D#6, where there are no dampers) plus the key/hammer release noise of that key, mixed
    at the original mapping's levels (harmL -4 dB, harmS 0 dB, noise -37 dB, from SalamanderGrandPianoV3.sfz)."""
    noise = rel_load(os.path.join(src, sub, f"rel{max(1, min(88, root - 20))}.wav")) * 10 ** (-37 / 20)
    if kind is None:
        y = noise
    else:
        h = rel_load(os.path.join(src, sub, f"harm{kind}{name}.wav")) * 10 ** ((-4 if kind == "L" else 0) / 20)
        y = np.zeros(max(len(h), len(noise)), dtype=np.float32)
        y[: len(h)] += h
        y[: len(noise)] += noise
    y = tail_fade(y, 3.0, floor_db=-60, frac=0.3, depth_db=-24)
    return nsp.fade_in(y, 0.001)


def pedal(nm):
    x = nsp.load(os.path.join(src, sub, f"pedal{nm}.wav"))
    x = x[nsp.onset(x, rel_db=-40, pre=0.002):]
    x = tail_fade(x - x.mean(), 1.5, floor_db=-60, frac=0.3, depth_db=-24)
    return nsp.fade_in(x, 0.001)


if __name__ == "__main__":
    ranges = vel_ranges(LAYERS)
    xf = overlaps(ranges)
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
        lo, hi, xin, xout = xf[li]
        if li > 0:
            vel_lo = rms_of[(name, li - 1)] / rms
        else:
            vel_lo = rms / rms_of[(name, 1)]  # extrapolate the step to the next layer downwards
        vel_lo = float(min(max(vel_lo, 0.2), 0.97))
        k = names.index(name)
        klo = 0 if k == 0 else root - 1
        khi = 127 if k == len(names) - 1 else root + 1
        flags = nsp.UNDAMPED if root >= 90 else 0
        zones.append(nsp.Zone(i, klo, khi, root, lo, hi, tune=tunes.get(name, 0.0), vel_lo=vel_lo, flags=flags,
                              xf_in_hi=xin, xf_out_lo=xout))
    # release zones (format v2): played at note-off (or when the pedal lets the note go), quieter by the
    # mapping's rt_decay per second the note was held
    rel = []
    for name in names:
        root = nsp.midi_of(name)
        k = names.index(name)
        klo = 0 if k == 0 else root - 1
        khi = 127 if k == len(names) - 1 else root + 1
        if root <= 87:
            rt = 6.0 if root < 30 else 7.0 if root < 38 else 8.0 if root < 50 else 9.0
            rel.append((release_mix(name, root, "S"), klo, khi, root, 0, 44, 7.0, 0.3))
            rel.append((release_mix(name, root, "L"), klo, khi, root, 45, 127, rt, 0.35))
        else:
            rel.append((release_mix(name, root, None), klo, khi, root, 0, 127, 2.0, 0.3))
    for y, klo, khi, root, vlo, vhi, rt, vl in rel:
        i = len(samples)
        samples.append((nsp.encode_ogg(y * g, 5), 0, 0))
        zones.append(nsp.Zone(i, klo, khi, root, vlo, vhi, tune=tunes.get(names[[nsp.midi_of(n) for n in names].index(root)], 0.0),
                              vel_lo=vl, trigger=nsp.TRIG_RELEASE, rt_decay=rt))
    # pedal noises: two takes each of the pedal going down and up (-20 / -19 dB in the original mapping)
    for trig, takes, db in ((nsp.TRIG_PEDAL_DOWN, ("D1", "D2"), -20), (nsp.TRIG_PEDAL_UP, ("U1", "U2"), -19)):
        for ri, t in enumerate(takes):
            i = len(samples)
            samples.append((nsp.encode_ogg(pedal(t) * g * 10 ** (db / 20), 5), 0, 0))
            zones.append(nsp.Zone(i, 0, 127, 60, 0, 127, vel_lo=1.0, rr_count=2, rr_index=ri, flags=nsp.FIXED_PITCH, trigger=trig))
    size = nsp.write_pack(out, samples, zones, gain=1.0, flags=nsp.PACK_DAMPERS, auto_xfade=-1.0)
    secs = sum(len(r[3]) for r in res) / nsp.SR
    rsecs = sum(len(r[0]) for r in rel) / nsp.SR
    ch = 2 if STEREO else 1
    print(f"layers {LAYERS} -> velocity {ranges}")
    print(f"crossfades {xf}")
    print(f"{len(samples)} samples ({len(rel)} releases, {rsecs:.0f} s), {secs + rsecs:.0f} s of audio "
          f"({(secs + rsecs) * nsp.SR * 2 * ch / 1e6:.1f} MB as 16-bit), pack {size / 1e6:.2f} MB")
