"""Builds the partial oriental recordings (round 4): the only clean-licence oud/qanun/ney material found.

  qanun_rec.nsp  Freesound 211133 "kanun_moderate_Chromatic_moreIsolated" by barisbozkurt (Barış Bozkurt),
                 CC0 1.0, recorded for the CompMusic project (UPF): a Turkish kanun played note by note,
                 descending chromatically. Cut at the onsets, every note's pitch measured; one take per
                 semitone F3..E6 (the measured cents go into the zone: the kanun's mandal positions are not
                 equal-tempered). The octave of each note comes from the descending order of the scale (a
                 tracker octave slip is folded back next to the previous note); the partial-series octave
                 test of melodic.py is off here (the kanun's triple courses blur it). Natural decay kept until the next note was struck.
  ney_rec.nsp    Freesound 440815, 440816, 440817 "ney-1", "ney-01", "Ney Melody_09" by avnonsen, CC0 1.0
                 (home recordings of a ney), and Freesound 194637 "Scale of Huzzam Makam" by ajaysm (Ajay
                 Srinivasamurthy; ney at the Galata Electroacoustic Orchestra programme, Genova 2013), CC BY 4.0,
                 credited: the stable sustained notes (pitch within +-0.25 semitone for at
                 least 0.9 s) cut out of the phrases, one per pitch, looped. Pitch from the frame-by-frame
                 tracker (the ney's fundamental dominates); the partial-series octave test is off (the
                 player's vibrato smears the partials beyond its 3 % window). Few pitches: material for a hybrid
                 model (breath, attack, timbre), not a complete instrument.

The Freesound originals need a login to download; the files used are Freesound's public high-quality
previews (Ogg Vorbis, 44.1 kHz; the kanun original is itself an MP3), so these are lossy sources:
bandwidth and noise are measured and reported in docs/SAMPLE_SOURCES.md.

usage: python3 build_oriental_partial.py <dir with the CC0 Freesound previews> <out dir> [--by <dir with the
       CC BY previews>] [qanun|ney]"""
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(__file__))
import melodic  # noqa: E402
import nsp  # noqa: E402

argv = list(sys.argv[1:])
BY = None
if "--by" in argv:
    i = argv.index("--by")
    BY = argv[i + 1]
    del argv[i: i + 2]
src, outdir = argv[0], argv[1]
SR = nsp.SR


def onsets(x, jump_db=12, floor_db=-40, gap_s=0.6):
    env = nsp.envelope_db(x, 0.01)
    on = [i for i in range(3, len(env)) if env[i] - env[i - 3] > jump_db and env[i] > floor_db]
    st = []
    for i in on:
        if not st or i - st[-1] > gap_s / 0.01:
            st.append(i)
    return [int(i * 0.01 * SR) for i in st]


def qanun():
    path = os.path.join(src, "211133_2549676-hq.ogg")
    x = nsp.load(path)
    st = onsets(x) + [len(x)]
    takes = {}
    prev = None
    for a, b in zip(st, st[1:]):
        seg = x[max(0, a - int(0.005 * SR)): b - int(0.01 * SR)]
        if np.abs(seg).max() < 10 ** (-20 / 20) or len(seg) < int(0.8 * SR):
            continue  # tuning noises and stray strokes before the scale
        f = nsp.yin_f0(seg, start_s=0.08, dur_s=0.4, fmin=80, fmax=1500)
        if f <= 0:
            continue
        m = 69 + 12 * np.log2(f / 440)
        # the scale descends: an octave slip of the tracker is folded back next to the previous note
        if prev is not None:
            while m - prev > 6:
                m -= 12
            while prev - m > 18:
                m += 12
        prev = m
        k = int(round(m))
        if melodic.harmonic_fit(seg, k, start_s=0.05, dur_s=0.6) < 0.5:
            continue
        cand = dict(file=path, start_s=(a - int(0.005 * SR)) / SR, end_s=(b - int(0.01 * SR)) / SR, root=k, layer=0, meas=m)
        if k not in takes or (cand["end_s"] - cand["start_s"]) > (takes[k]["end_s"] - takes[k]["start_s"]):
            takes[k] = cand
    entries = [takes[k] for k in sorted(takes)]
    print("qanun takes:", [(e["root"], round(e["meas"], 2), round(e["end_s"] - e["start_s"], 1)) for e in entries])
    for e in entries:
        del e["meas"]
    opt = dict(mode="ring", quality=5, max_s=5.0, floor_db=-50, fade_frac=0.25, fade_db=-24, peak=-1.0, onset_db=-30,
               pre=0.004, fade_in=0.001, level_to=0.3, tune_max=50, pitch_tol=0.6, tune_window=(0.08, 0.4),
               octave_check=False)
    melodic.build(os.path.join(outdir, "qanun_rec.nsp"), entries, opt)


def ney():
    files = [os.path.join(src, f) for f in ("440815_9068944-hq.ogg", "440816_9068944-hq.ogg", "440817_9068944-hq.ogg")]
    if BY:
        files.append(os.path.join(BY, "194637_2385996-hq.ogg"))
    best = {}
    for path in files:
        x = nsp.load(path)
        hop = int(0.02 * SR)
        win = int(0.06 * SR)
        fr = []
        for i in range(0, len(x) - win, hop):
            seg = x[i: i + win]
            f = nsp.yin_f0(np.concatenate([seg, seg]), start_s=0, dur_s=2 * win / SR, fmin=150, fmax=2000) \
                if np.sqrt(np.mean(seg ** 2)) > 1e-3 else 0
            fr.append(69 + 12 * np.log2(f / 440) if f > 0 else None)
        run = []
        for j, m in enumerate(fr + [None]):
            if m is not None and run and abs(m - fr[run[-1]]) < 0.25:
                run.append(j)
                continue
            if len(run) * 0.02 >= 0.9:
                ms = np.array([fr[q] for q in run])
                k = int(round(float(np.median(ms))))
                a, b = run[0] * hop, run[-1] * hop + win
                # the frame tracker is coarse (whole-sample periods): refine over the whole held note and
                # re-round, so a note 30-50 cents sharp of k goes to the nearer key
                c = melodic.fine_cents(x[a:b], k, 0.0, (b - a) / SR)
                if c is not None and abs(c) > 50:
                    k += 1 if c > 0 else -1
                d = dict(file=path, start_s=max(0.0, a / SR - 0.08), end_s=b / SR, root=k, layer=0, sd=float(np.std(ms)))
                if k not in best or (b - a) / SR > best[k]["end_s"] - best[k]["start_s"]:
                    best[k] = d
            run = [j] if m is not None else []
    entries = [best[k] for k in sorted(best)]
    print("ney takes:", [(e["root"], round(e["end_s"] - e["start_s"], 2), round(e["sd"] * 100)) for e in entries])
    for e in entries:
        del e["sd"]
    opt = dict(mode="loop", quality=5, loop_min=0.35, loop_start=0.25, xfade=0.1, loop_end_max=4.0, peak=-2.0,
               onset_db=-30, pre=0.01, level_from=0.1, level_to=0.6, tune_max=50, pitch_tol=0.6, sus_drop_db=12,
               skip_bad_pitch=True, octave_check=False)
    melodic.build(os.path.join(outdir, "ney_rec.nsp"), entries, opt)


if __name__ == "__main__":
    which = argv[2:] or ["qanun", "ney"]
    if "qanun" in which:
        qanun()
    if "ney" in which:
        ney()
