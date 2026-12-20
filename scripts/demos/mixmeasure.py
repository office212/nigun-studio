"""Melody-over-band measurements on the R4 band passages (r4.spec), mixed as the live Play screen mixes
them: band part volume + style gain + the scene's band/drums offset, reverb send by role, the melody at
the scene's melody offset. Renders the melody alone and the band alone (master chain off, so the two
add up) and the full mix (default master chain), then measures:
  - melody minus band loudness (K-weighted, BS.1770 gating-free RMS over the passage, LU);
  - masking: in 100 ms frames and 1/3-octave bands 200 Hz-5 kHz where the melody is within 15 dB of
    its loudest band in that frame, the median melody-minus-band level (dB) and the share of those
    cells in which the band is louder than the melody (%);
  - low-end mud: energy below 200 Hz of the band parts that are not bass or drums, relative to the
    whole band's energy below 200 Hz (dB), and their share of the band's 200-500 Hz energy.
usage: ASSETS=<sample dir> mixmeasure.py <render_spec build> <r4.spec> <out dir> <rules: before|after>
(the roles of the band tracks are those of the four styles' parts, listed in SCENES)"""
import sys, os, re, subprocess, json, numpy as np
from scipy.io import wavfile
from scipy.signal import lfilter
build, specf, out, rules = sys.argv[1:5]


class mixrules:
    """before = v0.1.16's BandMix; after = round 5's (mirrors app/.../arranger/BandMix.kt)"""
    SEND = {'DRUMS': 0.08, 'BASS': 0.02, 'CHORD': 0.14, 'PAD': 0.22, 'PHRASE': 0.18}

    @staticmethod
    def band(rules, role, preset, p, offset_db):
        o = {'VOLUME_DB': p.get('VOLUME_DB', 0.0) + offset_db, 'SEND_A': mixrules.SEND[role]}
        if rules == 'after' and role in ('CHORD', 'PAD', 'PHRASE'):
            own = p.get('EQ_ON', 0) > 0.5
            if not own: o.update({'EQ_ON': 1.0, 'EQ_MID1_G': 0.0, 'EQ_HIGH_G': 0.0, 'EQ_MID2_G': 0.0})
            if not own or abs(p.get('EQ_LOW_G', 0)) < 0.01: o.update({'EQ_LOW_F': 250.0 if role == 'PAD' else 220.0, 'EQ_LOW_G': -9.0})
            if not own or abs(p.get('EQ_MID2_G', 0)) < 0.01: o.update({'EQ_MID2_F': 2200.0, 'EQ_MID2_G': -4.5, 'EQ_MID2_Q': 0.6})
            o['VOLUME_DB'] -= 1.5 if role == 'PHRASE' else 0.0
        return o

    @staticmethod
    def melody(rules, preset, p, mdb):
        return {'VOLUME_DB': mdb + (3.0 if rules == 'after' else 0.0), 'SEND_A': 0.16, 'PAN': 0.0}
SR = 48000
SCENES = {   # demo: (style gain dB, band dB, drums dB, melody dB, roles of the band tracks in order)
    'hasidic-wedding': (-2.2, 0, -1, 1, ['DRUMS', 'BASS', 'CHORD', 'PAD', 'PHRASE', 'PHRASE']),
    'mizrahi-rast': (-4.0, 0, 0, 1, ['DRUMS', 'BASS', 'CHORD', 'PHRASE', 'PAD']),
    'takht': (0.2, -1, -2, 1, ['DRUMS', 'BASS', 'CHORD', 'CHORD', 'PHRASE', 'PAD']),
    'dabke': (-1.2, 0, 1, 0, ['DRUMS', 'BASS', 'CHORD', 'PHRASE']),
}
def parse(path):
    demos = {}; cur = None
    for line in open(path):
        a = line.split()
        if not a or a[0].startswith('#'): continue
        if a[0] == 'demo': cur = {'head': line, 'tracks': []}; demos[a[1]] = cur
        elif a[0] == 'track': cur['tracks'].append({'slot': int(a[1]), 'preset': a[2], 'params': [], 'notes': []})
        elif a[0] == 'param': cur['tracks'][-1]['params'].append((a[1], float(a[2])))
        elif a[0] == 'note': cur['tracks'][-1]['notes'].append(line)
        elif a[0] == 'master': cur.setdefault('master', []).append(line)
    return demos
def emit(name, d, over, mute_band=False, mute_lead=False, master_off=False):
    s = d['head'].replace(d['head'].split()[1], name, 1)
    if master_off: s += 'master MASTERING_ON 0\nmaster LIMITER_ON 0\n'
    n = len(d['tracks'])
    for i, t in enumerate(d['tracks']):
        s += 'track %d %s\n' % (t['slot'], t['preset'])
        p = dict(t['params']); p.update(over[i])
        if (mute_band and i < n - 1) or (mute_lead and i == n - 1): p['MUTE'] = 1.0
        s += ''.join('param %s %s\n' % (k, v) for k, v in p.items())
        s += ''.join(t['notes'])
    return s + 'end\n'
def kweight(x):
    b1, a1 = [1.53512485958697, -2.69169618940638, 1.19839281085285], [1.0, -1.69065929318241, 0.73248077421585]
    b2, a2 = [1.0, -2.0, 1.0], [1.0, -1.99004745483398, 0.99007225036621]
    return lfilter(b2, a2, lfilter(b1, a1, x))
def lufs(L, R):
    return -0.691 + 10 * np.log10(np.mean(kweight(L) ** 2) + np.mean(kweight(R) ** 2) + 1e-20)
def read(p):
    sr, x = wavfile.read(p); x = x.astype(np.float64)
    if np.max(np.abs(x)) > 2: x /= 2 ** 31
    return x[:, 0], x[:, 1]
def thirds(x, cs):
    N = 4800; f = np.fft.rfftfreq(N, 1 / SR); win = np.hanning(N); fr = []
    idx = [(f >= c / 2 ** (1 / 6)) & (f < c * 2 ** (1 / 6)) for c in cs]
    for i in range(0, len(x) - N, N):
        X = np.abs(np.fft.rfft(x[i:i + N] * win)) ** 2
        fr.append([10 * np.log10(X[m].sum() + 1e-20) for m in idx])
    return np.array(fr)
def band_energy(x, lo, hi):
    X = np.abs(np.fft.rfft(x)) ** 2; f = np.fft.rfftfreq(len(x), 1 / SR)
    return X[(f >= lo) & (f < hi)].sum()
demos = parse(specf); os.makedirs(out, exist_ok=True); res = {}
for name, (sg, bdb, ddb, mdb, roles) in SCENES.items():
    d = demos[name]; n = len(d['tracks'])
    over = []
    for i, t in enumerate(d['tracks']):
        p = dict(t['params'])
        if i < n - 1: over.append(mixrules.band(rules, roles[i], t['preset'], p, sg + (ddb if roles[i] == 'DRUMS' else bdb)))
        else: over.append(mixrules.melody(rules, t['preset'], p, mdb))
    specs = [emit(name + '_mel', d, over, mute_band=True, master_off=True), emit(name + '_band', d, over, mute_lead=True, master_off=True),
             emit(name + '_mix', d, over)]
    # the band's non-bass, non-drum parts alone (mud)
    over2 = [dict(o) for o in over]
    for i in range(n - 1):
        if roles[i] in ('DRUMS', 'BASS'): over2[i]['MUTE'] = 1.0
    specs.append(emit(name + '_upper', d, over2, mute_lead=True, master_off=True))
    open(os.path.join(out, name + '.spec'), 'w').write(''.join(specs))
    subprocess.run([build + '/render_spec', os.path.join(out, name + '.spec'), out, os.environ['ASSETS']], check=True, capture_output=True)
    mL, mR = read(os.path.join(out, name + '_mel.wav')); bL, bR = read(os.path.join(out, name + '_band.wav'))
    uL, uR = read(os.path.join(out, name + '_upper.wav'))
    m = (mL + mR) / 2; b = (bL + bR) / 2; u = (uL + uR) / 2
    cs = [200 * 2 ** (i / 3) for i in range(14)]   # 200 Hz .. 5 kHz
    M = thirds(m, cs); B = thirds(b, cs)
    act = M > (M.max(1, keepdims=True) - 15)
    act &= (M.max(1, keepdims=True) > np.percentile(M.max(1), 30))
    diff = (M - B)[act]
    mud = 10 * np.log10(band_energy(u, 20, 200) / band_energy(b, 20, 200))
    lowmid = 10 * np.log10(band_energy(u, 200, 500) / band_energy(b, 200, 500))
    r = dict(mel_minus_band=lufs(mL, mR) - lufs(bL, bR), mask_median=float(np.median(diff)), masked_pct=float(100 * np.mean(diff < 0)),
             mud_db=mud, lowmid_db=lowmid)
    xL, xR = read(os.path.join(out, name + '_mix.wav')); r['mix_lufs'] = lufs(xL, xR)
    res[name] = r
    print('%-16s melody-band %+5.1f LU | masking: median %+5.1f dB, band louder in %4.1f %% | upper parts <200 Hz %+5.1f dB of band, 200-500 Hz %+5.1f dB | mix %.1f LUFS' % (
        name, r['mel_minus_band'], r['mask_median'], r['masked_pct'], mud, lowmid, r['mix_lufs']))
json.dump(res, open(os.path.join(out, 'mix_%s.json' % rules), 'w'), indent=1)
