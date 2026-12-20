"""Click detector used for docs/ORIENTAL_MODELS.md: an isolated second-difference spike (|x[n] - 2x[n-1]
+ x[n-2]| over 5x the largest one within 1..20 ms on either side, and above 2e-4) is a discontinuity, not
a plucked attack (a pluck's sharp edge recurs every period). Same rule as engine-tests' clickCount().

usage: python3 -I clicks.py file.wav ...   -> clicks per file (left channel), with times"""
import sys

import numpy as np
from scipy.io import wavfile
from scipy.ndimage import maximum_filter1d

SR = 48000


def clicks(x, thr=5.0, floor=2e-4):
    d2 = np.abs(np.diff(x, 2))
    w = int(0.019 * SR)
    g = int(0.001 * SR)
    left = maximum_filter1d(d2, size=w, origin=(w - 1) // 2)
    left = np.concatenate([np.zeros(g), left[:-g]])
    right = maximum_filter1d(d2, size=w, origin=-(w // 2))
    right = np.concatenate([right[g:], np.zeros(g)])
    hits = np.where((d2 > thr * np.maximum(left, right)) & (d2 > floor))[0]
    out = []
    for h in hits:
        if not out or h - out[-1] > 240:
            out.append(int(h))
    return out


if __name__ == "__main__":
    for p in sys.argv[1:]:
        sr, x = wavfile.read(p)
        x = x.astype(np.float64)
        if np.max(np.abs(x)) > 2:
            x = x / 2 ** 31
        c = clicks(x[:, 0] if x.ndim > 1 else x)
        print(f"{p}\t{len(c)} clicks\t" + " ".join(f"{h / SR:.3f}s" for h in c[:10]))
