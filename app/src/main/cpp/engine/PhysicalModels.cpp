// Physical and specialised instrument models. Each one is its own mechanism, not a filtered
// oscillator with another name:
//   bowed string   - two waveguides either side of the bow, stick-slip friction table, body modes
//   reed           - pressure-controlled reed valve on a cylindrical (clarinet, duduk) or conical
//                    (sax, mizmar) bore
//   flute          - air jet delay + cubic jet nonlinearity driving an open bore (ney, kawala)
//   brass          - mass-spring lip valve on a bore, playing the bore's second mode (trumpet)
//   hammered       - up to three detuned strings per course, coupled at the bridge, a mallet
//                    contact force and a bridge-side string (santur, cimbalom)
//   lute           - plucked courses (unison or octave pairs), plectrum shape and scrape,
//                    jawari-style buzz and sympathetic strings, instrument bodies (oud, qanun...)
//   pipe organ     - ranks with their own pipe spectra, speech times, chiff and wind
//   combo organ    - divide-down pulse footages, tone tabs, fast vibrato
//   free reed      - accordion / harmonium reeds whose brightness follows bellows pressure
// Every delay line is read at a fractional position that is recomputed each sample from the
// current pitch (note + tuning + bend + trill + vibrato + glide), and loop filter phase delays are
// subtracted, so the models play exactly in tune, including maqam quarter tones, and every live
// ornament moves the real resonator.
#include "Instrument.h"

namespace nigun {

namespace {
inline float expMap(float x, float lo, float hi) { return lo * std::pow(hi / lo, clampf(x, 0.f, 1.f)); }
inline float bowTable(float x, float slope) {
    float s = std::fabs(x * slope) + 0.75f;
    s = s * s;
    s = 1.f / (s * s);
    return s > 1.f ? 1.f : s;
}
inline float reedTable(float x, float offset, float slope) { return clampf(offset + slope * x, -1.f, 1.f); }
inline float jetTable(float x) { return clampf(x * (x * x - 1.f), -1.f, 1.f); }
inline int pick(float k, int n) { return std::max(0, std::min(n - 1, (int)(k * (n - 1) + 0.5f))); }

struct BodyDef { float f[4], q[4], g[4]; float dry, lpHz; };
// Bowed bodies: violin, viola-sized (Arabic violin tuned low, darker), cello, rebab (skin over a
// small box: nasal), kamancheh (skin over a bowl: bright and nasal).
const BodyDef kBowedBody[5] = {
    {{280, 470, 560, 2700}, {12, 18, 18, 1.6f}, {1.3f, 1.5f, 1.2f, 1.1f}, 0.3f, 7500},
    {{235, 390, 470, 2100}, {12, 16, 16, 1.6f}, {1.5f, 1.5f, 1.2f, 0.8f}, 0.3f, 4800},
    {{100, 190, 400, 1250}, {10, 12, 12, 1.5f}, {1.8f, 1.5f, 1.1f, 0.7f}, 0.3f, 4000},
    {{650, 1150, 2400, 3600}, {4, 7, 5, 4}, {0.8f, 2.6f, 1.4f, 0.6f}, 0.08f, 6000},
    {{480, 900, 1900, 3300}, {6, 5, 4, 4}, {1.0f, 1.8f, 1.9f, 1.1f}, 0.12f, 9000},
};
// Reed instruments: clarinet, sax, mizmar/zurna, duduk/mey. f/q/g: bell and formant peaks.
const BodyDef kReedBody[4] = {
    {{1500, 3000, 0, 0}, {1.5f, 2.f, 1, 1}, {0.4f, 0.2f, 0, 0}, 1.f, 5500},
    {{650, 1700, 3200, 0}, {2.f, 3.f, 3.f, 1}, {0.9f, 0.8f, 0.3f, 0}, 0.7f, 6000},
    {{1250, 2600, 3900, 0}, {3.f, 4.f, 4.f, 1}, {2.2f, 1.6f, 0.8f, 0}, 0.4f, 9000},
    {{450, 1150, 0, 0}, {2.f, 3.f, 1, 1}, {0.8f, 0.5f, 0, 0}, 0.8f, 2600},
};
// Lutes: oud, qanun, buzuq, saz, bouzouki, mandolin.
struct LuteDef {
    int strings; bool octave; float detCents; float loopA; float t60; float pickPos;
    float symp[2];        // sympathetic string pitches (Hz), 0 = none
    float buzz;           // inherent buzz (jawari) on top of the knob
    BodyDef body;
};
const LuteDef kLute[6] = {
    // oud: deep bowl, gut/nylon, short woody sustain, plectrum (risha)
    {2, false, 2.5f, 0.24f, 1.6f, 0.12f, {146.83f, 196.f}, 0.f,
     {{98, 210, 380, 1900}, {6, 5, 5, 2}, {2.2f, 1.6f, 1.0f, 0.4f}, 0.35f, 3800}},
    // qanun: 3 strings a course, bright, skin under the bridge, long ring
    {3, false, 1.8f, 0.16f, 3.2f, 0.09f, {130.81f, 0}, 0.f,
     {{330, 1450, 2900, 5200}, {5, 4, 3, 3}, {1.2f, 1.6f, 0.9f, 0.4f}, 0.45f, 10000}},
    // buzuq: long neck, metal strings, small body, buzz
    {2, false, 3.0f, 0.10f, 3.6f, 0.08f, {130.81f, 196.f}, 0.35f,
     {{240, 820, 2400, 0}, {5, 4, 3, 1}, {1.2f, 1.3f, 0.8f, 0}, 0.5f, 9000}},
    // saz / baglama: long neck, buzz and drone strings
    {2, false, 4.0f, 0.12f, 3.0f, 0.07f, {146.83f, 220.f}, 0.55f,
     {{190, 610, 2200, 0}, {5, 4, 3, 1}, {1.3f, 1.4f, 0.9f, 0}, 0.45f, 8500}},
    // bouzouki: octave strings on the lower courses, metallic, long sustain
    {2, true, 1.2f, 0.09f, 4.0f, 0.1f, {146.83f, 220.f}, 0.05f,
     {{210, 520, 1900, 4000}, {6, 5, 3, 3}, {1.2f, 1.2f, 0.9f, 0.5f}, 0.5f, 11000}},
    // mandolin: short bright, wide course detune
    {2, false, 6.0f, 0.14f, 1.6f, 0.11f, {196.f, 293.66f}, 0.f,
     {{380, 1000, 2600, 0}, {6, 4, 3, 1}, {1.3f, 1.2f, 1.0f, 0}, 0.45f, 9500}},
};
// Hammered: santur (bright, long, fifth-above bridge side), cimbalom (darker, larger), dulcimer.
const BodyDef kHammerBody[3] = {
    {{290, 520, 1800, 4200}, {5, 6, 3, 2}, {1.0f, 1.2f, 0.7f, 0.4f}, 0.6f, 11000},
    {{150, 330, 900, 2600}, {5, 6, 4, 3}, {1.4f, 1.3f, 0.8f, 0.4f}, 0.6f, 7000},
    {{240, 470, 1300, 3600}, {5, 6, 3, 3}, {1.1f, 1.2f, 0.8f, 0.4f}, 0.6f, 9000},
};
const float kHammerSide[3] = {1.5f, 2.f, 1.5f};
const float kHammerLoopA[3] = {0.12f, 0.3f, 0.2f};

// Pipe organ ranks: knob, timbre, ratio to 8', speech time (s), level
struct Rank { int knob; int timbre; float ratio; float speech; float level; };
const Rank kRanks[11] = {
    {0, PIPE_STOPPED, 0.5f, 0.11f, 0.9f},      // Bourdon 16'
    {1, PIPE_PRINCIPAL, 1.f, 0.045f, 0.8f},    // Principal 8'
    {2, PIPE_OPEN_FLUTE, 1.f, 0.07f, 0.8f},    // Flute 8'
    {3, PIPE_PRINCIPAL, 2.f, 0.035f, 0.55f},   // Octave 4'
    {4, PIPE_OPEN_FLUTE, 2.f, 0.05f, 0.5f},    // Flute 4'
    {5, PIPE_PRINCIPAL, 4.f, 0.025f, 0.4f},    // Fifteenth 2'
    {6, PIPE_PRINCIPAL, 6.f, 0.02f, 0.22f},    // Mixture IV: 1 1/3'
    {6, PIPE_PRINCIPAL, 8.f, 0.02f, 0.2f},     //             1'
    {6, PIPE_PRINCIPAL, 12.f, 0.02f, 0.16f},   //             2/3'
    {6, PIPE_PRINCIPAL, 16.f, 0.02f, 0.13f},   //             1/2'
    {7, PIPE_REED, 1.f, 0.018f, 0.75f},        // Trumpet 8'
};
}  // namespace

// ------------------------------------------------------------------------------------------------
PipeTables::PipeTables() {
    for (int tb = 0; tb < PIPE_TIMBRES; ++tb)
        for (int o = 0; o < OCT; ++o) {
            float fTop = 32.70f * std::exp2((float)(o + 1));
            int maxH = std::max(1, std::min(48, (int)(18500.f / fTop)));
            float amp[49] = {0};
            for (int h = 1; h <= maxH; ++h) {
                float a = 0.f;
                switch (tb) {
                    case PIPE_PRINCIPAL:   // diapason: strong low harmonics, smooth roll-off
                        a = std::pow((float)h, -1.25f) * (h == 2 ? 1.25f : 1.f) * (h == 3 ? 0.9f : 1.f);
                        break;
                    case PIPE_STOPPED:     // stopped pipe: odd harmonics, a little even leakage
                        a = (h % 2 == 1) ? std::pow((float)h, -1.6f) * (h == 3 ? 1.8f : 1.f) : 0.02f / h;
                        break;
                    case PIPE_OPEN_FLUTE:  // wide open flute: nearly pure, faint octave
                        a = h == 1 ? 1.f : h == 2 ? 0.22f : h == 3 ? 0.08f : 0.02f / h;
                        break;
                    case PIPE_REED:        // trumpet stop: rich, slowly falling harmonics
                        a = std::pow((float)h, -0.55f) * (1.f + 0.4f * std::sin(0.9f * h));
                        break;
                    default:               // string stop (viola / gamba): thin, many harmonics
                        a = std::pow((float)h, -0.9f) * (h == 1 ? 0.5f : 1.f);
                        break;
                }
                amp[h] = a;
            }
            float peak = 1e-6f;
            for (int i = 0; i <= N; ++i) {
                double ph = (double)i / N, s = 0;
                for (int h = 1; h <= maxH; ++h) s += amp[h] * std::sin(6.283185307179586 * h * ph + (tb == PIPE_REED ? 0.0 : 0.3 * h));
                t[tb][o][i] = (float)s;
                peak = std::max(peak, (float)std::fabs(s));
            }
            for (int i = 0; i <= N; ++i) t[tb][o][i] /= peak;
        }
}
const PipeTables& pipeTables() { static const PipeTables* t = new PipeTables(); return *t; }

// ------------------------------------------------------------------------------------------------
void Instrument::startModel(Voice& v, int note, float vel, const float* p, float f0, bool wasActive) {
    const int kind = v.kind;
    f0 *= std::exp2(std::round(p[TP_OSC1_OCT]));   // octave switch (piccolo, E-flat clarinet, contrabass ...)
    const float w0 = kTwoPi * f0 / kSampleRate;
    v.tailE = 0.f;
    v.excCount = 0.f;
    v.scoop = 0.f;
    v.chiff = 0.f;
    v.chiffF.reset();
    v.tone.y = 0.f;
    auto setBody = [&](const BodyDef& b, float amount) {
        for (int k = 0; k < 4; ++k) {
            if (b.f[k] > 0.f) { v.body[k].setBandpass(b.f[k], b.q[k]); v.bodyG[k] = b.g[k] * amount; }
            else v.bodyG[k] = 0.f;
            v.body[k].reset();
        }
        v.bodyDry = b.dry + (1.f - amount) * (1.f - b.dry);
        v.tone.setCutoff(b.lpHz);
    };
    if (!wasActive) for (int k = 0; k < 4; ++k) { v.dl[k].clear(); v.lp[k].y = 0.f; }
    v.dc[0].reset(); v.dc[1].reset();
    v.z1 = v.z2 = v.z3 = v.z4 = 0.f;

    switch (kind) {
        case KIND_PLUCK: {
            // Karplus-Strong string read through a fractional delay so it follows bend and glide.
            float damp = 0.05f + 0.85f * p[TP_K2];
            v.lp[0].a = damp; v.lp[0].y = 0.f;
            float D = (float)kSampleRate / f0 - onePoleDelay(damp, w0);
            D = clampf(D, 3.f, (float)(kKsMax - 8));
            v.dlLen[0] = D;
            float t60 = expMap(p[TP_K4], 0.3f, 14.f) * std::pow(2.f, -(note - 52) / 24.f);
            v.dlGain[0] = std::pow(10.f, -3.f / (t60 * f0));
            float bright = expMap(p[TP_K1] * (0.55f + 0.45f * vel), 400.f, 14000.f);
            float a = std::exp(-kTwoPi * bright / kSampleRate);
            int N = (int)std::ceil(D) + 1;
            int pk = std::max(1, (int)(N * (0.05f + 0.45f * p[TP_K3])));
            float* b = v.dl[0].b;
            std::memset(b, 0, sizeof(float) * kKsMax);
            float lpv = 0.f;
            for (int i = 0; i < N; ++i) { lpv = (1.f - a) * v.rng.bi() + a * lpv; b[i] = lpv; }
            for (int i = N - 1; i >= pk; --i) b[i] -= b[i - pk];
            float mean = 0.f; for (int i = 0; i < N; ++i) mean += b[i]; mean /= (float)N;
            float peak = 1e-6f; for (int i = 0; i < N; ++i) { b[i] -= mean; peak = std::max(peak, std::fabs(b[i])); }
            for (int i = 0; i < N; ++i) b[i] *= 0.9f / peak;
            v.dl[0].w = N & v.dl[0].mask;
            v.body1.setPeak(105.f, 9.f * p[TP_K5], 2.5f); v.body1.reset();
            v.body2.setPeak(240.f, 6.f * p[TP_K5], 2.f); v.body2.reset();
            v.undamped = false;
            v.relMute = 0.985f;   // finger mutes the string
            break;
        }
        case KIND_BOWED: {
            v.variant = pick(p[TP_K4], 5);
            setBody(kBowedBody[v.variant], 0.3f + 0.7f * p[TP_K7]);
            v.lp[0].a = 0.82f - 0.5f * p[TP_K5];
            if (!wasActive) { v.dlLen[0] = v.dlLen[1] = -1.f; }
            v.z4 = 0.6f * p[TP_K8] * vel;   // bow bite: extra pressure at the start of the stroke
            break;
        }
        case KIND_REED: {
            v.variant = pick(p[TP_K1], 4);
            setBody(kReedBody[v.variant], 0.4f + 0.6f * p[TP_K6]);
            float bright = clampf(p[TP_K5], 0.f, 1.f);
            v.lp[0].a = v.variant == 3 ? 0.55f - 0.25f * bright : 0.45f - 0.4f * bright;
            if (!wasActive) v.dlLen[0] = v.dlLen[1] = -1.f;
            v.chiff = 0.25f * vel * p[TP_K4];
            v.chiffF.set(std::min(9000.f, f0 * 6.f), 0.5f);
            break;
        }
        case KIND_FLUTE: {
            v.lp[0].a = 0.75f - 0.35f * p[TP_K4];
            v.dc[0].R = 0.9995f;
            if (!wasActive) v.dlLen[0] = v.dlLen[1] = -1.f;
            v.chiff = p[TP_K5] * (0.4f + 0.6f * vel);
            v.chiffF.set(std::min(10000.f, f0 * 3.5f), 0.6f);
            if (!wasActive || p[TP_GLIDE] <= 0.001f) v.scoop = -p[TP_K6] * 1.5f * (1.f + 0.2f * v.rng.bi());   // ney-style rise into the note
            v.tone.setCutoff(expMap(p[TP_K4], 2500.f, 12000.f));
            // breath: turbulent air at the embouchure is coloured by the bore (a broad band around the
            // low partials) and rolls off above ~7 kHz; it is not white hiss
            v.body[0].setBandpass(clampf(f0 * 2.5f, 700.f, 4500.f), 0.8f); v.body[0].reset();
            v.body[1].setLowpass(7000.f, 0.6f); v.body[1].reset();
            v.lp[2].a = std::exp(-kTwoPi * 9.f / kSampleRate); v.lp[2].y = 0.f;   // slow turbulence of the air stream
            break;
        }
        case KIND_BRASS: {
            if (!wasActive) { v.dlLen[0] = -1.f; v.z1 = 0.75f; }
            v.dc[0].R = 0.9995f;
            v.lp[0].a = 0.55f - 0.3f * p[TP_K3];
            v.body[0].setShelf(1400.f, 2.f + 6.f * p[TP_K3], true); v.body[0].reset();          // bell radiation
            v.body[1].setBandpass(1100.f + 900.f * p[TP_K4], 2.5f); v.body[1].reset();         // mute
            v.bodyG[1] = p[TP_K4];
            v.chiff = 0.3f * p[TP_K7] * vel;
            v.chiffF.set(std::min(6000.f, f0 * 4.f), 0.4f);
            v.scoop = -p[TP_K6] * 0.6f;   // lip "fall into" the note
            break;
        }
        case KIND_HAMMERED: {
            v.variant = pick(p[TP_K8], 3);
            setBody(kHammerBody[v.variant], 1.f);
            v.strings = 1 + pick(p[TP_K2], 3);
            const float spread = p[TP_K3] * 7.f;
            const float hard = clampf(p[TP_K1] * (0.5f + 0.5f * vel) * (1.f + 0.08f * v.rng.bi()), 0.f, 1.f);   // per-hit variation
            float t60 = expMap(p[TP_K4], 0.8f, 14.f) * std::pow(2.f, -(note - 60) / 20.f) * (1.f + 0.06f * v.rng.bi());
            for (int s = 0; s < 4; ++s) {
                float cents = 0.f;
                if (s < 3) cents = v.strings == 1 ? 0.f : ((float)s - (v.strings - 1) * 0.5f) * spread + v.rng.bi() * 0.4f;
                v.dlDet[s] = s < 3 ? std::exp2(cents / 1200.f) : kHammerSide[v.variant];
                float a = kHammerLoopA[v.variant] + 0.25f * (1.f - hard) * 0.5f;
                v.lp[s].a = s < 3 ? a : a + 0.15f;
                v.lp[s].y = 0.f;
                float fs = f0 * v.dlDet[s];
                v.dlGain[s] = std::pow(10.f, -3.f / ((s < 3 ? t60 : t60 * 0.5f) * fs));
                v.dl[s].clear();
                v.dlLen[s] = -1.f;
            }
            v.undamped = p[TP_K7] < 0.5f;
            v.relMute = 0.99f;
            v.excLen = std::max(4.f, expMap(1.f - hard, 0.00035f, 0.004f) * kSampleRate);
            v.excAmp = 0.5f + 0.5f * vel;
            v.z4 = p[TP_K6];   // side string coupling
            break;
        }
        case KIND_LUTE: {
            v.variant = pick(p[TP_K1], 6);
            const LuteDef& d = kLute[v.variant];
            setBody(d.body, 0.6f);
            v.strings = d.strings;
            // no two strokes are the same: the plectrum lands a little nearer or further from the
            // bridge, a little harder or softer, and the course rings a little longer or shorter
            const float hard = clampf(p[TP_K2] * (0.5f + 0.5f * vel) * (1.f + 0.08f * v.rng.bi()), 0.f, 1.f);
            const float det = d.detCents * (0.3f + 1.4f * p[TP_K5]);
            float t60 = d.t60 * expMap(p[TP_K4], 0.35f, 2.8f) * std::pow(2.f, -(note - 57) / 22.f) * (1.f + 0.08f * v.rng.bi());
            float pickPos = clampf(d.pickPos * (0.4f + 1.6f * p[TP_K3]) * (1.f + 0.12f * v.rng.bi()), 0.03f, 0.48f);
            float bright = expMap(hard, 900.f, 16000.f);
            float ea = std::exp(-kTwoPi * bright / kSampleRate);
            for (int s = 0; s < 4; ++s) { v.dl[s].clear(); v.lp[s].y = 0.f; }
            const int nStr = v.strings;
            for (int s = 0; s < nStr; ++s) {
                float cents = nStr == 1 ? 0.f : ((float)s - (nStr - 1) * 0.5f) * det + v.rng.bi() * 0.3f;
                float ratio = std::exp2(cents / 1200.f);
                if (d.octave && s == 1 && note < 62) ratio *= 2.f;   // bouzouki: octave string on the lower courses
                v.dlDet[s] = ratio;
                float fs = f0 * ratio;
                v.lp[s].a = clampf(d.loopA + 0.25f * (1.f - p[TP_K2]) * 0.5f, 0.02f, 0.9f);
                float D = clampf((float)kSampleRate / fs - onePoleDelay(v.lp[s].a, kTwoPi * fs / kSampleRate), 3.f,
                                 (float)(v.dl[s].size() - 8));
                v.dlLen[s] = D;
                v.dlGain[s] = std::pow(10.f, -3.f / (t60 * fs));
                // initial displacement: plectrum triangle with apex at the pick position, smoothed by
                // plectrum hardness, plus a little scrape noise
                int N = (int)std::ceil(D) + 1;
                int apex = std::max(1, (int)(pickPos * N));
                float* b = v.dl[s].b;
                float lpv = 0.f, mean = 0.f;
                const float amp = s == 0 ? 1.f : 0.85f;
                for (int i = 0; i < N; ++i) {
                    float tri = i < apex ? (float)i / apex : (float)(N - i) / (float)(N - apex);
                    float x = tri + 0.08f * v.rng.bi();
                    lpv = (1.f - ea) * x + ea * lpv;
                    b[i] = lpv * amp;
                    mean += b[i];
                }
                mean /= (float)N;
                float peak = 1e-6f;
                for (int i = 0; i < N; ++i) { b[i] -= mean; peak = std::max(peak, std::fabs(b[i])); }
                for (int i = 0; i < N; ++i) b[i] *= 0.8f * amp / peak;
                v.dl[s].w = N & v.dl[s].mask;
            }
            // sympathetic strings on the remaining lines
            for (int s = nStr; s < 4; ++s) {
                float fs = d.symp[s - nStr < 2 ? s - nStr : 1];
                if (s - nStr >= 2 || fs <= 0.f) { v.dlGain[s] = 0.f; continue; }
                v.dlDet[s] = fs;   // absolute Hz for sympathetic strings
                v.lp[s].a = 0.2f;
                v.dlLen[s] = (float)kSampleRate / fs - onePoleDelay(0.2f, kTwoPi * fs / kSampleRate);
                v.dlGain[s] = std::pow(10.f, -3.f / (4.f * fs));
            }
            v.excCount = 0.f;
            v.excLen = 0.004f * kSampleRate;                     // plectrum scrape burst
            v.excAmp = p[TP_K8] * (0.3f + 0.7f * vel);
            v.chiffF.set(std::min(9000.f, 2500.f + 4000.f * hard), 0.3f);
            v.z4 = d.buzz + p[TP_K6];
            v.undamped = false;
            v.relMute = 1.f - 0.02f * p[TP_K9];
            break;
        }
        case KIND_PIPE: {
            for (int r = 0; r < 11; ++r) {
                if (!wasActive) v.ph[r] = v.rng.uni();
                v.rankEnv[r] = 0.f;
                v.rankDet[r] = std::exp2((r >= 6 && r <= 9 ? 1.6f : 0.7f) * v.rng.bi() / 1200.f);
            }
            v.chiff = p[TP_K9] * (0.5f + 0.5f * vel);
            v.chiffF.set(std::min(7000.f, f0 * 3.f), 0.75f);
            v.body[0].setPeak(1600.f, 8.f, 1.2f); v.body[0].reset();     // reed resonator formant
            v.body[1].setLowpass(1400.f, 0.7f); v.body[1].reset();       // wind noise colour
            break;
        }
        case KIND_COMBO: {
            for (int r = 0; r < 4; ++r) if (!wasActive) v.ph[r] = v.rng.uni();
            v.body[0].reset(); v.body[1].reset();
            v.z4 = 1.f;    // percussive decay envelope
            break;
        }
        case KIND_FREEREED: {
            for (int r = 0; r < 5; ++r) if (!wasActive) v.ph[r] = v.rng.uni();
            const float det = p[TP_K6] * 40.f;
            v.rankDet[0] = std::exp2(-0.6f / 1200.f);
            v.rankDet[1] = 1.f;
            v.rankDet[2] = std::exp2(det / 1200.f);
            v.rankDet[3] = std::exp2(-det / 1200.f);
            v.rankDet[4] = std::exp2(0.8f / 1200.f);
            v.body[0].reset(); v.body[1].reset();
            v.body[2].setBandpass(1100.f, 1.2f); v.body[2].reset();   // reed chamber resonance
            v.body[3].setBandpass(2600.f, 1.5f); v.body[3].reset();   // air noise band
            break;
        }
        default: break;
    }
}

void Instrument::releaseModel(Voice& v) {
    switch (v.kind) {
        case KIND_PLUCK: case KIND_LUTE: case KIND_HAMMERED:
            // santur strings ring on; a finger (lute) or damper (cimbalom pedal) mutes the others
            if (v.undamped) break;
            v.amp.gate(false);
            for (int s = 0; s < 4; ++s) v.dlGain[s] *= v.relMute;
            break;
        default: v.amp.gate(false); v.flt.gate(false); break;
    }
}

// ------------------------------------------------------------------------------------------------
void Instrument::renderModel(Voice& v, float* L, float* R, int n, const float* p, float bend, float mod) {
    const int kind = v.kind;
    const float dtS = 1.f / kSampleRate;
    const float velGain = (1.f - p[TP_VEL_SENS]) + p[TP_VEL_SENS] * std::pow(v.vel, 1.4f);
    const float glideCoef = p[TP_GLIDE] > 0.001f ? 1.f - std::exp(-16.f / (p[TP_GLIDE] * 0.35f * kSampleRate)) : 1.f;
    const int fmode = (int)p[TP_FILTER_TYPE];
    const bool filtered = p[TP_CUTOFF] < 17500.f;
    const bool selfExcited = kind == KIND_BOWED || kind == KIND_REED || kind == KIND_FLUTE || kind == KIND_BRASS;
    const bool struck = kind == KIND_PLUCK || kind == KIND_LUTE || kind == KIND_HAMMERED;
    const PipeTables& pt = pipeTables();
    float out[16];

    for (int i0 = 0; i0 < n; i0 += 16) {
        const int m = std::min(16, n - i0);
        // ---- control rate: LFO, glide, bend, filter
        float lfoFade = p[TP_LFO_DELAY] > 0.001f ? clampf(v.time / p[TP_LFO_DELAY], 0.f, 1.f) : 1.f;
        float lfo;
        int shape = (int)p[TP_LFO_SHAPE];
        if (shape == 0) lfo = sin01(v.lfoPh);
        else if (shape == 1) lfo = 1.f - 4.f * std::fabs(v.lfoPh - 0.5f);
        else if (shape == 2) lfo = v.lfoPh < 0.5f ? 1.f : -1.f;
        else lfo = v.lfoSh;
        lfo *= lfoFade;
        v.lfoPh += p[TP_LFO_RATE] * m * dtS;
        if (v.lfoPh >= 1.f) { v.lfoPh -= 1.f; v.lfoSh = v.rng.bi(); }
        v.logFreq += (v.logTarget - v.logFreq) * glideCoef;
        v.scoop *= std::exp(-(float)m / (0.09f * kSampleRate));
        const float logF = v.logFreq + std::round(p[TP_OSC1_OCT]) + (bend + v.scoop) / 12.f + lfo * p[TP_LFO_PITCH] / 1200.f;
        const float f = std::exp2(logF);
        const float w = kTwoPi * f / kSampleRate;
        float fe = 0.f;
        for (int k = 0; k < m; ++k) fe = v.flt.next();
        if (filtered) {
            const float keyOct = p[TP_KEY_TRACK] * (v.note - 60) / 12.f;
            float cutoff = p[TP_CUTOFF] * std::exp2(p[TP_FILTER_ENV] * fe + p[TP_LFO_CUTOFF] * lfo + keyOct + mod * 3.f);
            v.fL.set(clampf(cutoff, 25.f, 20000.f), p[TP_RESONANCE]);
        }
        const float ampLfo = 1.f - p[TP_LFO_AMP] * (0.5f + 0.5f * lfo);
        const float invM = 1.f / (float)m;

        switch (kind) {
            // ---------------------------------------------------------------- plucked string
            case KIND_PLUCK: {
                float D = clampf((float)kSampleRate / f - onePoleDelay(v.lp[0].a, w), 3.f, (float)(kKsMax - 8));
                float d0 = v.dlLen[0], dd = (D - d0) * invM;
                for (int k = 0; k < m; ++k) {
                    d0 += dd;
                    float x = v.dl[0].read(d0);
                    v.dl[0].write(v.lp[0].process(x) * v.dlGain[0]);
                    out[k] = (x + v.body1.process(x) * 0.35f + v.body2.process(x) * 0.25f) * 0.9f;
                }
                v.dlLen[0] = D;
                break;
            }
            // ---------------------------------------------------------------- bowed string
            case KIND_BOWED: {
                const float beta = 0.04f + 0.2f * p[TP_K2];
                // +0.15: measured phase of the stick-slip junction and the two interpolated reads
                const float Dt = (float)kSampleRate / f - onePoleDelay(v.lp[0].a, w) + 0.15f;
                float Db = std::max(2.5f, beta * Dt), Dn = clampf(Dt - Db, 2.5f, (float)(kKsMax - 8));
                Db = std::min(Db, (float)(kWgAux - 8));
                if (v.dlLen[0] < 0.f) { v.dlLen[0] = Dn; v.dlLen[1] = Db; }
                float dn = v.dlLen[0], db = v.dlLen[1];
                const float ddn = (Dn - dn) * invM, ddb = (Db - db) * invM;
                const float maxVel = 0.05f + 0.22f * p[TP_K3] * (0.6f + 0.4f * v.vel);
                const float pressure = clampf(p[TP_K1] * (0.75f + 0.35f * v.vel) + v.z4, 0.f, 1.2f);
                const float slope = std::max(0.6f, 5.f - 4.f * pressure);
                const float loss = 0.985f + 0.012f * p[TP_K5];
                const float noise = p[TP_K6] * 0.08f;
                v.z4 *= std::exp(-(float)m / (0.12f * kSampleRate));
                for (int k = 0; k < m; ++k) {
                    dn += ddn; db += ddb;
                    const float e = v.amp.next();
                    const float bowVel = maxVel * e * (1.f + noise * v.rng.bi());
                    const float bridgeOut = v.dl[1].read(db);
                    const float bridgeRefl = -v.lp[0].process(bridgeOut) * loss;
                    const float nutRefl = -v.dl[0].read(dn);
                    const float dv = bowVel - (bridgeRefl + nutRefl);
                    const float nv = dv * bowTable(dv, slope);
                    v.dl[0].write(bridgeRefl + nv);
                    v.dl[1].write(nutRefl + nv);
                    float s = bridgeOut;
                    float y = s * v.bodyDry;
                    for (int q = 0; q < 4; ++q) y += v.body[q].process(s) * v.bodyG[q];
                    out[k] = v.tone.process(y) * (0.45f / (0.05f + 0.22f * p[TP_K3]));
                }
                v.dlLen[0] = Dn; v.dlLen[1] = Db;
                break;
            }
            // ---------------------------------------------------------------- reeds
            case KIND_REED: {
                // One robust reed-valve / bore loop for all four. The single reed (clarinet) can swing
                // both ways; the beating reeds (sax mouthpiece, the double reeds of mizmar and duduk)
                // close completely, so their table is floored at zero: the flow becomes a train of
                // pulses with strong even harmonics, which is where their bright, nasal buzz comes from.
                const int vt = v.variant;
                const float lpd = onePoleDelay(v.lp[0].a, w);
                // blowing pressure: the beating reeds are blown hard enough to close every cycle (sax:
                // how hard is the "reed closure" knob), which is what gives them their even partials
                const float base = vt == 2 ? 0.75f : vt == 1 ? 0.55f + 0.3f * p[TP_K8] : 0.45f;
                const float breathMax = base + 0.5f * p[TP_K2] + 0.15f * v.vel;
                const float noise = p[TP_K4] * 0.12f;
                const float growl = p[TP_K7];
                const float stiff = p[TP_K3];
                const float off = 0.7f;
                // the reed only speaks in a narrow band of stiffness for a given blowing pressure
                // (slope x pressure ~ -0.235): stiffness trims within it, so every setting plays
                // (compensated only partly, so blowing harder still pushes the reed towards beating:
                // brighter and buzzier, as on the real instrument)
                const float slope = -0.3133f * std::pow(0.75f / breathMax, 0.8f) * (1.f - 0.24f * (stiff - 0.5f));
                const float floorV = vt == 0 ? -1.f : 0.f;
                const float drive = vt == 2 ? 1.f + 2.5f * p[TP_K6] : 1.f;
                const float D = clampf((float)kSampleRate / (2.f * f) - lpd, 2.5f, (float)(kKsMax - 8));
                if (v.dlLen[0] < 0.f) v.dlLen[0] = D;
                float d0 = v.dlLen[0]; const float dd = (D - d0) * invM;
                for (int k = 0; k < m; ++k) {
                    d0 += dd;
                    const float e = v.amp.next();
                    v.z3 += (8.f + 30.f * growl) * dtS; if (v.z3 >= 1.f) v.z3 -= 1.f;
                    float breath = breathMax * e * (1.f + noise * v.rng.bi() + growl * 0.15f * sin01(v.z3));
                    float pd = -0.95f * v.lp[0].process(v.dl[0].read(d0)) - breath;
                    float r = clampf(off + slope * pd, floorV, 1.f);
                    float y = breath + pd * r;
                    v.dl[0].write(y);
                    // radiated sound: the flow through the reed (pressure difference times opening)
                    float s = vt == 0 ? y : pd * r;
                    if (v.chiff > 1e-4f) { s += v.chiffF.process(v.rng.bi(), 2) * v.chiff; v.chiff *= 0.9992f; }
                    float o = s * v.bodyDry;
                    for (int q = 0; q < 3; ++q) o += v.body[q].process(s) * v.bodyG[q];
                    if (drive > 1.f) o = fastTanh(o * drive) / std::sqrt(drive);
                    out[k] = v.tone.process(o) * 0.9f;
                }
                v.dlLen[0] = D;
                break;
            }
            // ---------------------------------------------------------------- jet flute
            case KIND_FLUTE: {
                const float jetRatio = 0.5f;
                const float lpd = onePoleDelay(v.lp[0].a, w) + dcBlockDelay(v.dc[0].R, w);
                const float period = (float)kSampleRate / f;
                // measured correction for the phase the saturating jet adds (keeps every note within ~2 cents)
                const float jetFix = 0.85f - 0.0005f * std::min(period, 600.f) - 0.004f * std::max(0.f, 90.f - period);
                const float Db = clampf(period - lpd + jetFix, 2.5f, (float)(kKsMax - 8));
                // the jet responds only to the low partials (it is a slow, unstable air sheet): a
                // pitch-tracking lowpass in the jet path keeps the flute in its first register
                v.lp[1].setCutoff(std::min(16000.f, f * 3.5f));
                const float Dj = clampf(jetRatio * period - onePoleDelay(v.lp[1].a, w), 2.5f, (float)(kWgAux - 8));
                if (v.dlLen[0] < 0.f) { v.dlLen[0] = Db; v.dlLen[1] = Dj; }
                float d0 = v.dlLen[0], d1 = v.dlLen[1];
                const float dd0 = (Db - d0) * invM, dd1 = (Dj - d1) * invM;
                const float maxP = 0.85f + 0.3f * p[TP_K2] + 0.15f * v.vel;
                const float noise = 0.04f + 0.4f * p[TP_K3];
                const float endRefl = 0.45f + 0.25f * p[TP_K7];
                const float trem = p[TP_K8] * 0.25f;
                const float edge = 0.3f;
                const float jg = 2.6f;
                const float y0 = 0.1f + 0.9f * p[TP_K1];
                const float ty0 = fastTanh(y0);
                for (int k = 0; k < m; ++k) {
                    d0 += dd0; d1 += dd1;
                    const float e = v.amp.next();
                    v.z3 += 4.8f * dtS; if (v.z3 >= 1.f) v.z3 -= 1.f;
                    const float breath = maxP * e * (1.f + trem * sin01(v.z3));
                    const float bore = v.dl[0].read(d0);
                    const float temp = v.dc[0].process(v.lp[0].process(bore));
                    // the jet is deflected by the acoustic flow at the embouchure; after travelling
                    // across the mouth hole (jet delay) it splits on the labium edge: a saturating
                    // tanh, offset by how the air sheet is aimed (y0 != 0 gives the even partials)
                    v.dl[1].write(-0.5f * temp + noise * 0.3f * v.rng.bi() * e);
                    const float defl = v.lp[1].process(v.dl[1].read(d1));
                    const float jet = breath * (fastTanh(jg * defl - y0) + ty0);
                    v.dl[0].write(jet + endRefl * temp);
                    float s = bore + edge * jet;
                    if (v.chiff > 1e-4f) { s += v.chiffF.process(v.rng.bi(), 2) * v.chiff * 0.5f; v.chiff *= 0.9985f; }
                    // air escaping at the embouchure, with a slowly wandering intensity
                    const float wn = v.rng.bi();
                    const float turb = clampf(1.f + 25.f * v.lp[2].process(wn), 0.2f, 2.2f);
                    s += noise * 0.16f * e * turb * v.body[1].process(v.body[0].process(wn) + 0.25f * wn);
                    out[k] = v.tone.process(s) * 0.55f;
                }
                v.dlLen[0] = Db; v.dlLen[1] = Dj;
                break;
            }
            // ---------------------------------------------------------------- lip brass
            case KIND_BRASS: {
                // Lip valve on a bore. The lips are driven at the played pitch (a forced lip model:
                // the player's embouchure sets the buzz frequency) and open for part of each cycle;
                // the flow through them depends on mouth pressure minus the bore pressure fed back
                // from the bell, so loudness changes the waveform, not just the level. The bore is a
                // waveguide whose resonances sit on the harmonics; the bell reflects the lows and
                // radiates the highs.
                const float lpd = dcBlockDelay(v.dc[0].R, w) + onePoleDelay(v.lp[0].a, w);
                const float D = clampf((float)kSampleRate / f - lpd, 2.5f, (float)(kKsMax - 8));
                if (v.dlLen[0] < 0.f) v.dlLen[0] = D;
                float d0 = v.dlLen[0]; const float dd = (D - d0) * invM;
                const float press = clampf(0.35f + 0.45f * p[TP_K2] + 0.35f * v.vel, 0.f, 1.2f);
                const float growl = p[TP_K5];
                const float brassy = p[TP_K3];
                const float tension = (p[TP_K1] - 0.5f);
                const float inc = f * dtS;
                for (int k = 0; k < m; ++k) {
                    d0 += dd;
                    const float e = v.amp.next();
                    v.z3 += 27.f * dtS; if (v.z3 >= 1.f) v.z3 -= 1.f;
                    v.z1 += inc; if (v.z1 >= 1.f) v.z1 -= 1.f;
                    const float mouth = press * e * (1.f + growl * 0.3f * sin01(v.z3) + 0.015f * v.rng.bi());
                    // lip opening: open for part of each cycle, longer and wider when blowing harder
                    const float c = 0.45f - 0.45f * mouth * e + 0.3f * tension;
                    float open = sin01(v.z1) - c;
                    open = open > 0.f ? open / (1.f - c + 1e-3f) : 0.f;
                    // scattering at the mouthpiece: the returning bore wave plus the flow through the lips
                    const float pin = 0.92f * v.lp[0].process(v.dl[0].read(d0));
                    const float u = open * (mouth - pin) * 0.7f;
                    const float pout = pin + u;
                    v.dl[0].write(v.dc[0].process(pout));
                    // the bell radiates the highs (first difference), louder playing steepens the wave
                    float s = pout - 0.75f * v.z2; v.z2 = pout;
                    if (v.chiff > 1e-4f) { s += v.chiffF.process(v.rng.bi(), 2) * v.chiff; v.chiff *= 0.999f; }
                    s = s + brassy * 3.f * mouth * s * std::fabs(s);
                    float o = v.body[0].process(s);
                    o = o * (1.f - v.bodyG[1]) + v.body[1].process(o) * v.bodyG[1] * 3.f;
                    out[k] = o * 1.6f;
                }
                v.dlLen[0] = D;
                break;
            }
            // ---------------------------------------------------------------- hammered strings
            case KIND_HAMMERED: {
                float Dt[4];
                const int S = v.strings;
                for (int s = 0; s < 4; ++s) {
                    float fs = f * v.dlDet[s];
                    Dt[s] = clampf((float)kSampleRate / fs - onePoleDelay(v.lp[s].a, kTwoPi * fs / kSampleRate), 2.5f,
                                   (float)(v.dl[s].size() - 8));
                    if (v.dlLen[s] < 0.f) v.dlLen[s] = Dt[s];
                }
                const float pos = 0.08f + 0.3f * p[TP_K5];
                const float coup = 0.0025f;
                const float side = v.z4 * 0.02f;
                for (int k = 0; k < m; ++k) {
                    float force = 0.f;
                    if (v.excCount < v.excLen) {
                        force = v.excAmp * 0.5f * (1.f - std::cos(kTwoPi * v.excCount / v.excLen)) * (40.f / v.excLen);
                        v.excCount += 1.f;
                    }
                    float x[4], bridge = 0.f;
                    for (int s = 0; s < S; ++s) {
                        v.dlLen[s] += (Dt[s] - v.dlLen[s]) * invM;
                        x[s] = v.dl[s].read(v.dlLen[s]); bridge += x[s];
                    }
                    bridge /= (float)S;
                    for (int s = 0; s < S; ++s)
                        v.dl[s].write(v.lp[s].process(x[s]) * v.dlGain[s] + coup * (bridge - x[s]) + force);
                    // strike position: the mallet point cannot sound the harmonics with a node there
                    float o = bridge - v.dl[0].read(std::max(2.5f, v.dlLen[0] * pos)) * 0.5f;
                    if (side > 0.f) {
                        v.dlLen[3] += (Dt[3] - v.dlLen[3]) * invM;
                        float xs = v.dl[3].read(v.dlLen[3]);
                        v.dl[3].write(v.lp[3].process(xs) * v.dlGain[3] + side * bridge + force * 0.05f);
                        o += xs * 0.6f;
                    }
                    float y = o * v.bodyDry;
                    for (int q = 0; q < 4; ++q) y += v.body[q].process(o) * v.bodyG[q];
                    out[k] = v.tone.process(y) * 1.6f;
                }
                break;
            }
            // ---------------------------------------------------------------- lute family
            case KIND_LUTE: {
                const int S = v.strings;
                float Dt[4];
                for (int s = 0; s < S; ++s) {
                    float fs = f * v.dlDet[s];
                    Dt[s] = clampf((float)kSampleRate / fs - onePoleDelay(v.lp[s].a, kTwoPi * fs / kSampleRate), 2.5f,
                                   (float)(v.dl[s].size() - 8));
                }
                const float buzz = v.z4;
                const float symp = p[TP_K7] * 0.012f;
                for (int k = 0; k < m; ++k) {
                    float sum = 0.f;
                    for (int s = 0; s < S; ++s) {
                        v.dlLen[s] += (Dt[s] - v.dlLen[s]) * invM;
                        // jawari / fret buzz: the string wraps onto the bridge or fret when displaced,
                        // briefly shortening the vibrating length
                        float shorten = buzz > 0.f ? std::min(v.dlLen[s] * 0.08f, buzz * 6.f * std::max(0.f, s == 0 ? v.z1 : v.z2)) : 0.f;
                        float x = v.dl[s].read(std::max(2.5f, v.dlLen[s] - shorten));
                        if (s == 0) v.z1 = x; else if (s == 1) v.z2 = x;
                        v.dl[s].write(v.lp[s].process(x) * v.dlGain[s]);
                        sum += x;
                    }
                    float o = sum / std::sqrt((float)S);
                    for (int s = S; s < 4; ++s) {
                        if (v.dlGain[s] <= 0.f) continue;
                        float xs = v.dl[s].read(v.dlLen[s]);
                        v.dl[s].write(v.lp[s].process(xs) * v.dlGain[s] + symp * o);
                        o += xs * 0.7f;
                    }
                    if (v.excCount < v.excLen && v.excAmp > 0.f) {
                        float env = 1.f - v.excCount / v.excLen;
                        o += v.chiffF.process(v.rng.bi(), 2) * v.excAmp * env * env;
                        v.excCount += 1.f;
                    }
                    float y = o * v.bodyDry;
                    for (int q = 0; q < 4; ++q) y += v.body[q].process(o) * v.bodyG[q];
                    out[k] = v.tone.process(y) * 1.2f;
                }
                break;
            }
            // ---------------------------------------------------------------- pipe organ
            case KIND_PIPE: {
                float lvl[11], inc[11], sc[11]; int oct[11];
                float norm = 0.f;
                for (int r = 0; r < 11; ++r) {
                    lvl[r] = clampf(p[TP_K1 + kRanks[r].knob], 0.f, 1.f) * kRanks[r].level;
                    float fr = f * kRanks[r].ratio;
                    if (kRanks[r].knob == 6) while (fr > 7000.f) fr *= 0.5f;   // mixture breaks back
                    inc[r] = fr * v.rankDet[r] * dtS;
                    oct[r] = PipeTables::octaveFor(fr);
                    // longer pipes speak more slowly
                    float speech = kRanks[r].speech * clampf(std::sqrt(220.f / fr), 0.5f, 2.5f);
                    sc[r] = 1.f - std::exp(-1.f / (speech * kSampleRate));
                    norm += lvl[r];
                }
                const float g = 0.9f / std::max(0.8f, std::sqrt(norm) * 1.2f);
                const float wind = p[TP_K9] * 0.025f;
                for (int k = 0; k < m; ++k) {
                    float s = 0.f, reed = 0.f;
                    for (int r = 0; r < 11; ++r) {
                        if (lvl[r] <= 0.001f) continue;
                        v.rankEnv[r] += (1.f - v.rankEnv[r]) * sc[r];
                        float x = pt.read(kRanks[r].timbre, oct[r], v.ph[r]) * lvl[r] * v.rankEnv[r];
                        v.ph[r] += inc[r]; if (v.ph[r] >= 1.f) v.ph[r] -= 1.f;
                        if (r == 10) reed += x; else s += x;
                    }
                    if (reed != 0.f) s += v.body[0].process(reed);
                    float nz = v.rng.bi();
                    if (v.chiff > 1e-4f) { s += v.chiffF.process(nz, 2) * v.chiff * 0.6f; v.chiff *= 0.9993f; }
                    s += v.body[1].process(nz) * wind;
                    out[k] = s * g;
                }
                break;
            }
            // ---------------------------------------------------------------- combo organ
            case KIND_COMBO: {
                static const float ratios[4] = {0.5f, 1.f, 2.f, 4.f};
                const float pw = 0.5f - 0.38f * p[TP_K6];
                const float vibDepth = p[TP_K7] * 0.012f;
                const float vibRate = 3.f + 6.f * p[TP_K8];
                float lv[4]; float tot = 0.f;
                for (int r = 0; r < 4; ++r) { lv[r] = p[TP_K1 + r]; tot += lv[r]; }
                const float g = 0.7f / std::max(0.7f, tot);
                const float cutoff = std::min(16000.f, f * (2.f + 22.f * p[TP_K5] * p[TP_K5]) + 300.f);
                v.body[0].setLowpass(cutoff, 0.8f);
                const float percDecay = p[TP_K9] > 0.02f ? std::exp(-(float)m / (expMap(1.f - p[TP_K9], 0.08f, 1.5f) * kSampleRate)) : 1.f;
                float vibPh = v.vibPh;
                for (int k = 0; k < m; ++k) {
                    vibPh += vibRate * dtS; if (vibPh >= 1.f) vibPh -= 1.f;
                    const float vm = 1.f + vibDepth * sin01(vibPh);
                    float s = 0.f;
                    for (int r = 0; r < 4; ++r) {
                        float dt = f * ratios[r] * vm * dtS;
                        if (lv[r] <= 0.001f || dt >= 0.45f) { v.ph[r] += dt; if (v.ph[r] >= 1.f) v.ph[r] -= std::floor(v.ph[r]); continue; }
                        float ph = v.ph[r];
                        float t2 = ph + (1.f - pw); if (t2 >= 1.f) t2 -= 1.f;
                        float x = (ph < pw ? 1.f : -1.f) + polyBlep(ph, dt) - polyBlep(t2, dt) + (2.f * pw - 1.f);
                        s += x * lv[r];
                        v.ph[r] += dt; if (v.ph[r] >= 1.f) v.ph[r] -= 1.f;
                    }
                    out[k] = v.body[0].process(s * g) * v.z4;
                }
                v.vibPh = vibPh;
                v.z4 = std::max(p[TP_K9] > 0.02f ? 0.f : 1.f, v.z4 * percDecay);
                break;
            }
            // ---------------------------------------------------------------- free reeds
            case KIND_FREEREED: {
                static const float ratios[5] = {0.5f, 1.f, 1.f, 1.f, 2.f};
                float lv[5]; float tot = 0.f;
                for (int r = 0; r < 5; ++r) { lv[r] = p[TP_K1 + r]; tot += lv[r]; }
                const float g = 0.75f / std::max(0.75f, std::sqrt(tot) * 1.1f);
                const float cass = p[TP_K7];
                const float air = p[TP_K9] * 0.25f;
                // the bellows pressure sets how far the reeds swing: brightness follows it
                const float e0 = v.amp.value;
                const float bright = 0.35f + 0.65f * e0;
                v.body[0].setLowpass(std::min(15000.f, f * (3.f + 14.f * bright * (1.f - 0.75f * cass)) + 400.f), 0.6f);
                const float pw = (0.1f + 0.14f * bright) * (0.6f + 0.8f * p[TP_K8]);
                for (int k = 0; k < m; ++k) {
                    const float e = v.amp.next();
                    float s = 0.f;
                    for (int r = 0; r < 5; ++r) {
                        float dt = f * ratios[r] * v.rankDet[r] * dtS;
                        if (lv[r] <= 0.001f || dt >= 0.45f) { v.ph[r] += dt; if (v.ph[r] >= 1.f) v.ph[r] -= 1.f; continue; }
                        float ph = v.ph[r];
                        float t2 = ph + (1.f - pw); if (t2 >= 1.f) t2 -= 1.f;
                        // asymmetric reed pulse: short opening, then the reed closes the slot
                        float x = (ph < pw ? 1.f : -pw / (1.f - pw)) + polyBlep(ph, dt) * (1.f / (1.f - pw)) * 0.5f
                                  - polyBlep(t2, dt) * (1.f / (1.f - pw)) * 0.5f;
                        s += x * lv[r];
                        v.ph[r] += dt; if (v.ph[r] >= 1.f) v.ph[r] -= 1.f;
                    }
                    float o = v.body[0].process(s * g);
                    o += v.body[2].process(o) * 0.6f * (1.f - cass);
                    o += v.body[3].process(v.rng.bi()) * air * e;
                    out[k] = o * e;
                }
                break;
            }
            default:
                for (int k = 0; k < m; ++k) out[k] = 0.f;
                break;
        }

        // ---- shared output stage: optional filter, envelope, level
        float pk = 0.f;
        for (int k = 0; k < m; ++k) {
            float s = out[k];
            if (filtered) s = v.fL.process(s, fmode);
            float a;
            if (selfExcited || kind == KIND_FREEREED) a = velGain * ampLfo * 0.32f;   // envelope already drives the mechanism
            else a = v.amp.next() * velGain * ampLfo * 0.32f;
            s *= a;
            pk = std::max(pk, std::fabs(s));
            L[i0 + k] += s;
            R[i0 + k] += s;
        }
        v.time += m * dtS;
        v.tailE = std::max(pk, v.tailE * 0.97f);
        const bool envDone = !v.amp.active();
        if (struck) {
            // the string rings until the release envelope ends or the tail is inaudible
            if (envDone || (v.time > 0.05f && v.tailE < 2e-5f)) { v.active = false; v.held = false; return; }
        } else if (selfExcited) {
            // the resonator rings on after the bow / breath stops; free it once the tail is inaudible
            if (envDone && (v.tailE < 2e-5f || v.time > 30.f)) { v.active = false; v.held = false; return; }
        } else if (envDone) { v.active = false; v.held = false; return; }
    }
}

}  // namespace nigun
