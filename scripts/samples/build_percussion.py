"""Builds app/src/main/assets/samples/percussion.nsp: recorded strokes for the drum kits and the Middle
Eastern percussion presets (round 4).

usage: python3 build_percussion.py <VCSL dir> <out.nsp> --muldjord <MuldjordKit SFZ+FLAC dir>
           --worldperc <FreePats WorldPercussion dir> --freesound <dir with the CC0 Freesound previews>
           --freesound-by <dir with the CC BY Freesound previews>

Sources (licences and files in app/src/main/assets/THIRD_PARTY_ASSETS.md):
- MuldjordKit (Lars Muldjord, CC BY 4.0; FreePats stereo edition, roberto@zenvoid.org): kick, snare, closed
  and open hi-hat, four toms, two crashes, two rides and bell, china. Every hit of the kit was recorded
  separately (25 kicks, 56 snares ...): the hits are sorted by measured loudness into velocity layers and the
  neighbouring hits of a layer become its round robins (real, different strokes, not copies).
- VCSL (Versilian Studios, CC0): cross-stick, claps, pedal hi-hat, tambourine, cowbell, bongos, congas,
  shaker, claves, the darbuka ka and pop strokes, frame drums, finger cymbals, cajon.
- FreePats World Percussion (Xavimart, Gonzalo and Roberto, CC0): darbuka doum (12 hits), tek (7), slap
  "pa" (6), and 10 tambourine hits for the riq jingles.
- Freesound 140291 (barisbozkurt, CC0, CompMusic project, musician Eren Ergen): bendir doum and tek.
- Freesound 394882 "riq_rhythm-1" (musicbrain, CC BY 4.0) and 244152 "Drum playing" (Metzik, a mazhar,
  CC BY 4.0): riq doum and tak, mazhar doum and jingle strokes, cut out of the played rhythms.

Keys follow the app's drum map (General MIDI 35-81, oriental strokes 84-113, instruments/DrumKits.kt).
Strokes no source has (daf, tabl, poyk, darbuka roll) stay synthesised by the engine.

Processing: onset trim, tail cut at -60 dB or the stroke's length with a cosine fade, velocity layers
(the library's dynamics, or loudness-sorted hits), round robins levelled to their layer's mean (they differ
in detail, not in level), each stroke scaled to a target peak so the kit is balanced, cymbals and open
hi-hat kept in stereo (the kit's overhead image), everything else mono, Ogg Vorbis q4."""
import glob
import os
import re
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(__file__))
import nsp  # noqa: E402

argv = sys.argv[1:]


def opt(name):
    i = argv.index(name)
    v = argv[i + 1]
    del argv[i: i + 2]
    return v


MUL = opt("--muldjord")
WORLD = opt("--worldperc")
FS = opt("--freesound")
FSBY = opt("--freesound-by")
src, out = argv[0], argv[1]
M = "Membranophones/Struck Membranophones/"
I = "Idiophones/Struck Idiophones/"
DYN = {"pp": 1, "p": 2, "mp": 3, "mf": 4, "f": 5, "ff": 6, "fff": 7}


def dyn_of(path):
    b = os.path.basename(path)
    m = re.search(r"_v[l]?(\d+)", b)
    if m:
        return int(m.group(1))
    m = re.search(r"_(pp|p|mp|mf|f|ff|fff)(?:\d|_|\.)", b)
    return DYN[m.group(1)] if m else 0


def rr_of(path):
    m = re.search(r"rr(\d+)", os.path.basename(path), re.I)
    return int(m.group(1)) if m else 1


def vcsl(pattern):
    files = sorted(glob.glob(os.path.join(src, pattern)))
    files = [f for f in files if "roll" not in f.lower() and "cresc" not in f.lower()]
    assert files, pattern
    return [(f, dyn_of(f)) for f in files]


def muldjord(piece, layers, per_layer):
    """Hits of a MuldjordKit piece, numbered by the kit from soft to hard; returns (file, layer) with
    `layers` loudness groups of up to `per_layer` hits each (evenly picked inside the group)."""
    files = sorted(glob.glob(os.path.join(MUL, "samples", piece, "*.flac")), key=lambda p: int(os.path.basename(p).split("-")[0]))
    assert files, piece
    groups = np.array_split(np.arange(len(files)), layers)
    out_ = []
    for li, g in enumerate(groups):
        pick = g[np.round(np.linspace(0, len(g) - 1, min(per_layer, len(g)))).astype(int)] if len(g) else []
        for k in sorted(set(int(i) for i in pick)):
            out_.append((files[k], li + 1))
    return out_


def world(pattern, layers=1):
    files = sorted(glob.glob(os.path.join(WORLD, "samples", pattern)))
    assert files, pattern
    return [(f, 0) for f in files], layers


# key(s), root, files [(path, layer)] or (files, n) for loudness-sorted layers, max s, target peak dBFS,
# choke group, extra decay s, stereo, pan
K, L = [], []


def stroke(keys, root, files, max_s, target, choke=-1, decay=0.0, stereo=False, pan=0.0, sort_layers=0, gain_db=0.0):
    K.append(dict(keys=keys, root=root, files=files, max_s=max_s, target=target + gain_db, choke=choke, decay=decay,
                  stereo=stereo, pan=pan, sort_layers=sort_layers))


# ---- kit: MuldjordKit (layers x round robins)
stroke((35, 36), 36, muldjord("KdrumL", 6, 4), 0.9, -1.5)
stroke((38, 40), 38, muldjord("Snare1", 7, 4), 1.4, -2.0)
stroke((42,), 42, muldjord("HihatClosed", 5, 4), 0.55, -7.0, choke=1, stereo=True)
stroke((46,), 46, muldjord("HihatOpen", 5, 3), 1.6, -7.0, choke=1, stereo=True)
stroke((48, 50), 50, muldjord("Tom1", 4, 2), 2.2, -3.0, pan=0.25)
stroke((47,), 47, muldjord("Tom2", 4, 3), 2.4, -3.0, pan=0.05)
stroke((45,), 45, muldjord("Tom3", 4, 3), 2.6, -3.0, pan=-0.15)
stroke((41, 43), 43, muldjord("Tom4", 4, 3), 3.0, -3.0, pan=-0.35)
stroke((49,), 49, muldjord("CrashL", 3, 3), 3.2, -7.0, stereo=True)
stroke((57, 55), 57, muldjord("CrashR", 3, 3), 3.2, -7.0, stereo=True)
stroke((51,), 51, muldjord("RideL", 3, 3), 3.0, -9.0, stereo=True)
stroke((59,), 59, muldjord("RideR", 3, 3), 3.0, -9.0, stereo=True)
stroke((53,), 53, muldjord("RideLBell", 1, 3), 3.0, -9.0, stereo=True)
stroke((52,), 52, muldjord("China", 3, 3), 3.0, -8.0, stereo=True)
# ---- kit and hand percussion: VCSL
stroke((37,), 37, vcsl(M + "Snare Drum, Modern 3/Snare4_Xstick_v*_rr*_Mid.wav"), 0.6, -8.0)
stroke((39,), 39, vcsl(I + "Claps/Clap_rr*.wav"), 0.5, -4.0)
stroke((44,), 44, vcsl(I + "Hi-Hat Cymbal/HiHat_Close_rr*_Mid.wav"), 0.5, -12.0, choke=1)
stroke((54,), 54, vcsl(I + "Tambourine 1/Tamb1_Hit_v*_rr*_Mid.wav"), 0.8, -10.0)
stroke((56,), 56, vcsl(I + "Cowbells/Cowbell1_Hit_v*_rr*_Mid.wav"), 0.6, -10.0)
stroke((60,), 60, vcsl(M + "Bongos/BongoH_Hit1_v*_rr*_Mid.wav"), 0.6, -6.0)
stroke((61,), 61, vcsl(M + "Bongos/BongoL_Hit1_v*_rr*_Mid.wav"), 0.6, -6.0)
stroke((62,), 62, vcsl(M + "Conga/Conga_HitFM_v*_rr*_Sum.wav"), 0.6, -6.0)
stroke((63,), 63, vcsl(M + "Conga/Conga_HitN_v*_rr*_Sum.wav"), 0.8, -5.0)
stroke((64,), 64, vcsl(M + "Conga/Tumba_HitN_v*_rr*_Sum.wav"), 0.9, -5.0)
stroke((70, 69), 70, vcsl(I + "Shaker, Small/Mid_ShakerHighFaster_*_rr*.wav"), 0.4, -8.0)
stroke((75,), 75, vcsl(I + "Claves/Claves1_Hit_v*_rr*_Mid.wav"), 0.5, -10.0)
stroke((93,), 93, vcsl(I + "Cajon/Cajon_hit2_*_rr*.wav"), 0.6, -3.0)
stroke((94,), 94, vcsl(I + "Cajon/Cajon_hit1_*_rr*.wav"), 0.5, -4.0)
# ---- Middle Eastern
doum = [(f, 0) for f in sorted(glob.glob(os.path.join(WORLD, "samples/Darbuka/doom_*.wav")))]
tek = [(f, 0) for f in sorted(glob.glob(os.path.join(WORLD, "samples/Darbuka/tak_*.wav")))]
slap = [(f, 0) for f in sorted(glob.glob(os.path.join(WORLD, "samples/Darbuka/pa_*.wav")))]
stroke((84,), 84, doum, 1.0, -2.0, sort_layers=2)                       # doum: 12 hits -> 2 layers x 6
stroke((85,), 85, tek, 0.55, -4.0, sort_layers=2)                       # tek (right hand): 7 hits
stroke((86,), 86, vcsl(M + "Darbuka/Darbuka_3_hit_vl*_rr*.wav"), 0.5, -7.0)   # ka (left hand): VCSL's own ka
stroke((87,), 87, slap, 0.6, -4.0, sort_layers=2)                       # slap ("pa"): 6 hits
stroke((108,), 108, vcsl(M + "Darbuka/Darbuka_5_hit_vl*_rr*.wav"), 0.6, -6.0)  # pop
stroke((111,), 111 + 4, doum, 1.3, -2.0, sort_layers=2)                 # doholla: the doum a major third down
stroke((88,), 88, [(f, 0) for f in sorted(glob.glob(os.path.join(WORLD, "samples/Tambourine/[0-9]*.wav")))], 0.7, -10.0,
       sort_layers=2)                                                   # riq jingles: 10 tambourine hits
stroke((89,), 89, vcsl(M + "Frame Drum/HDrumL_Hit_v*_rr*_Sum.wav"), 1.6, -3.0)
stroke((90,), 90, vcsl(M + "Frame Drum/HDrumS_Hit_v*_rr*_Sum.wav"), 1.4, -5.0)
stroke((105,), 105, vcsl(I + "Finger Cymbals/Fing_Cymb.wav"), 2.5, -1.0, choke=2)
stroke((106,), 106, vcsl(I + "Finger Cymbals/Fing_Cymb.wav"), 0.4, -3.0, choke=2, decay=0.06)
BENDIR = os.path.join(FS, "140291_2549676-hq.ogg")


def bendir_hits():
    """The Freesound bendir file holds two strokes, doum then tek: cut them apart at the second onset."""
    x = nsp.load(BENDIR)
    env = nsp.envelope_db(x, 0.01)
    on = [i for i in range(3, len(env)) if env[i] - env[i - 3] > 15 and env[i] > -30]
    starts = []
    for i in on:
        if not starts or i - starts[-1] > 30:
            starts.append(i)
    assert len(starts) >= 2, starts
    a, b = int(starts[0] * 0.01 * nsp.SR), int(starts[1] * 0.01 * nsp.SR)
    return x[max(0, a - 200): b - 200], x[max(0, b - 200):]


def load(f, stereo):
    if f.startswith("bendir:"):
        h = bendir_hits()[int(f.split(":")[1])]
        return h
    if f.startswith("seg:"):
        path, a, b = f[4:].split("|")
        x = nsp.load(path, channels=2 if stereo else 1)
        return x[int(float(a) * nsp.SR): int(float(b) * nsp.SR)]
    return nsp.load(f, channels=2 if stereo else 1)


def strokes_of(path, keep, n, jump_db=9.0, floor_db=-35.0, gap=0.07):
    """Single strokes cut out of a played rhythm: onsets where the 5 ms level jumps by jump_db; each stroke
    runs to the next onset. `keep(dur, centroid, low)` selects a stroke type by its first 80 ms (spectral
    centroid, share of energy under 300 Hz); the n loudest kept strokes are returned as 'seg:' specs."""
    x = nsp.load(path)
    env = nsp.envelope_db(x, 0.005)
    on = [i for i in range(2, len(env)) if env[i] - env[i - 2] > jump_db and env[i] > floor_db]
    st = []
    for i in on:
        if not st or i - st[-1] > gap / 0.005:
            st.append(i)
    st = [int(i * 0.005 * nsp.SR) for i in st]
    found = []
    for a, b in zip(st, st[1:] + [len(x)]):
        a0 = max(0, a - int(0.005 * nsp.SR))
        seg = x[a0:b]
        w = seg[: min(len(seg), int(0.08 * nsp.SR))]
        if len(w) < 512:
            continue
        sp = np.abs(np.fft.rfft(w * np.hanning(len(w))))
        fr = np.fft.rfftfreq(len(w), 1 / nsp.SR)
        cen = float((sp * fr).sum() / sp.sum())
        low = float((sp[fr < 300] ** 2).sum() / (sp ** 2).sum())
        dur = (b - a0) / nsp.SR
        if keep(dur, cen, low):
            found.append((float(np.abs(seg).max()), f"seg:{path}|{a0 / nsp.SR:.4f}|{b / nsp.SR:.4f}"))
    found.sort(reverse=True)
    assert len(found) >= 2, (path, len(found))
    return [(spec, 0) for _, spec in found[:n]]


# riq and mazhar: strokes cut out of played rhythms (Freesound, CC BY 4.0): the riq's doum (centre of the
# skin, low) and tak (rim, jingles bright); the mazhar's doum and jingle strokes. Each stroke ends where the
# next one was played (0.25-0.6 s), faded; the jingles of the stroke before may still ring under its start.
RIQ = os.path.join(FSBY, "394882_3597414-hq.ogg")
MAZHAR = os.path.join(FSBY, "244152_2758720-hq.ogg")
stroke((96,), 96, strokes_of(RIQ, lambda d, c, lo: d >= 0.25 and lo >= 0.65, 6), 0.6, -3.0, sort_layers=2)
stroke((97,), 97, strokes_of(RIQ, lambda d, c, lo: d >= 0.23 and lo <= 0.3 and c >= 4000, 6), 0.6, -5.0, sort_layers=2)
stroke((103,), 103, strokes_of(MAZHAR, lambda d, c, lo: d >= 0.3 and lo >= 0.85 and c < 600, 6), 1.0, -4.0, sort_layers=2)
stroke((104,), 104, strokes_of(MAZHAR, lambda d, c, lo: d >= 0.3 and lo <= 0.2, 6), 0.8, -6.0, sort_layers=2)
stroke((101,), 101, [("bendir:0", 0)], 1.8, -9.0)
stroke((102,), 102, [("bendir:1", 0)], 1.2, -10.0)


def rms(x):
    m = x if x.ndim == 1 else x.mean(axis=1)
    return float(np.sqrt(np.mean(m[: int(0.1 * nsp.SR)] ** 2))) + 1e-9


audio, zones, cache = [], [], {}
for s in K:
    items = []
    for f, d in s["files"]:
        x = load(f, s["stereo"])
        x = x[nsp.onset(x, rel_db=-30, pre=0.001):]
        x = nsp.trim_tail(x, s["max_s"], floor_db=-60, fade_s=min(0.25 * s["max_s"], 0.6))
        x = nsp.fade_in(x, 0.0003)
        items.append([f, d, x])
    if s["sort_layers"]:
        order = sorted(range(len(items)), key=lambda i: rms(items[i][2]))
        for gi, g in enumerate(np.array_split(np.array(order), s["sort_layers"])):
            for i in g:
                items[i][1] = gi + 1
    peaks = [float(np.abs(x).max()) for _, _, x in items]
    g = 10 ** (s["target"] / 20) / max(peaks)
    dyns = sorted(set(d for _, d, _ in items))
    n = len(dyns)
    by = {d: [it for it in items if it[1] == d] for d in dyns}
    level = {d: float(np.mean([rms(x) for _, _, x in by[d]])) for d in dyns}
    for li, d in enumerate(dyns):
        lo, hi = round(li * 128 / n), round((li + 1) * 128 / n) - 1
        group = sorted(by[d], key=lambda it: (rr_of(it[0]), it[0]))
        if len(group) > 1:
            m = float(np.mean([rms(x) for _, _, x in group]))
            group = [(f, dd, x * float(np.clip(m / rms(x), 0.5, 2.0))) for f, dd, x in group]
        if li > 0:
            vel_lo = level[dyns[li - 1]] / level[d]
        elif n > 1:
            vel_lo = level[dyns[0]] / level[dyns[1]]
        else:
            vel_lo = 0.35
        vel_lo = float(min(max(vel_lo, 0.15), 0.95))
        for ri, (f, _, x) in enumerate(group):
            ck = (f, s["max_s"], s["stereo"])
            if ck not in cache:
                cache[ck] = len(audio)
                audio.append(x * g)
            for key in s["keys"]:
                zones.append(nsp.Zone(cache[ck], key, key, s["root"], lo, hi, gain=1.0, vel_lo=vel_lo, rr_count=len(group),
                                      rr_index=ri, flags=nsp.ONESHOT, choke=s["choke"], decay=s["decay"], pan=s["pan"]))
    print(f"{s['keys']} {len(items)} hits, {n} layers x up to {max(len(v) for v in by.values())} rr, gain {nsp.db(g):+.1f} dB", flush=True)

from multiprocessing import Pool  # noqa: E402

with Pool(3) as pool:
    oggs = pool.starmap(nsp.encode_ogg, [(a, 4) for a in audio])
samples = [(o, 0, 0) for o in oggs]
size = nsp.write_pack(out, samples, zones, flags=1, gain=1.41)  # +3 dB: the recorded kit sat 3 dB low at full preset gain
secs = sum(len(a) * (a.shape[1] if a.ndim > 1 else 1) for a in audio) / nsp.SR
print(f"{len(samples)} samples, {len(zones)} zones, {secs:.0f} s mono-equivalent ({secs * nsp.SR * 2 / 1e6:.1f} MB decoded), pack {size / 1e6:.2f} MB")
