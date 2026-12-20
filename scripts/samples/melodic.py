"""Shared builder for multisampled melodic packs (round 4): strings, solo strings, winds, guitars, basses,
accordion and the partial oriental recordings. Each build_*.py script lists its source files (note,
velocity layer, round robin) and calls build().

Processing, the same for every instrument (only the parameters differ):
- decode to float at 48 kHz (soxr), mono average (stereo=True keeps both channels);
- start trimmed a little before the onset, DC removed, a 3 ms fade-in;
- the recording's pitch measured (YIN, then the spectrum's harmonic near 700 Hz for the fine tuning) and
  checked against the expected note: a mismatch of more than 0.6 semitone stops the build, so a library's
  octave convention can never silently map a sample to the wrong key; the cents go into the zone (+-35);
- sustained instruments (mode "loop"): a sustain loop of at least `loop_min` seconds chosen by waveform
  correlation inside the steady part, with a baked equal-power crossfade, so a held note never ends;
- plucked and struck instruments (mode "ring"): the natural decay kept until it falls `floor_db` under the
  note's peak (or `max_s`), then an exponential fade that continues the decay, so nothing is chopped;
- levels: notes evened out across the keyboard on their loudest layer (at most +-6 dB, smoothed over
  neighbours) while every softer layer keeps its recorded distance below the loudest one; one global
  gain to a common peak;
- velocity: each layer gets a contiguous velocity range; the gain at the bottom of a range is the
  level of the layer below (measured), so velocity is continuous in level and the layer change is a
  change of timbre;
- round robins kept as alternatives of a zone (rrCount/rrIndex), levelled to each other;
- Ogg Vorbis at the pack's quality."""
import os
from multiprocessing import Pool

import numpy as np

import nsp

SR = nsp.SR


def dc_block(x):
    """Removes DC and sub-sonic rumble (first-order high-pass at 15 Hz)."""
    from scipy.signal import lfilter
    k = np.exp(-2 * np.pi * 15 / SR)
    return lfilter([1, -1], [1, -k], x, axis=0).astype(np.float32)


def tail_fade(x, max_s, floor_db=-60.0, frac=0.3, depth_db=-30.0):
    env = nsp.envelope_db(x)
    above = np.where(env > floor_db)[0]
    end = (above[-1] + 1) * int(0.05 * SR) if len(above) else len(x)
    end = min(end, int(max_s * SR), len(x))
    y = x[:end].copy()
    f = max(1, int(frac * end))
    g = 10 ** (np.linspace(0, depth_db, f) / 20)
    z = min(int(0.03 * SR), f)
    g[-z:] *= np.cos(np.linspace(0, np.pi / 2, z)) ** 2
    if y.ndim == 1:
        y[end - f:] *= g
    else:
        y[end - f:] *= g[:, None]
    return y


def hps_f0(x, start_s=0.15, dur_s=1.5, fmin=25.0, fmax=2500.0, n_h=4):
    """Fundamental by the harmonic product spectrum of the long-term average spectrum (robust where the
    fundamental is weak, e.g. an open violin G with strong upper partials)."""
    m = x if x.ndim == 1 else x.mean(axis=1)
    a = int(start_s * SR)
    seg = m[a: a + int(dur_s * SR)]
    n = 16384
    if len(seg) < n // 2:
        return 0.0
    acc = np.zeros(n // 2 + 1)
    w = np.hanning(min(n, len(seg)))
    for i in range(0, max(1, len(seg) - len(w)), len(w) // 2):
        acc += np.abs(np.fft.rfft(seg[i: i + len(w)] * w, n))
    lg = np.log(acc + 1e-9)
    fr = np.fft.rfftfreq(n, 1 / SR)
    hps = lg.copy()
    for h in range(2, n_h + 1):
        d = lg[::h]
        hps[: len(d)] += d
        hps[len(d):] = -1e9
    lo, hi = np.searchsorted(fr, fmin), np.searchsorted(fr, fmax / n_h * 2)
    if hi <= lo + 2:
        return 0.0
    k = lo + int(np.argmax(hps[lo:hi]))
    return float(fr[k])


def fine_cents(x, midi, start_s, dur_s):
    """Deviation of a recording from `midi` in cents: the autocorrelation peak near the expected period
    (+-70 cents), parabolic refinement. Accurate for low notes, where spectral bins are too coarse, and
    blind to the stretched upper partials of strings. None when there is no clear peak."""
    m = x if x.ndim == 1 else x.mean(axis=1)
    a = int(start_s * SR)
    seg = m[a: a + int(dur_s * SR)].astype(np.float64)
    seg = seg - seg.mean()
    f0 = 440 * 2 ** ((midi - 69) / 12)
    period = SR / f0
    if len(seg) < 4 * period:
        return None
    n = len(seg)
    sp = np.fft.rfft(seg, 2 * n)
    ac = np.fft.irfft(sp * np.conj(sp))[:n]
    ac = ac / (np.arange(n, 0, -1))  # unbiased
    lo = max(2, int(period * 2 ** (-0.7 / 12)) - 1)
    hi = min(n - 2, int(period * 2 ** (0.7 / 12)) + 2)
    if hi <= lo + 2:
        return None
    k = lo + int(np.argmax(ac[lo:hi]))
    if k <= lo or k >= hi - 1 or ac[k] < 0.25 * ac[0]:
        return None
    y0, y1, y2 = ac[k - 1], ac[k], ac[k + 1]
    den = y0 - 2 * y1 + y2
    d = 0.5 * (y0 - y2) / den if den != 0 else 0.0
    return float(1200 * np.log2(period / (k + d)))


def harmonic_fit(x, midi, start_s=0.15, dur_s=1.0):
    """Fraction of the strongest spectral peaks (within 30 dB of the top) that sit on the harmonic series
    of `midi` (+-3 %). A recording of that note scores near 1 even when its fundamental is missing; the
    note a semitone away scores far lower."""
    m = x if x.ndim == 1 else x.mean(axis=1)
    a = int(start_s * SR)
    seg = m[a: a + int(dur_s * SR)]
    n = 16384
    if len(seg) < 4096:
        return 0.0
    acc = np.zeros(n // 2 + 1)
    w = np.hanning(min(n, len(seg)))
    for i in range(0, max(1, len(seg) - len(w)), len(w) // 2):
        acc += np.abs(np.fft.rfft(seg[i: i + len(w)] * w, n))
    fr = np.fft.rfftfreq(n, 1 / SR)
    pk = [i for i in range(2, len(acc) - 2) if acc[i] >= acc[i - 1] and acc[i] >= acc[i + 1] and acc[i] >= acc[i - 2]
          and acc[i] >= acc[i + 2] and fr[i] > 20]
    pk = sorted(pk, key=lambda i: -acc[i])[:12]
    pk = [i for i in pk if acc[i] > acc[pk[0]] * 10 ** (-30 / 20)]
    f0 = 440 * 2 ** ((midi - 69) / 12)
    ok = 0
    for i in pk:
        r = fr[i] / f0
        if r >= 0.97 and abs(r - round(r)) < 0.03 * max(1, round(r)) ** 0.5:
            ok += 1
    return ok / max(1, len(pk))


def measure_midi(x, expect):
    """Measured pitch as a fractional MIDI number, the candidate (YIN, long-term spectrum) nearest `expect`."""
    cands = []
    for st, du in ((0.08, 0.2), (0.25, 0.35), (0.5, 0.35), (0.8, 0.35)):
        f = nsp.yin_f0(x, start_s=st, dur_s=du, fmin=25, fmax=2500)
        if f > 0:
            cands.append(69 + 12 * np.log2(f / 440))
    f = nsp.ltas_f0(x, start_s=0.2, dur_s=1.2, fmin=25, fmax=2500, rel=0.15)
    if f > 0:
        cands.append(69 + 12 * np.log2(f / 440))
    f = hps_f0(x)
    if f > 0:
        cands.append(69 + 12 * np.log2(f / 440))
    if not cands:
        return None
    return min(cands, key=lambda m: abs(m - expect))


def attack_end(x, ls, le):
    """Where a legato transition should enter a sustained recording (frames): past the attack, i.e. after
    the level has first risen to within 4 dB of the sustain (the loop's median level) and after an
    overshoot right after it (within 150 ms) has settled, plus 20 ms; between 30 and 250 ms, and before the
    loop start. (A later swell or vibrato is part of the note, not of the attack.)"""
    m = np.abs(x if x.ndim == 1 else x.mean(axis=1))
    hop = int(0.005 * SR)
    k = len(m) // hop
    env = 20 * np.log10(np.sqrt((m[: k * hop].reshape(k, hop) ** 2).mean(axis=1)) + 1e-9)
    a, b = ls // hop, max(ls // hop + 1, le // hop)
    ref = float(np.median(env[a:b]))
    pre = env[: max(1, a)]
    reach = np.where(pre >= ref - 4)[0]
    first = int(reach[0]) if len(reach) else a
    win = pre[first: first + 30]
    over = np.where(win > ref + 3)[0]
    end = first + (int(over[-1]) + 1 if len(over) else 0)
    f = (end + 4) * hop
    return int(min(max(f, int(0.03 * SR)), int(0.25 * SR), max(int(0.03 * SR), ls - int(0.01 * SR))))


def process_release(job):
    """A release sample (string stop, key or valve noise): onset-trimmed by 2 ms, DC removed, natural decay
    kept to -60 dB (or rel_max_s) with a short fade."""
    e, opt = job
    x = nsp.load(e["file"], channels=2 if opt.get("stereo") else 1)
    if "start_s" in e:
        x = x[int(e["start_s"] * SR): int(e["end_s"] * SR) if e.get("end_s") else None]
    x = x[nsp.onset(x, rel_db=-40, pre=0.002):]
    x = dc_block(x)
    x = tail_fade(x, opt.get("rel_max_s", 1.5), floor_db=-60, frac=0.3, depth_db=-24)
    x = nsp.fade_in(x, 0.001)
    return dict(e, audio=x.astype(np.float32))


def _process(job):
    e, opt = job
    x = nsp.load(e["file"], channels=2 if opt.get("stereo") else 1)
    if x.ndim > 1 and len(x) == 0:
        raise RuntimeError(e["file"])
    if "start_s" in e:
        x = x[int(e["start_s"] * SR): int(e["end_s"] * SR) if e.get("end_s") else None]
    o = nsp.onset(x, rel_db=opt.get("onset_db", -35), pre=opt.get("pre", 0.004))
    x = dc_block(x[o:])
    root = e["root"]
    meas = None
    if opt.get("check_pitch", True):
        meas = measure_midi(x, root)
        if meas is not None and abs(meas - root) > opt.get("pitch_tol", 0.6):
            hf = harmonic_fit(x, root)
            if hf >= 0.8 and hf > harmonic_fit(x, root + 1) + 0.2 and hf > harmonic_fit(x, root - 1) + 0.2:
                meas = float(root)  # the partials are those of the expected note (its fundamental is weak)
        if (meas is None or abs(meas - root) > opt.get("pitch_tol", 0.6)) and opt.get("skip_bad_pitch"):
            return None
    ls = le = 0
    if opt["mode"] == "loop":
        m = x if x.ndim == 1 else x.mean(axis=1)
        env = nsp.envelope_db(m)
        med = float(np.median(env[int(0.3 / 0.05): int(1.5 / 0.05)])) if len(env) > 30 else float(np.median(env))
        sus = np.where(env > med - opt.get("sus_drop_db", 9))[0]
        sus_end = min(sus[-1] * 0.05 - 0.15, opt.get("loop_end_max", 8.0)) if len(sus) else len(x) / SR - 0.2
        start = opt.get("loop_start", 0.6)
        if sus_end - start < opt.get("loop_min", 1.0) + 0.3:
            start = max(0.25, sus_end - opt.get("loop_min", 1.0) - 0.4)
        r = nsp.find_loop(x, root, start, sus_end, min_len_s=min(opt.get("loop_min", 1.0), (sus_end - start) * 0.6),
                          xfade_s=opt.get("xfade", 0.15))
        if r is None:
            raise AssertionError(f"{e['file']}: no loop found in {start:.2f}-{sus_end:.2f}")
        x, ls, le, corr = r
        e = dict(e, loop_corr=corr, legato_offset=attack_end(x, ls, le))
    elif opt["mode"] == "ring":
        x = tail_fade(x, opt.get("max_s", 6.0) * e.get("len_mul", 1.0), floor_db=opt.get("floor_db", -60),
                      frac=opt.get("fade_frac", 0.3), depth_db=opt.get("fade_db", -30))
    # tuning, measured where the note is heard longest: inside the loop for sustained notes, 0.25-0.85 s
    # in for plucked ones; on the fundamental or a low harmonic, never on high partials: the upper
    # partials of strings are stretched sharp (inharmonicity) and made the basses play 15 cents flat
    tune = 0.0
    if opt.get("tune", True):
        f0 = 440 * 2 ** ((root - 69) / 12)
        target = min(700.0, 2 * f0) if f0 < 350 else f0
        if le > ls:
            t0, du = ls / SR, (le - ls) / SR
        else:
            t0, du = opt.get("tune_window", (min(0.25, len(x) / SR / 4), min(0.6, len(x) / SR / 2)))
        # autocorrelation around the period (exact for low notes, blind to stretched upper partials; with
        # vibrato it gives the mean pitch); the spectrum's harmonic only if that finds no clear peak
        if e.get("cents") is not None:
            t = float(e["cents"])  # the caller measured it (e.g. the median of a pitch track over a held note)
        else:
            t = fine_cents(x, root, t0, max(du, 0.3))
            if t is None:
                t = nsp.harmonic_cents(x, root, start_s=t0, dur_s=max(du, 0.35), target_hz=target)
        if t == 0.0 and meas is not None:
            t = (meas - root) * 100
        tune = float(np.clip(t, -opt.get("tune_max", 35), opt.get("tune_max", 35)))
    x = nsp.fade_in(x, opt.get("fade_in", 0.003))
    m = x if x.ndim == 1 else x.mean(axis=1)
    a, b = int(opt.get("level_from", 0.05) * SR), int(opt.get("level_to", 0.6) * SR)
    rms = float(np.sqrt(np.mean(m[a:b] ** 2))) + 1e-9
    # octave proof: the partials must sit on the harmonic series of the mapped note (fit near 1) and not
    # on that of the octave above (which would mean the file sounds an octave higher than mapped)
    fit = (harmonic_fit(x, root, 0.1, 0.8), harmonic_fit(x, root + 12, 0.1, 0.8), harmonic_fit(x, root - 12, 0.1, 0.8)) \
        if opt.get("check_pitch", True) else None
    return dict(e, audio=x.astype(np.float32), tune=tune, ls=ls, le=le, rms=rms, meas=meas, fit=fit)


def build(out, entries, opt, threads=3, verbose=True):
    """entries: dicts with file, root (MIDI), layer (0 = softest), rr (0..), optional lo/hi keys, len_mul.
    opt: mode ("loop" | "ring" | "oneshot"), quality, peak (dBFS), pack_gain, layers (velocity ranges
    list or None for even split) ... see _process. Returns the list of processed entries."""
    rel_entries = [e for e in entries if e.get("trigger") == "release"]
    entries = [e for e in entries if e.get("trigger") != "release"]
    with Pool(threads) as pool:
        res = pool.map(_process, [(e, opt) for e in entries])
        rel = pool.map(process_release, [(e, opt) for e in rel_entries])
    res = [r for r in res if r is not None]
    # pitch check: every note must be verified on at least one of its layers / round robins (a soft or
    # very short take can fool the pitch tracker, a wrongly named file fails on all of them)
    if opt.get("check_pitch", True):
        tol = opt.get("pitch_tol", 0.6)
        for root in sorted(set(r["root"] for r in res)):
            ms = [r["meas"] for r in res if r["root"] == root and r["meas"] is not None]
            octv = opt.get("octave_tolerant")
            dist = (lambda m: abs((m - root + 6) % 12 - 6)) if octv else (lambda m: abs(m - root))
            fits = [r["fit"] for r in res if r["root"] == root and r.get("fit")]
            if not opt.get("octave_check", True):
                fits = [(1.0, 0.0, 0.0)]
            # a file an octave above its mapping fits root+12 as well as root; one an octave below fits root
            # only half as well as root-12 (every other partial)
            fmin = opt.get("fit_min", 0.5)
            delta = opt.get("fit_delta", min(0.2, fmin / 2))
            if not any(a >= fmin and b <= a - delta and a >= 0.75 * c for a, b, c in fits) and opt.get("drop_unproven"):
                print(f"  dropped MIDI {root}: its octave is not proven by its partials {fits}")
                res = [r for r in res if r["root"] != root]
                continue
            if not any(a >= fmin and b <= a - delta and a >= 0.75 * c for a, b, c in fits):
                raise AssertionError(f"MIDI {root}: partials do not prove the octave (fit at root / octave above / octave below: {fits}) "
                                     f"({[os.path.basename(r['file']) for r in res if r['root'] == root]})")
            if not any(dist(m) <= tol for m in ms):
                raise AssertionError(f"MIDI {root}: no take measures within {tol} semitone: {ms} "
                                     f"({[os.path.basename(r['file']) for r in res if r['root'] == root]})")
    nl = max(r["layer"] for r in res) + 1
    roots = sorted(set(r["root"] for r in res))
    top = {}
    for r in res:
        if r["layer"] == max(q["layer"] for q in res if q["root"] == r["root"]):
            top.setdefault(r["root"], []).append(r["rms"])
    # even out notes on their loudest layer (median over round robins), smoothed over neighbours
    lv = np.array([np.median(top[k]) for k in roots])
    target = float(np.median(lv))
    corr = np.clip(target / lv, 10 ** (-opt.get("even_db", 6) / 20), 10 ** (opt.get("even_db", 6) / 20))
    if len(corr) > 2 and opt.get("smooth", True):
        lc = np.log(corr)
        lc = np.convolve(np.pad(lc, 1, mode="edge"), [0.25, 0.5, 0.25], mode="valid")
        corr = np.exp(lc)
    cmap = dict(zip(roots, corr))
    for r in res:
        g = cmap[r["root"]] * r.get("gain", 1.0)
        r["audio"] = r["audio"] * g
        r["rms"] *= g
    # round robins of one cell: level them to each other (they should differ in detail, not in level)
    cells = {}
    for r in res:
        cells.setdefault((r["root"], r["layer"], r.get("lo"), r.get("hi")), []).append(r)
    for c in cells.values():
        if len(c) > 1:
            m = float(np.mean([r["rms"] for r in c]))
            for r in c:
                k = float(np.clip(m / r["rms"], 0.6, 1.7))
                r["audio"] = r["audio"] * k
                r["rms"] *= k
    # a layer recorded hardly louder than the one below (the steel guitar's p and mf differ by 1 dB, in
    # brightness only) is raised to at least min_step_db above it, so velocity always also means level
    # ... and a soft layer recorded far below the next (the solo violin's p is 22 dB under its f) is raised
    # to max_step_db under it, so the level does not jump at the layer change
    big = opt.get("max_step_db", 15.0)
    for root in roots:
        ls_ = sorted(set(r["layer"] for r in res if r["root"] == root))
        for a, b in reversed(list(zip(ls_, ls_[1:]))):
            la = np.mean([r["rms"] for r in res if r["root"] == root and r["layer"] == a])
            lb = np.mean([r["rms"] for r in res if r["root"] == root and r["layer"] == b])
            if la < lb * 10 ** (-big / 20):
                k = lb * 10 ** (-big / 20) / la
                for r in res:
                    if r["root"] == root and r["layer"] == a:
                        r["audio"] = r["audio"] * k
                        r["rms"] *= k
    step = opt.get("min_step_db")
    if step:
        for root in roots:
            ls_ = sorted(set(r["layer"] for r in res if r["root"] == root))
            for a, b in zip(ls_, ls_[1:]):
                la = np.mean([r["rms"] for r in res if r["root"] == root and r["layer"] == a])
                lb = np.mean([r["rms"] for r in res if r["root"] == root and r["layer"] == b])
                need = la * 10 ** (step / 20)
                if lb < need:
                    k = need / lb
                    for r in res:
                        if r["root"] == root and r["layer"] == b:
                            r["audio"] = r["audio"] * k
                            r["rms"] *= k
    peak = max(float(np.abs(r["audio"]).max()) for r in res)
    g = 10 ** (opt.get("peak", -1.0) / 20) / peak
    vr = opt.get("vel_ranges") or [(round(i * 128 / nl), round((i + 1) * 128 / nl) - 1) for i in range(nl)]
    # layer levels per root (mean over round robins) for the velocity curve
    lvl = {}
    for r in res:
        lvl.setdefault((r["root"], r["layer"]), []).append(r["rms"])
    lvl = {k: float(np.mean(v)) for k, v in lvl.items()}
    order = sorted(range(len(res)), key=lambda i: (res[i]["root"], res[i]["layer"], res[i].get("rr", 0)))
    res = [res[i] for i in order]
    # release samples: the same scaling as the attacks of their note (evening and global gain), plus their
    # own recorded level difference (gain_db, from the library's mapping)
    for r in rel:
        near = min(roots, key=lambda k: abs(k - r["root"]))
        r["audio"] = r["audio"] * float(cmap[near]) * 10 ** (r.get("gain_db", 0.0) / 20)
    with Pool(threads) as pool:
        oggs = pool.starmap(nsp.encode_ogg, [(r["audio"] * g, opt.get("quality", 4)) for r in res])
        rel_oggs = pool.starmap(nsp.encode_ogg, [(r["audio"] * g, opt.get("quality", 4)) for r in rel])
    samples, zones = [], []
    for i, (r, ogg) in enumerate(zip(res, oggs)):
        samples.append((ogg, r["ls"], r["le"]))
    for i, r in enumerate(res):
        k = roots.index(r["root"])
        lo = r.get("lo", 0 if k == 0 else (roots[k - 1] + r["root"]) // 2 + 1)
        hi = r.get("hi", 127 if k == len(roots) - 1 else (r["root"] + roots[k + 1]) // 2)
        layers_here = sorted(set(q["layer"] for q in res if q["root"] == r["root"]))
        li = r["layer"]
        # a note recorded with fewer layers stretches its layers over the whole velocity range
        idx = layers_here.index(li)
        vlo = vr[li][0] if idx > 0 else 0
        vhi = vr[li][1] if idx < len(layers_here) - 1 else 127
        if idx + 1 < len(layers_here):
            vhi = vr[layers_here[idx + 1]][0] - 1
        own = lvl[(r["root"], li)]
        if idx > 0:
            vel_lo = lvl[(r["root"], layers_here[idx - 1])] / own
        elif len(layers_here) > 1:
            vel_lo = own / lvl[(r["root"], layers_here[1])]
        else:
            vel_lo = opt.get("vel_lo_single", 0.35)
        vel_lo = float(np.clip(vel_lo, 0.15, 0.97))
        rrs = sorted(set(q.get("rr", 0) for q in res if q["root"] == r["root"] and q["layer"] == li
                         and q.get("lo") == r.get("lo")))
        zones.append(nsp.Zone(i, lo, hi, r["root"], vlo, vhi, tune=r["tune"], vel_lo=vel_lo, rr_count=len(rrs),
                              rr_index=rrs.index(r.get("rr", 0)), flags=opt.get("flags", 0), pan=r.get("pan", 0.0),
                              legato_offset=r.get("legato_offset", 0) if opt.get("legato_offsets", True) else 0))
    tune_of = {}
    for r in res:
        tune_of.setdefault(r["root"], []).append(r["tune"])
    for r, ogg in zip(rel, rel_oggs):
        i = len(samples)
        samples.append((ogg, 0, 0))
        near = min(roots, key=lambda k: abs(k - r["root"]))
        k = roots.index(near)
        lo = 0 if k == 0 else (roots[k - 1] + near) // 2 + 1
        hi = 127 if k == len(roots) - 1 else (near + roots[k + 1]) // 2
        rr_n = len([q for q in rel if q["root"] == r["root"] and q.get("vel", (0, 127)) == r.get("vel", (0, 127))])
        vlo, vhi = r.get("vel", (0, 127))
        zones.append(nsp.Zone(i, lo, hi, near, vlo, vhi, tune=float(np.mean(tune_of[near])), vel_lo=opt.get("rel_vel_lo", 0.3),
                              rr_count=rr_n, rr_index=r.get("rr", 0), flags=nsp.FIXED_PITCH if r.get("fixed") else 0,
                              trigger=nsp.TRIG_RELEASE, rt_decay=r.get("rt_decay", 0.0)))
    size = nsp.write_pack(out, samples, zones, gain=opt.get("pack_gain", 1.0), flags=opt.get("pack_flags", 0),
                          auto_xfade=opt.get("auto_xfade", 0.0))
    secs = sum(len(r["audio"]) * (r["audio"].shape[1] if r["audio"].ndim > 1 else 1) for r in res) / SR
    if verbose:
        for r in res:
            extra = f" loop {r['ls'] / SR:.2f}-{r['le'] / SR:.2f} corr {r.get('loop_corr', 0):.3f}" if r["le"] else f" len {len(r['audio']) / SR:.2f}s"
            print(f"  {os.path.basename(r['file'])[:44]:44s} root {r['root']:3d} L{r['layer']} rr{r.get('rr', 0)} "
                  f"meas {r['meas'] if r['meas'] is None else round(r['meas'], 2)} tune {r['tune']:+5.1f}{extra}")
        print(f"{os.path.basename(out)}: {len(samples)} samples, {len(zones)} zones, roots {roots[0]}-{roots[-1]} ({len(roots)}), "
              f"{nl} layers {vr}, {secs:.0f} s mono-equivalent ({secs * SR * 2 / 1e6:.1f} MB decoded), pack {size / 1e6:.2f} MB")
    return res
