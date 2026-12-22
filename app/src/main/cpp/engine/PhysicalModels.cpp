// Physical and specialised instrument models. Each one is its own mechanism, not a filtered
// oscillator with another name:
//   bowed string   - two waveguides either side of the bow, stick-slip friction table; the bow
//                    lifts at note-off and the string rings free; rosin noise rides on the bow speed
//   reed           - pressure-controlled reed valve on a cylindrical (clarinet, duduk) or conical
//                    (sax, mizmar) bore
//   flute          - air jet delay + cubic jet nonlinearity driving an open bore (ney, kawala); the
//                    breath noise is filtered by the whole bore (overblown registers resonate at the
//                    pipe's own fundamental), the tone speaks after the air, the air outlasts the tone
//   brass          - mass-spring lip valve on a bore, playing the bore's second mode (trumpet)
//   hammered       - up to three detuned strings per course, coupled at the bridge, a mallet
//                    contact force and a bridge-side string (santur, cimbalom)
//   lute           - plucked courses: every string of a course, the oud's in two polarizations (a
//                    fast-decaying vertical one coupled to the soundboard and a slow horizontal one:
//                    the two-stage decay of a real plucked string), a plectrum stroke fed into the
//                    strings as a force (pluck point, plectrum hardness, risha down/up strokes,
//                    course flam), jawari-style buzz, finger damping at note-off (oud, qanun, buzuq ...)
//   pipe organ     - ranks with their own pipe spectra, speech times, chiff and wind
//   combo organ    - divide-down pulse footages, tone tabs, fast vibrato
//   free reed      - accordion / harmonium reeds whose brightness follows bellows pressure
// The plucked, hammered and bowed strings share one body per track (modelPost): a bank of modal
// resonances (the air mode, plate and skin modes of that instrument), heard from two microphone
// positions, and the instrument's open strings ringing in sympathy, tuned from the maqam table.
// Every delay line is read at a fractional position that is recomputed each sample from the
// current pitch (note + tuning + bend + trill + vibrato + glide), and loop filter phase delays are
// subtracted, so the models play exactly in tune, including maqam quarter tones, and every live
// ornament moves the real resonator. Acoustic sources and measurements: docs/ORIENTAL_MODELS.md.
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
// raised-cosine step: 0 below x = 0, 1 above x = 1
inline float rcStep(float x) { return x <= 0.f ? 0.f : (x >= 1.f ? 1.f : 0.5f - 0.5f * sin01(0.25f + 0.5f * x)); }
inline float panGainL(float pan) { return std::sqrt(clampf(1.f - pan, 0.f, 2.f)); }
inline float panGainR(float pan) { return std::sqrt(clampf(1.f + pan, 0.f, 2.f)); }

struct BodyDef { float f[4], q[4], g[4]; float dry, lpHz; };
// Reed instruments: clarinet, sax, mizmar/zurna, duduk/mey. f/q/g: bell and formant peaks.
const BodyDef kReedBody[4] = {
    {{1500, 3000, 0, 0}, {1.5f, 2.f, 1, 1}, {0.4f, 0.2f, 0, 0}, 1.f, 5500},
    {{650, 1700, 3200, 0}, {2.f, 3.f, 3.f, 1}, {0.9f, 0.8f, 0.3f, 0}, 0.7f, 6000},
    {{1250, 2600, 3900, 0}, {3.f, 4.f, 4.f, 1}, {2.2f, 1.6f, 0.8f, 0}, 0.4f, 9000},
    {{450, 1150, 0, 0}, {2.f, 3.f, 1, 1}, {0.8f, 0.5f, 0, 0}, 0.8f, 2600},
};

// ---- instrument bodies (modelPost): modes (Hz, Q, gain), dry share, radiation lowpass, open strings
struct Mode { float f, q, g; };
struct PostDef {
    int n; Mode m[ModelPost::kModes]; float dry, lpHz;
    int nSymp; int symp[ModelPost::kSymp]; float coup, sympT60;
    // what the body radiates: 0 = the string's displacement at the bridge (as before round 5),
    // 1 = the force on the bridge, i.e. its rate of change (+6 dB per octave). Fitted per instrument
    // against reference recordings (docs/ORIENTAL_MODELS.md, round 5).
    float force = 0.f;
};
// Lutes: oud, qanun, buzuq, saz, bouzouki, mandolin.
const PostDef kLutePost[6] = {
    // oud: bowl back, spruce top with three roses. Round 5: the modes are measured on a real oud's
    // body (CC0 tap recording, Freesound 640582: knuckle taps on the bowl and top, 8 taps averaged):
    // a broad air mode at 91 Hz, 138 Hz, the main top mode at 208 Hz (the strongest), a cluster
    // 250-330 Hz, plate modes 440-1050 Hz, and a fall of ~-12 dB per octave above 1 kHz.
    // Open courses (Arabic tuning) C2 F2 A2 D3 G3 C4 ring in sympathy.
    // Round 6: the modes' levels, the direct share and the radiation lowpass fitted (coordinate search,
    // scripts/oriental/fit.py) against the Fez ud (Freesound 162410), the Istanbul oud (115399) and the
    // open strings of a third (measurement only): the air mode and the 250-280 Hz cluster down, 138 and
    // 305-331 Hz up, the plate modes 440-1250 Hz down, more of the string's own sound (dry 0.22 -> 0.44)
    // and its highs (7.5 -> 12 kHz). The 305 Hz mode stays at 0.8: raised with the 331 Hz one, the two
    // cancel between them and E4 half-flat (320 Hz) spoke at its octave (engine test).
    // Long-term spectrum 5.4 / 5.7 / 8.6 -> 4.8 / 4.2 / 7.2 dB off.
    {12, {{91, 6, 0.38f}, {138, 14, 1.02f}, {208, 20, 1.5f}, {2200, 3, 0.35f}, {278, 25, 0.48f}, {305, 22, 0.8f},
          {331, 25, 0.75f}, {442, 28, 0.21f}, {557, 28, 0.18f}, {624, 28, 0.18f}, {885, 12, 0.7f}, {1250, 8, 0.19f}},
     0.44f, 12000, 6, {36, 41, 45, 50, 55, 60}, 0.0015f, 1.6f, 1.f},
    // qanun: trapezoid spruce top (fixed-plate modes measured by Omeroglu 2020: 106, 187, 268, 359,
    // 431, 461, 555 Hz) and the skin panels under the bridge: light, tense and damped, they give the
    // bright, quickly decaying top. Open strings: the scale's own courses (mandals from the table).
    {12, {{106, 16, 1.2f}, {187, 22, 0.7f}, {268, 24, 1.1f}, {359, 24, 1.0f}, {431, 26, 0.8f}, {461, 26, 0.7f},
          {555, 24, 0.7f}, {820, 5, 0.9f}, {1350, 4, 0.9f}, {2200, 4, 0.75f}, {3300, 3, 0.5f}, {5000, 2, 0.3f}},
     0.4f, 11000, 8, {43, 48, 55, 60, 62, 64, 65, 67}, 0.0025f, 2.5f, 1.f},
    // buzuq: small bowl, long neck, metal strings; drones C3 G3 C4
    {8, {{240, 12, 1.4f}, {380, 15, 0.9f}, {520, 15, 0.9f}, {820, 12, 1.0f}, {1250, 10, 0.6f}, {1800, 8, 0.5f},
         {2400, 5, 0.6f}, {3500, 3, 0.3f}},
     0.5f, 9000, 3, {48, 55, 60}, 0.003f, 3.0f},
    // saz / baglama: deep carved bowl; open courses A2 D3 G3
    {8, {{190, 12, 1.5f}, {300, 15, 0.8f}, {450, 15, 0.8f}, {610, 12, 1.0f}, {900, 10, 0.6f}, {1400, 8, 0.5f},
         {2200, 5, 0.6f}, {3200, 3, 0.4f}},
     0.45f, 8500, 3, {45, 50, 55}, 0.004f, 2.5f},
    // bouzouki: staved bowl, flat top, metal strings
    {8, {{210, 12, 1.2f}, {360, 15, 0.9f}, {520, 15, 0.9f}, {780, 14, 0.7f}, {1100, 12, 0.6f}, {1900, 6, 0.6f},
         {2800, 5, 0.5f}, {4000, 3, 0.4f}},
     0.5f, 11000, 4, {48, 53, 57, 62}, 0.002f, 3.0f, 1.f},
    // mandolin
    {7, {{380, 12, 1.3f}, {560, 15, 0.9f}, {800, 15, 0.9f}, {1000, 12, 0.9f}, {1500, 10, 0.6f}, {2600, 5, 0.6f},
         {3600, 4, 0.4f}},
     0.45f, 9500, 4, {55, 62, 69, 76}, 0.0015f, 1.6f},
};
// Hammered: santur (bright, long, many undamped strings), cimbalom (larger, darker), dulcimer.
const PostDef kHammerPost[3] = {
    {9, {{150, 12, 1.2f}, {290, 15, 1.2f}, {400, 15, 0.8f}, {520, 18, 1.0f}, {760, 15, 0.7f}, {1100, 12, 0.6f},
         {1800, 8, 0.6f}, {2700, 6, 0.5f}, {4200, 4, 0.4f}},
     0.55f, 12000, 8, {55, 62, 64, 65, 67, 69, 72, 74}, 0.002f, 3.0f},
    {7, {{110, 10, 1.4f}, {150, 12, 1.2f}, {330, 14, 1.1f}, {520, 14, 0.9f}, {900, 10, 0.7f}, {1400, 8, 0.6f}, {2600, 4, 0.4f}},
     0.55f, 7000, 4, {48, 55, 62, 69}, 0.002f, 3.0f},
    {7, {{165, 12, 1.4f}, {225, 12, 1.2f}, {490, 14, 0.7f}, {800, 12, 0.8f}, {1300, 10, 0.6f}, {2000, 6, 0.5f}, {3600, 4, 0.4f}},
     0.65f, 9000, 3, {50, 57, 62}, 0.002f, 3.0f},
};
// Bowed: violin (A0 air ~275 Hz, CBR ~400, B1- ~470, B1+ ~540, the "bridge hill" ~2.5 kHz), Arabic
// violin (a violin, tuned G D G D, a little darker), cello, rebab (skin on a small box: nasal),
// kamancheh (skin over a wooden bowl: bright and nasal).
const PostDef kBowedPost[5] = {
    {12, {{275, 15, 1.2f}, {400, 20, 0.6f}, {470, 20, 1.4f}, {540, 18, 1.3f}, {700, 15, 0.6f}, {850, 15, 0.5f},
          {1050, 12, 0.5f}, {1400, 10, 0.5f}, {2000, 6, 0.6f}, {2600, 3, 0.9f}, {3300, 4, 0.6f}, {4500, 3, 0.3f}},
     0.2f, 7500, 4, {55, 62, 69, 76}, 0.001f, 1.2f},
    // (round 6: the modes' levels fitted against the recorded violin playing the same notes,
    // scripts/oriental/fitpair.py, for violin.arabic and violin.arabic.tarab together: the A0 air mode
    // and B1+ down (1.3 -> 0.78), the 440 Hz mode down, 380 / 3100 / 4200 Hz up)
    {12, {{262, 15, 0.78f}, {380, 20, 0.64f}, {440, 20, 0.38f}, {505, 18, 0.78f}, {660, 15, 0.6f}, {800, 15, 0.5f},
          {980, 12, 0.5f}, {1300, 10, 0.5f}, {1850, 6, 0.6f}, {2350, 3, 0.8f}, {3100, 4, 0.62f}, {4200, 3, 0.5f}},
     0.2f, 6000, 4, {55, 62, 67, 74}, 0.001f, 1.2f, 0.5f},
    {9, {{100, 12, 1.6f}, {175, 15, 0.8f}, {205, 15, 1.2f}, {250, 15, 0.8f}, {400, 15, 0.9f}, {600, 12, 0.5f},
         {900, 10, 0.4f}, {1250, 5, 0.6f}, {2000, 3, 0.3f}},
     0.25f, 4500, 4, {36, 43, 50, 57}, 0.001f, 1.5f},
    {6, {{420, 8, 0.8f}, {650, 5, 1.0f}, {1150, 6, 2.2f}, {1700, 5, 1.3f}, {2400, 5, 1.4f}, {3600, 4, 0.7f}},
     0.1f, 6000, 0, {0}, 0.f, 1.f},
    // kamancheh (round 6: the modes' levels, the direct share and the radiation lowpass fitted against
    // three bowed proxies, a Turkish kemençe, a yaylı tanbur and a Moroccan rebab (no recording of a
    // Persian kamancheh with a usable licence exists); the frequencies are kept: more 330-900 Hz and
    // 2.6 kHz, less 1.35 and 1.9 kHz, more of the string itself (dry 0.18 -> 0.36))
    {8, {{330, 8, 1.44f}, {480, 6, 1.28f}, {900, 5, 2.88f}, {1350, 5, 0.72f}, {1900, 4, 0.91f}, {2600, 4, 2.08f}, {3300, 4, 0.53f}, {4400, 3, 0.64f}},
     0.36f, 11250, 4, {55, 62, 69, 76}, 0.0008f, 1.0f},
};

// Lutes: strings per course, octave course (bouzouki), course detune (cents), loop lowpass, T60 at
// A3 (s), pluck point (fraction of the open string from the bridge), inherent buzz, coupling of the
// course strings at the bridge, course flam (ms between the strings of a stroke), stereo width, how
// fast the strings shorten up the range (zither: octaves per halving of the length), intonation
// scatter (cents, fretless necks), and the open courses (the stopped length sets the pluck point).
struct LuteDef {
    int strings; bool octave; float detCents, loopA, t60, pick, buzz, coup, flamMs, pan, lenOct, pitchVar;
    int nOpen; int open[6];
};
const LuteDef kLute[6] = {
    {2, false, 2.0f, 0.10f, 2.4f, 0.17f, 0.00f, 0.0015f, 0.6f, 0.12f, 0.f, 0.5f, 6, {36, 41, 45, 50, 55, 60}},   // oud (round 6: T60 1.9 -> 2.4 s, the Fez ud's open strings)
    {3, false, 1.6f, 0.10f, 3.8f, 0.16f, 0.00f, 0.0030f, 0.15f, 0.55f, 1.8f, 0.f, 0, {0}},                     // qanun
    {2, false, 3.0f, 0.10f, 3.6f, 0.14f, 0.35f, 0.0020f, 0.5f, 0.12f, 0.f, 0.f, 3, {48, 55, 60}},              // buzuq
    {2, false, 4.0f, 0.12f, 3.0f, 0.13f, 0.55f, 0.0020f, 0.5f, 0.12f, 0.f, 0.f, 3, {45, 50, 55}},              // saz
    {2, true, 1.2f, 0.09f, 4.0f, 0.15f, 0.05f, 0.0015f, 0.4f, 0.15f, 0.f, 0.f, 4, {48, 53, 57, 62}},           // bouzouki
    {2, false, 6.0f, 0.14f, 1.6f, 0.14f, 0.00f, 0.0015f, 0.4f, 0.15f, 0.f, 0.f, 4, {55, 62, 69, 76}},          // mandolin
};
const float kHammerSide[3] = {1.5f, 2.f, 1.5f};
const float kHammerLoopA[3] = {0.12f, 0.3f, 0.2f};
// output level of the string models into the shared body (calibrated against round 3's levels)
constexpr float kHammerOut = 1.6f, kPostOut = 0.62f;
// bridge-force radiation (PostDef::force): differentiator gain (unity near 1.3 kHz) and level make-up
constexpr float kForceG = 6.f, kForceLevel = 3.2f;   // (+10 dB; the presets' GAIN does the rest)
// plate diffusion (modelPost): allpass delays per microphone (samples, 0.2-1.6 ms) and gain
const int kApDelL[4] = {11, 29, 47, 73}, kApDelR[4] = {13, 31, 53, 79};
constexpr float kApG = 0.55f;
// per lute: oud, qanun, buzuq, saz, bouzouki, mandolin (matched to round 3's loudness per note)
const float kLuteOut[6] = {4.5f, 4.5f, 4.8f, 5.6f, 5.0f, 4.0f};
const float kBowedOut[5] = {1.4f, 2.0f, 2.0f, 1.4f, 1.1f};
const float kHammerVar[3] = {2.5f, 3.2f, 2.2f};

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
    // a new articulation always starts at its own pitch; slides belong to legato (see renderModel)
    const bool samePitch = wasActive && std::fabs(v.prevTarget - v.logTarget) < 1e-4f;
    v.logFreq = v.logTarget;
    v.prevTarget = v.logTarget;
    v.slideT = 1.f;
    v.noteT = 0.f;
    v.tailE = 0.f;
    v.excCount = 0.f;
    v.scoop = 0.f;
    v.puff = 0.f;
    v.relNoise = 0.f;
    v.damp = v.dampTarget = 1.f;
    v.contact = 0.f; v.contactG = v.contactF = 1.f;
    v.bowC = wasActive ? v.bowC : 1.f;
    v.panL = v.panR = 1.f;
    if (!wasActive) {
        // a voice that is still sounding keeps its filter states: resetting them is a click
        v.chiff = 0.f;
        v.chiffF.reset();
        v.fR.reset();
        v.tone.y = 0.f;
        v.dc[0].reset(); v.dc[1].reset();
        v.z1 = v.z2 = v.z3 = v.z4 = 0.f;
        v.breath = 0.f;
        v.vibDrift = 0.f; v.vibDepth = 0.f;
        for (int k = 0; k < 4; ++k) { v.dl[k].clear(); v.lp[k].y = 0.f; v.body[k].reset(); }
        for (int k = 0; k < 12; ++k) { v.ph[k] = 0.f; v.rankEnv[k] = 0.f; }
    }
    auto setBody = [&](const BodyDef& b, float amount) {
        for (int k = 0; k < 4; ++k) {
            if (b.f[k] > 0.f) { v.body[k].setBandpass(b.f[k], b.q[k]); v.bodyG[k] = b.g[k] * amount; }
            else v.bodyG[k] = 0.f;
        }
        v.bodyDry = b.dry + (1.f - amount) * (1.f - b.dry);
        v.tone.setCutoff(b.lpHz);
    };
    // the plectrum (or the mallet) lands on a ringing string: the old vibration is damped while it
    // is in contact (a repeated note: partly; a different note on a stolen or mono voice: almost all)
    auto contactDamp = [&](float period) {
        if (!wasActive) return;
        v.contact = std::max(period + 4.f, 0.003f * kSampleRate);
        v.contactF = samePitch ? 0.35f : 0.03f;
        v.contactG = 1.f;
    };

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
            v.lp[0].a = 0.82f - 0.5f * p[TP_K5];
            if (!wasActive) { v.dlLen[0] = v.dlLen[1] = -1.f; }
            v.z4 = 0.6f * p[TP_K8] * vel;   // bow bite: extra pressure at the start of the stroke
            v.lines = 2;
            v.relMute = std::pow(10.f, -3.f / (std::max(0.3f, 3.f * p[TP_AMP_R]) * f0));
            // rosin noise: the hair's stick-slip roughness, a band around 3-5 kHz
            v.chiffF.set(clampf(3500.f + 1500.f * vel, 1000.f, 9000.f), 0.35f);
            // no two bow strokes alike: speed and weight vary a little
            v.excG[0] = 1.f + 0.06f * v.rng.bi();
            v.excG[1] = 1.f + 0.06f * v.rng.bi();
            // more bow weight and speed: sharper slip corners, a brighter string
            v.tone.setCutoff(expMap(vel, 1200.f, 14000.f));
            // intonation listener (see renderModel): fresh crossing history, the learned correction stays
            v.ph[2] = 0.f; v.ph[3] = 0.f; v.ph[4] = -1.f; v.ph[6] = v.ph[7] = 0.f;
            if (!wasActive) v.ph[5] = 0.f;
            const float pan = clampf((note - 64) / 48.f, -1.f, 1.f) * 0.1f;
            v.panL = panGainL(pan); v.panR = panGainR(pan);
            break;
        }
        case KIND_REED: {
            v.variant = pick(p[TP_K1], 4);
            setBody(kReedBody[v.variant], 0.4f + 0.6f * p[TP_K6]);
            // round 7: a reed blown softly radiates fewer upper partials (published clarinet spectra: from
            // pp to ff the partials above ~1.5 kHz rise 15-20 dB more than the fundamental). The model's
            // breath moved its tone very little (soft-to-hard centroid ratio 0.88-0.97, where the flute and
            // the brass models brighten): the radiation lowpass now follows the velocity, unchanged at
            // 0.8 (where the presets are levelled), two octaves lower at 0.3.
            v.tone.setCutoff(std::min(16000.f, kReedBody[v.variant].lpHz * clampf(std::exp2(4.5f * (vel - 0.8f)), 0.2f, 1.5f)));
            // round 7: the clarinet's tone-hole lattice passes little above ~2 kHz; the model radiated its
            // bore pressure through a 5.5 kHz lowpass only, and played the recorded clarinet's notes with
            // 4 dB more 2-5 kHz than the recording (power 2-5 kHz re 200 Hz-2 kHz: -15.7 dB, recording
            // -19.5 dB). A second pole at 2 kHz, fitted on the same notes: -19.9 dB; third-octave
            // spectrum 8.2 -> 7.0 dB RMS from the recording.
            v.lp[1].setCutoff(2000.f);
            float bright = clampf(p[TP_K5], 0.f, 1.f);
            v.lp[0].a = v.variant == 3 ? 0.55f - 0.25f * bright : 0.45f - 0.4f * bright;
            if (!wasActive) v.dlLen[0] = v.dlLen[1] = -1.f;
            v.chiff = 0.25f * vel * p[TP_K4];
            v.chiffF.set(std::min(9000.f, f0 * 6.f), 0.5f);
            break;
        }
        case KIND_FLUTE: {
            v.lp[0].a = 0.75f - 0.35f * p[TP_K4];
            v.dc[0].R = 0.9995f; v.dc[1].R = 0.9995f;
            if (!wasActive) { v.dlLen[0] = v.dlLen[1] = v.dlLen[2] = -1.f; }
            v.chiff = p[TP_K5] * (0.4f + 0.6f * vel) * (1.f + 0.15f * v.rng.bi());
            v.excG[0] = 1.f + 0.04f * v.rng.bi();   // this breath's pressure
            v.excG[1] = 1.f + 0.2f * v.rng.bi();    // and its airiness
            v.ph[2] = 0.f; v.ph[3] = 0.f; v.ph[4] = -1.f; v.ph[6] = v.ph[7] = 0.f;
            if (!wasActive) v.ph[5] = 0.f;
            v.chiffF.set(std::min(10000.f, f0 * 3.5f), 0.6f);
            // the ney rises into the note (a little differently each time)
            v.scoop = -p[TP_K6] * 1.5f * (1.f + 0.2f * v.rng.bi());
            v.tone.setCutoff(std::min(16000.f, expMap(p[TP_K4], 2500.f, 12000.f) * (0.12f + 0.9f * vel)));   // a stronger breath is brighter
            // (round 6: 7 -> 10 kHz, the recorded neys' air reaches higher)
            v.body[1].setLowpass(10000.f, 0.6f);
            if (!wasActive) { v.z1 = v.z2 = v.z3 = 0.f; v.ph[0] = v.ph[1] = 0.f; v.ph[8] = vel; }
            v.lp[2].a = std::exp(-kTwoPi * 9.f / kSampleRate);    // slow turbulence of the air stream
            v.lp[3].a = 0.35f;                                      // losses of the bore seen by the breath noise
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
            v.strings = 1 + pick(p[TP_K2], 3);
            v.lines = v.strings;
            const float spread = p[TP_K3] * 7.f;
            const float hard = clampf(p[TP_K1] * (0.5f + 0.5f * vel) * (1.f + 0.12f * v.rng.bi()), 0.f, 1.f);   // per-hit variation
            float t60 = expMap(p[TP_K4], 0.8f, 14.f) * std::pow(2.f, -(note - 60) / 20.f) * (1.f + 0.06f * v.rng.bi());
            // each string of the course a little off its nominal detune, the course as a whole in tune
            float jit[3] = {v.rng.bi() * 0.4f, v.rng.bi() * 0.4f, v.rng.bi() * 0.4f}, jm = 0.f;
            for (int s = 0; s < v.strings; ++s) jm += jit[s] / (float)v.strings;
            for (int s = 0; s < 4; ++s) {
                float cents = 0.f;
                if (s < 3) cents = v.strings == 1 ? 0.f : ((float)s - (v.strings - 1) * 0.5f) * spread + jit[s] - jm;
                v.dlDet[s] = s < 3 ? std::exp2(cents / 1200.f) : kHammerSide[v.variant];
                float a = kHammerLoopA[v.variant] + 0.25f * (1.f - hard) * 0.5f;
                v.lp[s].a = s < 3 ? a : a + 0.15f;
                float fs = f0 * v.dlDet[s];
                v.dlGain[s] = std::pow(10.f, -3.f / ((s < 3 ? t60 : t60 * 0.5f) * fs));
                if (!wasActive) v.dlLen[s] = -1.f;
            }
            contactDamp((float)kSampleRate / f0);
            v.undamped = p[TP_K7] < 0.5f;
            // damper (cimbalom pedal up / a hand on the strings): highs go first
            v.relMute = std::pow(10.f, -3.f / (std::max(0.05f, 1.5f * p[TP_AMP_R]) * f0));
            v.z3 = 0.25f;
            v.amp.set(0.001f, 1.f, 1.f, std::max(0.1f, 3.f * p[TP_AMP_R]));
            v.excLen = std::max(4.f, expMap(1.f - hard, 0.00035f, 0.004f) * kSampleRate);
            v.excAmp = (0.5f + 0.5f * vel) * dbToGain(0.7f * v.rng.bi());
            v.excCount = -v.rng.uni() * 0.002f * kSampleRate;   // the hand is never exactly on the grid
            v.z4 = p[TP_K6];   // side string coupling
            const float pan = clampf((note - 64) / 30.f, -1.f, 1.f) * 0.55f;
            v.panL = panGainL(pan); v.panR = panGainR(pan);
            break;
        }
        case KIND_LUTE: {
            v.variant = pick(p[TP_K1], 6);
            const LuteDef& d = kLute[v.variant];
            v.strings = d.strings;
            // the plectrum's direction: quick successions alternate down and up (risha), a stroke after
            // a pause starts down. Up-strokes are a little lighter and softer and reach the course from
            // the other side.
            ModelPost& P = post_;
            const int dir = (P.clock - P.lastStroke) < (int64_t)(0.22f * kSampleRate) ? 1 - P.strokeDir : 0;
            P.strokeDir = dir; P.lastStroke = P.clock;
            // no two strokes are the same: the plectrum lands a little nearer or further from the
            // bridge, a little harder or softer, at a slightly different angle and moment
            // a harder stroke releases the string faster (brighter) and from further aside (louder)
            // (round 7: the hardness still varies +-15 % (its spread of tone is the one round 6 fitted to real
            // ouds), but a harder stroke is no longer also several dB louder: the level follows hRand^-0.6.
            // v0.1.32: identical strokes 2.7 dB apart (oud.turkish); with the hardness fixed the ouds' tone
            // moved, and the taqsim oud's 2-5 kHz fell 3.6 dB; now within 0.3 dB of v0.1.32 on 39 strokes)
            const float hRand = 1.f + 0.15f * v.rng.bi();
            const float hard = clampf(p[TP_K2] * (0.2f + 0.8f * std::pow(vel, 1.2f)) * (dir ? 0.55f : 1.f) * hRand, 0.02f, 1.f);
            const float det = d.detCents * (0.3f + 1.4f * p[TP_K5]);
            const float t60 = d.t60 * expMap(p[TP_K4], 0.35f, 2.8f) * std::pow(2.f, -(note - 57) / 22.f) * (1.f + 0.06f * v.rng.bi());
            // pluck point: a fixed distance from the bridge, so a stopped (shorter) string is plucked
            // relatively further from its end; zither courses get shorter up the range
            float beta = d.pick;
            if (d.nOpen > 0) {
                int o = d.open[0];
                for (int c = 0; c < d.nOpen; ++c) if (d.open[c] <= note) o = d.open[c];
                beta /= std::exp2(-(float)std::max(0, std::min(note - o, 9)) / 12.f);
            } else if (d.lenOct > 0.f) {
                beta *= std::exp2((note - 60) / (12.f * d.lenOct));
            }
            // (an up-stroke catches the course from below, a little further along: darker)
            beta = clampf(beta * (0.4f + 1.2f * p[TP_K3]) * (dir ? 1.4f : 1.f) * (1.f + 0.15f * v.rng.bi()), 0.04f, 0.45f);
            v.pickD = beta;
            v.riseLen = expMap(1.f - hard, 0.00015f, 0.003f) * kSampleRate;
            // lines: every string of the course; with two polarizations when there are lines to spare
            // (vertical: coupled to the top, louder, shorter; horizontal: weaker, rings longer)
            int str[4], pol[4], L = 0;
            if (d.strings == 3) { str[0] = 0; str[1] = 1; str[2] = 2; str[3] = 1; pol[0] = pol[1] = pol[2] = 0; pol[3] = 1; L = 4; }
            else for (int s = 0; s < d.strings && L < 4; ++s) { str[L] = s; pol[L] = 0; ++L; str[L] = s; pol[L] = 1; ++L; }
            v.lines = L;
            const float theta = (dir ? 0.85f : 0.55f) + 0.3f * v.rng.bi();   // stroke angle: how much goes into each polarization
            const float micro = v.rng.uni() * 0.0025f * kSampleRate;         // micro timing of the whole stroke
            const float flam = d.flamMs * 0.001f * kSampleRate * (0.9f + 0.2f * v.rng.uni());
            const float pitchVar = std::exp2(d.pitchVar * v.rng.bi() / 1200.f); // fretless: intonation varies a hair
            const float courseShare = 0.8f + 0.2f * v.rng.uni();               // the second string is caught a little less
            for (int s = 0; s < 4; ++s) { v.dlGain[s] = 0.f; v.excG[s] = 0.f; }
            float maxEnd = 0.f;
            for (int s = 0; s < L; ++s) {
                const int k = str[s];
                float cents = d.strings == 1 ? 0.f : ((float)k - (d.strings - 1) * 0.5f) * det + v.rng.bi() * 0.3f;
                cents += pol[s] ? 0.15f : -0.15f;   // the two polarizations sit a hair apart, around the note
                float ratio = std::exp2(cents / 1200.f) * pitchVar;
                if (d.octave && k == 1 && note < 62) ratio *= 2.f;   // bouzouki: octave string on the lower courses
                v.dlDet[s] = ratio;
                const float fs = f0 * ratio;
                v.lp[s].a = clampf(d.loopA + 0.25f * (1.f - p[TP_K2]) * 0.5f - (pol[s] ? 0.04f : 0.f), 0.02f, 0.9f);
                const float D = clampf((float)kSampleRate / fs - onePoleDelay(v.lp[s].a, kTwoPi * fs / kSampleRate), 3.f,
                                       (float)(v.dl[s].size() - 8));
                if (!wasActive) v.dlLen[s] = D;
                v.dlGain[s] = std::pow(10.f, -3.f / (t60 * (pol[s] ? 1.6f : 0.8f) * fs));
                const float share = k == 0 ? 1.f : courseShare;
                v.excG[s] = share * (pol[s] ? std::sin(theta) * 0.7f : std::cos(theta));
                // down-strokes reach the upper string of the course first, up-strokes the lower
                const int order = dir ? (d.strings - 1 - k) : k;
                v.excOff[s] = micro + order * flam;
                maxEnd = std::max(maxEnd, v.excOff[s] + std::max(D, beta * D) + v.riseLen + 4.f);
            }
            v.excLen = maxEnd;
            v.excAmp = (dir ? -0.8f : 1.f) * 0.8f * std::sqrt(clampf(0.25f / beta, 0.5f, 4.f)) * dbToGain(0.8f * v.rng.bi()) * std::pow(hRand, -0.6f);   // see hRand
            contactDamp((float)kSampleRate / f0);
            // the plectrum scrapes the string surface: a short noise burst
            // (it grows with the stroke's force like the string does: a soft stroke is not a scrape)
            v.chiff = p[TP_K8] * (0.15f + 0.85f * vel * vel) * (1.f + 0.2f * v.rng.bi()) * (dir ? 0.6f : 1.f);
            v.chiffF.set(std::min(9000.f, (dir ? 1800.f : 2500.f) + 4000.f * hard), 0.3f);
            // nylon / gut is a little sharp while the stroke is large (tension modulation)
            v.scoop = 0.035f * vel * vel;
            v.z4 = d.buzz + p[TP_K6];
            v.undamped = false;
            // note-off: the left hand lifts or the right hand damps; the string loses its highs first.
            // K9 is how firmly; the release time follows AMP_R.
            const float rel = std::max(0.04f, 1.5f * p[TP_AMP_R]) / (0.5f + p[TP_K9]);
            v.relMute = std::pow(10.f, -3.f / (rel * f0));
            v.z3 = 0.3f;   // extra loop lowpass once damped
            v.amp.set(0.001f, 1.f, 1.f, std::max(0.1f, 4.f * p[TP_AMP_R]));
            v.fR.set(900.f + 600.f * p[TP_K9], 0.2f);   // finger damping noise colour
            const float pan = clampf((note - 62) / 30.f, -1.f, 1.f) * d.pan + 0.03f * v.rng.bi();
            v.panL = panGainL(pan); v.panR = panGainR(pan);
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
        case KIND_LUTE: case KIND_HAMMERED:
            // santur strings ring on; a finger (lute) or damper (cimbalom pedal) mutes the others
            if (v.undamped) break;
            v.amp.gate(false);
            v.dampTarget = v.relMute;
            if (v.kind == KIND_LUTE) v.relNoise = 0.0025f * (0.5f + v.vel);
            break;
        case KIND_PLUCK:
            if (v.undamped) break;
            v.amp.gate(false);
            for (int s = 0; s < 4; ++s) v.dlGain[s] *= v.relMute;
            break;
        case KIND_BOWED:
            // the bow lifts (renderModel); the finger stays on the string and damps it within a second
            v.amp.gate(false); v.flt.gate(false);
            v.dampTarget = v.relMute;
            break;
        default: v.amp.gate(false); v.flt.gate(false); break;
    }
}

// The player's ear on a self-tuned model (bowed string, ney): one measured period of the string or bore.
// Without vibrato each period trims the length a little at once. With vibrato the player hears the
// centre of the vibrato, not each swing: the errors (against the vibrato-free pitch) are averaged over a
// whole vibrato cycle and the mean is corrected at the cycle's end, so the listener never chases the
// vibrato (round 5: chasing it, the tarab violin's 34 c vibrato sat beside the half-flat, not on it).
static inline void intonationHeard(Voice& v, float err, bool vibOn, float limit) {
    if (std::fabs(err) >= 0.06f) return;
    if (!vibOn) { v.ph[5] = clampf(v.ph[5] - 0.03f * err, -limit, limit); return; }
    v.ph[6] += err; v.ph[7] += 1.f;
}
static inline void intonationCycle(Voice& v, bool vibOn, bool cycleEnd, float limit) {
    if (!vibOn) { v.ph[6] = v.ph[7] = 0.f; return; }
    if (cycleEnd && v.ph[7] >= 4.f) {
        v.ph[5] = clampf(v.ph[5] - 0.7f * v.ph[6] / v.ph[7], -limit, limit);
        v.ph[6] = v.ph[7] = 0.f;
    }
}

// ------------------------------------------------------------------------------------------------
void Instrument::renderModel(Voice& v, float* L, float* R, int n, const float* p, float bend, float mod) {
    const int kind = v.kind;
    const float dtS = 1.f / kSampleRate;
    const float velGain = velocityGain(v.vel, p[TP_VEL_SENS]);
    // slides between legato notes take an S-shaped path (a finger moving along the string: a slow
    // start, a quick middle, a gentle arrival exactly on the target), not an exponential that never
    // quite arrives
    const float glideSec = p[TP_GLIDE] * 0.9f;
    const int fmode = (int)p[TP_FILTER_TYPE];
    const bool filtered = p[TP_CUTOFF] < 17500.f;
    const bool selfExcited = kind == KIND_BOWED || kind == KIND_REED || kind == KIND_FLUTE || kind == KIND_BRASS;
    const bool struck = kind == KIND_PLUCK || kind == KIND_LUTE || kind == KIND_HAMMERED;
    const bool toBody = kind == KIND_LUTE || kind == KIND_HAMMERED || kind == KIND_BOWED;
    float* outL = toBody ? post_.inL : L;
    float* outR = toBody ? post_.inR : R;
    if (toBody) post_.pending = true;
    const PipeTables& pt = pipeTables();
    float out[16];

    for (int i0 = 0; i0 < n; i0 += 16) {
        const int m = std::min(16, n - i0);
        // ---- control rate: tuning changes, legato steps, slides, vibrato, bend, filter
        {
            // a mandal flipped (or the maqam changed) while the course rings: the string is retuned
            // under the finger, in a quick glide, to the new degree
            const float tgt = std::log2(midiToHz(tunedPitch(v.note, p)));
            if (std::fabs(tgt - v.logTarget) > 1e-6f && std::fabs(tgt - v.logTarget) < 0.09f && v.logTarget == v.prevTarget) {
                v.logTarget = tgt;
                v.slideFrom = v.logFreq; v.slideT = 0.f; v.slideLen = 0.06f;
                v.prevTarget = tgt;
            }
        }
        if (v.logTarget != v.prevTarget) {
            // a legato step (mono): slide there if glide is on; the vibrato settles again
            const float semis = std::fabs(v.logTarget - v.logFreq) * 12.f;
            v.slideFrom = v.logFreq;
            v.slideT = glideSec > 0.001f ? 0.f : 1.f;
            v.slideLen = glideSec * (0.55f + 0.45f * std::min(1.f, semis / 4.f));
            v.prevTarget = v.logTarget;
            v.noteT = std::min(v.noteT, 0.35f * p[TP_LFO_DELAY]);
            v.puff = 1.f;   // finger change on a wind: a short disturbance of the air column
        }
        if (v.slideT < 1.f) {
            v.slideT = std::min(1.f, v.slideT + m * dtS / std::max(v.slideLen, 0.002f));
            const float s = v.slideT * v.slideT * (3.f - 2.f * v.slideT);
            v.logFreq = v.slideFrom + (v.logTarget - v.slideFrom) * s;
        } else {
            v.logFreq = v.logTarget;
        }
        v.noteT += m * dtS;
        // vibrato: fades in after each articulation; its rate and depth wander a little (a player's
        // vibrato is never a metronome)
        const float fadeT = p[TP_LFO_DELAY] > 0.001f ? clampf(v.noteT / p[TP_LFO_DELAY], 0.f, 1.f) : 1.f;
        const float lfoFade = fadeT * fadeT * (3.f - 2.f * fadeT);
        const float wc = m * dtS * kTwoPi * 0.8f;
        v.vibDrift += wc * (v.rng.bi() - v.vibDrift);
        v.vibDepth += wc * 0.7f * (v.rng.bi() - v.vibDepth);
        float lfo;
        int shape = (int)p[TP_LFO_SHAPE];
        if (shape == 0) lfo = sin01(v.lfoPh);
        else if (shape == 1) lfo = 1.f - 4.f * std::fabs(v.lfoPh - 0.5f);
        else if (shape == 2) lfo = v.lfoPh < 0.5f ? 1.f : -1.f;
        else lfo = v.lfoSh;
        const float lfoRaw = lfo;
        lfo *= lfoFade * (shape == 0 ? 1.f + 0.25f * v.vibDepth : 1.f);
        v.lfoPh += p[TP_LFO_RATE] * (shape == 0 ? 1.f + 0.15f * v.vibDrift : 1.f) * m * dtS;
        bool lfoCycle = false;
        if (v.lfoPh >= 1.f) { v.lfoPh -= 1.f; v.lfoSh = v.rng.bi(); lfoCycle = true; }
        // the intonation listeners aim at the centre of the vibrato (see intonationHeard)
        const float vibCents = lfo * p[TP_LFO_PITCH];
        const bool vibOn = std::fabs(p[TP_LFO_PITCH]) * lfoFade > 1.f && p[TP_LFO_RATE] > 0.5f;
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
        (void)lfoRaw;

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
                // the bow stays at a fixed distance from the bridge: on a stopped (shorter) string it is
                // relatively further from the end (high notes would otherwise be bowed sul ponticello)
                const float bScale = clampf(std::exp2((v.note - 60) / 36.f), 1.f, 1.7f);
                const float beta = clampf((0.04f + 0.2f * p[TP_K2]) * bScale, 0.03f, 0.35f);
                // +0.15: measured phase of the stick-slip junction and the two interpolated reads (and
                // how it grows as the bow moves away from the bridge on stopped strings)
                // ... and the player's ear: the stick-slip junction's phase depends on pressure, bow
                // position and string damping in ways no fixed constant captures (up to 5 cents on a
                // kamancheh's high notes), so the measured period of the string trims the length, as a
                // violinist's finger settles on the pitch (ph[5]: relative correction, learned slowly)
                const float Dt = ((float)kSampleRate / f - onePoleDelay(v.lp[0].a, w) + 0.15f + 0.15f * (bScale - 1.f)) * (1.f + v.ph[5]);
                const float Ptarget = (float)kSampleRate / f * std::exp2(vibCents / 1200.f);   // vibrato-free period
                intonationCycle(v, vibOn, lfoCycle, 0.025f);
                const bool listen = v.noteT > 0.06f && v.slideT >= 1.f && v.amp.stage != Adsr::Release && v.amp.stage != Adsr::Idle;
                v.fR.set(std::min(f, 16000.f), 0.3f);   // band around the fundamental: no DC, few harmonics
                float Db = std::max(2.5f, beta * Dt), Dn = clampf(Dt - Db, 2.5f, (float)(kKsMax - 8));
                Db = std::min(Db, (float)(kWgAux - 8));
                if (v.dlLen[0] < 0.f) { v.dlLen[0] = Dn; v.dlLen[1] = Db; }
                float dn = v.dlLen[0], db = v.dlLen[1];
                const float ddn = (Dn - dn) * invM, ddb = (Db - db) * invM;
                const float maxVel = (0.05f + 0.22f * p[TP_K3] * (0.6f + 0.4f * v.vel)) * v.excG[0];
                // Round 7: a bow too light for its speed and its distance from the bridge cannot hold the
                // Helmholtz motion (Schelleng's minimum force, proportional to bow speed / beta^2): the
                // string slips twice per period and speaks its octave. Measured on 36 strokes per preset
                // (6 pitches x velocity 0.4 / 0.6 / 0.8, on a silent and on a ringing string): kamancheh,
                // rebab, the double-stop violin, the fiddle and the violin model spoke the octave in 2-5 of
                // them. The weight now never goes under 0.06 x speed / beta^2, the attack's lightening included (0 of 36 on every bowed preset).
                const float pFloor = 0.06f * maxVel / (beta * beta);
                const float pressure = clampf(std::max(p[TP_K1] * (0.75f + 0.35f * v.vel) * v.excG[1], pFloor) + v.z4, 0.f, 1.2f);
                const float slope = std::max(0.6f, 5.f - 4.f * pressure);
                const float slMax = std::max(slope, 5.f - 4.f * std::min(1.2f, pFloor));
                const float loss = 0.985f + 0.012f * p[TP_K5];
                const float noise = p[TP_K6] * 0.08f;
                // the bow's speed noise (rosin, the hand) grows in over the first 0.25 s: at full strength
                // during the attack it decided when the Helmholtz motion caught, and identical strokes spread
                // 1.4-2.4 dB in level (klezmer fiddle, kamancheh, fiddle); 0.2-0.8 dB with the ramp
                const float nRamp = clampf(v.noteT / 0.25f, 0.f, 1.f);
                const float noiseNow = noise * nRamp * nRamp;
                const float rosin = p[TP_K6] * 0.035f * (0.5f + pressure);
                v.z4 *= std::exp(-(float)m / (0.12f * kSampleRate));
                // the bow leaves the string at note-off: the friction coupling goes away and the string
                // rings on by itself
                const float bowTarget = (v.amp.stage == Adsr::Release || v.amp.stage == Adsr::Idle) ? 0.f : 1.f;
                const float bowA = 1.f - std::exp(-(float)m / ((bowTarget > 0.f ? 0.01f : 0.06f) * kSampleRate));
                const float c0 = v.bowC;
                v.bowC += (bowTarget - v.bowC) * bowA;
                const float dcc = (v.bowC - c0) * invM;
                float c = c0;
                const float gain = 0.45f / (0.05f + 0.22f * p[TP_K3]);
                for (int k = 0; k < m; ++k) {
                    dn += ddn; db += ddb; c += dcc;
                    const float e = v.amp.next();
                    const float hair = v.chiffF.process(v.rng.bi(), 2);
                    const float bowVel = maxVel * e * (1.f + noiseNow * v.rng.bi());
                    const float bridgeOut = v.dl[1].read(db);
                    v.damp += (v.dampTarget - v.damp) * 0.002f;
                    const float bridgeRefl = -v.lp[0].process(bridgeOut) * loss * v.damp;
                    const float nutRefl = -v.dl[0].read(dn);
                    const float dv = bowVel - (bridgeRefl + nutRefl);
                    // a player sets the bow's weight together with its speed: during the attack and the
                    // release both grow and shrink together (full weight on a slow bow is a scratch)
                    // (round 7: never lighter than the minimum force above, which this lightening crossed
                    // at the start of the stroke: the octave strokes were there)
                    const float sl = std::min(slope + (5.f - slope) * (1.f - e) * 0.6f, slMax);
                    const float nv = dv * bowTable(dv, sl) * c;
                    v.dl[0].write(bridgeRefl + nv);
                    v.dl[1].write(nutRefl + nv);
                    out[k] = v.tone.process(bridgeOut + rosin * hair * e * c * maxVel * 3.f) * gain * kBowedOut[v.variant];
                    // intonation listener: upward zero crossings of the string's fundamental
                    const float yl = v.fR.process(bridgeOut, 2);
                    v.ph[3] += 1.f;
                    if (v.ph[2] < 0.f && yl >= 0.f) {
                        const float cross = v.ph[3] - 1.f + v.ph[2] / (v.ph[2] - yl);
                        if (v.ph[4] >= 0.f && listen) {
                            const float P = cross - v.ph[4];
                            const float err = (P - Ptarget) / Ptarget;
                            intonationHeard(v, err, vibOn, 0.025f);
                        }
                        v.ph[3] -= cross; v.ph[4] = 0.f;
                    }
                    v.ph[2] = yl;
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
                    if (vt == 0) o = v.lp[1].process(o);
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
                // ... and the player's ear (as for the bowed string): the jet's phase still depends on
                // how hard and how aimed the breath is; the measured period trims the bore (ph[5])
                const float Db = clampf((period - lpd + jetFix) * (1.f + v.ph[5]), 2.5f, (float)(kKsMax - 8));
                const bool listen = v.noteT > 0.06f && v.slideT >= 1.f && v.amp.stage != Adsr::Release && v.amp.stage != Adsr::Idle;
                const float periodC = period * std::exp2(vibCents / 1200.f);   // vibrato-free period (the listener's aim)
                intonationCycle(v, vibOn, lfoCycle, 0.012f);
                v.fR.set(std::min(f, 16000.f), 0.3f);
                // the jet responds only to the low partials (it is a slow, unstable air sheet): a
                // pitch-tracking lowpass in the jet path keeps the flute in its first register
                v.lp[1].setCutoff(std::min(16000.f, f * 3.5f));
                const float Dj = clampf(jetRatio * period - onePoleDelay(v.lp[1].a, w), 2.5f, (float)(kWgAux - 8));
                // the breath noise excites the whole pipe: in the overblown registers (the ney's usual
                // playing range) the pipe's own fundamental lies an octave or a twelfth below the note,
                // so the air noise rings at those sub-partials too
                const int reg = f < 290.f ? 1 : (f < 720.f ? 2 : 3);
                const float Dn = clampf(reg * period - onePoleDelay(v.lp[3].a, w / reg), 2.5f, (float)(kWgAux - 8));
                if (v.dlLen[0] < 0.f) { v.dlLen[0] = Db; v.dlLen[1] = Dj; }
                if (v.dlLen[2] < 0.f) v.dlLen[2] = Dn;
                float d0 = v.dlLen[0], d1 = v.dlLen[1], d2 = v.dlLen[2];
                const float dd0 = (Db - d0) * invM, dd1 = (Dj - d1) * invM, dd2 = (Dn - d2) * invM;
                // (round 6: a re-articulation at another velocity glides the breath there over ~20 ms
                // instead of stepping the jet: ph[8] is the velocity the breath is at)
                v.ph[8] += (v.vel - v.ph[8]) * (1.f - std::exp(-(float)m / (0.02f * kSampleRate)));
                const float bv = v.ph[8];
                const float maxP = (0.78f + 0.3f * p[TP_K2] + 0.3f * bv) * v.excG[0];
                const float noise = (0.04f + 0.4f * p[TP_K3]) * (reg == 1 ? 1.4f : 1.f) * v.excG[1];
                const float endRefl = 0.45f + 0.25f * p[TP_K7];
                // the audible air: a ney is played with much more of it than an orchestral flute
                const float airG = 0.32f + 1.6f * p[TP_K3] * p[TP_K3];
                // breath vibrato rides on the same (wandering, fading-in) vibrato as the pitch
                const float trem = p[TP_K8] * 0.25f * lfo;
                const float edge = 0.3f;
                // a faster jet (harder blowing) saturates more at the edge: more harmonics
                const float jg = 2.6f * (0.6f + 0.8f * bv);
                const float y0 = 0.1f + 0.9f * p[TP_K1];
                const float ty0 = fastTanh(y0);
                // the tone speaks a moment after the air starts; the air outlasts the tone at the end
                const float jetA = 1.f - std::exp(-1.f / (0.02f * kSampleRate));
                // Radiated partials of the ney (round 6, fitted to four recorded neys: Freesound 115398, 440815-7).
                // The bore loop above sustains odd partials (the jet, half a period long, works against
                // the even ones), so the model sounded like a stopped pipe: 2nd partial ~31 dB under the
                // 1st, 3rd ~15 dB, 5th ~25 dB, where the real neys measure 12-20, 22-27 and 30-43 dB.
                // The fix is in what is radiated, not in the loop, so the pitch, the attack and the
                // player's-ear listener (which hears `bore`) do not move: the tone passes a gentle
                // one-pole lowpass that follows the pitch (1.8 f at a medium breath, higher for a harder
                // one) and gets an even-partial term, the square of the tone around its own mean,
                // normalised by its own level (so the 2nd partial keeps its place at every dynamic;
                // bounded by the level: no jump at onset).
                // K9: how much of this (1 on the ney presets and the kawala; 0 on the Western flutes,
                // which were not measured against a recording and keep their round-5 sound)
                const float nayRad = clampf(p[TP_K9], 0.f, 1.f);
                const float lpA = 1.f - std::exp(-kTwoPi * std::min(f * (0.9f + 1.2f * bv), 0.4f * kSampleRate) / kSampleRate);
                const float sqA = 1.f - std::exp(-1.f / (0.01f * kSampleRate));
                const float sqR = std::exp(-1.f / (0.05f * kSampleRate));
                // the chiff and the finger-change puff start over 1.5 ms, not on one sample
                const float onA = 1.f - std::exp(-1.f / (0.0015f * kSampleRate));
                const float brDecay = std::exp(-1.f / (0.14f * kSampleRate));
                for (int k = 0; k < m; ++k) {
                    d0 += dd0; d1 += dd1; d2 += dd2;
                    const float e = v.amp.next();
                    v.z4 += (e * maxP - v.z4) * jetA;   // (round 6: the pressure, not only the envelope, moves smoothly: a re-articulation at another velocity no longer steps the jet)
                    v.breath = std::max(e, v.breath * brDecay);
                    v.ph[1] += (v.puff - v.ph[1]) * onA;
                    const float puff = v.ph[1];
                    v.puff *= 0.9993f;
                    const float breath = v.z4 * (1.f + trem) * (1.f - 0.22f * puff);
                    const float bore = v.dl[0].read(d0);
                    const float temp = v.dc[0].process(v.lp[0].process(bore));
                    // the jet is deflected by the acoustic flow at the embouchure; after travelling
                    // across the mouth hole (jet delay) it splits on the labium edge: a saturating
                    // tanh, offset by how the air sheet is aimed (y0 != 0 gives the even partials)
                    v.dl[1].write(-0.5f * temp + noise * 0.3f * v.rng.bi() * e);
                    const float defl = v.lp[1].process(v.dl[1].read(d1));
                    const float jet = breath * (fastTanh(jg * defl - y0) + ty0);
                    v.dl[0].write(jet + endRefl * temp);
                    const float raw = bore + edge * jet;
                    float s = raw;
                    if (nayRad > 0.f) {
                        v.z3 += (raw - v.z3) * lpA;                   // the radiated tone, lowpassed
                        const float q = v.z3 * v.z3;
                        v.z1 += (q - v.z1) * sqA;                     // its mean (removed)
                        v.z2 = q > v.z2 ? q : v.z2 * sqR;             // its level (fast up, slow down)
                        const float t = v.z3 + 0.85f * (q - v.z1) / std::sqrt(v.z2 + 1e-7f);
                        s = raw + nayRad * (t - raw);
                    }
                    const float wn = v.rng.bi();
                    v.ph[0] += (v.chiff - v.ph[0]) * onA;
                    if (v.ph[0] > 1e-4f) { s += v.chiffF.process(wn, 2) * v.ph[0] * 0.5f; v.chiff *= 0.9985f; }
                    // air at the embouchure, with a slowly wandering intensity, resonating in the bore
                    const float turb = clampf(1.f + 25.f * v.lp[2].process(wn), 0.2f, 2.2f);
                    const float comb = v.dl[2].read(d2);
                    v.lp[3].y += (1.f - v.lp[3].a) * (comb - v.lp[3].y);
                    v.dl[2].write(wn + 0.75f * v.lp[3].y);
                    s += noise * airG * (v.breath + 0.6f * puff) * turb * v.body[1].process(0.45f * comb + 0.25f * wn);
                    out[k] = v.dc[1].process(v.tone.process(s)) * 0.5f;   // the jet's offset is not sound
                    const float yl = v.fR.process(bore, 2);
                    v.ph[3] += 1.f;
                    if (v.ph[2] < 0.f && yl >= 0.f) {
                        const float cross = v.ph[3] - 1.f + v.ph[2] / (v.ph[2] - yl);
                        if (v.ph[4] >= 0.f && listen) {
                            const float err = (cross - v.ph[4] - periodC) / periodC;
                            intonationHeard(v, err, vibOn, 0.012f);
                        }
                        v.ph[3] -= cross; v.ph[4] = 0.f;
                    }
                    v.ph[2] = yl;
                }
                v.dlLen[0] = Db; v.dlLen[1] = Dj; v.dlLen[2] = Dn;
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
                    const float ws = kTwoPi * fs / kSampleRate;
                    Dt[s] = clampf((float)kSampleRate / fs - onePoleDelay(v.lp[s].a, ws), 2.5f,
                                   (float)(v.dl[s].size() - 8));
                    if (v.dlLen[s] < 0.f) v.dlLen[s] = Dt[s];
                }
                const float pos = 0.08f + 0.3f * p[TP_K5];
                const float coup = 0.0025f;
                const float side = v.z4 * 0.02f;
                const float aRel = v.z3 / std::max(1e-4f, 1.f - v.relMute);
                for (int k = 0; k < m; ++k) {
                    float force = 0.f;
                    if (v.excCount < v.excLen + Dt[0] + 4.f) {
                        if (v.excCount >= 0.f && v.excCount < v.excLen)
                            force = v.excAmp * 0.5f * (1.f - std::cos(kTwoPi * v.excCount / v.excLen)) * (40.f / v.excLen);
                        v.excCount += 1.f;
                    }
                    v.damp += (v.dampTarget - v.damp) * 0.003f;
                    if (v.contact > 0.f) { v.contactG += (v.contactF - v.contactG) * 0.02f; v.contact -= 1.f; }
                    else v.contactG = 1.f;
                    const float g = v.damp * v.contactG;
                    const float aEx = aRel * (1.f - v.damp);
                    float x[4], bridge = 0.f;
                    for (int s = 0; s < S; ++s) {
                        v.dlLen[s] += (Dt[s] - v.dlLen[s]) * invM;
                        x[s] = v.dl[s].read(v.dlLen[s]); bridge += x[s];
                    }
                    bridge /= (float)S;
                    for (int s = 0; s < S; ++s) {
                        const float a = std::min(0.97f, v.lp[s].a + aEx);
                        v.lp[s].y = (1.f - a) * x[s] + a * v.lp[s].y;
                        // a string fixed at both ends holds no DC: the mallet's (one-signed) push is
                        // balanced over the first period by the string's pull back
                        const float back = v.excCount >= 0.f && v.excCount < Dt[s] ? v.excAmp * 20.f / Dt[s] : 0.f;
                        v.dl[s].write(v.lp[s].y * v.dlGain[s] * g + coup * (bridge - x[s]) + force - back);
                    }
                    // strike position: the mallet point cannot sound the harmonics with a node there
                    float tap = 0.f;
                    for (int s = 0; s < S; ++s) tap += v.dl[s].read(std::max(2.5f, v.dlLen[s] * pos));
                    float o = bridge - tap * (0.5f / (float)S);
                    if (side > 0.f) {
                        v.dlLen[3] += (Dt[3] - v.dlLen[3]) * invM;
                        float xs = v.dl[3].read(v.dlLen[3]);
                        v.dl[3].write(v.lp[3].process(xs) * v.dlGain[3] * g + side * bridge + force * 0.05f);
                        o += xs * 0.6f;
                    }
                    out[k] = o * kHammerOut * kHammerVar[v.variant];
                }
                break;
            }
            // ---------------------------------------------------------------- lute family
            case KIND_LUTE: {
                const LuteDef& d = kLute[v.variant];
                const int S = v.lines;
                float Dt[4];
                for (int s = 0; s < S; ++s) {
                    float fs = f * v.dlDet[s];
                    const float ws = kTwoPi * fs / kSampleRate;
                    Dt[s] = clampf((float)kSampleRate / fs - onePoleDelay(v.lp[s].a, ws), 2.5f,
                                   (float)(v.dl[s].size() - 8));
                }
                const float buzz = v.z4;
                const float coup = d.coup;
                const float invS = 1.f / std::sqrt((float)d.strings);
                const float aRel = v.z3 / std::max(1e-4f, 1.f - v.relMute);
                const float rise = std::max(1.f, v.riseLen), invRise = 1.f / rise;
                const float noiseLen = 0.004f * kSampleRate;
                const float outG = kLuteOut[v.variant];
                for (int k = 0; k < m; ++k) {
                    const float t = v.excCount;
                    v.excCount += 1.f;
                    v.damp += (v.dampTarget - v.damp) * 0.003f;
                    if (v.contact > 0.f) { v.contactG += (v.contactF - v.contactG) * 0.02f; v.contact -= 1.f; }
                    else v.contactG = 1.f;
                    const float g = v.damp * v.contactG;
                    const float aEx = aRel * (1.f - v.damp);
                    float xs[4], mean = 0.f;
                    for (int s = 0; s < S; ++s) {
                        v.dlLen[s] += (Dt[s] - v.dlLen[s]) * invM;
                        // jawari / fret buzz: the string wraps onto the bridge or fret when displaced,
                        // briefly shortening the vibrating length
                        const float shorten = buzz > 0.f ? std::min(v.dlLen[s] * 0.08f, buzz * 6.f * std::max(0.f, v.ph[s])) : 0.f;
                        xs[s] = v.dl[s].read(std::max(2.5f, v.dlLen[s] - shorten));
                        mean += xs[s];
                    }
                    mean /= (float)S;
                    const bool stroke = t < v.excLen;
                    float sum = 0.f;
                    for (int s = 0; s < S; ++s) {
                        const float x = xs[s];
                        v.ph[s] = x;
                        const float a = std::min(0.97f, v.lp[s].a + aEx);
                        v.lp[s].y = (1.f - a) * x + a * v.lp[s].y;
                        float y = v.lp[s].y * v.dlGain[s] * g + coup * (mean - x);
                        if (stroke) {
                            // the stroke: the string is pushed aside and released; its reflection from the
                            // near end follows after the pluck point's share of the period
                            const float tau = t - v.excOff[s];
                            // (minus the pulse's mean over one period: a string fixed at both ends holds no DC.
                            // Round 5: with the plectrum's own rise; v0.1.16 subtracted it as a hard step,
                            // an edge as bright for the softest stroke as for the hardest)
                            if (tau >= 0.f)
                                y += v.excAmp * v.excG[s] * (rcStep(tau * invRise) - rcStep((tau - v.pickD * Dt[s]) * invRise)
                                                             - v.pickD * (rcStep(tau * invRise) - rcStep((tau - Dt[s]) * invRise)));
                        }
                        v.dl[s].write(y);
                        sum += y;
                    }
                    float o = sum * invS;
                    if (t < noiseLen && v.chiff > 0.f) {
                        const float env = 1.f - t / noiseLen;
                        o += v.chiffF.process(v.rng.bi(), 2) * v.chiff * 0.25f * env * env;
                    }
                    if (v.relNoise > 1e-6f) { o += v.fR.process(v.rng.bi(), 2) * v.relNoise; v.relNoise *= 0.9985f; }
                    out[k] = o * outG;
                }
                break;
            }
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

        // ---- shared output stage: optional filter, envelope, level, position
        float pk = 0.f;
        // (round 6) a re-articulation of a blown or bowed note at another velocity glides to its level
        // over ~8 ms: the level used to step on one sample (a small click the ney's smoother tone
        // above revealed in the engine test); ph[9] is the level the voice is at
        const bool glideVel = selfExcited || kind == KIND_FREEREED;
        if (glideVel && v.ph[9] <= 0.f) v.ph[9] = velGain;
        const float vgA = 1.f - std::exp(-1.f / (0.008f * kSampleRate));
        for (int k = 0; k < m; ++k) {
            float s = out[k];
            if (filtered) s = v.fL.process(s, fmode);
            float a;
            if (glideVel) { v.ph[9] += (velGain - v.ph[9]) * vgA; a = v.ph[9] * ampLfo * 0.32f; }   // envelope already drives the mechanism
            else a = v.amp.next() * velGain * ampLfo * 0.32f;
            s *= a;
            pk = std::max(pk, std::fabs(s));
            outL[i0 + k] += s * v.panL;
            outR[i0 + k] += s * v.panR;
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

// ------------------------------------------------------------------------------------------------
void Instrument::modelPost(float* L, float* R, int n, const float* p) {
    ModelPost& P = post_;
    P.clock += n;
    if (!P.pending && !P.active) return;
    const int kind = (int)p[TP_KIND];
    const PostDef* d = nullptr;
    int variant = 0;
    float amount = 1.f, sym = 0.f;
    if (kind == KIND_LUTE) { variant = pick(p[TP_K1], 6); d = &kLutePost[variant]; sym = 2.f * p[TP_K7]; }
    else if (kind == KIND_HAMMERED) { variant = pick(p[TP_K8], 3); d = &kHammerPost[variant]; sym = 1.f; }
    else if (kind == KIND_BOWED) { variant = pick(p[TP_K4], 5); d = &kBowedPost[variant]; amount = 0.3f + 0.7f * p[TP_K7]; sym = 1.f; }
    if (!d) {
        // the preset changed while strings still rang: let them out without a body
        for (int i = 0; i < n; ++i) { L[i] += P.inL[i]; R[i] += P.inR[i]; }
        std::memset(P.inL, 0, sizeof(float) * n); std::memset(P.inR, 0, sizeof(float) * n);
        P.active = P.pending; P.pending = false;
        return;
    }
    const int key = kind * 16 + variant;
    if (key != P.key) {
        P.key = key;
        P.nModes = d->n;
        for (int k = 0; k < d->n; ++k) P.mode[k].setBandpass(d->m[k].f, d->m[k].q);
        P.toneL.setCutoff(d->lpHz); P.toneR.setCutoff(d->lpHz);
        P.nSymp = d->nSymp;
        for (int s = 0; s < P.nSymp; ++s) { P.symHz[s] = (float)d->symp[s]; P.symA[s] = 0.25f; }
    }
    // two microphones: each mode reaches them with its own weight (and some in opposite phase)
    for (int k = 0; k < P.nModes; ++k) {
        const float g = d->m[k].g * amount, wv = 0.25f * std::sin(2.3f * k + 0.5f);
        const float flip = (k >= 4 && k % 4 == 1) ? -1.f : 1.f;
        P.gL[k] = g * (1.f + wv);
        P.gR[k] = g * (1.f - wv) * flip;
    }
    P.dry = d->dry + (1.f - amount) * (1.f - d->dry);
    // the open strings follow the maqam (the mandals of a qanun, the retuned courses of an oud)
    const bool tuned = p[TP_TUNED] > 0.5f;
    for (int s = 0; s < P.nSymp; ++s) {
        const int nn = (int)P.symHz[s];
        const float hz = midiToHz((float)nn + (tuned ? tuning_[nn % 12] * 0.01f : 0.f));
        P.symD[s] = clampf((float)kSampleRate / hz - onePoleDelay(P.symA[s], kTwoPi * hz / kSampleRate), 4.f,
                           (float)(ModelPost::kSympLen - 4));
        P.symG[s] = std::pow(10.f, -3.f / (d->sympT60 * hz));
    }
    const float coup = d->coup * sym;
    const int NM = P.nModes, NS = coup > 0.f ? P.nSymp : 0;
    const float dry = P.dry;
    const float force = d->force;
    // the force path is weaker in the low register where the oud's energy is: keep the phrase level
    const float outScale = 1.f / (1.f - force * (1.f - 1.f / kForceLevel));
    constexpr int SM = ModelPost::kSympLen - 1;
    float e = 0.f;
    for (int i = 0; i < n; ++i) {
        const float x = 0.5f * (P.inL[i] + P.inR[i]);
        float symSum = 0.f;
        for (int s = 0; s < NS; ++s) {
            float* b = P.symBuf[s];
            const float pos = (float)P.symW[s] - P.symD[s];
            const int j = (int)std::floor(pos);
            const float fr = pos - (float)j;
            const float y0 = b[j & SM], y1 = b[(j + 1) & SM];
            P.symY[s] += (1.f - P.symA[s]) * (y0 + (y1 - y0) * fr - P.symY[s]);
            const float wv = P.symY[s] * P.symG[s] + coup * x;
            b[P.symW[s]] = wv;
            P.symW[s] = (P.symW[s] + 1) & SM;
            symSum += wv;
        }
        const float bIn = x + 0.5f * symSum;
        float mL = 0.f, mR = 0.f;
        for (int k = 0; k < NM; ++k) {
            const float y = P.mode[k].process(bIn);
            mL += y * P.gL[k]; mR += y * P.gR[k];
        }
        float dL = P.inL[i] + 0.5f * symSum, dR = P.inR[i] + 0.5f * symSum;
        for (int k = 0; k < ModelPost::kAp; ++k) {
            float* bl = P.apBuf[0][k];
            float* br = P.apBuf[1][k];
            const float zl = bl[(P.apW - kApDelL[k]) & (ModelPost::kApLen - 1)];
            const float zr = br[(P.apW - kApDelR[k]) & (ModelPost::kApLen - 1)];
            const float vl = dL + kApG * zl, vr = dR + kApG * zr;
            bl[P.apW] = vl; br[P.apW] = vr;
            dL = zl - kApG * vl; dR = zr - kApG * vr;
        }
        P.apW = (P.apW + 1) & (ModelPost::kApLen - 1);
        float sL = dry * dL + mL, sR = dry * dR + mR;
        if (force > 0.f) {
            // the bridge force (the rate of change of the string's motion), normalised to unity near 1.3 kHz
            const float fL = (sL - P.prevL) * kForceG, fR = (sR - P.prevR) * kForceG;
            P.prevL = sL; P.prevR = sR;
            sL += force * (fL - sL); sR += force * (fR - sR);
        }
        const float oL = P.dcL.process(P.toneL.process(sL)) * kPostOut * outScale;
        const float oR = P.dcR.process(P.toneR.process(sR)) * kPostOut * outScale;
        L[i] += oL; R[i] += oR;
        e = std::max(e, std::fabs(oL) + std::fabs(oR) + std::fabs(symSum));
    }
    std::memset(P.inL, 0, sizeof(float) * n); std::memset(P.inR, 0, sizeof(float) * n);
    P.energy = std::max(e, P.energy * 0.9f);
    P.active = P.pending || P.energy > 1e-7f;
    P.pending = false;
}

}  // namespace nigun
