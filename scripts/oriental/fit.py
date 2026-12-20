"""Fit a physical model to a reference recording (measurement only; references are not committed).
Extracts the reference's notes (onset, pitch, gap, level), has the model play the same notes through
render_spec, and measures both the same way: 1/3-octave long-term spectrum (normalised), attack 10-90 %,
attack noise (energy between the partials in the first 40 ms), partial decay (T60 by octave band, notes
with >= min gap), harmonic profile (partials 2-6 re 1 in the first 0.3 s).
usage: fit.py <render_spec build> <ref.wav> <preset> [K=V ...]   (env NIGUN_PRESETS=app/build/sound-demos/presets.dump; OUT=work dir; TILT=0..1 applies a
+6 dB/octave tilt to the model in analysis only, for trying the bridge-force radiation)
The references are for measurement only and are not in the repository (docs/SOUND_RANKING.md, section 3)."""
import sys, os, json, subprocess, numpy as np
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import lab
from scipy.io import wavfile
from scipy.signal import resample_poly
SR = 48000
def load(p):
    sr, x = wavfile.read(p); x = x.astype(float)
    if x.ndim > 1: x = x.mean(1)
    if sr != SR: x = resample_poly(x, SR, sr)
    return x / (np.max(np.abs(x)) + 1e-12)
def onsets(x, hop=240, W=2048):
    win = np.hanning(W); mag = []
    for i in range(0, len(x) - W, hop): mag.append(np.abs(np.fft.rfft(x[i:i + W] * win)))
    lm = np.log1p(100 * np.array(mag)); flux = np.maximum(lm[1:] - lm[:-1], 0).sum(1)
    thr = np.median(flux) + 1.5 * np.std(flux); ons = []
    for i in range(1, len(flux) - 1):
        if flux[i] > thr and flux[i] >= flux[i - 1] and flux[i] >= flux[i + 1] and (not ons or i - ons[-1] > 8): ons.append(i)
    return [(o + 1) * hop / SR + W / 2 / SR - 0.01 for o in ons]
def f0_yin(seg, fmin=60, fmax=1000):
    N = len(seg); d = np.array([np.sum((seg[:N - t] - seg[t:]) ** 2) for t in range(int(SR / fmax), int(SR / fmin))])
    taus = np.arange(int(SR / fmax), int(SR / fmin)); cm = d / (np.cumsum(d) / np.arange(1, len(d) + 1) + 1e-12)
    i = np.argmax(cm < 0.15) if np.any(cm < 0.15) else np.argmin(cm)
    while i + 1 < len(cm) and cm[i + 1] < cm[i]: i += 1
    return SR / taus[i], cm[i]
def notes_of(x, maxdur=3.0):
    on = onsets(x); out = []
    for j, t in enumerate(on):
        nxt = on[j + 1] if j + 1 < len(on) else len(x) / SR
        s = int((t + 0.04) * SR); seg = x[s:s + 2400]
        if len(seg) < 2400: continue
        f, c = f0_yin(seg)
        if c > 0.3: continue
        # YIN's octave errors (round 6): on a ney or a flute with a strong 2nd partial it can lock an octave
        # low; the spectrum decides (an f0 whose own partial is 10 dB under the partial at 2 f0, with
        # nothing at 3 f0 either, is the octave below the note)
        if os.environ.get('OCTFIX', '1') == '1':
            w = x[s:s + 9600] if len(x) >= s + 9600 else seg
            X = np.abs(np.fft.rfft(w * np.hanning(len(w)), 1 << 16)); fr = np.fft.rfftfreq(1 << 16, 1 / SR)
            pk_ = lambda q: 20 * np.log10(X[(fr > q * 0.97) & (fr < q * 1.03)].max() + 1e-12)
            if pk_(f) < pk_(2 * f) - 10 and pk_(3 * f) < pk_(2 * f) - 10: f *= 2
        m = 69 + 12 * np.log2(f / 440)
        pk = 20 * np.log10(np.max(np.abs(x[int(t * SR):int(t * SR) + 4800])) + 1e-9)
        out.append(dict(t=t, gap=min(nxt - t, maxdur), midi=m, pk=pk))
    return out
def third(x):
    N = 1 << 16; acc = np.zeros(N // 2 + 1); win = np.hanning(N)
    for i in range(0, len(x) - N, N // 2): acc += np.abs(np.fft.rfft(x[i:i + N] * win)) ** 2
    f = np.fft.rfftfreq(N, 1 / SR); cs = [80 * 2 ** (i / 3) for i in range(22)]
    v = np.array([10 * np.log10(acc[(f >= c / 2 ** (1 / 6)) & (f < c * 2 ** (1 / 6))].sum() + 1e-20) for c in cs])
    return cs, v - np.log10(acc[(f > 70) & (f < 11000)].sum() + 1e-20) * 10
def partial_env(x, s, f0, h, dur, hop=240, W=4096):
    win = np.hanning(W); out = []
    for i in range(s, s + int(dur * SR) - W // 2, hop):
        seg = x[i:i + W]
        if len(seg) < W: break
        X = np.abs(np.fft.rfft(seg * win)); b = h * f0 * W / SR
        out.append(X[int(b * 0.985):int(b * 1.015) + 2].max())
    return 20 * np.log10(np.array(out) + 1e-12)
def note_feats(x, n):
    s = int(n['t'] * SR); f0 = 440 * 2 ** ((n['midi'] - 69) / 12); seg = x[s:s + int(n['gap'] * SR)]
    env = np.sqrt(np.convolve(seg ** 2, np.ones(240) / 240, 'same')); pk = np.argmax(env[:int(0.12 * SR)])
    a10 = np.argmax(env > 0.1 * env[pk]); a90 = np.argmax(env > 0.9 * env[pk]); att = (a90 - a10) / SR * 1e3
    N = 1 << 14; a = seg[max(0, pk - 480):pk + int(0.04 * SR)]
    A = np.abs(np.fft.rfft(a * np.hanning(len(a)), N)) ** 2; f = np.fft.rfftfreq(N, 1 / SR)
    ins = np.zeros_like(f, bool)
    for h in range(1, int(9000 / f0)): ins |= (f > h * f0 * 0.97) & (f < h * f0 * 1.03)
    band = (f > 70) & (f < 9000); noise = 10 * np.log10(A[band & ~ins].sum() / (A[band & ins].sum() + 1e-20) + 1e-20)
    w = seg[:int(min(0.3, n['gap']) * SR)]; B = np.abs(np.fft.rfft(w * np.hanning(len(w)), N)) ** 2
    hv = [10 * np.log10(B[(f > h * f0 * .97) & (f < h * f0 * 1.03)].max() + 1e-20) for h in range(1, 7)]
    t60 = []
    if n['gap'] >= 0.45:
        for h in range(1, 13):
            if h * f0 > 6000: break
            e = partial_env(x, s, f0, h, n['gap'])
            if len(e) < 20: continue
            p = np.argmax(e[:20]); y = e[p:]; tt = np.arange(len(y)) * 0.005
            if y[0] - y.min() < 6: continue
            k = len(y) if not np.any(y < y[0] - 30) else np.argmax(y < y[0] - 30)
            if k < 15: continue
            sl = np.polyfit(tt[:k], y[:k], 1)[0]
            if sl < 0: t60.append((h * f0, -60 / sl))
    return dict(att=att, noise=noise, harm=[v - hv[0] for v in hv[1:]], t60=t60)
def summary(x, notes, label):
    cs, lt = third(x); fs = [note_feats(x, n) for n in notes]
    att = np.median([f['att'] for f in fs]); nz = np.median([f['noise'] for f in fs])
    harm = np.median(np.array([f['harm'] for f in fs]), 0)
    bands = {}
    for lo in (125, 250, 500, 1000, 2000, 4000):
        v = [t for f in fs for fr, t in f['t60'] if lo / 2 ** .5 <= fr < lo * 2 ** .5]
        if len(v) >= 2: bands[lo] = (float(np.median(v)), len(v))
    return dict(label=label, cs=cs, lt=lt, att=att, noise=nz, harm=harm, t60=bands)
def compare(r, m):
    cs = np.array(r['cs']); sel = (cs >= 90) & (cs <= 9000)
    d = (m['lt'] - r['lt'])[sel]; d -= d.mean()
    print('LTAS 1/3-oct diff (model - ref, dB, mean removed): RMS %.2f dB' % np.sqrt(np.mean(d ** 2)))
    print('   ' + ' '.join('%d:%+.0f' % (c, v) for c, v in zip(cs[sel], d)))
    print('attack 10-90 ms: ref %.1f  model %.1f' % (r['att'], m['att']))
    print('attack noise dB: ref %.1f  model %.1f' % (r['noise'], m['noise']))
    print('harm 2..6 re 1 : ref %s  model %s' % (np.round(r['harm'], 1), np.round(m['harm'], 1)))
    print('T60 per band s : ref %s' % {k: (round(v[0], 2), v[1]) for k, v in r['t60'].items()})
    print('                 model %s' % {k: (round(v[0], 2), v[1]) for k, v in m['t60'].items()})
    tb = [abs(np.log2(m['t60'][k][0] / r['t60'][k][0])) for k in r['t60'] if k in m['t60']]
    score = dict(ltas=float(np.sqrt(np.mean(d ** 2))), att=float(abs(np.log2(m['att'] / r['att']))), noise=float(m['noise'] - r['noise']),
                 harm=float(np.sqrt(np.mean((m['harm'] - r['harm']) ** 2))), t60=float(np.mean(tb)) if tb else None)
    print('SCORE', json.dumps(score))
    return score
def main():
    build, ref, preset = sys.argv[1], sys.argv[2], sys.argv[3]
    over = dict(kv.split('=') for kv in sys.argv[4:] if '=' in kv)
    x = load(ref); notes = notes_of(x)
    keep = [n for n in notes if n['gap'] > 0.12]
    pres = lab.load_presets(); p = dict(pres[preset])
    for k in ("REV_ON", "DLY_ON", "CHO_ON"): p[k] = 0.0
    p["LFO_PITCH"] = 0.0
    for k, v in over.items(): p[k] = float(v)
    top = max(n['pk'] for n in keep)
    ev = []
    for n in keep:
        vel = float(np.clip(0.8 + (n['pk'] - top) / 40, 0.25, 1.0))
        ev.append((int(n['t'] * 2 * lab.PPQ), int(max(0.1, n['gap'] - 0.02) * 2 * lab.PPQ), int(round(n['midi'])), round(vel, 3)))
    tag = 'fit_' + preset.replace('.', '_')
    out = os.environ.get('OUT', '/tmp/fitout'); os.makedirs(out, exist_ok=True)
    lab.render(build, out, [lab.spec(tag, 120, ev, p, [0] * 12)])
    L, R = lab.read(os.path.join(out, tag + '.wav')); y = (L + R) / 2
    k = float(os.environ.get('TILT', '0'))
    if k: y = (1 - k) * y + k * 6.0 * np.concatenate([[0], np.diff(y)])
    y /= np.max(np.abs(y)) + 1e-12
    # model notes: same times, exact pitches
    mn = [dict(t=n['t'] + 0.0, gap=n['gap'], midi=round(n['midi']), pk=n['pk']) for n in keep]
    rn = [dict(n, midi=n['midi']) for n in keep]
    r = summary(x, rn, 'ref'); m = summary(y, mn, 'model')
    print('%s vs %s: %d notes' % (preset, os.path.basename(ref), len(keep)))
    compare(r, m)
if __name__ == '__main__': main()
