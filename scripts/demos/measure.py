"""Loudness (EBU R128 integrated, LUFS), true peak (dBTP), loudness range and crest factor of WAV files.

usage: python3 measure.py file.wav ...   -> one line per file (tab separated)"""
import re
import subprocess
import sys

import numpy as np


def measure(path):
    r = subprocess.run(["ffmpeg", "-hide_banner", "-nostats", "-i", path, "-af", "ebur128=peak=true", "-f", "null", "-"],
                       capture_output=True, text=True).stderr
    summ = r[r.rfind("Summary:"):]
    lufs = float(re.search(r"I:\s+(-?[\d.]+|-inf) LUFS", summ).group(1))
    lra = float(re.search(r"LRA:\s+(-?[\d.]+) LU", summ).group(1))
    tp = re.search(r"Peak:\s+(-?[\d.]+|-inf) dBFS", summ).group(1)
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", path, "-f", "f32le", "-ac", "1", "-"], capture_output=True).stdout
    x = np.frombuffer(raw, np.float32)
    rms = np.sqrt(np.mean(x ** 2) + 1e-20)
    crest = 20 * np.log10(np.abs(x).max() / rms)
    return lufs, float(tp), lra, crest


if __name__ == "__main__":
    for p in sys.argv[1:]:
        lufs, tp, lra, crest = measure(p)
        print(f"{p}\t{lufs:.1f} LUFS\t{tp:+.1f} dBTP\tLRA {lra:.1f}\tcrest {crest:.1f} dB")
