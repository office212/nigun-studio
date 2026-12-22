#!/usr/bin/env python3
"""Round 7, second pass: organs, leads and pads across their range (R7ProbeSpec.range: single notes C3-C6
every 3 semitones, six chords of 3-4 notes at C3 / C4 / C5, then C4 at velocity 0.4 and 1.0).

  r7range.py <dir with <preset>__range.wav>

Columns: harsh per note (power 2-5 kHz minus 200 Hz-2 kHz, dB) at C3 / C4 / C5 / C6; 'top' = mean over
C5-C6 minus mean over C4-A4 (growth towards the top); harsh of the 4-note chords at C3/C4/C5; rough =
envelope modulation 20-150 Hz re the envelope's mean (dB; beating between partials) of the C4 4-note
chord; above-5k = power over 5 kHz re 200 Hz-2 kHz at C6; vel = centroid ratio and level difference
velocity 1.0 vs 0.4."""
import sys, glob, os
import numpy as np
from scipy.io import wavfile
from scipy.signal import butter, sosfiltfilt
SR = 48000
KEYS = list(range(48, 85, 3))
def load(p):
    sr, x = wavfile.read(p); x = x.astype(np.float64)
    if x.ndim == 2: x = x.mean(1)
    return x / 2 ** 31
def spec(x):
    n = 8192; w = np.hanning(n); acc = np.zeros(n // 2 + 1); k = 0
    for s in range(0, len(x) - n, n // 2): acc += np.abs(np.fft.rfft(x[s:s + n] * w)) ** 2; k += 1
    return np.fft.rfftfreq(n, 1 / SR), acc / max(k, 1)
def db(v): return 10 * np.log10(max(v, 1e-30))
def harsh(x, lo=2000, hi=5000):
    f, s = spec(x); return db(s[(f >= lo) & (f < hi)].sum()) - db(s[(f >= 200) & (f < 2000)].sum())
def rough(x):
    env = np.abs(x)
    sos = butter(4, 300, 'lowpass', fs=SR, output='sos'); env = sosfiltfilt(sos, env)
    env = env[::48]; fs = 1000
    E = np.abs(np.fft.rfft((env - env.mean()) * np.hanning(len(env)))) ** 2; f = np.fft.rfftfreq(len(env), 1 / fs)
    return db(E[(f >= 20) & (f < 150)].sum()) - db((env.mean() ** 2) * len(env) ** 2 * 0.375)
def cent(x):
    f, s = spec(x); return (f * s).sum() / s.sum()
def main():
    d = sys.argv[1]
    print('preset\tC3\tC4\tC5\tC6\ttop\tch3\tch4\tch5\trough\tabove5k\tvelcent\tveldb')
    for p in sorted(glob.glob(os.path.join(d, '*__range.wav'))):
        x = load(p); t = 0.0; h = []
        for k in KEYS:
            h.append(harsh(x[int((t + 0.1) * SR):int((t + 0.8) * SR)])); 
            if k == 84: c6 = x[int((t + 0.1) * SR):int((t + 0.8) * SR)]
            t += 1.2
        ch = []
        for i in range(6):
            seg = x[int((t + 0.2) * SR):int((t + 2.0) * SR)]
            if i % 2 == 1: ch.append(harsh(seg))
            if i == 3: r = rough(seg)
            t += 2.6
        a = x[int((t + 0.1) * SR):int((t + 1.0) * SR)]; t += 1.6
        b = x[int((t + 0.1) * SR):int((t + 1.0) * SR)]
        hk = dict(zip(KEYS, h))
        top = np.mean([hk[k] for k in (72, 75, 78, 81, 84)]) - np.mean([hk[k] for k in (60, 63, 66, 69)])
        print('%s\t%.1f\t%.1f\t%.1f\t%.1f\t%.1f\t%.1f\t%.1f\t%.1f\t%.1f\t%.1f\t%.2f\t%.1f' % (
            os.path.basename(p).split('__')[0], hk[48], hk[60], hk[72], hk[84], top, ch[0], ch[1], ch[2], r,
            harsh(c6, 5000, 16000), cent(b) / cent(a), db(np.mean(b ** 2)) - db(np.mean(a ** 2))))
main()
