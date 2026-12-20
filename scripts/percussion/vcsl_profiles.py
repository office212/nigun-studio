# Band profiles of the VCSL strokes (CC0, https://github.com/sgossner/VCSL) the synthesised percussion
# is calibrated against: 1/3-octave power 63 Hz - 12.5 kHz in two windows from the onset (0-30 ms and
# 30-150 ms), dB of the total. One line per drum note. usage: vcsl_profiles.py <VCSL dir>
# The frame drums 89/90 are the VCSL "Frame Drum" HDrumL/HDrumS; 88 is Tambourine 2; 105 the finger cymbals.
import sys, numpy as np
from scipy.io import wavfile
V = sys.argv[1]
M = V + "/Membranophones/Struck Membranophones/"; I = V + "/Idiophones/Struck Idiophones/"
SRC = {84: [M + "Darbuka/Darbuka_1_hit_vl2_rr1.wav", M + "Darbuka/Darbuka_1_hit_vl2_rr2.wav"],
       85: [M + "Darbuka/Darbuka_2_hit_vl2_rr1.wav", M + "Darbuka/Darbuka_2_hit_vl2_rr2.wav"],
       86: [M + "Darbuka/Darbuka_3_hit_vl2_rr1.wav", M + "Darbuka/Darbuka_3_hit_vl2_rr2.wav"],
       87: [M + "Darbuka/Darbuka_4_hit_vl2_rr1.wav", M + "Darbuka/Darbuka_4_hit_vl2_rr2.wav"],
       108: [M + "Darbuka/Darbuka_5_hit_vl2_rr1.wav", M + "Darbuka/Darbuka_5_hit_vl2_rr2.wav"],
       89: [M + "Frame Drum/HDrumL_Hit_v3_rr1_Sum.wav", M + "Frame Drum/HDrumL_Hit_v3_rr2_Sum.wav"],
       90: [M + "Frame Drum/HDrumS_Hit_v3_rr1_Sum.wav", M + "Frame Drum/HDrumS_Hit_v3_rr2_Sum.wav"],
       88: [I + "Tambourine 2/Tamb2_Hit_v2_rr2_Mid.wav", I + "Tambourine 2/Tamb2_Hit_v1_rr1_Mid.wav"],
       105: [I + "Finger Cymbals/Fing_Cymb.wav"]}
def bands(x):
    w = np.ones(len(x)); S = np.abs(np.fft.rfft(x * w, 8192)) ** 2; f = np.fft.rfftfreq(8192, 1 / 48000)
    out = []; fc = 50.0
    while fc < 16000:
        m = (f >= fc / 2 ** (1 / 6)) & (f < fc * 2 ** (1 / 6)); out.append(S[m].sum() + 1e-20); fc *= 2 ** (1 / 3)
    return np.array(out)
for note, files in SRC.items():
    acc = 0
    for p in files:
        sr, x = wavfile.read(p); x = x.astype(float); x = x.mean(1) if x.ndim > 1 else x
        if sr != 48000:
            from scipy.signal import resample_poly
            x = resample_poly(x, 48000, sr)
        i = int(np.argmax(np.abs(x) > 0.05 * np.abs(x).max())); y = x / np.abs(x).max()
        acc = acc + np.concatenate([bands(y[i:i + 1440]), bands(y[i + 1440:i + 7200])])
    b = 10 * np.log10(np.concatenate([acc[1:25], acc[26:50]])); b -= 10 * np.log10(np.sum(10 ** (b / 10)))
    print(note, " ".join(f"{v:.2f}" for v in b))
