"""Builds darbuka_metal.nsp (round 4): an aluminium-shell doumbek (Mid-East Percussion, 12" x 20") recorded by
pjcohen, Freesound pack 23315 "Doumbek", CC BY 4.0 (attribution: "Doumbek samples by pjcohen
(freesound.org), CC BY 4.0"). Plays the "Egyptian Darbuka (aluminium, ringing)" preset; keys follow the app's
drum map (instruments/DrumKits.kt).

  84 doum   Doumbek_Doum1/2/3 (3 round robins)
  85 tek    Doumbek_Ka1/2 (the rim strokes)
  86 ka     the same rim strokes, 5 dB softer and in the other order (a left-hand ka)
  87 slap   Doumbek_Mute1
  111 doholla  the doum a major third down
Other strokes (pop, roll) stay synthesised. The files are Freesound's public high-quality previews (Ogg).

usage: python3 build_darbuka_metal.py <dir with the previews> <out.nsp>"""
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(__file__))
import nsp  # noqa: E402

src, out = sys.argv[1], sys.argv[2]
DOUM = ["413807_394391", "413806_394391", "413805_394391"]
KA = ["413797_394391", "413798_394391"]
MUTE = ["413804_394391"]


def hit(name, max_s):
    x = nsp.load(os.path.join(src, f"{name}-hq.ogg"), channels=2)
    x = x[nsp.onset(x, rel_db=-30, pre=0.001):]
    x = nsp.trim_tail(x, max_s, floor_db=-60, fade_s=min(0.25 * max_s, 0.5))
    return nsp.fade_in(x, 0.0003)


def rms(x):
    m = x.mean(axis=1)
    return float(np.sqrt(np.mean(m[: int(0.1 * nsp.SR)] ** 2))) + 1e-9


audio, zones = [], []


def add(keys, root, hits, target_db, layers=1, order=None, gain_db=0.0):
    hs = [(n, hit(n, 1.5)) for n in hits]
    if order:
        hs = [hs[i] for i in order]
    g = 10 ** (target_db / 20) / max(float(np.abs(x).max()) for _, x in hs)
    srt = sorted(range(len(hs)), key=lambda i: rms(hs[i][1]))
    groups = [list(a) for a in np.array_split(np.array(srt), layers)] if layers > 1 else [list(range(len(hs)))]
    lv = [float(np.mean([rms(hs[i][1]) for i in gr])) for gr in groups]
    for li, gr in enumerate(groups):
        lo, hi = round(li * 128 / len(groups)), round((li + 1) * 128 / len(groups)) - 1
        vel_lo = float(np.clip((lv[li - 1] / lv[li]) if li > 0 else (lv[0] / lv[1] if len(lv) > 1 else 0.35), 0.15, 0.95))
        for ri, i in enumerate(gr):
            idx = len(audio)
            audio.append(hs[i][1] * g * 10 ** (gain_db / 20))
            for k in keys:
                zones.append(nsp.Zone(idx, k, k, root, lo, hi, vel_lo=vel_lo, rr_count=len(gr), rr_index=ri, flags=nsp.ONESHOT))


add((84,), 84, DOUM, -2.0, layers=1)
add((85,), 85, KA, -4.0)
add((86,), 86, KA, -4.0, order=[1, 0], gain_db=-5.0)
add((87,), 87, MUTE, -4.0)
add((111,), 111 + 4, DOUM, -2.0)
samples = [(nsp.encode_ogg(a, 5), 0, 0) for a in audio]
size = nsp.write_pack(out, samples, zones, flags=1, gain=1.41)
print(f"{len(samples)} samples, {len(zones)} zones, pack {size / 1e3:.0f} kB, "
      f"{sum(len(a) * 2 for a in audio) / nsp.SR:.1f} s mono-equivalent")
