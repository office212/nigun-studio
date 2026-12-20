"""Shared helpers for building Nigun sample packs (.nsp): audio I/O through ffmpeg, trimming, loop
finding with a baked crossfade, pitch measurement, Ogg Vorbis encoding and the pack writer.

The pack format is documented in app/src/main/cpp/engine/SampleSet.h. Requires numpy and ffmpeg
(with libvorbis and the soxr resampler)."""
import os
import struct
import subprocess
import tempfile

import numpy as np

SR = 48000


def load(path, channels=1):
    """Decodes any audio file to float32 at 48 kHz (soxr). channels=1 averages to mono."""
    cmd = ["ffmpeg", "-v", "error", "-i", path, "-af", "aresample=48000:resampler=soxr:precision=28",
           "-f", "f32le", "-ac", str(channels), "-"]
    raw = subprocess.run(cmd, check=True, capture_output=True).stdout
    x = np.frombuffer(raw, dtype=np.float32).copy()
    return x.reshape(-1, channels) if channels > 1 else x


def db(x):
    return 20 * np.log10(max(float(x), 1e-12))


def onset(x, rel_db=-40.0, pre=0.002):
    """Index a little before the first sample above rel_db relative to the peak."""
    m = np.abs(x) if x.ndim == 1 else np.abs(x).max(axis=1)
    thr = m.max() * 10 ** (rel_db / 20)
    i = int(np.argmax(m > thr))
    return max(0, i - int(pre * SR))


def envelope_db(x, win=0.05):
    m = x if x.ndim == 1 else x.mean(axis=1)
    n = int(win * SR)
    k = len(m) // n
    e = np.sqrt((m[: k * n].reshape(k, n) ** 2).mean(axis=1) + 1e-20)
    return 20 * np.log10(e / e.max())


def trim_tail(x, max_s, floor_db=-60.0, fade_s=None):
    """Cuts where the level stays below floor_db (relative to the loudest 50 ms) or at max_s, with a
    smooth fade over the last part so nothing clicks."""
    env = envelope_db(x)
    below = np.where(env > floor_db)[0]
    end = (below[-1] + 1) * int(0.05 * SR) if len(below) else len(x)
    end = min(end, int(max_s * SR), len(x))
    y = x[:end].copy()
    f = int((fade_s if fade_s else min(0.3 * end / SR, 1.5)) * SR)
    f = min(f, end)
    w = np.cos(np.linspace(0, np.pi / 2, f)) ** 2
    if y.ndim == 1:
        y[end - f:] *= w
    else:
        y[end - f:] *= w[:, None]
    return y


def fade_in(x, s=0.002):
    n = int(s * SR)
    y = x.copy()
    w = np.sin(np.linspace(0, np.pi / 2, n)) ** 2
    if y.ndim == 1:
        y[:n] *= w
    else:
        y[:n] *= w[:, None]
    return y


def pitch_cents(x, midi, start_s=0.15, dur_s=0.4):
    """Deviation in cents of the recording from midi, by autocorrelation around the expected period
    (parabolic peak). Returns 0 when the measurement is unreliable."""
    m = x if x.ndim == 1 else x.mean(axis=1)
    a = int(start_s * SR)
    seg = m[a: a + int(dur_s * SR)]
    if len(seg) < 2048:
        return 0.0
    seg = seg - seg.mean()
    f0 = 440 * 2 ** ((midi - 69) / 12)
    # measure a harmonic that sits in a comfortable range for the lag search
    h = max(1, int(round(150 / f0))) if f0 < 150 else 1
    period = SR / (f0 * h)
    n = len(seg)
    spec = np.fft.rfft(seg, 2 * n)
    ac = np.fft.irfft(spec * np.conj(spec))[:n]
    lo, hi = int(period * 2 ** (-0.6 / 12)) - 1, int(period * 2 ** (0.6 / 12)) + 2
    if hi + 2 >= n or lo < 2:
        return 0.0
    k = lo + int(np.argmax(ac[lo:hi]))
    y0, y1, y2 = ac[k - 1], ac[k], ac[k + 1]
    d = 0.5 * (y0 - y2) / (y0 - 2 * y1 + y2) if (y0 - 2 * y1 + y2) != 0 else 0
    measured = SR / (k + d) / h
    c = 1200 * np.log2(measured / f0)
    if ac[k] < 0.3 * ac[0] or abs(c) > 45:
        return 0.0
    return float(c)


def find_loop(x, midi, start_s, end_s, min_len_s=0.8, xfade_s=0.12):
    """Finds a sustain loop [ls, le) in [start_s, end_s] whose ends match, then bakes an equal-power
    crossfade so that playback jumping from le back to ls is seamless. Returns (y, ls, le) with y
    cut at le (nothing after the loop end is ever played)."""
    m = x if x.ndim == 1 else x.mean(axis=1)
    f0 = 440 * 2 ** ((midi - 69) / 12)
    period = SR / f0
    a, b = int(start_s * SR), min(int(end_s * SR), len(m) - 4)
    min_len = int(min_len_s * SR)
    win = int(max(4 * period, 0.02 * SR))
    best = (-2.0, a, a + min_len)
    # candidate ends: the last stretch; starts: early in the steady part, both on rising zero crossings
    zc = np.where((m[:-1] <= 0) & (m[1:] > 0))[0]
    starts = zc[(zc >= a + win) & (zc < a + (b - a) // 3)]
    ends = zc[(zc > b - (b - a) // 4) & (zc < b - 2)]
    if len(starts) == 0 or len(ends) == 0:
        return None
    starts = starts[:: max(1, len(starts) // 60)]
    ends = ends[:: max(1, len(ends) // 60)]
    for s in starts:
        ws = m[s - win: s]
        ns = np.linalg.norm(ws) + 1e-9
        for e in ends:
            if e - s < min_len:
                continue
            we = m[e - win: e]
            c = float(np.dot(ws, we) / (ns * (np.linalg.norm(we) + 1e-9)))
            if c > best[0]:
                best = (c, int(s), int(e))
    _, ls, le = best
    xf = min(int(xfade_s * SR), ls, (le - ls) // 2)
    y = x[:le].copy()
    t = np.linspace(0, 1, xf)
    w_in, w_out = np.sin(t * np.pi / 2), np.cos(t * np.pi / 2)
    # the last xf samples before le fade into the xf samples before ls: at le the signal continues as at ls
    if y.ndim == 1:
        y[le - xf: le] = y[le - xf: le] * w_out + x[ls - xf: ls] * w_in
    else:
        y[le - xf: le] = y[le - xf: le] * w_out[:, None] + x[ls - xf: ls] * w_in[:, None]
    return y, ls, le, best[0]


def to_int16(x, seed=1):
    rng = np.random.default_rng(seed)
    d = (rng.random(x.shape) - rng.random(x.shape)) / 32768.0  # TPDF dither
    return np.clip(np.round((x + d) * 32767), -32768, 32767).astype(np.int16)


def encode_ogg(x, quality):
    """16-bit PCM -> Ogg Vorbis bytes (libvorbis VBR quality)."""
    pcm = to_int16(x)
    ch = 1 if pcm.ndim == 1 else pcm.shape[1]
    with tempfile.TemporaryDirectory() as d:
        out = os.path.join(d, "o.ogg")
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "s16le", "-ar", str(SR), "-ac", str(ch), "-i", "-",
                        "-c:a", "libvorbis", "-q:a", str(quality), "-map_metadata", "-1", "-fflags", "+bitexact",
                        "-flags:a", "+bitexact", out], input=pcm.tobytes(), check=True)
        return open(out, "rb").read()


class Zone:
    def __init__(self, sample, lo, hi, root, lovel=0, hivel=127, tune=0.0, gain=1.0, vel_lo=0.4, pan=0.0,
                 rr_count=1, rr_index=0, flags=0, choke=-1, decay=0.0):
        self.__dict__.update(locals())
        del self.__dict__["self"]


ONESHOT, UNDAMPED = 1, 2


def write_pack(path, samples, zones, gain=1.0, flags=0):
    """samples: list of (ogg_bytes, loop_start, loop_end)."""
    head = struct.pack("<4sIIIIf", b"NSPK", 1, len(samples), len(zones), flags, gain)
    table_size = len(samples) * 16 + len(zones) * 36
    off = len(head) + table_size
    stab = b""
    for ogg, ls, le in samples:
        stab += struct.pack("<IIII", off, len(ogg), ls, le)
        off += len(ogg)
    ztab = b""
    for z in zones:
        ztab += struct.pack("<BBBBBBBBbBBBIfffff", z.lo, z.hi, z.lovel, z.hivel, z.root, z.rr_count, z.rr_index, z.flags,
                            z.choke, 0, 0, 0, z.sample, z.tune, z.gain, z.vel_lo, z.pan, z.decay)
    assert len(ztab) == len(zones) * 36
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(head + stab + ztab)
        for ogg, _, _ in samples:
            f.write(ogg)
    return os.path.getsize(path)


NOTE = {"C": 0, "C#": 1, "D": 2, "D#": 3, "E": 4, "F": 5, "F#": 6, "G": 7, "G#": 8, "A": 9, "A#": 10, "B": 11}


def midi_of(name, octave_offset=0):
    """'D#3' -> 51 (C4 = 60); octave_offset corrects libraries that number octaves differently."""
    n = name[:-1] if name[-1].isdigit() and not name[-2].isdigit() else name.rstrip("0123456789")
    o = int(name[len(n):])
    return 12 * (o + 1 + octave_offset) + NOTE[n]


def yin_f0(x, start_s=0.5, dur_s=0.6, fmin=40.0, fmax=1600.0, thr=0.15):
    """Fundamental by the YIN difference function (first dip under thr), parabolic refinement."""
    m = x if x.ndim == 1 else x.mean(axis=1)
    a = int(start_s * SR)
    seg = m[a: a + int(dur_s * SR)].astype(np.float64)
    W = len(seg) // 2
    tmax = int(SR / fmin)
    if W <= tmax + 2:
        return 0.0
    spec = np.fft.rfft(seg, 2 * len(seg))
    r = np.fft.irfft(spec * np.conj(spec))[: tmax + 2]
    cs = np.concatenate([[0], np.cumsum(seg ** 2)])
    e0 = cs[W] - cs[0]
    taus = np.arange(tmax + 2)
    et = cs[taus + W] - cs[taus]
    d = e0 + et - 2 * r[: tmax + 2]
    d[0] = 0
    cmnd = d * taus / np.maximum(np.cumsum(d), 1e-12)
    cmnd[0] = 1
    tmin = int(SR / fmax)
    idx = np.where(cmnd[tmin:] < thr)[0]
    if len(idx) == 0:
        t = tmin + int(np.argmin(cmnd[tmin:]))
    else:
        t = tmin + idx[0]
        while t + 1 < len(cmnd) and cmnd[t + 1] < cmnd[t]:
            t += 1
    if 1 <= t < len(cmnd) - 1:
        y0, y1, y2 = cmnd[t - 1], cmnd[t], cmnd[t + 1]
        den = y0 - 2 * y1 + y2
        t = t + (0.5 * (y0 - y2) / den if den != 0 else 0)
    return SR / t


def ltas_f0(x, start_s=0.4, dur_s=2.5, fmin=50.0, fmax=2000.0, rel=0.08):
    """Fundamental from the long-term average spectrum: the lowest peak with at least `rel` of the
    strongest peak's magnitude (robust for ensembles with vibrato, where frame pitch trackers wander)."""
    m = x if x.ndim == 1 else x.mean(axis=1)
    a = int(start_s * SR)
    seg = m[a: a + int(dur_s * SR)]
    n = 8192
    acc = np.zeros(n // 2 + 1)
    w = np.hanning(n)
    for i in range(0, len(seg) - n, n // 2):
        acc += np.abs(np.fft.rfft(seg[i: i + n] * w))
    fr = np.fft.rfftfreq(n, 1 / SR)
    lo, hi = np.searchsorted(fr, fmin), np.searchsorted(fr, fmax)
    band = acc[lo:hi]
    top = band.max()
    for i in range(1, len(band) - 1):
        if band[i] >= rel * top and band[i] >= band[i - 1] and band[i] >= band[i + 1]:
            y0, y1, y2 = np.log(band[i - 1] + 1e-12), np.log(band[i] + 1e-12), np.log(band[i + 1] + 1e-12)
            d = 0.5 * (y0 - y2) / (y0 - 2 * y1 + y2) if (y0 - 2 * y1 + y2) != 0 else 0
            return float(fr[lo + i] + d * (fr[1] - fr[0]))
    return 0.0


def harmonic_cents(x, midi, start_s=0.4, dur_s=2.5, target_hz=700.0):
    """Tuning of a recording in cents, measured on the harmonic nearest target_hz of the long-term
    average spectrum (finer than the fundamental for low notes). 0 when no clear peak."""
    m = x if x.ndim == 1 else x.mean(axis=1)
    a = int(start_s * SR)
    seg = m[a: a + int(dur_s * SR)]
    n = 16384
    if len(seg) < n:
        return 0.0
    acc = np.zeros(n // 2 + 1)
    w = np.hanning(n)
    for i in range(0, len(seg) - n, n // 4):
        acc += np.abs(np.fft.rfft(seg[i: i + n] * w)) ** 2
    fr = np.fft.rfftfreq(n, 1 / SR)
    f0 = 440 * 2 ** ((midi - 69) / 12)
    h = max(1, int(round(target_hz / f0)))
    lo, hi = np.searchsorted(fr, h * f0 * 2 ** (-40 / 1200)), np.searchsorted(fr, h * f0 * 2 ** (40 / 1200))
    if hi - lo < 3:
        return 0.0
    # spectral centroid of the peak region (vibrato spreads it symmetrically)
    band = acc[lo:hi]
    fc = float((band * fr[lo:hi]).sum() / band.sum())
    return float(1200 * np.log2(fc / (h * f0)))
