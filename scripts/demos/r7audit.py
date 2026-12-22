#!/usr/bin/env python3
"""Round 7 sound audit: measures the probe renders of R7ProbeSpec (render_spec output, one WAV per
<preset>__<probe>) and prints one TSV row per preset. The same measurements as SoundQualityR7Test,
offline, so any engine build (this tree, a release) can be measured the same way.

  r7audit.py <dir with WAVs> [presets...]  >  audit.tsv

Columns (all from the app's own engine renders; nothing here is a listening judgement):
  harsh     phrase: power 2-5 kHz minus power 200 Hz-2 kHz (dB). Higher = more upper-mid edge.
  air       phrase: power 8-16 kHz minus 200 Hz-2 kHz (dB).
  corr      phrase: L/R correlation (1 = mono).
  side      phrase: side minus mid power (dB).
  repvar    rep: mean over third-octaves (100 Hz-12 kHz, within 40 dB of the loudest) of the standard
            deviation across 8 identical hits of their level in the first 150 ms (dB). 0 = machine gun.
  replev    rep: standard deviation of the 8 hits' level (dB).
  click     rep: median over hits of the 1 ms RMS peak above 5 kHz in the first 10 ms minus the
            broadband RMS of the first 150 ms (dB). High = a click on the attack.
  relclick  held: power above 4 kHz in the 25 ms after the note-off minus the 25 ms before (dB).
            > 0 = the release adds high-frequency energy (a click or a cut).
  rel40     held: time from the note-off until the level is 40 dB down (ms; the tail, insert reverb included).
  velcent   vel: spectral centroid at velocity 1.0 over velocity 0.3 (first 0.4 s; ratio).
  veldb     vel: level difference velocity 1.0 minus 0.3 (dB).
  vibdep    held: vibrato depth, half peak-to-peak of the fundamental's pitch, 0.8-2.4 s (cents).
  vibrate   held: vibrato rate (Hz) from the pitch track's zero crossings.
  inharm    high: power not within +-3 % of a harmonic of the played note, relative to all (dB), 0.3-1.4 s.
  inharmhf  high: the same, above 5 kHz only, relative to all (dB). Aliasing lands here.
"""
import sys, os, glob
import numpy as np
from scipy.io import wavfile
from scipy.signal import butter, sosfilt

SR = 48000

def load(path):
    sr, x = wavfile.read(path)
    assert sr == SR
    if x.dtype.kind == 'i':
        x = x.astype(np.float64) / (2 ** (8 * x.dtype.itemsize - 1))
    else:
        x = x.astype(np.float64)
    if x.ndim == 1:
        x = np.stack([x, x], 1)
    return x

def db(p):
    return 10 * np.log10(max(p, 1e-20))

def band_power(seg, lo, hi):
    n = len(seg)
    w = np.hanning(n)
    s = np.abs(np.fft.rfft(seg * w)) ** 2
    f = np.fft.rfftfreq(n, 1 / SR)
    return s[(f >= lo) & (f < hi)].sum()

def ltas(x, n=4096):
    hop = n // 2
    w = np.hanning(n)
    acc = np.zeros(n // 2 + 1); k = 0
    for s in range(0, len(x) - n, hop):
        acc += np.abs(np.fft.rfft(x[s:s + n] * w)) ** 2; k += 1
    return np.fft.rfftfreq(n, 1 / SR), acc / max(k, 1)

def thirds(x, lo=100, hi=12000):
    f, s = ltas(x, 2048) if len(x) >= 2048 else ltas(np.pad(x, (0, 2048 - len(x))), 2048)
    out = []
    fc = lo
    while fc < hi:
        a, b = fc / 2 ** (1 / 6), fc * 2 ** (1 / 6)
        out.append(db(s[(f >= a) & (f < b)].sum()))
        fc *= 2 ** (1 / 3)
    return np.array(out)

def one_band(x, a, b):
    sos = butter(4, [a, b], 'bandpass', fs=SR, output='sos') if b < SR / 2 else butter(4, a, 'highpass', fs=SR, output='sos')
    return sosfilt(sos, x)

def measure(d, pid):
    r = {}
    ph = os.path.join(d, f'{pid}__phrase.wav')
    drum = not os.path.exists(ph)
    if not drum:
        x = load(ph)
        m = x.mean(1)
        f, s = ltas(m)
        e = lambda a, b: s[(f >= a) & (f < b)].sum()
        r['harsh'] = db(e(2000, 5000)) - db(e(200, 2000))
        r['air'] = db(e(8000, 16000)) - db(e(200, 2000))
        L, R = x[:, 0], x[:, 1]
        r['corr'] = float(np.dot(L, R) / np.sqrt(np.dot(L, L) * np.dot(R, R) + 1e-20))
        mid, side = (L + R) / 2, (L - R) / 2
        r['side'] = db(np.dot(side, side)) - db(np.dot(mid, mid))
    # repeats
    x = load(os.path.join(d, f'{pid}__rep.wav')).mean(1)
    hp = sosfilt(butter(4, 5000, 'highpass', fs=SR, output='sos'), x)
    nh = (len(x) - SR) // (SR // 2)
    hits = range(nh) if drum else range(8)
    spec, lev, clk = [], [], []
    for i in hits:
        s0 = i * SR // 2
        seg = x[s0:s0 + int(0.15 * SR)]
        if np.sqrt(np.mean(seg ** 2)) < 1e-5:
            continue
        spec.append(thirds(seg)); lev.append(db(np.mean(seg ** 2)))
        h = hp[s0:s0 + int(0.01 * SR)]
        env = [np.mean(h[j:j + 48] ** 2) for j in range(0, len(h) - 48, 24)]
        clk.append(db(max(env)) - db(np.mean(seg ** 2)))
    spec = np.array(spec)
    if drum:   # 8 hits per stroke: variation within each group of 8
        v, lv = [], []
        for g in range(0, len(spec) - 7, 8):
            sp = spec[g:g + 8]; top = sp.mean(0).max()
            keep = sp.mean(0) > top - 40
            v.append(sp[:, keep].std(0).mean()); lv.append(np.std(lev[g:g + 8]))
        r['repvar'] = float(np.mean(v)); r['replev'] = float(np.mean(lv))
    else:
        top = spec.mean(0).max(); keep = spec.mean(0) > top - 40
        r['repvar'] = float(spec[:, keep].std(0).mean()); r['replev'] = float(np.std(lev))
    r['click'] = float(np.median(clk))
    if drum:
        return r
    # held
    x = load(os.path.join(d, f'{pid}__held.wav')).mean(1)
    off = int(2.5 * SR)
    h4 = sosfilt(butter(4, 4000, 'highpass', fs=SR, output='sos'), x)
    w = int(0.025 * SR)
    r['relclick'] = db(np.mean(h4[off:off + w] ** 2)) - db(np.mean(h4[off - w:off] ** 2))
    ref = db(np.mean(x[off - int(0.1 * SR):off] ** 2))
    t40 = None
    for j in range(off, len(x) - 480, 480):
        if db(np.mean(x[j:j + 480] ** 2)) < ref - 40:
            t40 = (j - off) / SR * 1000; break
    r['rel40'] = t40 if t40 is not None else 9999
    # vibrato: track the strongest of the first 3 partials by STFT peak interpolation
    seg = x[int(0.8 * SR):int(2.4 * SR)]
    f, s = ltas(seg, 8192)
    k0 = np.argmax(s[(f > 60) & (f < 3000)]) + np.searchsorted(f, 60.0001)
    fp = f[k0]
    N, hop = 4096, 240
    win = np.hanning(N)
    track = []
    for s0 in range(0, len(seg) - N, hop):
        X = np.abs(np.fft.rfft(seg[s0:s0 + N] * win, 4 * N))
        ff = np.fft.rfftfreq(4 * N, 1 / SR)
        lo, hi = np.searchsorted(ff, fp * 0.94), np.searchsorted(ff, fp * 1.06)
        k = lo + np.argmax(X[lo:hi])
        a, b, c = np.log(X[k - 1] + 1e-20), np.log(X[k] + 1e-20), np.log(X[k + 1] + 1e-20)
        dd = 0.5 * (a - c) / (a - 2 * b + c) if (a - 2 * b + c) != 0 else 0
        track.append((k + dd) * SR / (4 * N))
    tr = 1200 * np.log2(np.array(track) / np.median(track))
    tr = tr - np.convolve(tr, np.ones(41) / 41, mode='same')  # remove drift slower than ~1 Hz
    core = tr[20:-20]
    r['vibdep'] = float((np.percentile(core, 95) - np.percentile(core, 5)) / 2)
    zc = np.sum(np.diff(np.sign(core)) != 0)
    r['vibrate'] = float(zc / 2 / (len(core) * hop / SR))
    # velocity
    x = load(os.path.join(d, f'{pid}__vel.wav')).mean(1)
    def cent(seg):
        f, s = ltas(seg, 4096)
        return float((f * s).sum() / (s.sum() + 1e-20))
    a = x[0:int(0.4 * SR)]; b = x[int(1.5 * SR):int(1.9 * SR)]
    r['velcent'] = cent(b) / max(cent(a), 1e-9)
    r['veldb'] = db(np.mean(b ** 2)) - db(np.mean(a ** 2))
    # high note: energy off the harmonic series
    x = load(os.path.join(d, f'{pid}__high.wav')).mean(1)
    seg = x[int(0.3 * SR):int(1.4 * SR)]
    f, s = ltas(seg, 16384)
    # the played pitch: strongest peak near the expected f0 is not known here; take the f0 from the
    # lowest strong peak (within 30 dB of the max) to stay key-agnostic
    strong = np.where(s > s.max() * 1e-3)[0]
    pk = [k for k in strong if 1 <= k < len(s) - 1 and s[k] >= s[k - 1] and s[k] >= s[k + 1] and f[k] > 50]
    f0 = f[pk[0]] if pk else 100.0
    # refine f0 by the 1st peak's parabolic interpolation
    harm = np.zeros_like(s, dtype=bool)
    hmax = int(20000 / f0)
    for h in range(1, hmax + 1):
        harm |= np.abs(f - h * f0) <= 0.03 * h * f0 + 6
    tot = s.sum()
    r['inharm'] = db(s[~harm].sum()) - db(tot)
    r['inharmhf'] = db(s[(~harm) & (f > 5000)].sum()) - db(tot)
    return r

COLS = ['harsh', 'air', 'corr', 'side', 'repvar', 'replev', 'click', 'relclick', 'rel40', 'velcent', 'veldb', 'vibdep', 'vibrate', 'inharm', 'inharmhf']

def main():
    d = sys.argv[1]
    ids = sys.argv[2:] or sorted({os.path.basename(p).split('__')[0] for p in glob.glob(os.path.join(d, '*__rep.wav'))})
    print('preset\t' + '\t'.join(COLS))
    for pid in ids:
        r = measure(d, pid)
        print(pid + '\t' + '\t'.join(('%.2f' % r[c]) if c in r else '-' for c in COLS))

if __name__ == '__main__':
    main()
