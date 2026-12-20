"""Builds app/src/main/assets/samples/percussion.nsp: recorded strokes for the drum kits and the
Middle Eastern percussion presets, from the Versilian Community Sample Library (VCSL, Versilian
Studios / Sam Gossner, CC0 1.0, https://github.com/sgossner/VCSL, raw files).

usage: python3 build_percussion.py <VCSL dir> <out.nsp>

Keys follow the app's drum map (General MIDI 35-81, the oriental strokes 84-113, see
instruments/DrumKits.kt). Strokes that VCSL has no recording for (kick, ride, the jingle frame
drums riq/daf/bendir/mazhar, tabl, poyk ...) stay synthesised by the engine. Processing: mono
average, 48 kHz (soxr), onset trim, tail cut at -60 dB or a per-stroke length with a cosine fade,
velocity layers from the library's dynamics (vl/v numbers), round robins kept (levelled to each other),
each stroke scaled to a target peak (its loudest layer) so the kit is balanced, Ogg Vorbis q4."""
import glob
import os
import re
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(__file__))
import nsp  # noqa: E402

src, out = sys.argv[1], sys.argv[2]
M = "Membranophones/Struck Membranophones/"
I = "Idiophones/Struck Idiophones/"

# key(s), root, file glob, max length s, target peak dBFS, choke group, extra decay s
strokes = [
    # ---- kit (VCSL modern snare, hi-hat, toms, suspended cymbal, claps ...)
    ((38, 40), 38, M + "Snare Drum, Modern 1/Snare2_HitSN_v*_rr*_Mid.wav", 1.2, -2.0, -1, 0),
    ((37,), 37, M + "Snare Drum, Modern 3/Snare4_Xstick_v*_rr*_Mid.wav", 0.6, -8.0, -1, 0),
    ((39,), 39, I + "Claps/Clap_rr*.wav", 0.5, -4.0, -1, 0),
    ((42,), 42, I + "Hi-Hat Cymbal/HiHat_HitC_v*_rr*_Mid.wav", 0.6, -8.0, 1, 0),
    ((44,), 44, I + "Hi-Hat Cymbal/HiHat_Close_rr*_Mid.wav", 0.5, -12.0, 1, 0),
    ((46,), 46, I + "Hi-Hat Cymbal/HiHat_HitO_rr*_Mid.wav", 2.0, -8.0, 1, 0),
    ((48, 50), 50, M + "Tom 1/Stick/TomH_HitS_v*_rr*_Mid.wav", 1.5, -4.0, -1, 0),
    ((45, 47), 47, M + "Tom 2/Stick/TomL_HitS_v*_rr*_Mid.wav", 1.6, -4.0, -1, 0),
    ((41, 43), 47 + 5, M + "Tom 2/Stick/TomL_HitS_v*_rr*_Mid.wav", 1.8, -4.0, -1, 0),   # floor toms: the low tom tuned down
    ((49, 57), 49, I + "Suspended Cymbal 2/susCymb2_hit_stick_*1.wav", 3.5, -9.0, -1, 0),
    ((53,), 53, I + "Suspended Cymbal 1/susCymb1_hit_bell_*1.wav", 2.5, -10.0, -1, 0),
    ((54,), 54, I + "Tambourine 1/Tamb1_Hit_v*_rr*_Mid.wav", 0.8, -10.0, -1, 0),
    ((56,), 56, I + "Cowbells/Cowbell1_Hit_v*_rr*_Mid.wav", 0.6, -10.0, -1, 0),
    ((60,), 60, M + "Bongos/BongoH_Hit1_v*_rr*_Mid.wav", 0.6, -6.0, -1, 0),
    ((61,), 61, M + "Bongos/BongoL_Hit1_v*_rr*_Mid.wav", 0.6, -6.0, -1, 0),
    ((62,), 62, M + "Conga/Conga_HitFM_v*_rr*_Sum.wav", 0.6, -6.0, -1, 0),
    ((63,), 63, M + "Conga/Conga_HitN_v*_rr*_Sum.wav", 0.8, -5.0, -1, 0),
    ((64,), 64, M + "Conga/Tumba_HitN_v*_rr*_Sum.wav", 0.9, -5.0, -1, 0),
    ((70, 69), 70, I + "Shaker, Small/Mid_ShakerHighFaster_*_rr*.wav", 0.4, -8.0, -1, 0),
    ((75,), 75, I + "Claves/Claves1_Hit_v*_rr*_Mid.wav", 0.5, -10.0, -1, 0),
    # ---- Middle Eastern (VCSL darbuka, frame drums, tambourine, finger cymbals; cajon)
    ((84,), 84, M + "Darbuka/Darbuka_1_hit_vl*_rr*.wav", 1.0, -2.0, -1, 0),     # doum
    ((85,), 85, M + "Darbuka/Darbuka_2_hit_vl*_rr*.wav", 0.5, -4.0, -1, 0),     # tek
    ((86,), 86, M + "Darbuka/Darbuka_3_hit_vl*_rr*.wav", 0.5, -7.0, -1, 0),     # ka
    ((87,), 87, M + "Darbuka/Darbuka_4_hit_vl*_rr*.wav", 0.6, -4.0, -1, 0),     # slap
    ((108,), 108, M + "Darbuka/Darbuka_5_hit_vl*_rr*.wav", 0.6, -6.0, -1, 0),   # pop
    ((111,), 111 + 4, M + "Darbuka/Darbuka_1_hit_vl*_rr*.wav", 1.3, -2.0, -1, 0),  # doholla: the doum a major third down
    ((88,), 88, I + "Tambourine 2/Tamb2_Hit_v*_rr*_Mid.wav", 0.6, -10.0, -1, 0),  # riq jingles
    ((89,), 89, M + "Frame Drum/HDrumL_Hit_v*_rr*_Sum.wav", 1.6, -3.0, -1, 0),
    ((90,), 90, M + "Frame Drum/HDrumS_Hit_v*_rr*_Sum.wav", 1.4, -5.0, -1, 0),
    ((105,), 105, I + "Finger Cymbals/Fing_Cymb.wav", 2.5, -1.0, 2, 0),          # sagat open
    ((106,), 106, I + "Finger Cymbals/Fing_Cymb.wav", 0.4, -3.0, 2, 0.06),       # sagat closed: damped at once
    ((93,), 93, I + "Cajon/Cajon_hit2_*_rr*.wav", 0.6, -3.0, -1, 0),
    ((94,), 94, I + "Cajon/Cajon_hit1_*_rr*.wav", 0.5, -4.0, -1, 0),
]

DYN = {"pp": 1, "p": 2, "mp": 3, "mf": 4, "f": 5, "ff": 6, "fff": 7}


def dyn_of(path):
    b = os.path.basename(path)
    m = re.search(r"_v[l]?(\d+)", b)
    if m:
        return int(m.group(1))
    m = re.search(r"_(pp|p|mp|mf|f|ff|fff)(?:\d|_|\.)", b)
    return DYN[m.group(1)] if m else 0


def rr_of(path):
    m = re.search(r"rr(\d+)", os.path.basename(path))
    return int(m.group(1)) if m else 1


audio, zones, cache = [], [], {}
for keys, root, pattern, max_s, target, choke, decay in strokes:
    files = sorted(glob.glob(os.path.join(src, pattern)))
    files = [f for f in files if "roll" not in f.lower() and "cresc" not in f.lower()]
    assert files, pattern
    dyns = sorted(set(dyn_of(f) for f in files))
    peaks, items = [], []
    for f in files:
        x = nsp.load(f)
        x = x[nsp.onset(x, rel_db=-30, pre=0.001):]
        x = nsp.trim_tail(x, max_s, floor_db=-60, fade_s=min(0.25 * max_s, 0.6))
        x = nsp.fade_in(x, 0.0003)
        items.append((f, x))
        peaks.append(float(np.abs(x).max()))
    g = 10 ** (target / 20) / max(peaks)
    by_dyn = {d: [it for it in items if dyn_of(it[0]) == d] for d in dyns}
    n = len(dyns)
    level = {d: np.mean([np.sqrt(np.mean(x[: int(0.1 * nsp.SR)] ** 2)) for _, x in by_dyn[d]]) for d in dyns}
    for li, d in enumerate(dyns):
        lo, hi = round(li * 128 / n), round((li + 1) * 128 / n) - 1
        group = sorted(by_dyn[d], key=lambda it: rr_of(it[0]))
        # round robins should differ in detail, not in level: bring each to its layer's mean level
        if len(group) > 1:
            lv = [float(np.sqrt(np.mean(x[: int(0.1 * nsp.SR)] ** 2))) for _, x in group]
            m = float(np.mean(lv))
            group = [(f, x * float(np.clip(m / l, 0.5, 2.0))) for (f, x), l in zip(group, lv)]
        if li > 0:
            vel_lo = level[dyns[li - 1]] / level[d]
        elif n > 1:
            vel_lo = level[dyns[0]] / level[dyns[1]]
        else:
            vel_lo = 0.35
        vel_lo = float(min(max(vel_lo, 0.15), 0.95))
        for ri, (f, x) in enumerate(group):
            ck = (f, max_s)
            if ck not in cache:
                cache[ck] = len(audio)
                audio.append(x * g)
            for key in keys:
                zones.append(nsp.Zone(cache[ck], key, key, root, lo, hi, gain=1.0, vel_lo=vel_lo, rr_count=len(group),
                                      rr_index=ri, flags=nsp.ONESHOT, choke=choke, decay=decay))
    print(f"{keys} {len(files)} files, {n} layers, gain {nsp.db(g):+.1f} dB", flush=True)

samples = [(nsp.encode_ogg(a, 4), 0, 0) for a in audio]
size = nsp.write_pack(out, samples, zones, flags=1)
secs = sum(len(a) for a in audio) / nsp.SR
print(f"{len(samples)} samples, {len(zones)} zones, {secs:.0f} s ({secs * nsp.SR * 2 / 1e6:.1f} MB as 16-bit mono), pack {size / 1e6:.2f} MB")
