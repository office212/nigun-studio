"""Builds guitar_steel.nsp and guitar_nylon.nsp (round 4) from Meta Open Sound (Meta Platforms, CC0 1.0):
Meta Steel Guitar and Meta Nylon Guitar, 24-bit/48 kHz WAV release ZIPs of
https://github.com/facebookincubator/Meta-open-sound (tags meta-steel-guitar-v1.0.0, meta-nylon-guitar-v1.0.0).

usage: python3 build_guitars.py <dir with steel/ and nylon/ (the unzipped WAV releases)> <out dir>

Both guitars were recorded chromatically on every string with three dynamics. Selected: every second
semitone (E2, F#2, ... so a played note is at most one semitone from its recording), each pitch on the
string a player would use in first position (the README's own rule: the lowest string that reaches it at
fret 4 or below, high E from E4 up), all three dynamics as velocity layers:
  steel: Vel01 soft (p), Vel02 medium (mf), Vel03 hard (f);
  nylon: Vel01 fingerstyle, Vel02 light pick, Vel03 firm pick (the README's ordered ramp).
Processing (scripts/samples/melodic.py): mono, onset trim, DC removed, pitch verified, decay kept to
-58 dB or 5 s (4 s above C5) with a decay-shaped fade, notes evened out on their loudest layer, each layer at least 3 dB over the one below (the
recorded p and mf differ by about 1 dB, mostly in brightness), Ogg q4."""
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
import melodic  # noqa: E402
import nsp  # noqa: E402

src, outdir = sys.argv[1], sys.argv[2]
STRINGS = [("LowE", 40), ("A", 45), ("D", 50), ("G", 55), ("B", 59), ("HighE", 64)]
NAMES = ["C", "Cs", "D", "Ds", "E", "F", "Fs", "G", "Gs", "A", "As", "B"]


def note_name(m):
    return f"{NAMES[m % 12]}{m // 12 - 1}"


def string_for(m):
    if m >= 64:
        return "HighE"
    best = None
    for s, open_ in STRINGS:
        if 0 <= m - open_ <= 4:
            best = best or s
    return best


def entries(kind, lo, hi, layer_names):
    d = os.path.join(src, kind)
    out = []
    for m in range(lo, hi + 1, 2):
        s = string_for(m)
        for li, ln in enumerate(layer_names):
            f = os.path.join(d, f"INSGuitar{kind.capitalize()}_String{s}_{ln}_{note_name(m)}_01.wav")
            assert os.path.exists(f), f
            out.append(dict(file=f, root=m, layer=li, rr=0, len_mul=0.8 if m > 72 else 1.0))
    return out


opt = dict(mode="ring", quality=4, pitch_tol=0.8, max_s=5.0, floor_db=-58, fade_frac=0.3, fade_db=-28, peak=-1.0, onset_db=-35,
           pre=0.003, fade_in=0.0015, level_to=0.4, min_step_db=3.0, vel_ranges=[(0, 47), (48, 96), (97, 127)])
if __name__ == "__main__":
    which = sys.argv[3:] or ["steel", "nylon"]
    if "steel" in which:
        melodic.build(os.path.join(outdir, "guitar_steel.nsp"), entries("steel", 40, 84, ["Vel01", "Vel02", "Vel03"]),
                      dict(opt, pack_gain=1.6))  # +4 dB: the steel guitar sits 9 dB under the nylon one at the same peak
    if "nylon" in which:
        melodic.build(os.path.join(outdir, "guitar_nylon.nsp"),
                      entries("nylon", 40, 82, ["Vel01Finger", "Vel02Pick", "Vel03Pick"]),
                      dict(opt, vel_ranges=[(0, 42), (43, 85), (86, 127)]))
