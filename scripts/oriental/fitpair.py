"""Compare a model preset against a recorded (sampled) preset of the same instrument family playing the
same notes through the same engine: ASSETS=<sample dir> fitpair.py <build> <model preset> <ref preset> [K=V ...]"""
import sys, os, numpy as np
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__))); sys.path.insert(0, os.path.dirname(__file__))
import lab, fit
build, mp, rp = sys.argv[1], sys.argv[2], sys.argv[3]
over = dict(kv.split('=') for kv in sys.argv[4:])
pres = lab.load_presets(); tempo = 84; spb = 60 / tempo
# long bowed notes in four registers (detached), then the tarab phrase
notes = []
t = 0.0
for k in (55, 62, 67, 69, 72, 76, 79, 64, 60):
    notes.append((t, 1.8, k, 0.75)); t += 2.4
for k, v in ((67, .45), (67, .95)):
    notes.append((t, 1.8, k, v)); t += 2.4
ev = [(int(a / spb * lab.PPQ), int(l / spb * lab.PPQ), k, v) for a, l, k, v in notes]
out = os.environ.get('OUT', '/tmp/fitout'); os.makedirs(out, exist_ok=True)
specs = []
for tag, pr in (('m', mp), ('r', rp)):
    p = dict(pres[pr])
    for k in ("REV_ON", "DLY_ON", "CHO_ON"): p[k] = 0.0
    p["LFO_PITCH"] = 0.0; p["MONO"] = 0.0
    if tag == 'm':
        for k, v in over.items(): p[k] = float(v)
    specs.append(lab.spec('pair_' + tag, tempo, ev, p, [0] * 12))
open(os.path.join(out, 'pair.spec'), 'w').write(''.join(specs))
import subprocess
subprocess.run([os.path.join(build, 'render_spec'), os.path.join(out, 'pair.spec'), out, os.environ['ASSETS']], check=True, capture_output=True)
res = {}
for tag in ('m', 'r'):
    L, R = lab.read(os.path.join(out, 'pair_%s.wav' % tag)); y = (L + R) / 2
    kt = float(os.environ.get('TILT', '0'))
    if kt and tag == 'm': y = (1 - kt) * y + kt * 6.0 * np.concatenate([[0], np.diff(y)])
    y /= np.max(np.abs(y)) + 1e-12
    res[tag] = (y, fit.summary(y, [dict(t=a, gap=l, midi=k, pk=0) for a, l, k, v in notes], tag))
    # sustain noise: 0.6-1.4 s into each note, energy between partials / on partials
    nz = []
    for a, l, k, v in notes:
        s = y[int((a + 0.6) * 48000):int((a + 1.4) * 48000)]; f0 = 440 * 2 ** ((k - 69) / 12)
        N = 1 << 15; X = np.abs(np.fft.rfft(s * np.hanning(len(s)), N)) ** 2; f = np.fft.rfftfreq(N, 1 / 48000)
        ins = np.zeros_like(f, bool)
        for h in range(1, int(9000 / f0)): ins |= (f > h * f0 * 0.985) & (f < h * f0 * 1.015)
        b = (f > 100) & (f < 9000); nz.append(10 * np.log10(X[b & ~ins].sum() / X[b & ins].sum()))
    res[tag][1]['sus_noise'] = float(np.median(nz))
    # velocity: level and centroid soft vs hard (last two notes)
    lv = []
    for a, l, k, v in notes[-2:]:
        s = y[int((a + 0.3) * 48000):int((a + 1.2) * 48000)]
        X = np.abs(np.fft.rfft(s)) ** 2; f = np.fft.rfftfreq(len(s), 1 / 48000)
        lv.append((10 * np.log10(np.mean(s ** 2)), (X * f).sum() / X.sum()))
    res[tag][1]['vel'] = (lv[1][0] - lv[0][0], lv[1][1] / lv[0][1])
print('%s vs %s (recorded)' % (mp, rp))
sc = fit.compare(res['r'][1], res['m'][1])
print('sustain noise between partials dB: ref %.1f model %.1f' % (res['r'][1]['sus_noise'], res['m'][1]['sus_noise']))
print('velocity 0.45->0.95: ref %+.1f dB x%.2f centroid; model %+.1f dB x%.2f' % (*res['r'][1]['vel'], *res['m'][1]['vel']))
