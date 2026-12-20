"""Oriental model lab (docs/ORIENTAL_MODELS.md): renders probes (velocity ladder, 8 repeated strokes,
long notes in four registers) and a short idiomatic phrase for one preset through render_spec (built
against any engine tree, see scripts/demos/CMakeLists.txt) and measures them: level and centroid per
velocity, stroke-to-stroke variation, T60, release, attack, noise-to-harmonic ratio, pitch against the
maqam table, inharmonicity, harmonic profile, clicks, dynamic range, stereo correlation.

usage: NIGUN_PRESETS=app/build/sound-demos/presets.dump \
       python3 -I scripts/oriental/lab.py <render_spec build dir> <out dir> <preset> [probe|phrase|all] [PARAM=value ...]
(presets.dump is written by OrientalDemoExportTest)"""
import json
import os
import subprocess
import sys

import numpy as np
from scipy.ndimage import maximum_filter1d
from scipy.io import wavfile

SR = 48000
PPQ = 960
HERE = os.path.dirname(os.path.abspath(__file__))


def load_presets():
    pres = {}
    cur = None
    for line in open(os.environ.get("NIGUN_PRESETS", os.path.join(HERE, "presets.dump"))):
        a = line.split()
        if a[0] == "preset":
            cur = a[1]
            pres[cur] = {}
        else:
            pres[cur][a[1]] = float(a[2])
    return pres


RAST = [0] * 12
RAST[4] = -50
RAST[11] = -50
BAYATI = [0] * 12   # on D: E half-flat
BAYATI[4] = -50


def spec(name, tempo, notes, params, tuning=RAST, bars=None, master=None):
    end = max(t + l for t, l, k, v in notes)
    ticks = end + PPQ // 2
    s = f"demo {name} {tempo} {ticks} {' '.join(str(c) for c in tuning)}\n"
    m = {"MASTERING_ON": 0, "LIMITER_ON": 0}
    if master is not None:
        m = master
    for k, v in m.items():
        s += f"master {k} {v}\n"
    s += "track 0 x\n"
    for k, v in params.items():
        s += f"param {k} {v}\n"
    for t, l, k, v in sorted(notes):
        s += f"note {int(t)} {int(l)} {k} {v}\n"
    return s + "end\n"


def beats(b):
    return int(round(b * PPQ))


# ---------------------------------------------------------------- phrases
def phrase_notes(kind):
    n = []
    if kind == "oud":
        # Rast taqsim-like line with a risha tremolo on the G and low C answers
        seq = [(60, 0, .5, .85), (62, .5, .5, .7), (64, 1, 1, .8), (65, 2, .5, .7), (67, 2.5, 1.5, .9),
               (65, 4, .25, .6), (64, 4.25, .25, .6), (62, 4.5, .5, .7), (64, 5, .5, .75), (60, 5.5, 1.5, .8),
               (67, 7, .5, .8), (69, 7.5, .5, .75), (70, 8, .5, .8), (71, 8.5, .5, .75), (72, 9, 2, .95),
               (71, 11, .25, .6), (69, 11.25, .25, .6), (67, 11.5, 1, .75), (48, 12.5, .5, .95), (60, 13, 2, .85)]
        for i in range(12):
            seq.append((67, 15.5 + i * 0.125, 0.12, .8 if i % 2 == 0 else .55))
        seq += [(48, 17, 2.5, .9), (55, 17.02, 2.5, .8), (60, 17.04, 2.5, .8)]
        n = seq
    elif kind == "qanun":
        sc = [60, 62, 64, 65, 67, 69, 71, 72, 74, 76, 77, 79]
        n = [(k, i * .25, .3, .75) for i, k in enumerate(sc)]
        n += [(k, 3 + i * .25, .3, .7) for i, k in enumerate(reversed(sc))]
        n += [(72, 6 + i * .0625, .07, .85 if i % 2 == 0 else .6) for i in range(24)]   # tremolo
        n += [(60, 7.5 + i * .25, .3, .8) for i in range(1)]
        # octave doubling (both hands), as qanun players do
        for i, k in enumerate([67, 65, 64, 62, 60]):
            n += [(k, 8 + i * .5, .5, .8), (k - 12, 8 + i * .5, .5, .7)]
        n += [(k, 11 + i * .06, 2.5, .85) for i, k in enumerate([48, 55, 60, 64, 67])]
    elif kind == "ney":   # Bayati on D, long breathy notes, legato steps
        n = [(62, 0, 2.2, .7), (64, 2, 1.1, .75), (65, 3, 1.1, .8), (67, 4, 3, .85),
             (65, 7, .55, .7), (64, 7.5, .55, .65), (62, 8, 2, .75),
             (69, 10.5, 1.6, .9), (67, 12, .6, .7), (65, 12.5, .6, .7), (64, 13, .6, .7), (62, 13.5, 3, .75)]
    elif kind == "violin":   # Rast, tarab slides: overlapping notes (legato) in mono presets
        n = [(67, 0, 1.6, .8), (69, 1.5, .6, .75), (71, 2, 1.1, .8), (72, 3, 2.1, .85),
             (71, 5, .55, .7), (69, 5.5, .55, .7), (67, 6, 1.5, .8),
             (60, 8, 1.0, .75), (64, 9, 1.0, .8), (67, 10, 2.5, .9), (65, 12.6, .5, .7), (64, 13.1, .5, .7), (62, 13.6, .5, .7),
             (60, 14.1, 2.5, .8)]
    elif kind == "santur":
        sc = [62, 64, 65, 67, 69, 70, 72, 74]
        n = [(k, i * .25, .25, .75) for i, k in enumerate(sc)]
        n += [(69, 2.5 + i * .0625, .07, .8 if i % 2 == 0 else .6) for i in range(24)]
        n += [(k, 4.5 + i * .5, .5, .8) for i, k in enumerate([74, 72, 70, 69, 67, 65, 64, 62])]
    elif kind == "buzuq":
        n = [(k, i * .5, .45, .8) for i, k in enumerate([60, 62, 64, 65, 67, 65, 64, 62, 60])]
        n += [(60, 5 + i * .125, .12, .8 if i % 2 == 0 else .55) for i in range(16)]
    return [(beats(t), beats(l), k, v) for k, t, l, v in n]


def probe_notes(center):
    """velocity ladder, repeats, register notes; returns notes and a list of (label, onset tick, len ticks, key, vel)"""
    ev = []
    t = 0.0
    for v in (0.2, 0.4, 0.6, 0.8, 1.0):
        ev.append(("vel%.1f" % v, t, 2.0, center, v))
        t += 2.5
    for i in range(8):
        ev.append(("rep%d" % i, t, 1.2, center, 0.8))
        t += 1.5
    for k in (center - 12, center, center + 12, center + 19):
        ev.append(("reg%d" % k, t, 4.0, k, 0.8))
        t += 6.0
    notes = [(beats(a), beats(l), k, v) for _, a, l, k, v in ev]
    return notes, [(lab, beats(a), beats(l), k, v) for lab, a, l, k, v in ev]


# ---------------------------------------------------------------- analysis
def env_db(x, hop=480):
    n = len(x) // hop
    e = np.sqrt(np.mean(x[: n * hop].reshape(n, hop) ** 2, axis=1) + 1e-20)
    return 20 * np.log10(e + 1e-12)


def clicks(x, thr=5.0, floor=2e-4):
    """isolated second-difference spikes: |d2| over thr x the largest |d2| within 1..20 ms either side"""
    d2 = np.abs(np.diff(x, 2))
    w = int(0.019 * SR)
    g = int(0.001 * SR)
    left = maximum_filter1d(d2, size=w, origin=(w - 1) // 2)   # window ending at i
    left = np.concatenate([np.zeros(g), left[:-g]])
    right = maximum_filter1d(d2, size=w, origin=-(w // 2))
    right = np.concatenate([right[g:], np.zeros(g)])
    ref = np.maximum(left, right)
    hits = np.where((d2 > thr * ref) & (d2 > floor))[0]
    # merge hits closer than 5 ms
    out = []
    for h in hits:
        if not out or h - out[-1] > 240:
            out.append(int(h))
    return out, d2


def centroid(x):
    if len(x) < 64:
        return 0.0
    X = np.abs(np.fft.rfft(x * np.hanning(len(x))))
    f = np.fft.rfftfreq(len(x), 1 / SR)
    m = (f > 40) & (f < 16000)
    return float(np.sum(f[m] * X[m]) / (np.sum(X[m]) + 1e-20))


def band_profile(x, nb=20):
    X = np.abs(np.fft.rfft(x * np.hanning(len(x)))) ** 2
    f = np.fft.rfftfreq(len(x), 1 / SR)
    edges = np.geomspace(60, 16000, nb + 1)
    return np.array([10 * np.log10(np.sum(X[(f >= a) & (f < b)]) + 1e-20) for a, b in zip(edges[:-1], edges[1:])])


def f0_of(key, tuning):
    return 440 * 2 ** ((key + tuning[key % 12] / 100 - 69) / 12)


def harmonics(x, f0, nh=10):
    N = len(x)
    X = np.abs(np.fft.rfft(x * np.hanning(N)))
    f = np.fft.rfftfreq(N, 1 / SR)
    amps, freqs = [], []
    for h in range(1, nh + 1):
        fc = h * f0
        if fc > 20000:
            break
        m = (f > fc * 0.97) & (f < fc * 1.03)
        if not m.any():
            break
        i = np.argmax(X * m)
        a, b, c = X[i - 1], X[i], X[i + 1]
        p = 0.5 * (a - c) / (a - 2 * b + c + 1e-20)
        freqs.append((i + p) * SR / N)
        amps.append(b)
    amps = np.array(amps)
    return 20 * np.log10(amps / (amps[0] + 1e-20) + 1e-12), np.array(freqs)


def nhr_db(x, f0):
    """noise-to-harmonic ratio: energy outside +-3 % bands around the harmonics vs inside (60 Hz-12 kHz)"""
    N = len(x)
    X = np.abs(np.fft.rfft(x * np.hanning(N))) ** 2
    f = np.fft.rfftfreq(N, 1 / SR)
    band = (f > 60) & (f < 12000)
    hm = np.zeros_like(band)
    h = 1
    while h * f0 < 12000:
        hm |= np.abs(f - h * f0) < max(0.03 * f0, 6.0)
        h += 1
    return 10 * np.log10(np.sum(X[band & ~hm]) / (np.sum(X[band & hm]) + 1e-20) + 1e-20)


def t60(e, start):
    """decay time from the dB envelope (10 ms hops) after the peak near start: fit -5..-35 dB below the peak"""
    seg = e[start:]
    if len(seg) < 10:
        return float("nan")
    pk = int(np.argmax(seg[:30]))
    p = seg[pk]
    s = seg[pk:]
    i0 = np.argmax(s < p - 5)
    i1 = np.argmax(s < p - 35)
    if i1 <= i0 + 3:
        i1 = len(s) - 1
        if i1 <= i0 + 3:
            return float("nan")
    y = s[i0:i1]
    sl = np.polyfit(np.arange(len(y)) * 0.01, y, 1)[0]
    return -60 / sl if sl < 0 else float("inf")


def attack_ms(x):
    e = np.sqrt(np.convolve(x ** 2, np.ones(48) / 48, mode="same"))
    pk = np.max(e[: int(0.5 * SR)])
    i10 = np.argmax(e > 0.1 * pk)
    i90 = np.argmax(e > 0.9 * pk)
    return (i90 - i10) / SR * 1000


def analyse_probe(L, events, tuning, kind):
    res = {}
    e = env_db(L)
    rows = []
    spt = SR * 60 / (120 * PPQ)   # probes rendered at 120 bpm
    pieces = {}
    for lab, on, ln, key, vel in events:
        a = int(on * spt)
        b = int((on + ln) * spt)
        seg = L[a: a + int(0.25 * SR)]
        pieces[lab] = (a, b, key, vel)
    # velocity ladder
    vl = []
    for v in (0.2, 0.4, 0.6, 0.8, 1.0):
        a, b, key, vel = pieces["vel%.1f" % v]
        s = L[a: a + int(0.3 * SR)]
        vl.append((v, 20 * np.log10(np.max(np.abs(s)) + 1e-9), 20 * np.log10(np.sqrt(np.mean(s ** 2)) + 1e-9), centroid(s)))
    res["velocity"] = vl
    # repeats
    reps = []
    for i in range(8):
        a, b, key, vel = pieces["rep%d" % i]
        s = L[a: a + int(0.15 * SR)]
        reps.append((20 * np.log10(np.sqrt(np.mean(s ** 2)) + 1e-9), centroid(s), band_profile(s), s[: int(0.05 * SR)]))
    lv = np.array([r[0] for r in reps])
    ce = np.array([r[1] for r in reps])
    prof = np.array([r[2] for r in reps])
    dprof = [np.sqrt(np.mean((prof[i] - prof[j]) ** 2)) for i in range(8) for j in range(i + 1, 8)]
    corr = []
    for i in range(7):
        x, y = reps[i][3], reps[i + 1][3]
        c = np.max(np.abs(np.correlate(x, y, "full"))) / (np.sqrt(np.sum(x * x) * np.sum(y * y)) + 1e-20)
        corr.append(c)
    res["repeat"] = dict(level_sd_db=float(np.std(lv)), centroid_sd_pct=float(np.std(ce) / np.mean(ce) * 100),
                         profile_diff_db=float(np.mean(dprof)), waveform_corr=float(np.mean(corr)))
    # registers
    regs = []
    for lab in [k for k in pieces if k.startswith("reg")]:
        a, b, key, vel = pieces[lab]
        f0 = f0_of(key, tuning)
        hold = (b - a) / SR
        st = a + int(0.3 * SR)
        s = L[st: st + int(0.5 * SR)]
        hd, fr = harmonics(s, f0, 10)
        inh = float(np.median([1200 * np.log2(fr[k] / ((k + 1) * fr[0])) for k in range(1, min(6, len(fr)))])) if len(fr) > 2 else 0
        meas = fr[0] if len(fr) else 0
        cents = 1200 * np.log2(meas / f0) if meas > 0 else 999
        regs.append(dict(key=key, t60=t60(e, a // 480), attack=attack_ms(L[a: a + int(0.6 * SR)]), nhr=nhr_db(s, f0),
                         centroid=centroid(s), h=[round(float(v), 1) for v in hd[:8]], inharm_cents=inh, pitch_cents=cents,
                         rel_t60=t60(e, b // 480), tail300=float(e[b // 480 + 30] - np.max(e[a // 480: a // 480 + 30]))))
    res["registers"] = regs
    return res


def analyse_clicks(L):
    hits, d2 = clicks(L)
    return [(h / SR, float(d2[h])) for h in hits]


def report(res):
    out = []
    out.append("velocity: " + "  ".join(f"v{v:.1f}: pk {pk:+.1f} dB, rms {r:+.1f}, cent {c:.0f} Hz" for v, pk, r, c in res["velocity"]))
    r = res["repeat"]
    out.append(f"repeats (8x same note, vel .8): level sd {r['level_sd_db']:.2f} dB, centroid sd {r['centroid_sd_pct']:.1f} %, "
               f"band-profile diff {r['profile_diff_db']:.2f} dB, waveform corr {r['waveform_corr']:.3f}")
    for g in res["registers"]:
        out.append(f"note {g['key']}: T60 {g['t60']:.2f} s, release T60 {g['rel_t60']:.2f} s, 300ms after off {g['tail300']:+.0f} dB, attack {g['attack']:.1f} ms, NHR {g['nhr']:+.1f} dB, "
                   f"centroid {g['centroid']:.0f} Hz, pitch {g['pitch_cents']:+.2f} c, inharm(2-6) {g['inharm_cents']:+.2f} c, H1..8 dB {g['h']}")
    return "\n".join(out)


PROBE_CENTER = {"world.oud": 55, "oud.taqsim": 55, "oud.turkish": 57, "oud.iraqi": 52, "world.qanun": 64, "qanun.bright": 64,
                "wind.ney": 67, "ney.turkish": 67, "kawala": 69, "violin.arabic": 64, "violin.arabic.tarab": 64, "kamancheh": 64,
                "rebab": 62, "santur": 64, "santur.felt": 64, "buzuq": 60, "saz": 60, "saz.cura": 72, "mizmar": 64,
                "world.bouzouki": 60, "cello.arabic": 48}
PHRASE = {"world.oud": "oud", "oud.taqsim": "oud", "oud.turkish": "oud", "oud.iraqi": "oud", "world.qanun": "qanun",
          "qanun.bright": "qanun", "wind.ney": "ney", "ney.turkish": "ney", "kawala": "ney", "violin.arabic": "violin",
          "violin.arabic.tarab": "violin", "kamancheh": "violin", "rebab": "violin", "santur": "santur", "santur.felt": "santur",
          "buzuq": "buzuq", "saz": "buzuq", "saz.cura": "buzuq", "mizmar": "ney", "world.bouzouki": "buzuq", "cello.arabic": "violin"}


def render(build, outdir, specs):
    os.makedirs(outdir, exist_ok=True)
    path = os.path.join(outdir, "lab.spec")
    open(path, "w").write("".join(specs))
    subprocess.run([os.path.join(build, "render_spec"), path, outdir], check=True, capture_output=True)


def read(p):
    sr, x = wavfile.read(p)
    x = x.astype(np.float64)
    if x.dtype != np.float64 or np.max(np.abs(x)) > 2:
        x = x / 2 ** 31
    return x[:, 0], x[:, 1]


def main():
    build, outdir, preset = sys.argv[1], sys.argv[2], sys.argv[3]
    what = sys.argv[4] if len(sys.argv) > 4 else "all"
    pres = load_presets()
    params = dict(pres[preset])
    for kv in sys.argv[5:]:
        k, v = kv.split("=")
        params[k] = float(v)
    tuning = BAYATI if PHRASE[preset] == "ney" else RAST
    tag = preset.replace(".", "_")
    specs = []
    probe_params = dict(params)
    for k in ("REV_ON", "DLY_ON", "CHO_ON"):
        probe_params[k] = 0.0
    probe_params["LFO_PITCH"] = 0.0
    pn, pev = probe_notes(PROBE_CENTER[preset])
    if what in ("probe", "all"):
        specs.append(spec(tag + "_probe", 120, pn, probe_params, tuning))
    if what in ("phrase", "all"):
        tempo = 84 if PHRASE[preset] != "qanun" else 96
        specs.append(spec(tag + "_phrase", tempo, phrase_notes(PHRASE[preset]), params, tuning))
        specs.append(spec(tag + "_dry", tempo, phrase_notes(PHRASE[preset]), probe_params, tuning))
    render(build, outdir, specs)
    if what in ("probe", "all"):
        L, R = read(os.path.join(outdir, tag + "_probe.wav"))
        res = analyse_probe(L, pev, tuning, preset)
        print(report(res))
        c = analyse_clicks(L)
        print(f"probe clicks: {len(c)} " + " ".join(f"{t:.3f}s" for t, _ in c[:12]))
        json.dump(res, open(os.path.join(outdir, tag + "_probe.json"), "w"), default=lambda o: o.tolist() if hasattr(o, "tolist") else str(o))
    if what in ("phrase", "all"):
        L, R = read(os.path.join(outdir, tag + "_dry.wav"))
        c = analyse_clicks(L)
        e = env_db(L)
        act = e[e > -70]
        pk = 20 * np.log10(np.max(np.abs(L)) + 1e-12)
        print(f"phrase (dry): peak {pk:+.1f} dBFS, 10 ms RMS p95 {np.percentile(act, 95):+.1f} dB, p10 {np.percentile(act, 10):+.1f} dB, "
              f"range {np.percentile(act, 95) - np.percentile(act, 10):.1f} dB, centroid {centroid(L[: 10 * SR]):.0f} Hz, "
              f"L/R corr {np.corrcoef(L, R)[0, 1]:.3f}, clicks {len(c)} " + " ".join(f"{t:.3f}s" for t, _ in c[:12]))


if __name__ == "__main__":
    main()
