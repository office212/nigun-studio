"""Measures a Nigun sample pack (.nsp): the proof that velocity layers differ in timbre and not only
in level, that round robins really differ, that loops have no seam and that releases are not chopped.

usage: python3 measure_pack.py <pack.nsp> [--json out.json] [--quiet]

Reported per pack:
  size on disk, decoded memory (16-bit PCM at 48 kHz, what the engine holds), samples, zones,
  key coverage, the largest pitch-shift distance (semitones between a played key and its zone's root),
  per velocity layer (layers = distinct velocity ranges, soft to loud): median RMS of the first 0.5 s
    (dBFS) and median spectral centroid of the first 0.3 s (Hz) over the notes, so a louder layer that is
    also brighter shows up as both columns rising,
  round robins: for every key/velocity cell with alternatives, the spectral distance between them (mean
    absolute difference of their 1/3-octave band levels over the first 0.2 s, dB) and the peak normalised
    cross-correlation of their attacks (1.0 = identical takes),
  loops: click test at the seam: high-frequency (second difference) energy of the 2 ms around the jump
    loopEnd -> loopStart against the median 2 ms window of the loop body (dB; ~0 = like any other moment,
    a click is +10 dB or more) and the percentile of the seam among the body's windows; the level step
    across the seam (dB over 20 ms each side),
  tails (unlooped samples): length, and the level of the last 50 ms before the fade relative to the peak.

Decoding uses ffmpeg (libvorbis), like the build scripts."""
import json
import os
import struct
import subprocess
import sys
from collections import defaultdict

import numpy as np

SR = 48000


def read_pack(path):
    data = open(path, "rb").read()
    magic, ver, ns, nz, flags, gain = struct.unpack_from("<4sIIIIf", data, 0)
    assert magic == b"NSPK", path
    off = 24
    stride = 36
    if ver >= 2:
        stride, auto_xf, _, _ = struct.unpack_from("<IfII", data, off)
        off += 16
    samples = []
    for _ in range(ns):
        o, n, ls, le = struct.unpack_from("<IIII", data, off)
        samples.append(dict(off=o, size=n, ls=ls, le=le))
        off += 16
    zones = []
    for _ in range(nz):
        v = struct.unpack_from("<BBBBBBBBbBBBIfffff", data, off)
        z = dict(lo=v[0], hi=v[1], lovel=v[2], hivel=v[3], root=v[4], rr_count=v[5], rr_index=v[6], flags=v[7],
                 choke=v[8], sample=v[12], tune=v[13], gain=v[14], vel_lo=v[15], pan=v[16], decay=v[17], trigger=0,
                 xf_in_hi=0, xf_out_lo=0, rt_decay=0.0, offset=0, offset_rand=0, legato_offset=0, release_time=0.0)
        if ver >= 2:
            w = struct.unpack_from("<BBBBfIIIf", data, off + 36)
            z.update(trigger=w[0], xf_in_hi=w[1], xf_out_lo=w[2], rt_decay=w[4], offset=w[5], offset_rand=w[6],
                     legato_offset=w[7], release_time=w[8])
        zones.append(z)
        off += stride
    return data, dict(flags=flags, gain=gain, version=ver), samples, zones


def decode(blob):
    """Stream bytes (Ogg Vorbis, or raw "NPCM") -> float32 array (frames, channels)."""
    if blob[:4] == b"NPCM":
        ch, _, sr, fr = struct.unpack_from("<HHII", blob, 4)
        return (np.frombuffer(blob[16:16 + fr * ch * 2], dtype="<i2").astype(np.float32) / 32768.0).reshape(-1, ch)
    p = subprocess.run(["ffmpeg", "-v", "error", "-i", "-", "-f", "f32le", "-"], input=blob, capture_output=True, check=True)
    probe = subprocess.run(["ffprobe", "-v", "error", "-show_entries", "stream=channels", "-of", "csv=p=0", "-"],
                           input=blob, capture_output=True, check=True).stdout.decode().strip().splitlines()
    ch = int(probe[0]) if probe else 1
    return np.frombuffer(p.stdout, dtype=np.float32).reshape(-1, ch)


def mono(x):
    return x.mean(axis=1) if x.ndim == 2 else x


def rms_db(x):
    return 20 * np.log10(max(float(np.sqrt(np.mean(np.square(x)))) if len(x) else 0.0, 1e-9))


def centroid(x):
    if len(x) < 256:
        return 0.0
    w = np.hanning(len(x))
    s = np.abs(np.fft.rfft(x * w))
    f = np.fft.rfftfreq(len(x), 1 / SR)
    return float((s * f).sum() / max(s.sum(), 1e-12))


THIRD_OCT = [25 * 2 ** (i / 3) for i in range(0, 30)]  # 25 Hz .. ~20 kHz


def band_levels(x):
    n = 1 << int(np.ceil(np.log2(max(len(x), 512))))
    s = np.abs(np.fft.rfft(x * np.hanning(len(x)), n)) ** 2
    f = np.fft.rfftfreq(n, 1 / SR)
    out = []
    for lo in THIRD_OCT:
        hi = lo * 2 ** (1 / 3)
        m = (f >= lo) & (f < hi)
        out.append(10 * np.log10(s[m].sum() + 1e-12) if m.any() else -120.0)
    return np.array(out)


def spectral_distance(a, b):
    """Mean |difference| of 1/3-octave band levels (dB), bands within 50 dB of the loudest band."""
    la, lb = band_levels(a), band_levels(b)
    top = max(la.max(), lb.max())
    m = (la > top - 50) | (lb > top - 50)
    return float(np.mean(np.abs(la[m] - lb[m])))


def max_xcorr(a, b):
    n = min(len(a), len(b))
    a, b = a[:n] - a[:n].mean(), b[:n] - b[:n].mean()
    N = 1 << int(np.ceil(np.log2(2 * n)))
    c = np.fft.irfft(np.fft.rfft(a, N) * np.conj(np.fft.rfft(b, N)), N)
    return float(np.abs(c).max() / max(np.linalg.norm(a) * np.linalg.norm(b), 1e-12))


def seam(x, ls, le):
    m = mono(x)
    if le > len(m) or ls < 2 or le - ls < 64:
        return None
    # A click at the seam is a burst of high-frequency energy where playback jumps from loopEnd back to
    # loopStart. Build what the engine plays (... m[le-2], m[le-1], m[ls], m[ls+1] ...), take its second
    # difference (a high-pass that a click dominates) and compare the energy of the 2 ms around the seam with
    # the median of 2 ms windows across the loop body: about 0 dB = the seam is like any other moment of the
    # note (no click); a click shows up as +10 dB or more. (The lossy codec's own noise is in both terms.)
    n = int(0.002 * SR)
    stream = np.concatenate([m[le - 4 * n: le], m[ls: ls + 4 * n]])
    d2 = np.diff(stream, 2)
    c = 4 * n - 1
    seam_e = float(np.mean(d2[c - n // 2: c + n // 2] ** 2))
    body = np.diff(m[ls:le], 2)
    k = len(body) // n
    wins = (body[: k * n].reshape(k, n) ** 2).mean(axis=1)
    ref = float(np.median(wins)) + 1e-20
    before, after = m[le - 10 * n: le], m[ls: ls + 10 * n]
    return dict(seam_hf_db=10 * np.log10(seam_e / ref + 1e-12), seam_hf_pct=float((wins < seam_e).mean() * 100),
                level_step_db=rms_db(after) - rms_db(before))


def tail(x):
    m = mono(x)
    pk = float(np.abs(m).max()) + 1e-12
    n = int(0.05 * SR)
    # the build scripts fade the last part; measure the level just before the fade (last 25 %) and at the end
    k = int(len(m) * 0.75)
    pre = rms_db(m[max(0, k - n): k]) - 20 * np.log10(pk)
    end = rms_db(m[-n:]) - 20 * np.log10(pk)
    return dict(seconds=len(m) / SR, level_before_fade_db=pre, level_end_db=end)


def measure(path, quiet=False):
    data, head, samples, zones = read_pack(path)
    audio = [decode(data[s["off"]: s["off"] + s["size"]]) for s in samples]
    mem = sum(a.shape[0] * a.shape[1] * 2 for a in audio)
    res = dict(pack=os.path.basename(path), size_bytes=os.path.getsize(path), decoded_bytes=mem, samples=len(samples),
               zones=len(zones), channels=sorted(set(a.shape[1] for a in audio)), seconds=sum(a.shape[0] for a in audio) / SR)
    keys = sorted(set(k for z in zones for k in range(z["lo"], z["hi"] + 1)))
    res["keys"] = [keys[0], keys[-1]] if keys else []
    melodic = [z for z in zones if not (z["flags"] & 1)]
    res["max_shift_semitones"] = max((max(z["root"] - z["lo"], z["hi"] - z["root"]) for z in melodic
                                      if z["lo"] > 0 and z["hi"] < 127), default=0)
    roots = sorted(set(z["root"] for z in melodic))
    res["roots"] = len(roots)
    res["root_spacing"] = sorted(set(int(b - a) for a, b in zip(roots, roots[1:])))
    # velocity layers per root (or per key for drums)
    rel_zones = [z for z in zones if z["trigger"] == 1]
    leg = [z["legato_offset"] / SR * 1000 for z in zones if z["trigger"] == 0 and z["legato_offset"]]
    if rel_zones:
        rel_audio = [mono(audio[z["sample"]]) for z in rel_zones]
        res["releases"] = dict(zones=len(rel_zones), keys=[min(z["lo"] for z in rel_zones), max(z["hi"] for z in rel_zones)],
                               seconds_median=round(float(np.median([len(a) / SR for a in rel_audio])), 2),
                               rt_decay=sorted(set(round(z["rt_decay"], 1) for z in rel_zones)),
                               level_db_median=round(float(np.median([rms_db(a[: int(0.2 * SR)]) for a in rel_audio])), 1))
    if leg:
        res["legato_offset_ms"] = dict(zones=len(leg), median=round(float(np.median(leg)), 1), min=round(min(leg), 1),
                                       max=round(max(leg), 1))
    if any(z["xf_in_hi"] or z["xf_out_lo"] for z in zones):
        res["explicit_xfade_zones"] = sum(1 for z in zones if z["xf_in_hi"] or z["xf_out_lo"])
    zones = [z for z in zones if z["trigger"] == 0]
    by_key = defaultdict(list)
    for z in zones:
        by_key[(z["root"], z["lo"], z["hi"])].append(z)
    layer_stats = defaultdict(lambda: dict(rms=[], cent=[]))
    nlayers = []
    for k, zs in by_key.items():
        ranges = sorted(set((z["lovel"], z["hivel"]) for z in zs))
        nlayers.append(len(ranges))
        for li, r in enumerate(ranges):
            z = [z for z in zs if (z["lovel"], z["hivel"]) == r][0]
            a = mono(audio[z["sample"]]) * z["gain"]
            # layer index counted from the top so that packs with 2..16 layers line up at the loud end
            key = (len(ranges), li)
            layer_stats[key]["rms"].append(rms_db(a[: int(0.5 * SR)]))
            layer_stats[key]["cent"].append(centroid(a[: int(0.3 * SR)]))
    res["velocity_layers"] = sorted(set(nlayers))
    res["layers"] = {f"{n}:{li + 1}": dict(notes=len(v["rms"]), rms_db=round(float(np.median(v["rms"])), 1),
                                            centroid_hz=round(float(np.median(v["cent"]))))
                     for (n, li), v in sorted(layer_stats.items())}
    # round robins
    rr = []
    cells = defaultdict(list)
    for z in zones:
        if z["rr_count"] > 1:
            cells[(z["lo"], z["hi"], z["lovel"], z["hivel"])].append(z)
    seen = set()
    for c, zs in cells.items():
        ids = tuple(sorted(set(z["sample"] for z in zs)))
        if ids in seen or len(ids) < 2:
            continue
        seen.add(ids)
        segs = [mono(audio[i])[: int(0.2 * SR)] for i in ids]
        d = [spectral_distance(segs[i], segs[j]) for i in range(len(segs)) for j in range(i + 1, len(segs))]
        x = [max_xcorr(segs[i][: int(0.05 * SR)], segs[j][: int(0.05 * SR)]) for i in range(len(segs)) for j in range(i + 1, len(segs))]
        rr.append(dict(key=c[0], vel=[c[2], c[3]], count=len(ids), spectral_db=float(np.mean(d)), xcorr=float(np.mean(x))))
    if rr:
        res["round_robins"] = dict(cells=len(rr), max_count=max(r["count"] for r in rr),
                                   spectral_db_median=round(float(np.median([r["spectral_db"] for r in rr])), 2),
                                   spectral_db_min=round(float(min(r["spectral_db"] for r in rr)), 2),
                                   xcorr_median=round(float(np.median([r["xcorr"] for r in rr])), 3),
                                   xcorr_max=round(float(max(r["xcorr"] for r in rr)), 3))
    loops = [seam(audio[i], s["ls"], s["le"]) for i, s in enumerate(samples) if s["le"] > s["ls"]]
    loops = [l for l in loops if l]
    if loops:
        res["loops"] = dict(count=len(loops), seam_hf_db_median=round(float(np.median([l["seam_hf_db"] for l in loops])), 1),
                            seam_hf_db_max=round(float(max(l["seam_hf_db"] for l in loops)), 1),
                            seam_hf_percentile_max=round(float(max(l["seam_hf_pct"] for l in loops)), 1),
                            level_step_db_max=round(float(max(abs(l["level_step_db"]) for l in loops)), 2))
    att = set(z["sample"] for z in zones)
    tails = [tail(audio[i]) for i, s in enumerate(samples) if s["le"] <= s["ls"] and i in att]
    if tails:
        res["tails"] = dict(count=len(tails), seconds_median=round(float(np.median([t["seconds"] for t in tails])), 2),
                            seconds_max=round(float(max(t["seconds"] for t in tails)), 2),
                            end_level_db_median=round(float(np.median([t["level_end_db"] for t in tails])), 1),
                            before_fade_db_median=round(float(np.median([t["level_before_fade_db"] for t in tails])), 1))
    # clicks at the start: the first sample should be (near) zero after the fade in
    res["start_abs_max"] = round(float(max(abs(float(mono(a)[0])) for a in audio)), 5)
    if not quiet:
        print(json.dumps(res, indent=1))
    return res


if __name__ == "__main__":
    out = None
    args = [a for a in sys.argv[1:]]
    if "--json" in args:
        i = args.index("--json")
        out = args[i + 1]
        del args[i: i + 2]
    quiet = "--quiet" in args
    args = [a for a in args if a != "--quiet"]
    allres = [measure(p, quiet) for p in args]
    if out:
        json.dump(allres, open(out, "w"), indent=1)
