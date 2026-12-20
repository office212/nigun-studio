"""Builds the convolution-reverb spaces in app/src/main/assets/ir/ from measured impulse responses
with a CC BY 4.0 licence (sources, authors and DOIs in app/src/main/assets/THIRD_PARTY_ASSETS.md).

usage: python3 -I build_irs.py <downloads dir> <out dir>

The downloads dir holds the original files, unchanged, as published on Zenodo:
  QU_KEMAR_spirit.sofa      doi:10.5281/zenodo.160751   (Wierstorf, Geier; TU Berlin meeting room "Spirit")
  DetmoldSRIR_v01.zip       doi:10.5281/zenodo.4116247  (Amengual Gari, Sahin, Eddy, Kob; Detmold University of Music)
  aachen_irs.zip            doi:10.5281/zenodo.23312556 (Zerwas, Kayku; St. Nicholas Chapel, Aachen Cathedral)
                            (that record's impulse_responses.zip, renamed)

Processing, the same for every space unless noted: two channels (binaural pair as measured, or a
coincident stereo pair decoded from B-format), resampled to 48 kHz (polyphase), 30 Hz high-pass
(2nd order, zero phase) against rumble and DC, start trimmed 1 ms before the direct sound, the part
of the tail below the measurement's noise floor replaced by band-limited noise that continues each
octave band's measured decay (`extend_tail`), cut where the backwards-integrated energy reaches
-70 dB (or at a per-space maximum length) with a 25 % raised-cosine fade over the end, left/right late energy matched, and the pair
normalised to unit energy (sum of squares over both channels / 2 = 1), so the engine's send level
alone sets how loud each space is. Written as 32-bit float WAV.
"""
import io
import json
import os
import sys
import zipfile

import h5py
import numpy as np
import soundfile as sf
from scipy.signal import butter, resample_poly, sosfiltfilt

SR = 48000


def to48(x, fs):
    if fs == SR:
        return x
    from math import gcd
    g = gcd(SR, int(fs))
    return resample_poly(x, SR // g, int(fs) // g, axis=0)


def edc_db(x):
    e = (x ** 2).sum(axis=1)
    c = np.cumsum(e[::-1])[::-1]
    return 10 * np.log10(c / c[0] + 1e-30)


def noise_end(x):
    """First point where the smoothed energy envelope falls to 3x the noise floor (last 10 %)."""
    e = (x ** 2).sum(axis=1)
    nf = e[-len(e) // 10:].mean()
    w = int(0.02 * SR)
    sm = np.convolve(e, np.ones(w) / w, "same")
    pk = int(np.argmax(sm))
    idx = np.where(sm[pk:] < 3 * nf)[0]
    return pk + int(idx[0]) if len(idx) else len(e)


def t30(x):
    d = edc_db(x)
    t = np.arange(len(d)) / SR

    def at(v):
        i = np.where(d <= v)[0]
        return t[i[0]] if len(i) else np.nan
    return 2 * (at(-35) - at(-5)), 6 * at(-10)


BANDS = [63, 125, 250, 500, 1000, 2000, 4000, 8000, 16000]


def extend_tail(x, end, total, seed):
    """Replaces everything after `end` (where the decay meets the measurement's noise floor) by
    band-limited noise that continues each octave band's own measured decay. Per band: the decay
    rate is fitted on the backwards-integrated energy between -5 dB and the band's noise point, the
    level is matched over the 100 ms before `end`; a 60 ms crossfade joins measurement and
    continuation. Without this the tail would stop (or fade artificially) 20-40 dB above silence."""
    rng = np.random.default_rng(seed)
    n = total
    out = np.zeros((n, x.shape[1]))
    t = np.arange(n) / SR
    xf = np.zeros((n, x.shape[1])); xf[:min(len(x), n)] = x[:n]
    cf = int(0.06 * SR)
    w = np.clip((np.arange(n) - (end - cf)) / cf, 0, 1)            # 0 = measurement, 1 = continuation
    for c in range(x.shape[1]):
        for b in BANDS:
            lo, hi = b / np.sqrt(2), min(b * np.sqrt(2), 0.45 * SR)
            sos = butter(3, [lo, hi], btype="band", fs=SR, output="sos")
            xb = sosfiltfilt(sos, xf[:end, c])
            e = xb ** 2
            edc = np.cumsum(e[::-1])[::-1]; edc = 10 * np.log10(edc / edc[0] + 1e-30)
            i5 = int(np.argmax(edc <= -5)); i25 = int(np.argmax(edc <= -25))
            if i25 <= i5 + 10:
                i25 = len(edc) - 1
            slope = (edc[i25] - edc[i5]) / ((i25 - i5) / SR)            # dB per second (negative)
            slope = min(slope, -60.0 / 8.0)
            win = slice(max(0, end - int(0.1 * SR)), end)
            lvl = np.sqrt(np.mean(xb[win] ** 2))                        # rms at the join
            nb = sosfiltfilt(sos, rng.standard_normal(n))
            nb /= np.sqrt(np.mean(nb ** 2))
            env = lvl * 10 ** (slope * (t - (end - 0.05 * SR) / SR) / 20)
            out[:, c] += nb * env
    return xf * (1 - w[:, None]) + out * w[:, None]


def process(x, fs, name, max_s, shorten_to=None, t60_orig=None):
    x = to48(np.asarray(x, dtype=np.float64), fs)
    sos = butter(2, 30, btype="high", fs=SR, output="sos")
    x = sosfiltfilt(sos, x, axis=0)
    mag = np.abs(x).max(axis=1)
    on = int(np.argmax(mag > 0.1 * mag.max()))
    x = x[max(0, on - int(0.001 * SR)):]
    if shorten_to:
        # extra exponential decay: T60 from t60_orig to shorten_to (dB per second added)
        k = 60.0 / shorten_to - 60.0 / t60_orig
        t = np.arange(len(x)) / SR
        x = x * (10 ** (-k * t / 20))[:, None]
    end = min(noise_end(x), int(max_s * SR) - int(0.2 * SR))
    x = extend_tail(x, end, int(max_s * SR), seed=len(name))
    d = edc_db(x)
    i70 = np.where(d <= -70)[0]
    n = min(len(x), int(i70[0]) if len(i70) else len(x), int(max_s * SR))
    x = x[:n].copy()
    f = int(0.25 * n)
    x[n - f:] *= (0.5 + 0.5 * np.cos(np.linspace(0, np.pi, f)))[:, None]
    # match the late energy of the two channels (from 80 ms on), then unit energy
    late = x[int(0.08 * SR):]
    el, er = (late[:, 0] ** 2).sum(), (late[:, 1] ** 2).sum()
    g = np.sqrt(np.sqrt(er / el))
    x[:, 0] *= g
    x[:, 1] /= g
    x /= np.sqrt((x ** 2).sum() / 2)
    T, edt = t30(x)
    corr = float(np.corrcoef(x[int(0.08 * SR):, 0], x[int(0.08 * SR):, 1])[0, 1])
    info = dict(name=name, seconds=round(n / SR, 3), t30=round(float(T), 2), edt=round(float(edt), 2), lr_corr_late=round(corr, 2))
    print(json.dumps(info))
    return x.astype(np.float32), info


def bformat_pair(w, xx, y, az_deg=60.0, alpha=0.25):
    """Coincident pair of virtual first-order mics (alpha 0.25: hypercardioid-like, low late-field correlation)
    at +-az, rotated so the direct sound arrives from the front. FuMa: W is scaled by 1/sqrt(2)."""
    p = np.sqrt(2) * w
    n = int(0.002 * SR)
    on = int(np.argmax(np.abs(p) > 0.3 * np.abs(p).max()))
    seg = slice(on, on + n)
    az0 = np.arctan2((p[seg] * y[seg]).sum(), (p[seg] * xx[seg]).sum())
    out = []
    for s in (+1, -1):           # +az = left (Y points left)
        a = az0 + s * np.radians(az_deg)
        out.append(alpha * p + (1 - alpha) * (np.cos(a) * xx + np.sin(a) * y))
    return np.stack(out, axis=1), float(np.degrees(az0))


def main():
    src, out = sys.argv[1], sys.argv[2]
    os.makedirs(out, exist_ok=True)
    infos = []

    # Room: TU Berlin meeting room "Spirit", KEMAR facing the loudspeaker in front (2 m), 44.1 kHz
    with h5py.File(os.path.join(src, "QU_KEMAR_spirit.sofa"), "r") as f:
        fs = float(f["Data.SamplingRate"][0])
        view = f["ListenerView"][:, 0]
        head = int(np.argmin(np.abs(view - 90.0)))      # head turned to azimuth 90 deg = emitter 2 at (0, 2 m)
        ir = f["Data.IR"][head, :, 1, :].T              # (samples, 2 ears)
    x, i = process(ir, fs, "room", 1.0)
    sf.write(os.path.join(out, "room.wav"), x, SR, subtype="FLOAT"); infos.append(i)

    z = zipfile.ZipFile(os.path.join(src, "DetmoldSRIR_v01.zip"))

    def read(zf, name):
        d, fs = sf.read(io.BytesIO(zf.read(name)), always_2d=True)
        return d, fs

    # Small hall: Brahmssaal (~120 seats, 750 m3), dummy head, row 6 (R4)
    d, fs = read(z, "SetA_SingleSources/Data/Brahmssaal/DummyHead/C1S1R4.wav")
    x, i = process(d[:, :2], fs, "small_hall", 2.0)
    sf.write(os.path.join(out, "small_hall.wav"), x, SR, subtype="FLOAT"); infos.append(i)

    # Big hall: Detmold Konzerthaus (~600 seats, 4600 m3), dummy head, loudspeaker-orchestra sources
    # S1 and S4 summed (a source as wide as a band on stage), receiver R290 (audience)
    d1, fs = read(z, "SetC_DenseKH_LSOrchestra/Data/DummyHead/S1R290.wav")
    d4, _ = read(z, "SetC_DenseKH_LSOrchestra/Data/DummyHead/S4R290.wav")
    n = min(len(d1), len(d4))
    x, i = process(d1[:n, :2] + d4[:n, :2], fs, "big_hall", 2.6)
    sf.write(os.path.join(out, "big_hall.wav"), x, SR, subtype="FLOAT"); infos.append(i)

    # Stone sanctuary: St. Nicholas Chapel, Aachen Cathedral (late-Gothic stone chapel, 3050 m3,
    # T30 4.6 s), source S2 (apse, at the altar wall), receiver R7 (main hall); B-format decoded to a
    # coincident pair; decay shortened to 2.8 s (a 4.6 s tail drowns a band)
    za = zipfile.ZipFile(os.path.join(src, "aachen_irs.zip"))
    d, fs = read(za, "Nikolauskapelle_Source2_BRIR/S2-Do_R7.wav")
    pair, az0 = bformat_pair(d[:, 0], d[:, 1], d[:, 2])
    print("aachen direct sound azimuth %.0f deg" % az0)
    x, i = process(pair, fs, "stone", 4.0, shorten_to=2.8, t60_orig=4.6)
    sf.write(os.path.join(out, "stone.wav"), x, SR, subtype="FLOAT"); infos.append(i)

    with open(os.path.join(out, "ir_info.json"), "w") as f:
        json.dump(infos, f, indent=1)


if __name__ == "__main__":
    main()
