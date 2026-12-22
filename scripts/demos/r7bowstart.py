#!/usr/bin/env python3
"""Round 7, second pass: the bowed model's start. Measures render_spec output of R7ProbeSpec.bowStart
(<preset>__bowstart.wav: 6 pitches x 3 velocities, each a stroke on a silent string at cell*2.0 s and
the same note re-bowed at cell*2.0+0.5 s while it rings) and, when present, <preset>__rep.wav.

  r7bowstart.py <dir> [--detail]

Per stroke, 80-300 ms after its onset: levels of partials 1-6 at the played pitch (peak within +-3 %).
An OCTAVE stroke is one whose period has halved: the 1st partial more than 10 dB under the 2nd AND the
odd partials (1, 3, 5) together more than 10 dB under the even ones (2, 4, 6).
Printed per preset: octave strokes (silent / ringing, of 18 each), the worst 1st-minus-2nd and
odd-minus-even (dB), the level spread of the rep probe's 8 identical strokes (std, dB, first 150 ms).
"""
import sys, os, glob
import numpy as np
from scipy.io import wavfile

SR = 48000
OFFS = [-12, -7, 0, 5, 12, 17]
VELS = [0.4, 0.6, 0.8]

def load(p):
    sr, x = wavfile.read(p)
    x = x.astype(np.float64)
    if x.ndim == 2: x = x.mean(1)
    return x / 2 ** 31

def register(spec_note):
    return spec_note

def partials(seg, f0):
    n = 1 << 16
    S = np.abs(np.fft.rfft(seg * np.hanning(len(seg)), n)) ** 2
    f = np.fft.rfftfreq(n, 1 / SR)
    out = []
    for h in range(1, 7):
        m = (f > h * f0 * 0.97) & (f < h * f0 * 1.03)
        out.append(10 * np.log10(S[m].max() + 1e-30) if m.any() else -300)
    return np.array(out)

def notes_from_spec(spec, pid):
    """(onset seconds, key, velocity) of the bowstart demo, from the spec (120 BPM, 960 ticks/beat)."""
    out, on = [], False
    for l in open(spec):
        t = l.split()
        if not t: continue
        if t[0] == 'demo': on = t[1] == pid + '__bowstart'
        elif on and t[0] == 'note': out.append((int(t[1]) / 1920.0, int(t[3]), float(t[4])))
    return out

def main():
    d = sys.argv[1]; spec = sys.argv[2]; detail = '--detail' in sys.argv
    print('preset\toctave_silent\toctave_ringing\tworst_h1_minus_h2\tworst_odd_minus_even\trep_level_sd')
    for f in sorted(glob.glob(os.path.join(d, '*__bowstart.wav'))):
        pid = os.path.basename(f).split('__')[0]
        x = load(f)
        ns = notes_from_spec(spec, pid)
        octs = [0, 0]; w12, woe = 99, 99
        for i, (t0, key, vel) in enumerate(ns):
            ring = i % 2
            f0 = 440 * 2 ** ((key - 69) / 12)
            a, b = int((t0 + 0.08) * SR), int((t0 + 0.30) * SR)
            h = partials(x[a:b], f0)
            p = 10 ** (h / 10)
            d12 = h[0] - h[1]
            doe = 10 * np.log10((p[0] + p[2] + p[4]) / (p[1] + p[3] + p[5]))
            bad = d12 < -10 and doe < -10
            octs[ring] += bad
            w12 = min(w12, d12); woe = min(woe, doe)
            if detail and (bad or d12 < -6):
                print('   %s key %d vel %.1f %s: H1-H2 %.1f odd-even %.1f%s' % (pid, key, vel, 'ringing' if ring else 'silent', d12, doe, '  OCTAVE' if bad else ''))
        rep = os.path.join(d, pid + '__rep.wav')
        sd = '-'
        if os.path.exists(rep):
            y = load(rep)
            lv = [10 * np.log10(np.mean(y[k * SR // 2:k * SR // 2 + int(0.15 * SR)] ** 2)) for k in range(8)]
            sd = '%.2f' % np.std(lv)
        print('%s\t%d/18\t%d/18\t%.1f\t%.1f\t%s' % (pid, octs[0], octs[1], w12, woe, sd))

if __name__ == '__main__':
    main()
