#!/usr/bin/env python3
"""
Synthetic humming for the "hum a song" acceptance test (round 6). SYNTHETIC, not a person:
a glottal-pulse source (Rosenberg pulse, per-period jitter and shimmer), a nasal "mmm"
vocal tract (formant resonators plus the nasal anti-resonance), vibrato that grows on long
notes, slides and scoops between notes, re-articulated repeated notes, breath noise and
breaths in the gaps, a singer who is not tuned to A440 and whose intonation and timing wander.

The melody, its tempo and its tuning are written to a JSON file next to the WAV: the ground
truth the test scores the app's transcription against.

Usage: python3 scripts/hum/synth_hum.py <out-dir>
Writes rast-hum-synthetic.wav/.json and freygish-hum-synthetic.wav/.json (22.05 kHz, 16-bit mono).
Deterministic (fixed seeds).
"""
import json, math, os, sys
import numpy as np
from scipy.signal import lfilter, resample_poly

FS = 88200          # synthesis rate (decimated by 4 to 22.05 kHz: less aliasing of the pulse)

# (beats, degree name) per melody; names map to (semitones above the tonic, cents from 12-TET)
RAST_DEG = {"C": (0, 0), "D": (2, 0), "E-": (4, -45.4), "F": (5, 0), "G": (7, 0), "A": (9, 0), "B-": (11, -45.4)}
RAST = [  # Rast on C: the sayr up to the ghammaz G and back, E half-flat everywhere, B half-flat once
    (1, "C"), (.5, "D"), (.5, "E-"), (1, "F"), (1, "G"),
    (.5, "A"), (.5, "G"), (.5, "F"), (.5, "E-"), (1, "F"), (1, "G"),
    (.5, "G"), (.5, "F"), (1, "E-"), (.5, "D"), (.5, "E-"), (1, "F"),
    (1, "E-"), (1, "D"), (2, "C"),
    (.5, "C"), (.5, "C"), (.5, "D"), (.5, "E-"), (1, "F"), (.5, "F"), (.5, "G"),
    (1, "A"), (.5, "B-"), (.5, "A"), (2, "G"),
    (.5, "G"), (.5, "F"), (.5, "E-"), (.5, "F"), (.5, "G"), (.5, "F"), (.5, "E-"), (.5, "D"),
    (1, "E-"), (1, "D"), (2, "C"),
]
FREY_DEG = {"C3": (-2, 0), "D": (0, 0), "Eb": (1, 0), "F#": (4, 0), "G": (5, 0), "A": (7, 0), "Bb": (8, 0), "C": (10, 0)}
FREYGISH = [  # Ahava Rabbah (freygish) on D, a Hasidic dance tune shape
    (.5, "D"), (.5, "Eb"), (.5, "F#"), (.5, "G"), (1, "A"), (1, "A"),
    (.5, "Bb"), (.5, "A"), (.5, "G"), (.5, "F#"), (1, "G"), (1, "A"),
    (.5, "A"), (.5, "G"), (.5, "F#"), (.5, "Eb"), (1, "F#"), (1, "G"),
    (.5, "F#"), (.5, "Eb"), (1, "D"), (2, "D"),
    (.5, "C3"), (.5, "D"), (.5, "Eb"), (.5, "F#"), (1, "G"), (1, "A"),
    (1, "Bb"), (.5, "A"), (.5, "G"), (2, "A"),
    (.5, "G"), (.5, "F#"), (.5, "Eb"), (.5, "F#"), (.5, "G"), (.5, "F#"), (.5, "Eb"), (.5, "D"),
    (1, "Eb"), (1, "C3"), (2, "D"),
]


def resonator(x, f, bw, fs):
    r = math.exp(-math.pi * bw / fs); th = 2 * math.pi * f / fs
    a = [1, -2 * r * math.cos(th), r * r]
    return lfilter([1 - r], a, x)


def antiresonator(x, f, bw, fs):
    r = math.exp(-math.pi * bw / fs); th = 2 * math.pi * f / fs
    b = np.array([1, -2 * r * math.cos(th), r * r]); b /= b.sum()
    return lfilter(b, [1], x)


def render(melody, degrees, tonic_midi, bpm, detune_cents, seed, rubato=0.02):
    rng = np.random.default_rng(seed)
    beat = 60.0 / bpm
    lead_in = 0.6
    # timing: onsets wander (+-18 ms) and the tempo breathes a little
    notes = []
    t_beats = 0.0
    clock = lead_in   # the singer's own clock: the tempo breathes (+-2 % over 16 beats), it does not jump
    for i, (beats, name) in enumerate(melody):
        semi, cents = degrees[name]
        drift = 1 + rubato * math.sin(2 * math.pi * t_beats / 16)
        onset = clock + rng.normal(0, 0.012)
        dur = beats * beat * drift
        clock += dur
        scatter = rng.normal(0, 7)                     # intonation of this note
        midi_true = tonic_midi + semi + (cents + detune_cents + scatter) / 100
        notes.append(dict(index=i, beat=t_beats, beats=beats, name=name, midi=tonic_midi + semi, cents=cents,
                          onset=onset, dur=dur, sung_midi=midi_true))
        t_beats += beats
    total = notes[-1]["onset"] + notes[-1]["dur"] + 0.8
    n = int(total * FS)
    f0_midi = np.zeros(n); amp = np.zeros(n)
    t = np.arange(n) / FS
    for k, nt in enumerate(notes):
        a = int(nt["onset"] * FS)
        # repeated pitch or every 6th note: detached (a breath / "mm-mm"), else legato
        nxt = notes[k + 1] if k + 1 < len(notes) else None
        same_next = nxt is not None and nxt["midi"] == nt["midi"]
        detached = nxt is None or same_next or k % 6 == 5
        gap = (0.07 if same_next else 0.11) if detached else 0.0
        end_t = (nxt["onset"] if nxt else nt["onset"] + nt["dur"]) - gap
        b = int(end_t * FS)
        seg = slice(a, b)
        tt = t[seg] - nt["onset"]
        pitch = np.full(b - a, nt["sung_midi"])
        prev = notes[k - 1] if k > 0 else None
        legato_in = prev is not None and pitch.size and not (prev["midi"] == nt["midi"] or (k - 1) % 6 == 5)
        if legato_in:   # slide from the previous note over 50-80 ms
            g = rng.uniform(0.05, 0.08)
            w = np.clip(tt / g, 0, 1); w = w * w * (3 - 2 * w)
            pitch = prev["sung_midi"] + (nt["sung_midi"] - prev["sung_midi"]) * w
        elif k % 3 == 0:   # a scoop up into a detached note
            pitch = pitch - 0.7 * np.exp(-tt / 0.035)
        # vibrato grows after 250 ms on long notes (5.2-5.8 Hz, up to 22 cents)
        if nt["dur"] > 0.45:
            rate = rng.uniform(5.2, 5.8); depth = rng.uniform(0.15, 0.22)
            ramp = np.clip((tt - 0.25) / 0.3, 0, 1)
            pitch = pitch + depth * ramp * np.sin(2 * math.pi * rate * tt)
        f0_midi[seg] = pitch
        env = np.ones(b - a)
        att = int(0.03 * FS); rel = int(0.05 * FS) if detached else 0
        if not legato_in: env[:att] = np.linspace(0, 1, min(att, env.size))[:env.size] if env.size >= att else np.linspace(0, 1, env.size)
        if rel and env.size > rel: env[-rel:] *= np.linspace(1, 0, rel)
        level = 0.75 + 0.15 * (nt["beat"] % 2 == 0) - 0.1 * (nt["beat"] % 1 != 0)
        amp[seg] = env * level
    # fill legato joins (the voice never stops between legato notes)
    # glottal source: one Rosenberg pulse per period, period-to-period jitter and shimmer
    out = np.zeros(n)
    phase = 0.0; jit = 0.0; shim = 1.0
    hz = 440.0 * 2 ** ((np.where(f0_midi > 0, f0_midi, 60) - 69) / 12)
    Tp, Tn = 0.42, 0.16
    for i in range(n):
        if amp[i] <= 0:
            phase = 0.0; continue
        phase += hz[i] * (1 + jit) / FS
        if phase >= 1.0:
            phase -= 1.0
            jit = rng.normal(0, 0.006)          # ~0.6 % jitter
            shim = 1 + rng.normal(0, 0.04)      # ~4 % shimmer
        p = phase
        if p < Tp: g = 0.5 * (1 - math.cos(math.pi * p / Tp))
        elif p < Tp + Tn: g = math.cos(math.pi * (p - Tp) / (2 * Tn))
        else: g = 0.0
        out[i] = g * amp[i] * shim
    src = np.diff(out, prepend=0.0) * 40          # radiated: derivative of the glottal flow
    # nasal "mmm" tract: low murmur formant, weak upper formants, the nasal anti-resonance
    v = resonator(src, 280, 170, FS) * 1.0 + resonator(src, 1050, 160, FS) * 0.18 + resonator(src, 2300, 220, FS) * 0.08 + resonator(src, 3300, 300, FS) * 0.04
    v = antiresonator(v, 1500, 250, FS)
    # breath: aspiration under the voice and breaths in the gaps
    noise = rng.normal(0, 1, n)
    asp = resonator(noise, 2500, 2500, FS) * 0.012 * amp
    gaps = (amp <= 0).astype(float)
    breath = resonator(noise, 1800, 1500, FS) * 0.006 * gaps
    room = rng.normal(0, 1, n) * 0.0006
    y = v + asp + breath + room
    y = resample_poly(y, 1, 4)
    y = y / np.max(np.abs(y)) * 0.5
    return y, notes


def write(out_dir, name, melody, degrees, tonic, bpm, detune, seed, scale, root_pc):
    y, notes = render(melody, degrees, tonic, bpm, detune, seed)
    import scipy.io.wavfile as wf
    wf.write(os.path.join(out_dir, name + ".wav"), 22050, (y * 32767).astype(np.int16))
    meta = dict(synthetic=True, generator="scripts/hum/synth_hum.py", tempo=bpm, scale=scale, root=root_pc,
                detune_cents=detune, notes=[{k: (round(v, 4) if isinstance(v, float) else v) for k, v in nt.items()} for nt in notes])
    json.dump(meta, open(os.path.join(out_dir, name + ".json"), "w"), indent=1)
    print(name, "%.1f s" % (len(y) / 22050), len(notes), "notes")


if __name__ == "__main__":
    out = sys.argv[1] if len(sys.argv) > 1 else "."
    os.makedirs(out, exist_ok=True)
    write(out, "rast-hum-synthetic", RAST, RAST_DEG, 60, 92, 14, 6, "MAQAM_RAST", 0)
    write(out, "freygish-hum-synthetic", FREYGISH, FREY_DEG, 62, 132, -18, 7, "SHTAYGER_AHAVA_RABBAH", 2)
