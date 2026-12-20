"""Builds the round-4 melodic packs for strings, winds, accordion and basses from CC0 libraries:

  violin_solo.nsp    VSCO-2-CE Solo Violin, arco with vibrato: 15 notes (G3..C7, major thirds) x p/f, looped
  cello_solo.nsp     Karoryfer x bigcat cello, sustained: 17 notes (C2..C6, minor thirds) x p/mp/mf/f x
                     2 bow strokes (down/up, as round robins), looped
  strings_pizz.nsp   VSCO-2-CE Violin Section Pizz + Cello Section pizzT: 2 layers x 2 round robins
  bass_upright.nsp   Karoryfer Meatbass pizzicato (1958 Otto Rubner double bass): 13 notes (minor thirds, C1-C4)
                     x 4 layers x 4 round robins
  bass_electric.nsp  Karoryfer Growlybass (Squier Jazz Bass, fingers, direct): 13 notes x 4 layers x 4 rr,
                     decays to 5 s, release noises (5 rr)
  trumpet.nsp        VSCO-2-CE Trumpet sus (non-vibrato; the engine adds vibrato that fades in): 10 notes x 2
  clarinet.nsp       VSCO-2-CE Clarinet susLong: 11 notes x 3 layers, looped (replaces the 9-note FreePats one)
  sax_tenor.nsp      VCSL Tenor Saxophone, non-vibrato: 23 notes (whole tones) x 2 layers, looped
  sax_alto.nsp       Karoryfer Weresax (alto, condenser mic): 16 notes (whole tones) x p/f x 2 rr, looped
  accordion.nsp      FreePats Button Accordion HN (Hohner, Jeff Stauffer): 17 notes, looped, release noises

usage: python3 build_orchestral.py <sources dir> <out dir> [pack ...]
  <sources dir> holds VSCO-2-CE/, VCSL/ (raw files from github.com/sgossner), bigcat/, meatbass/, growly/,
  weresax/ (unzipped GitHub releases of github.com/sfzinstruments/karoryfer.*) and accordion/ (FreePats 7z).

The libraries number octaves differently; every note's pitch is measured (scripts/samples/melodic.py) and
the build stops if a file does not sound where it is mapped. Processing as in melodic.py. Sustained
instruments carry a measured legato offset per zone (where a tied note enters the recording, past its
attack); release noises are TRIG_RELEASE zones (format v2)."""
import glob
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
import melodic  # noqa: E402
import nsp  # noqa: E402

src, outdir = sys.argv[1], sys.argv[2]
V = os.path.join(src, "VSCO-2-CE")
FLAT = {"db": "C#", "eb": "D#", "gb": "F#", "ab": "G#", "bb": "A#"}


def midi(name, offset=0):
    n = name.strip()
    low = n.lower()
    for k, v in FLAT.items():
        if low.startswith(k):
            n = v + n[2:]
            break
    n = n[0].upper() + n[1:]
    return nsp.midi_of(n) + offset


def f(path):
    assert os.path.exists(path), path
    return path


LOOP = dict(mode="loop", quality=4, loop_min=1.2, xfade=0.2, loop_start=0.7, peak=-1.5, onset_db=-35, pre=0.004,
            level_from=0.4, level_to=1.2, min_step_db=3.0)
RING = dict(mode="ring", quality=4, floor_db=-60, fade_frac=0.3, fade_db=-28, peak=-1.0, onset_db=-35, pre=0.003,
            fade_in=0.0015, level_to=0.4, min_step_db=2.5)


def violin_solo():
    d = os.path.join(V, "Strings/Solo Violin/Arco Vib")
    e = []
    for n in ("G3", "A3", "C4", "E4", "G4", "A4", "C5", "E5", "G5", "A5", "C6", "E6", "G6", "A6", "C7"):
        for li, dyn in enumerate(("p", "f")):
            p = os.path.join(d, f"LLVln_ArcoVib_{n}_{dyn}.wav")
            if os.path.exists(p):
                e.append(dict(file=p, root=midi(n), layer=li))
    return e, dict(LOOP, loop_min=1.0, vel_ranges=[(0, 74), (75, 127)])


def cello_solo():
    d = os.path.join(src, "bigcat/Karoryfer_Bigcat_cello/Samples/sus")
    e = []
    for n in ("C1", "Eb1", "Gb1", "A1", "C2", "Eb2", "Gb2", "A2", "C3", "Eb3", "Gb3", "A3", "C4", "Eb4", "Gb4", "A4", "C5"):
        for li, dyn in enumerate(("p", "mp", "mf", "f")):
            for ri, bow in enumerate(("d", "g")):
                e.append(dict(file=f(os.path.join(d, f"{n}_{dyn}_{bow}.wav")), root=midi(n, 12), layer=li, rr=ri))
    return e, dict(LOOP, loop_min=0.9, loop_start=0.6, loop_end_max=4.5, vel_ranges=[(0, 32), (33, 64), (65, 96), (97, 127)])


def strings_pizz():
    e = []
    d = os.path.join(V, "Strings/Cello Section/pizzT")
    for n in ("C1", "E1", "G1", "B1", "D2", "F2", "A2", "C3"):
        for li in (0, 1):
            for ri in (0, 1):
                e.append(dict(file=f(os.path.join(d, f"pizzT_{n}_v{li + 1}_RR{ri + 1}.wav")), root=midi(n, 12), layer=li, rr=ri))
    d = os.path.join(V, "Strings/Violin Section/Pizz")
    for n in ("G2", "A2", "B2", "D3", "F#3", "A3", "C4", "E4", "G4", "B4", "D5"):
        for li in (0, 1):
            for ri in (0, 1):
                e.append(dict(file=f(os.path.join(d, f"VlnEns_Pizz_{n}_v{li + 1}_rr{ri + 1}.wav")), root=midi(n, 12), layer=li, rr=ri))
    return e, dict(RING, max_s=2.2, floor_db=-55, fit_min=0.25, tune_window=(0.08, 0.3), pack_gain=2.0, vel_ranges=[(0, 74), (75, 127)])


def bass_upright():
    d = os.path.join(src, "meatbass/Meatbass/Samples/pizz")
    e = []
    # a0 left out: it measures 73 cents flat of A0 (below the instrument's C1 in fifths tuning)
    for n in ("c1", "eb1", "gb1", "a1", "c2", "eb2", "gb2", "a2", "c3", "eb3", "gb3", "a3", "c4"):
        for li in range(4):
            for ri in range(4):
                # Meatbass names follow MIDI octaves (c1 = MIDI 24, the low C of its fifths tuning): measured
                e.append(dict(file=f(os.path.join(d, f"{n}_vl{li + 1}_rr{ri + 1}.wav")), root=midi(n), layer=li, rr=ri))
    # pack gains: plucked basses and pizzicato are quiet next to the piano for the same peak (+4 to +8 dB)
    return e, dict(RING, max_s=3.0, fit_min=0.3, pack_gain=2.5, vel_ranges=[(0, 40), (41, 72), (73, 100), (101, 127)])


def bass_electric():
    d = os.path.join(src, "growly/Growlybass/sustain")
    e = []
    for n in ("e2", "gb2", "a2", "c3", "eb3", "gb3", "a3", "c4", "eb4", "gb4", "a4", "c5", "eb5"):
        for li, dyn in enumerate(("pp", "p", "f", "ff")):
            for ri in range(4):
                e.append(dict(file=f(os.path.join(d, f"{n}_{dyn}_rr{ri + 1}.wav")), root=midi(n, -12), layer=li, rr=ri))
        # release noises (the string stopped by the fingers), 5 round robins per note, as the library maps
        # them: 4 dB under the notes, 7 dB quieter per second the note was held
        rd = os.path.join(src, "growly/Growlybass/release")
        for ri in range(5):
            e.append(dict(file=f(os.path.join(rd, f"{n}_rel_rr{ri + 1}.wav")), root=midi(n, -12), rr=ri, trigger="release",
                          gain_db=-4.0, rt_decay=7.0))
    # the low E (41 Hz) has stretched partials that blur the octave test: a looser margin for this bass
    # round 4b: decays kept to 5 s (was cut at 3 s): the pack lives in a file-backed cache now
    return e, dict(RING, max_s=5.0, fit_min=0.3, fit_delta=0.05, pack_gain=2.0, rel_max_s=0.6, vel_ranges=[(0, 40), (41, 72), (73, 100), (101, 127)])


def trumpet():
    d = os.path.join(V, "Brass/Trumpet/sus")
    e = []
    for n in ("F2", "A2", "C3", "D#3", "G3", "A#3", "D4", "F4", "A4", "C5"):
        for li, v in enumerate((1, 3)):
            e.append(dict(file=f(os.path.join(d, f"Sum_SHTrumpet_sus_{n}_v{v}_rr1.wav")), root=midi(n, 12), layer=li))
    return e, dict(LOOP, vel_ranges=[(0, 79), (80, 127)])


def clarinet():
    d = os.path.join(V, "Woodwinds/Clarinet/susLong")
    e = []
    for n in ("D2", "F2", "A#2", "D3", "F3", "A#3", "D4", "F4", "A#4", "D5", "F#5"):
        for li in range(3):
            # the library's "F#5" files sound F (measured 89.0 on all three layers): mapped where they sound
            root = midi("F5", 12) if n == "F#5" else midi(n, 12)
            e.append(dict(file=f(os.path.join(d, f"DCClar_susLong_{n}_v{li + 1}_rr1_sum.wav")), root=root, layer=li))
    return e, dict(LOOP, vel_ranges=[(0, 52), (53, 94), (95, 127)])


def sax_tenor():
    d = os.path.join(src, "VCSL/Aerophones/Reed Aerophones/Tenor Saxophone/Non-Vibrato")
    e = []
    for p in sorted(glob.glob(os.path.join(d, "BrettTenor_NV_Main_*_vl*_rr1.wav"))):
        n = os.path.basename(p).split("_")[3]
        v = int(os.path.basename(p).split("_vl")[1][0])
        e.append(dict(file=p, root=midi(n, 12), layer=v - 2))
    return e, dict(LOOP, vel_ranges=[(0, 79), (80, 127)])


def sax_alto():
    d = os.path.join(src, "weresax/Weresax/Samples/alto")
    e = []
    for n in ("db2", "eb2", "f2", "g2", "a2", "b2", "db3", "eb3", "f3", "g3", "a3", "b3", "db4", "eb4", "f4", "g4"):
        for li, dyn in enumerate(("p", "f")):
            for ri in (0, 1):
                e.append(dict(file=f(os.path.join(d, f"{n}_{dyn}_rr{ri + 1}_cnd.wav")), root=midi(n, 12), layer=li, rr=ri))
    return e, dict(LOOP, vel_ranges=[(0, 74), (75, 127)])


def accordion():
    d = glob.glob(os.path.join(src, "accordion/Button Accordion*"))[0]
    e = []
    for p in sorted(glob.glob(os.path.join(d, "Button Accordion HN *.wav"))):
        n = os.path.basename(p).rsplit(" ", 1)[1][:-4]
        e.append(dict(file=p, root=midi(n, -12), layer=0))
        # the valves closing and the bellows stopping: one release noise per note, 8 dB under the note
        rp = os.path.join(d, "rel", os.path.basename(p)[:-4] + "_rel.wav")
        e.append(dict(file=f(rp), root=midi(n, -12), trigger="release", gain_db=-8.0))
    # the bank is tuned 7-38 cents flat (the SFZ corrects it with tune=); the measured tuning goes in the zone
    # several reed ranks sound together, so the partial-series octave test is inconclusive (fits 0.25-0.5 at
    # every octave); the notes are mapped as the bank's own SFZ maps them (an octave under the file names) and
    # the measured pitch (YIN) still has to agree within 0.6 semitone
    return e, dict(LOOP, loop_min=0.5, loop_start=0.5, xfade=0.12, tune_max=45, octave_check=False, rel_max_s=0.6)


PACKS = dict(violin_solo=violin_solo, cello_solo=cello_solo, strings_pizz=strings_pizz, bass_upright=bass_upright,
             bass_electric=bass_electric, trumpet=trumpet, clarinet=clarinet, sax_tenor=sax_tenor, sax_alto=sax_alto,
             accordion=accordion)

if __name__ == "__main__":
    for name in (sys.argv[3:] or list(PACKS)):
        entries, opt = PACKS[name]()
        print(f"== {name}: {len(entries)} files", flush=True)
        melodic.build(os.path.join(outdir, f"{name}.nsp"), entries, opt)
