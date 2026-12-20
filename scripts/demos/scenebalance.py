"""Melody over band, scene by scene (round 6): reads the takes SceneBalanceTest writes to
app/build/scene-balance/ (<scene>_mel.wav: the Play screen's instrument alone, <scene>_band.wav: the band
alone, both through the app with the master's compressor and limiter off) and measures, as
scripts/demos/mixmeasure.py does for the round-5 passages:
  - melody minus band loudness (BS.1770 gated, LU);
  - masking: in 100 ms frames and 1/3-octave bands 200 Hz-5 kHz where the melody is within 15 dB of its
    loudest band in that frame (and the frame is not among the quietest 30 %), the median melody-minus-band
    level (dB) and the share of those cells in which the band is louder (%).
usage: python3 -I scripts/demos/scenebalance.py [app/build/scene-balance] [markdown table out]"""
import glob, os, sys
import numpy as np
from scipy.io import wavfile
from scipy.signal import lfilter

SR = 48000
d = sys.argv[1] if len(sys.argv) > 1 else 'app/build/scene-balance'


def read(p):
    sr, x = wavfile.read(p)
    x = x.astype(np.float64) / 32768.0
    return x[:, 0], x[:, 1]


def kw(x):
    x = lfilter([1.53512485958697, -2.69169618940638, 1.19839281085285], [1.0, -1.69065929318241, 0.73248077421585], x)
    return lfilter([1.0, -2.0, 1.0], [1.0, -1.99004745483398, 0.99007225036621], x)


def lufs(L, R):
    a, b = kw(L), kw(R); blk, hop = 19200, 4800
    ms = np.array([np.mean(a[i:i + blk] ** 2) + np.mean(b[i:i + blk] ** 2) for i in range(0, len(a) - blk, hop)])
    ld = -0.691 + 10 * np.log10(ms + 1e-20); ms = ms[ld > -70]
    rel = -0.691 + 10 * np.log10(ms.mean()) - 10
    return -0.691 + 10 * np.log10(ms[-0.691 + 10 * np.log10(ms) > rel].mean())


def thirds(x, cs):
    N = 4800; f = np.fft.rfftfreq(N, 1 / SR); win = np.hanning(N)
    idx = [(f >= c / 2 ** (1 / 6)) & (f < c * 2 ** (1 / 6)) for c in cs]
    fr = []
    for i in range(0, len(x) - N, N):
        X = np.abs(np.fft.rfft(x[i:i + N] * win)) ** 2
        fr.append([10 * np.log10(X[m].sum() + 1e-20) for m in idx])
    return np.array(fr)


rows = []
for mel in sorted(glob.glob(os.path.join(d, '*_mel.wav'))):
    sc = os.path.basename(mel)[:-8]
    mL, mR = read(mel); bL, bR = read(os.path.join(d, sc + '_band.wav'))
    n = min(len(mL), len(bL)); mL, mR, bL, bR = mL[:n], mR[:n], bL[:n], bR[:n]
    cs = [200 * 2 ** (i / 3) for i in range(14)]
    M = thirds((mL + mR) / 2, cs); B = thirds((bL + bR) / 2, cs)
    act = (M > M.max(1, keepdims=True) - 15) & (M.max(1, keepdims=True) > np.percentile(M.max(1), 30))
    diff = (M - B)[act]
    rows.append((sc, lufs(mL, mR) - lufs(bL, bR), float(np.median(diff)), float(100 * np.mean(diff < 0))))
out = ['| Scene | Melody minus band (LU) | Masking: median melody minus band (dB) | Melody\'s own spectrum where the band is louder |',
       '|---|---|---|---|']
for sc, lu, med, pct in rows:
    out.append('| %s | %+.1f | %+.1f | %.1f %% |' % (sc, lu, med, pct))
print('\n'.join(out))
if len(sys.argv) > 2:
    open(sys.argv[2], 'w').write('\n'.join(out) + '\n')
