"""Loudness-matched A/B (round 5): every side of a passage is brought to the same integrated loudness
(ITU-R BS.1770-4, gated), -18 LUFS by default, by a plain gain; if any side would then peak above
-1 dBTP (4x oversampled true peak), the whole passage (every side) is set lower by the same amount,
so the sides stay matched and nothing is limited or clipped. Writes the matched WAVs and prints a
table: passage, side, measured LUFS / dBTP before matching, gain applied, LUFS / dBTP after.

usage: loudmatch.py <target LUFS> <out dir> <side>=<dir with WAVs> [<side>=<dir> ...]
(passages are the WAV names common to all sides)"""
import os, sys, numpy as np
from scipy.io import wavfile
from scipy.signal import lfilter, resample_poly

SR = 48000


def read(p):
    sr, x = wavfile.read(p)
    x = x.astype(np.float64)
    if x.ndim == 1: x = x[:, None]
    if np.max(np.abs(x)) > 2: x = x / 2 ** 31 if np.max(np.abs(x)) > 40000 else x / 32768
    if sr != SR: x = resample_poly(x, SR, sr, axis=0)
    return x


def lufs(x):
    b1, a1 = [1.53512485958697, -2.69169618940638, 1.19839281085285], [1.0, -1.69065929318241, 0.73248077421585]
    b2, a2 = [1.0, -2.0, 1.0], [1.0, -1.99004745483398, 0.99007225036621]
    y = lfilter(b2, a2, lfilter(b1, a1, x, axis=0), axis=0)
    blk, hop = int(0.4 * SR), int(0.1 * SR)
    z = np.array([np.sum(np.mean(y[i:i + blk] ** 2, axis=0)) for i in range(0, len(y) - blk, hop)])
    if len(z) == 0: return -120.0
    l = -0.691 + 10 * np.log10(z + 1e-20)
    z = z[l > -70]
    rel = -0.691 + 10 * np.log10(np.mean(z) + 1e-20) - 10
    z = z[-0.691 + 10 * np.log10(z + 1e-20) > rel]
    return -0.691 + 10 * np.log10(np.mean(z) + 1e-20)


def true_peak(x):
    return 20 * np.log10(np.max(np.abs(resample_poly(x, 4, 1, axis=0))) + 1e-12)


def main():
    target = float(sys.argv[1]); out = sys.argv[2]
    sides = [a.split('=', 1) for a in sys.argv[3:]]
    names = sorted(set.intersection(*[{f[:-4] for f in os.listdir(d) if f.endswith('.wav')} for _, d in sides]))
    os.makedirs(out, exist_ok=True)
    print('| Passage | Side | Before matching: LUFS / dBTP | Gain | Matched: LUFS / dBTP |')
    print('|---|---|---|---|---|')
    for n in names:
        xs = {s: read(os.path.join(d, n + '.wav')) for s, d in sides}
        meas = {s: (lufs(x), true_peak(x)) for s, x in xs.items()}
        t = target
        worst = max(tp + (target - l) for l, tp in meas.values())
        if worst > -1.0: t = target - (worst + 1.0)   # peak-safe: lower the whole passage
        for s, x in xs.items():
            g = t - meas[s][0]
            y = x * 10 ** (g / 20)
            wavfile.write(os.path.join(out, '%s-%s.wav' % (n, s)), SR, y.astype(np.float32))
            print('| %s | %s | %.1f / %.1f | %+.1f dB | %.1f / %.1f |' % (n, s, meas[s][0], meas[s][1], g, lufs(y), true_peak(y)))


if __name__ == '__main__':
    main()
