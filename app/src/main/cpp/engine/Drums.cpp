#include "Drums.h"
#include <initializer_list>

namespace nigun {

static inline float semis(float s) { return std::exp2(s / 12.f); }

// Ideal circular membrane: mode (m, n) has frequency proportional to j_mn, the n-th zero of the Bessel
// function J_m, and a stroke at radius r excites it in proportion to J_m(j_mn r) (Fletcher & Rossing
// 1998, ch. 3.5; Rossing 2000, ch. 2). Index: (0,1) (1,1) (2,1) (0,2) (3,1) (1,2) (4,1) (2,2) (0,3) (5,1).
static const float kBesselZero[10] = {2.4048f, 3.8317f, 5.1356f, 5.5201f, 6.3802f, 7.0156f, 7.5883f, 8.4172f, 8.6537f, 8.7715f};
static const int kBesselOrder[10] = {0, 1, 2, 0, 3, 1, 4, 2, 0, 5};

static float besselJ(int m, float xf) {
    // power series, accurate to well below 1e-4 for x < 10 (all a membrane needs)
    const double x = xf, h = 0.5 * x;
    double term = 1.0;
    for (int k = 1; k <= m; ++k) term *= h / k;
    double sum = term;
    const double h2 = h * h;
    for (int k = 1; k < 40; ++k) {
        term *= -h2 / (k * (double)(k + m));
        sum += term;
        if (std::fabs(term) < 1e-10) break;
    }
    return (float)sum;
}
// How strongly a stroke at radius r drives membrane mode b (with a floor: a real hand covers an area,
// so no mode is ever exactly at a node).
static float strikeGain(int b, float r) {
    if (b < 0 || b > 9) return 1.f;
    return 0.12f + std::fabs(besselJ(kBesselOrder[b], kBesselZero[b] * clampf(r, 0.f, 1.f)));
}

// Darbuka partials measured from the VCSL darbuka (CC0): doum 144 Hz; edge strokes 470, 728/757
// (a split pair), 1079, 1204, 1398, 1690 Hz; ~300 Hz in the ka and slap. The (m, n) labels and the
// 2150 Hz mode are this model's assignments, not measurements (docs/PERCUSSION.md).
struct DarbMode { float f; int8_t b; float glide; };
static const DarbMode kDarb[10] = {{144.f, 0, 0.35f}, {300.f, 0, 0.6f}, {470.f, 1, 1.f}, {728.f, 2, 1.f}, {757.f, 2, 1.f},
                                   {1079.f, 3, 1.f}, {1204.f, 4, 1.f}, {1398.f, 5, 1.f}, {1690.f, 6, 1.f}, {2150.f, 7, 1.f}};
// Frame drum mode ratios measured from the VCSL small frame drum (132, 226, 310, 389, 433, 536, 559,
// 770 Hz); labels assigned by this model.
static const float kFrameRatio[8] = {1.f, 1.71f, 2.35f, 2.95f, 3.28f, 4.06f, 4.23f, 5.83f};
static const int8_t kFrameBessel[8] = {0, 1, 2, 3, 4, 5, 6, 8};

// see the end of makeDrumSpec; index = note - 84
static const float kLevelTrim[DN_RIQ_SHAKE - DN_DOUM + 1] = {
    -20.3f, -15.6f, -13.4f, -26.7f, -28.0f, -10.0f, -9.8f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f,   // 84-95
    -12.7f, -19.0f, -14.3f, -17.6f, -22.0f, -3.9f, -15.8f, -10.8f, -14.2f, -18.2f, -19.4f, -14.5f,   // 96-107
    -31.4f, 0.0f, 0.0f, -17.3f, -13.4f, -17.0f, -15.9f, -16.2f, -7.5f, -22.3f,   // 108-117
};

int drumHandFamily(int note) {
    switch (note) {
        case DN_DOUM: case DN_TEK: case DN_KA: case DN_SLAP: case DN_DARBUKA_ROLL: case DN_DARBUKA_POP: case DN_DOHOLLA: return 0;
        case DN_RIQ: case DN_RIQ_DOUM: case DN_RIQ_TAK: case DN_RIQ_TIK: case DN_RIQ_SHAKE: return 1;
        case DN_DAF_DOUM: case DN_DAF_TAK: case DN_DAF_JINGLE: return 2;
        case DN_BENDIR_DOUM: case DN_BENDIR_TAK: return 3;
        case DN_MAZHAR_DOUM: case DN_MAZHAR_JINGLE: return 4;
        case DN_TABL_DOUM: case DN_TABL_TAK: return 5;
        case DN_KATEM_DOUM: case DN_KATEM_TAK: return 6;
        case DN_SAGAT_OPEN: case DN_SAGAT_CLOSED: return 7;
        default: return -1;
    }
}

bool drumStrokeAlternates(int note) {
    switch (note) {
        case DN_TEK: case DN_KA: case DN_DARBUKA_POP: case DN_RIQ: case DN_RIQ_TAK: case DN_RIQ_TIK: case DN_DAF_TAK:
        case DN_BENDIR_TAK: case DN_KATEM_TAK: case DN_SAGAT_OPEN: case DN_SAGAT_CLOSED: return true;
        default: return false;
    }
}

void makeDrumSpec(int note, int kit, float tune, float decayMul, float tone, float vel, DrumSpec& s) {
    s = DrumSpec();
    const float tr = semis(tune);
    const bool ac = kit == KIT_ACOUSTIC || kit == KIT_WORLD || kit == KIT_WEDDING || kit == KIT_ORIENTAL || kit == KIT_JAZZ || kit == KIT_ROCK;
    const bool boom = kit == KIT_BOOM;
    const bool punch = kit == KIT_PUNCH;
    const bool wedding = kit == KIT_WEDDING, oriental = kit == KIT_ORIENTAL, jazz = kit == KIT_JAZZ, rock = kit == KIT_ROCK;
    const float bright = 0.6f + 0.8f * tone;  // tone knob scales filter frequencies
    if (kit == KIT_LOFI) s.lofi = 0.6f;

    auto membrane = [&](float f, float dec, float pe, float pt, float m2ratio, float m2amp) {
        s.modes[0] = {f * tr, dec * decayMul, 1.f};
        s.modes[1] = {f * tr * m2ratio, dec * 0.45f * decayMul, m2amp};
        s.modes[2] = {f * tr * 2.3f, dec * 0.25f * decayMul, m2amp * 0.5f};
        s.pitchEnv = pe; s.pitchTime = pt;
    };
    auto mode = [&](int i, float f, float amp, float dec) { s.modes[i] = {f * tr, dec * decayMul, amp}; };
    auto metal = [&](float amp, float dec, float base, float hp) {
        s.metalAmp = amp; s.metalDecay = dec * decayMul; s.metalBase = base * tr; s.metalHp = hp * bright;
    };
    auto noise = [&](float amp, float dec, float f, float q, int mode) {
        s.noiseAmp = amp; s.noiseDecay = dec * decayMul; s.noiseFreq = f * bright; s.noiseQ = q; s.noiseMode = mode;
    };
    // ---- hand percussion helpers
    // hand(): a hand or stick stroke with a contact pulse at radius r, and the usual variation
    auto hand = [&](float r, float contact, float tension, float tensionTime) {
        s.position = r; s.contact = contact * (1.25f - 0.5f * tone); s.tension = tension; s.tensionTime = tensionTime;
        s.varPos = r > 0.8f ? 0.02f : 0.05f; s.varTime = 0.0012f; s.varPitch = 0.003f; s.varLevel = 0.7f; s.varForce = 0.1f;
    };
    // darbuka(): the measured darbuka modes with per-stroke amplitudes and decays (seconds)
    // The oriental kit's darbuka is the aluminium (Egyptian) one the measurements come from; the other
    // kits play a clay darbuka: a bigger, lower goblet, a drier body and a softer (thicker) skin.
    const bool clay = !oriental;
    auto darbuka = [&](float scale, const float* amp, const float* dec, float ring) {
        if (clay) { scale *= 0.9f; ring *= 0.85f; }
        for (int i = 0; i < 10; ++i)
            s.modes[i] = {kDarb[i].f * scale * tr, dec[i] * ring * decayMul, amp[i], kDarb[i].glide, kDarb[i].b};
    };
    // aluminium (Egyptian) darbuka: the shell rings (two partials, unweighted by the head position)
    auto shell = [&](float a1, float a2) {
        if (!oriental) return;
        s.modes[10] = {3420.f * tr, 0.32f * decayMul, a1, 0.f, -1};
        s.modes[11] = {5150.f * tr, 0.22f * decayMul, a2, 0.f, -1};
    };
    // frame(): a frame drum head (measured ratios), amplitudes from the strike radius r and an air-
    // radiation roll-off; higher modes decay faster
    auto frame = [&](float f0, float r, float dec, int count, float rolloff) {
        for (int i = 0; i < count && i < 8; ++i) {
            const float a = strikeGain(kFrameBessel[i], r) / (1.f + rolloff * i);
            s.modes[i] = {f0 * kFrameRatio[i] * tr, dec * decayMul / std::pow(kFrameRatio[i], 0.6f), a, 1.f, kFrameBessel[i]};
        }
        s.position = r;
    };
    // residual(): the dense upper modes and the hand's impact as ringing filtered noise (fitted to the
    // recordings' band levels, docs/PERCUSSION.md)
    auto residual = [&](float amp, float dec, float f, float q, int mode) {
        s.resAmp = amp; s.resDecay = dec * decayMul; s.resFreq = f * tr * bright; s.resQ = q; s.resMode = mode;
    };
    // amplitudes fitted to a recording (scripts/percussion/calibrate.cpp), replacing frame()'s
    auto setAmps = [&](std::initializer_list<float> a) { int i = 0; for (float v : a) s.modes[i++].amp = v; };
    auto jingles = [&](int pairs, float base, float spread, float dec, float amp, float rate, float time, float nz) {
        s.jPairs = pairs; s.jBase = base * tr; s.jSpread = spread; s.jDecay = dec * decayMul; s.jAmp = amp;
        s.jRate = rate; s.jTime = time * decayMul; s.jNoise = nz;
    };
    auto riqJingles = [&](float amp, float time) { jingles(5, 6400.f, 0.05f, 0.12f, amp, 320.f, time, 0.25f); };
    auto dafRings = [&](float amp, float time) {
        jingles(6, 3300.f, 0.12f, 0.05f, amp, 650.f, time, 0.7f); s.jRatio2 = 1.53f; s.jRatio3 = 2.4f;
    };
    auto mazharJingles = [&](float amp, float time) {
        jingles(6, 4300.f, 0.06f, 0.22f, amp, 260.f, time, 0.3f); s.jRatio2 = 1.41f; s.jRatio3 = 2.25f;
    };
    // the plates of a pair of finger cymbals (VCSL finger cymbals: 3102/3171, 6712/6895, 9293,
    // 10708, 11931/11998 Hz: the split pairs are the two plates, beating)
    auto sagat = [&]() {
        static const float f[10] = {3102, 3171, 6712, 6895, 9293, 9400, 10708, 10850, 11931, 11998};
        static const float a[10] = {0.688f, 1.25f, 1.01f, 0.702f, 0.534f, 0.382f, 0.839f, 0.534f, 1.25f, 0.968f};
        static const float d[10] = {3.2f, 3.0f, 1.8f, 1.6f, 1.1f, 1.0f, 0.9f, 0.8f, 0.7f, 0.6f};
        for (int i = 0; i < 10; ++i) s.modes[i] = {f[i] * tr, d[i] * decayMul, a[i], 0.f, -1};
        s.contact = 0.00005f; s.handPitch = 1.017f;   // the other hand's pair is tuned a little higher
        s.varPitch = 0.001f; s.varLevel = 0.8f; s.varForce = 0.12f; s.varTime = 0.0008f;
    };

    switch (note) {
        case 35: case 36:  // kick
            if (wedding) { membrane(52.f, 0.45f, 1.8f, 0.03f, 1.47f, 0.2f); s.clickAmp = 0.85f; s.drive = 0.3f;
                noise(0.25f, 0.025f, 2800, 0.8f, 2); s.gain = 1.35f; break; }
            if (jazz) { membrane(66.f, 0.5f, 0.6f, 0.02f, 1.5f, 0.3f); s.clickAmp = 0.2f; noise(0.1f, 0.02f, 1800, 0.8f, 2);
                s.gain = 0.85f; break; }
            if (rock) { membrane(54.f, 0.38f, 1.6f, 0.025f, 1.47f, 0.25f); s.clickAmp = 0.65f; s.drive = 0.35f;
                noise(0.2f, 0.02f, 3000, 0.8f, 2); s.gain = 1.2f; break; }
            if (oriental) { membrane(62.f, 0.42f, 0.5f, 0.03f, 1.53f, 0.3f); s.clickAmp = 0.25f; noise(0.12f, 0.03f, 900, 0.8f, 2);
                s.gain = 1.1f; break; }
            if (boom) { membrane(48.f, 0.9f, 2.2f, 0.035f, 1.0f, 0.f); s.clickAmp = 0.25f; s.drive = 0.35f; }
            else if (punch) { membrane(52.f, 0.35f, 4.0f, 0.02f, 1.5f, 0.1f); s.clickAmp = 0.7f; s.drive = 0.5f;
                noise(0.15f, 0.012f, 3500, 0.6f, 2); }
            else { membrane(58.f, 0.32f, 1.4f, 0.025f, 1.47f, 0.25f); s.clickAmp = 0.5f;
                noise(0.18f, 0.02f, 2500, 0.8f, 2); s.drive = 0.15f; }
            s.gain = 1.1f;
            break;
        case 37:  // side stick / rim click
            membrane(1700.f, 0.03f, 0.2f, 0.004f, 1.55f, 0.5f); noise(0.4f, 0.012f, 3500, 1.5f, 2); s.gain = 0.6f;
            break;
        case 38: case 40:  // snare
            if (jazz && note == 40) {
                // brush sweep: the wires brushed round the head, a slow swish with no stick attack
                noise(0.55f, 0.35f, 3800, 0.45f, 2); s.noiseAttack = 0.09f; s.gain = 0.5f;
                s.modes[0] = {200.f * tr, 0.05f * decayMul, 0.05f};
                break;
            }
            if (wedding) { membrane(205.f, 0.1f, 0.7f, 0.008f, 1.68f, 0.45f); noise(1.0f, 0.15f, 6500, 0.5f, 2); s.clickAmp = 0.5f; }
            else if (jazz) {   // brush tap: the wires' spray, a soft head, no stick click
                membrane(240.f, 0.07f, 0.2f, 0.01f, 1.68f, 0.2f); noise(0.85f, 0.22f, 4600, 0.35f, 2);
                s.noiseAttack = 0.004f; s.clickAmp = 0.0f; s.gain = 0.8f; }
            else if (rock) { membrane(172.f, 0.18f, 0.6f, 0.012f, 1.68f, 0.55f); noise(1.0f, 0.22f, 4200, 0.5f, 2);
                s.clickAmp = 0.45f; s.drive = 0.25f; }
            else if (ac) { membrane(185.f, 0.12f, 0.6f, 0.01f, 1.68f, 0.5f); noise(0.9f, 0.18f, 4500, 0.5f, 2);
                s.noiseAttack = 0.001f; s.clickAmp = 0.3f; }
            else if (boom) { membrane(240.f, 0.08f, 0.4f, 0.008f, 1.5f, 0.3f); noise(0.8f, 0.14f, 6000, 0.6f, 1); }
            else { membrane(200.f, 0.07f, 1.0f, 0.01f, 1.6f, 0.4f); noise(1.0f, 0.2f, 7000, 0.5f, 1); s.drive = 0.2f; }
            if (note == 40) { s.clickAmp = 0.8f; s.noiseDecay *= 0.8f; s.gain = 1.15f; }
            s.gain *= 0.85f;
            break;
        case 39:  // clap
            noise(1.0f, ac ? 0.12f : 0.2f, 1200, 1.6f, 2); s.bursts = 4; s.burstGap = 0.009f; s.gain = 0.9f;
            break;
        case 41: case 43: case 45: case 47: case 48: case 50: {  // toms low -> high
            static const float base[] = {82, 98, 110, 131, 147, 175};
            int idx = note == 41 ? 0 : note == 43 ? 1 : note == 45 ? 2 : note == 47 ? 3 : note == 48 ? 4 : 5;
            const float tk = jazz ? 1.32f : rock ? 0.9f : wedding ? 1.12f : 1.f;
            const float td = jazz ? 1.4f : rock ? 1.35f : wedding ? 0.7f : 1.f;
            if (ac) { membrane(base[idx] * tk, 0.45f * td, 0.5f, 0.03f, 1.5f, 0.3f); noise(0.15f, 0.04f, 1800, 0.7f, 2); s.clickAmp = 0.2f; }
            else { membrane(base[idx] * 0.9f, 0.5f, 1.3f, 0.06f, 1.0f, 0.f); s.clickAmp = 0.15f; }
            s.pan = -0.4f + 0.16f * idx;
            break;
        }
        case 42:  // closed hat (jazz: darker, softer; wedding: bright and sizzly)
            if (jazz) { metal(0.4f, 0.07f, 0.88f, 5800); noise(0.35f, 0.05f, 7000, 0.7f, 1); }
            else if (wedding) { metal(0.85f, 0.035f, 1.18f, 8600); noise(0.7f, 0.03f, 10000, 0.7f, 1); }
            else { metal(ac ? 0.55f : 0.8f, 0.045f, 1.f, 7500); noise(ac ? 0.5f : 0.25f, 0.035f, 9000, 0.7f, 1); }
            s.choke = 1; s.gain = 0.55f; s.pan = 0.25f;
            break;
        case 44:  // pedal hat
            metal(0.7f, 0.035f, 1.f, 7000); noise(0.45f, 0.03f, 8000, 0.7f, 1); s.choke = 1; s.gain = 0.7f; s.pan = 0.25f;
            break;
        case 46:  // open hat
            if (jazz) { metal(0.4f, 0.7f, 0.88f, 5600); noise(0.3f, 0.5f, 7000, 0.7f, 1); }
            else if (wedding) { metal(0.85f, 0.3f, 1.18f, 8400); noise(0.6f, 0.25f, 10000, 0.7f, 1); }
            else { metal(ac ? 0.55f : 0.8f, 0.42f, 1.f, 7200); noise(ac ? 0.5f : 0.3f, 0.35f, 9000, 0.7f, 1); }
            s.choke = 1; s.gain = 0.5f; s.pan = 0.25f;
            break;
        case 49: case 57:  // crash (wedding: splashy and short)
            if (wedding) { metal(0.8f, 0.7f, note == 57 ? 1.35f : 1.22f, 6500); noise(0.7f, 0.5f, 8000, 0.4f, 1); }
            else if (rock) { metal(0.75f, 2.3f, note == 57 ? 1.05f : 0.88f, 4500); noise(0.6f, 1.8f, 6500, 0.4f, 1); }
            else { metal(0.7f, 1.6f, note == 57 ? 1.12f : 0.94f, 5000); noise(0.6f, 1.3f, 7000, 0.4f, 1); }
            s.gain = 0.5f; s.pan = note == 57 ? 0.45f : -0.35f;
            break;
        case 51: case 59:  // ride
            metal(0.5f, jazz ? 3.4f : 1.8f, jazz ? 1.18f : 1.35f, 6000); noise(0.18f, 0.9f, 9000, 0.6f, 1);
            s.modes[0] = {2650.f * tr, 1.2f * decayMul, 0.12f}; s.gain = 0.45f; s.pan = 0.4f;
            break;
        case 53:  // ride bell
            s.modes[0] = {1180.f * tr, 1.1f * decayMul, 0.8f}; s.modes[1] = {2650.f * tr, 0.8f * decayMul, 0.4f};
            s.modes[2] = {1730.f * tr, 0.7f * decayMul, 0.3f}; metal(0.25f, 0.9f, 1.4f, 5000); s.gain = 0.4f; s.pan = 0.4f;
            break;
        case 54:  // tambourine
            metal(0.5f, 0.22f, 2.1f, 6500); noise(0.6f, 0.14f, 8500, 1.0f, 2); s.bursts = 2; s.burstGap = 0.018f;
            s.gain = 0.4f; s.pan = -0.3f;
            break;
        case 56:  // cowbell
            s.modes[0] = {587.f * tr, 0.3f * decayMul, 0.8f}; s.modes[1] = {845.f * tr, 0.25f * decayMul, 0.7f};
            noise(0.05f, 0.02f, 2600, 2.f, 2); s.drive = 0.4f; s.gain = 0.45f; s.pan = 0.2f;
            break;
        case 60: case 61:  // bongos
            membrane(note == 60 ? 400.f : 300.f, 0.16f, 0.25f, 0.01f, 1.6f, 0.25f); s.clickAmp = 0.25f;
            s.pan = note == 60 ? 0.35f : 0.2f; s.gain = 0.6f;
            break;
        case 62: case 63: case 64:  // congas: mute hi, open hi, low
            membrane(note == 64 ? 190.f : 270.f, note == 62 ? 0.06f : 0.35f, 0.2f, 0.012f, 1.59f, 0.2f);
            s.clickAmp = note == 62 ? 0.6f : 0.25f; noise(note == 62 ? 0.3f : 0.08f, 0.02f, 2500, 1.f, 2);
            s.pan = note == 64 ? -0.2f : -0.35f; s.gain = 0.65f;
            break;
        case 69: case 70:  // cabasa / shaker
            noise(0.9f, 0.07f, note == 69 ? 9000.f : 6000.f, 1.2f, 2); s.noiseAttack = 0.012f; s.gain = 0.35f; s.pan = 0.3f;
            break;
        case 75:  // claves
            s.modes[0] = {2500.f * tr, 0.06f * decayMul, 1.f}; s.modes[1] = {4100.f * tr, 0.03f, 0.2f}; s.gain = 0.4f; s.pan = -0.2f;
            break;
        case 67: case 68:  // agogo hi / lo
            s.modes[0] = {(note == 67 ? 920.f : 690.f) * tr, 0.35f * decayMul, 1.f};
            s.modes[1] = {(note == 67 ? 2480.f : 1860.f) * tr, 0.2f * decayMul, 0.4f}; s.gain = 0.35f; s.pan = 0.3f;
            break;
        case 80: case 81:  // triangle mute / open
            s.modes[0] = {4200.f * tr, (note == 81 ? 1.6f : 0.12f) * decayMul, 0.6f};
            s.modes[1] = {6650.f * tr, (note == 81 ? 1.2f : 0.1f) * decayMul, 0.4f};
            s.modes[2] = {9100.f * tr, (note == 81 ? 0.8f : 0.08f) * decayMul, 0.25f}; s.gain = 0.3f; s.pan = 0.45f;
            break;
        case 91:  // tabla dayan "na": near-harmonic ringing modes
            s.modes[0] = {520.f * tr, 0.5f * decayMul, 0.8f}; s.modes[1] = {1040.f * tr, 0.35f * decayMul, 0.45f};
            s.modes[2] = {1565.f * tr, 0.25f * decayMul, 0.3f}; s.clickAmp = 0.3f; s.gain = 0.55f; s.pan = 0.2f;
            break;
        case 92:  // tabla bayan "ge": low with a falling pitch glide
            membrane(95.f, 0.6f, 0.45f, 0.18f, 1.5f, 0.2f); s.gain = 0.9f; s.pan = -0.2f;
            break;
        case 93:  // cajon bass
            membrane(85.f, 0.22f, 0.5f, 0.015f, 1.9f, 0.3f); noise(0.25f, 0.04f, 600, 0.9f, 2); s.gain = 1.0f;
            break;
        case 94:  // cajon slap with snare wires
            membrane(310.f, 0.07f, 0.3f, 0.006f, 1.6f, 0.3f); noise(0.8f, 0.12f, 4200, 0.6f, 2); s.gain = 0.65f;
            break;
        case 95:  // udu: hollow pot with rising pitch
            membrane(140.f, 0.45f, -0.35f, 0.12f, 2.0f, 0.15f); s.gain = 0.8f;
            break;
        case 109:  // poyk: klezmer bass drum, loose head beaten with a padded stick
            membrane(58.f, 0.7f, 0.3f, 0.04f, 1.47f, 0.3f); noise(0.25f, 0.05f, 320, 0.8f, 0); s.clickAmp = 0.3f;
            s.gain = 1.15f;
            break;
        case 110:  // poyk cymbal: the plate mounted on the bass drum, struck with a rod
            metal(0.6f, 0.45f, 1.05f, 4500); mode(0, 380.f, 0.15f, 0.2f); noise(0.3f, 0.2f, 7000, 0.6f, 1);
            s.gain = 0.45f; s.pan = 0.25f;
            break;
        // ---- Arabic and Middle Eastern hand percussion: modal models (docs/PERCUSSION.md)
        case DN_DOUM: {  // darbuka doum: centre stroke, the air-coupled (0,1) mode rings at 144 Hz
            static const float a[10] = {2.2f, 0.f, 1.99f, 0.108f, 0.0868f, 0.00891f, 0.00133f, 0.00159f, 0.00958f, 0.00161f};
            static const float d[10] = {1.05f, 0.35f, 0.3f, 0.22f, 0.22f, 0.18f, 0.15f, 0.13f, 0.11f, 0.09f};
            darbuka(1.f, a, d, oriental ? 1.f : 0.72f); shell(0.0111f, 0.0148f);
            hand(0.3f, 0.0032f, 0.018f, 0.12f);
            noise(0.35f, 0.03f, 1800, 0.7f, 2); residual(4.619f, 0.12f, 800, 1.2f, 0); s.gain = 1.3f;
            break;
        }
        case DN_TEK: case DN_DARBUKA_ROLL: {  // tek: ring finger at the rim, the head's upper modes; roll: fingers of both hands
            static const float a[10] = {0.0459f, 0.273f, 0.627f, 0.969f, 0.485f, 1.93f, 1.5f, 1.1f, 1.8f, 1.55f};
            static const float d[10] = {0.4f, 0.26f, 0.28f, 0.26f, 0.26f, 0.21f, 0.19f, 0.17f, 0.14f, 0.11f};
            darbuka(1.f, a, d, oriental ? 1.f : 0.75f); shell(0.739f, 0.0994f);
            hand(0.9f, 0.0005f, 0.004f, 0.05f); s.handPos = -0.02f; s.handContact = 1.35f;
            noise(0.55f, 0.012f, 4800, 0.8f, 2); residual(2.413f, 0.25f, 2200, 1.2f, 0); s.gain = 1.0f; s.pan = 0.08f;
            if (note == DN_DARBUKA_ROLL) {
                s.roll = true; s.rollRate = 24.f; s.rollMin = 4; s.contact *= 1.25f; s.gain = 0.85f; s.pan = 0.f;
            }
            break;
        }
        case DN_KA: {  // ka: the left hand's fingers at the rim, duller, fewer high modes, shorter
            static const float a[10] = {0.0985f, 0.123f, 0.374f, 0.696f, 0.418f, 0.306f, 0.0843f, 0.0613f, 0.123f, 2.92f};
            static const float d[10] = {0.4f, 0.26f, 0.29f, 0.27f, 0.27f, 0.22f, 0.2f, 0.17f, 0.14f, 0.12f};
            darbuka(1.f, a, d, oriental ? 1.f : 0.75f); shell(0.334f, 0.0885f);
            hand(0.86f, 0.0008f, 0.003f, 0.05f); s.naturalHand = HAND_LEFT;
            noise(0.5f, 0.01f, 5200, 0.8f, 2); residual(3.363f, 0.12f, 2200, 0.5f, 0); s.gain = 0.9f; s.pan = -0.08f;
            break;
        }
        case DN_SLAP: {  // slap: the open hand slaps and stays, muting the head; a loud crack
            static const float a[10] = {1.42f, 0.279f, 3.46f, 0.37f, 0.37f, 0.371f, 38.9f, 16.3f, 9.45f, 1.19f};
            static const float d[10] = {0.5f, 0.3f, 0.25f, 0.2f, 0.2f, 0.15f, 0.15f, 0.12f, 0.1f, 0.08f};
            darbuka(1.f, a, d, 1.f); shell(0.0814f, 0.0217f);
            hand(0.55f, 0.0015f, 0.01f, 0.05f); s.dampAt = 0.05f; s.dampMul = 0.6f;
            noise(1.1f, 0.035f, 3400, 0.6f, 2); residual(12.57f, 0.25f, 800, 1.2f, 2); s.gain = 0.95f;
            break;
        }
        case DN_DARBUKA_POP: {  // pop / snap: cupped closed slap, the head choked at once, air popping out
            static const float a[10] = {2.76f, 2.19f, 4.67f, 0.00728f, 0.00582f, 0.00149f, 0.183f, 0.122f, 0.015f, 0.f};
            static const float d[10] = {0.4f, 0.3f, 0.2f, 0.15f, 0.15f, 0.12f, 0.1f, 0.1f, 0.08f, 0.06f};
            darbuka(1.f, a, d, 1.f);
            hand(0.5f, 0.0012f, 0.008f, 0.04f); s.dampAt = 0.03f; s.dampMul = 0.5f;
            noise(1.2f, 0.04f, 2600, 0.9f, 2); residual(22.43f, 0.25f, 2200, 1.2f, 0); s.gain = 0.85f; s.pan = 0.05f;
            break;
        }
        case DN_DOHOLLA: {  // doholla: the bass darbuka, a bigger head and cavity, looser
            static const float a[10] = {1.f, 0.14f, 0.07f, 0.05f, 0.04f, 0.06f, 0.025f, 0.03f, 0.02f, 0.015f};
            static const float d[10] = {1.3f, 0.45f, 0.35f, 0.26f, 0.26f, 0.2f, 0.17f, 0.15f, 0.12f, 0.1f};
            darbuka(0.64f, a, d, 1.f);
            hand(0.3f, 0.0042f, 0.03f, 0.15f);
            noise(0.16f, 0.035f, 900, 0.7f, 2); residual(76.4f, 0.035f, 600, 0.5f, 0); s.gain = 1.35f;
            break;
        }
        case 89: case 90:  // frame drum (tof) low / high
            if (note == 89) { frame(72.f, 0.35f, 0.75f, 8, 0.35f); hand(0.35f, 0.003f, 0.04f, 0.15f); noise(0.12f, 0.04f, 1200, 0.7f, 2); residual(3.99f, 0.25f, 1500, 0.5f, 0); s.gain = 1.0f; }
            else { frame(150.f, 0.8f, 0.3f, 8, 0.2f); hand(0.8f, 0.0012f, 0.01f, 0.06f); noise(0.25f, 0.015f, 3200, 0.8f, 2); residual(5.94f, 0.25f, 800, 1.2f, 0); s.gain = 0.85f; }
            break;
        // riq: small fish-skin frame drum, five pairs of brass jingles
        case DN_RIQ_DOUM:
            frame(288.f, 0.35f, 0.3f, 7, 0.3f); hand(0.35f, 0.0025f, 0.01f, 0.06f);
            setAmps({2.33f, 2.15f, 0.1f, 1.61f, 0.657f, 0.0315f, 0.00941f});
            riqJingles(0.122f, 0.05f); noise(0.12f, 0.02f, 1200, 0.7f, 2); residual(1.5f, 0.25f, 1500, 1.2f, 0); s.gain = 1.0f; s.pan = -0.05f;
            break;
        case DN_RIQ_TAK:
            frame(288.f, 0.9f, 0.12f, 8, 0.15f); hand(0.9f, 0.0008f, 0.003f, 0.04f);
            setAmps({2.f, 1.94f, 0.0286f, 0.121f, 0.0709f, 0.0232f, 0.0211f, 0.348f});
            riqJingles(0.315f, 0.07f); noise(0.3f, 0.01f, 4000, 0.8f, 2); residual(5.416f, 0.25f, 800, 1.2f, 2); s.gain = 0.8f; s.pan = 0.05f;
            break;
        case DN_RIQ_TIK:  // the holding hand's ring finger flicks the rim: light, dry, a few jingles
            frame(288.f, 0.95f, 0.06f, 8, 0.1f); hand(0.95f, 0.0005f, 0.f, 0.04f); s.naturalHand = HAND_LEFT;
            riqJingles(0.042f, 0.03f); noise(0.6f, 0.005f, 7000, 0.8f, 2); residual(5.f, 0.06f, 1500, 0.5f, 0); s.gain = 0.55f; s.pan = -0.08f;
            break;
        case DN_RIQ:  // riq jingles: a flick of the frame, the zils alone
            riqJingles(1.f, 0.08f); s.jRate = 400.f; s.varLevel = 0.8f; s.varForce = 0.12f; s.varTime = 0.0012f;
            noise(0.05f, 0.01f, 8000, 0.7f, 1); s.gain = 0.6f; s.pan = -0.15f;
            break;
        case DN_RIQ_SHAKE:  // riq shake: the jingles rattle for as long as the note is held
            riqJingles(0.8f, 0.045f); s.shake = true; s.rollRate = 11.f; s.rollMin = 3; s.varLevel = 0.6f; s.varTime = 0.001f;
            s.gain = 0.5f; s.pan = -0.15f;
            break;
        // daf: large frame drum with iron rings inside the frame
        case DN_DAF_DOUM:
            frame(66.f, 0.3f, 0.9f, 8, 0.35f); hand(0.3f, 0.004f, 0.06f, 0.2f);
            dafRings(0.3f, 0.12f); noise(0.12f, 0.04f, 600, 0.8f, 0); residual(4.93f, 0.25f, 1500, 0.5f, 0); s.gain = 1.2f;
            break;
        case DN_DAF_TAK:
            frame(66.f, 0.9f, 0.2f, 8, 0.15f); hand(0.9f, 0.001f, 0.01f, 0.06f);
            dafRings(0.7f, 0.12f); noise(0.4f, 0.02f, 3000, 0.9f, 2); residual(10.5f, 0.25f, 800, 1.2f, 0); s.gain = 0.85f; s.pan = 0.1f;
            break;
        case DN_DAF_JINGLE:  // the rings shaken
            dafRings(0.9f, 0.1f); s.shake = true; s.rollRate = 12.f; s.rollMin = 2; s.varLevel = 0.6f; s.varTime = 0.001f;   // grooves use it as a 16th-note 'ka'
            noise(0.1f, 0.1f, 8000, 0.7f, 1); s.noiseAttack = 0.01f; s.gain = 0.55f; s.pan = 0.15f;
            break;
        // bendir: frame drum with snare strings under the head
        case DN_BENDIR_DOUM:
            frame(92.f, 0.3f, 1.5f, 8, 0.35f); hand(0.3f, 0.0035f, 0.04f, 0.15f);
            setAmps({0.446f, 0.056f, 0.0266f, 0.0331f, 0.0123f, 0.0313f, 0.007f, 0.00779f});
            s.buzzAmp = 0.21f; s.buzzFreq = 2600.f; s.buzzThresh = 0.12f; noise(0.1f, 0.03f, 900, 0.7f, 2); residual(0.001f, 0.25f, 6500, 1.2f, 0); s.gain = 1.15f;
            break;
        case DN_BENDIR_TAK:
            frame(92.f, 0.9f, 0.2f, 8, 0.15f); hand(0.9f, 0.001f, 0.01f, 0.06f);
            s.buzzAmp = 0.8f; s.buzzFreq = 3300.f; s.buzzThresh = 0.05f; noise(0.3f, 0.015f, 3500, 0.9f, 2); residual(10.5f, 0.25f, 800, 1.2f, 0); s.gain = 0.85f; s.pan = 0.1f;
            break;
        // mazhar: a big heavy riq, large jingles
        case DN_MAZHAR_DOUM:
            frame(108.f, 0.3f, 0.55f, 8, 0.35f); hand(0.3f, 0.0035f, 0.04f, 0.15f);
            setAmps({0.436f, 0.664f, 0.715f, 0.368f, 0.136f, 2.f, 0.448f, 0.498f});
            mazharJingles(0.192f, 0.1f); residual(0.002f, 0.25f, 6500, 1.2f, 0); s.gain = 1.15f;
            break;
        case DN_MAZHAR_JINGLE:
            mazharJingles(1.5f, 0.14f); s.varLevel = 0.8f; s.varForce = 0.12f; s.varTime = 0.0012f;
            noise(0.15f, 0.08f, 6500, 0.7f, 1); residual(7.512f, 0.25f, 400, 1.2f, 0); s.gain = 0.6f; s.pan = -0.15f;
            break;
        // katem: a deep frame drum without jingles, a low long doum
        case DN_KATEM_DOUM:
            frame(58.f, 0.3f, 1.3f, 8, 0.4f); hand(0.3f, 0.005f, 0.05f, 0.2f);
            noise(0.1f, 0.04f, 500, 0.8f, 0); residual(4.93f, 0.25f, 1500, 0.5f, 0); s.gain = 1.3f;
            break;
        case DN_KATEM_TAK:
            frame(58.f, 0.88f, 0.3f, 8, 0.15f); hand(0.88f, 0.0012f, 0.012f, 0.08f);
            noise(0.3f, 0.02f, 2500, 0.9f, 2); residual(10.5f, 0.25f, 800, 1.2f, 0); s.gain = 0.9f; s.pan = 0.1f;
            break;
        // sagat: a pair of finger cymbals on each hand
        case DN_SAGAT_OPEN:
            sagat(); noise(0.3f, 0.012f, 7000, 0.7f, 1); s.gain = 0.42f; s.pan = 0.3f;
            break;
        case DN_SAGAT_CLOSED:  // plates pressed together after the clash: a short clack
            sagat(); s.dampAt = 0.004f; s.dampMul = 0.02f; noise(0.6f, 0.02f, 4500, 0.8f, 2); s.gain = 0.5f; s.pan = 0.3f;
            break;
        // tabl baladi: big double-headed drum, padded beater (doum) and a thin stick (tak)
        case DN_TABL_DOUM: {
            static const float f[8] = {55.f, 79.f, 94.f, 129.f, 152.f, 171.f, 210.f, 240.f};
            static const int8_t b[8] = {0, 0, 1, 2, 3, 4, 5, 6};
            for (int i = 0; i < 8; ++i)
                s.modes[i] = {f[i] * tr, 0.8f * decayMul / std::pow(f[i] / 55.f, 0.6f), strikeGain(b[i], 0.25f) / (1.f + 0.4f * i),
                              i == 1 ? 0.5f : 1.f, b[i]};
            hand(0.25f, 0.006f, 0.08f, 0.12f); s.position = 0.25f; s.varTime = 0.0008f;
            noise(0.45f, 0.03f, 300, 0.8f, 0); s.drive = 0.15f; residual(12.f, 0.25f, 800, 0.5f, 0); s.gain = 1.35f;
            break;
        }
        case DN_TABL_TAK:
            frame(62.f, 0.85f, 0.25f, 8, 0.15f); hand(0.85f, 0.0003f, 0.01f, 0.05f); s.naturalHand = HAND_LEFT;
            s.modes[8] = {2300.f * tr, 0.03f * decayMul, 0.25f, 0.f, -1};   // the stick's own ring
            noise(0.7f, 0.025f, 3500, 0.9f, 2); residual(17.6f, 0.25f, 800, 1.2f, 0); s.gain = 0.85f; s.pan = 0.15f;
            break;
        default: {  // anything else: a tuned membrane following the note, so every pad makes sound
            float f = midiToHz((float)note) * 0.5f;
            membrane(f, 0.25f, 0.3f, 0.01f, 1.59f, 0.3f); s.clickAmp = 0.2f; s.gain = 0.6f;
            break;
        }
    }
    if (kit == KIT_LOFI) { s.noiseFreq *= 0.6f; s.metalHp *= 0.7f; }
    // Harder hits are brighter, as on a real drum head: shorter contact, brighter contact noise.
    s.noiseFreq *= 0.75f + 0.35f * vel;
    s.pitchEnv *= 0.7f + 0.5f * vel;
    if (clay && (note == DN_DOUM || note == DN_TEK || note == DN_KA || note == DN_SLAP || note == DN_DARBUKA_POP || note == DN_DARBUKA_ROLL))
        s.contact *= 1.4f;
    if (s.contact > 0.f) s.contact *= 1.3f - 0.45f * vel;
    // Level trims (dB), measured: each synthesised hand-percussion stroke is as loud as the recorded
    // stroke of its family in the percussion pack (RMS of the first 300 ms at velocity 0.9), so kits
    // that mix recorded and synthesised strokes do not jump (docs/PERCUSSION.md, engine test
    // percussion_levels_match_the_recordings).
    if (note >= DN_DOUM && note <= DN_RIQ_SHAKE) s.gain *= dbToGain(kLevelTrim[note - DN_DOUM]);
}

// ---------------------------------------------------------------- voice

static inline void rotation(float f, float r, float& c, float& s) {
    const float w = kTwoPi * std::min(f, 0.45f * kSampleRate) / kSampleRate;
    c = r * std::cos(w); s = r * std::sin(w);
}
// One sample of a bank of decaying rotations (x, y) <- r R(w) (x, y) + (e w_m, 0); returns the sum of
// the y outputs. Independent lanes, so the compiler vectorises it.
static inline float modeBank(float* __restrict X, float* __restrict Y, const float* __restrict C, const float* __restrict S,
                             const float* __restrict W, float e, int n) {
    float sum = 0.f;
    for (int m = 0; m < n; ++m) {
        const float a = X[m], b = Y[m];
        const float y = S[m] * a + C[m] * b;
        X[m] = C[m] * a - S[m] * b + e * W[m];
        Y[m] = y;
        sum += y;
    }
    return sum;
}
// the same from the sine table (error ~3e-7, far below any mode's damping), for glide updates
static inline void rotationFast(float f, float r, float& c, float& s) {
    const float ph = std::min(f, 0.45f * kSampleRate) / kSampleRate;
    s = r * sin01(ph); c = r * sin01(ph + 0.25f);
}
static inline float radiusFor(float t60) { return std::exp(-6.9f / (std::max(t60, 0.002f) * kSampleRate)); }

void DrumVoice::trigger(const DrumSpec& sp, float velocity, uint32_t seed, int hnd) {
    spec = sp;
    vel = velocity;
    t = 0.f;
    rng = Rng(seed);
    // ---- this hit's variation (deterministic for a seed): force, pitch, level, position, timing
    force = clampf(velocity * (1.f + spec.varForce * rng.bi()), 0.05f, 1.2f);
    const float pitchVar = 1.f + spec.varPitch * rng.bi();
    level = dbToGain(spec.varLevel * rng.bi());
    delay = (int)(spec.varTime * rng.uni() * kSampleRate);
    hand = hnd == HAND_NATURAL ? spec.naturalHand : hnd;
    const int other = 1 - spec.naturalHand;
    // per hand (0 right, 1 left): the natural hand plays the stroke as specified, the other one differs
    float posH[2];
    const float pos = spec.position >= 0.f ? clampf(spec.position + spec.varPos * rng.bi(), 0.f, 1.f) : -1.f;
    for (int h = 0; h < 2; ++h) {
        const bool o = h == other;
        // the other hand: weaker, fleshier (longer contact), a little further in
        const float sign = o ? (h == HAND_LEFT ? 1.f : -1.f) : 0.f;
        levelH[h] = std::pow(spec.handLevel, sign);
        contactH[h] = spec.contact * std::pow(spec.handContact, sign);
        noiseFH[h] = spec.noiseFreq * std::pow(spec.handNoise, sign) * (1.f + 0.5f * (force - velocity));
        posH[h] = pos >= 0.f ? clampf(pos + spec.handPos * sign, 0.f, 1.f) : -1.f;
        resFH[h] = spec.resFreq * std::pow(spec.handNoise, sign) * (1.f + 0.4f * (force - velocity));
    }
    const float handPitch = hand == spec.naturalHand ? 1.f : spec.handPitch;
    const float jitter = spec.position >= 0.f ? 0.12f : 0.04f;   // fingers never land the same way twice
    nModes = 0;
    glides = spec.pitchEnv != 0.f || spec.tension != 0.f;
    for (int i = 0; i < kDrumModes; ++i) {
        const auto& m = spec.modes[i];
        mx[i] = my[i] = 0.f;
        if (m.amp <= 0.f || m.freq <= 0.f || m.freq * (1.f + std::max(0.f, spec.pitchEnv)) > 0.45f * kSampleRate) {
            wR[i] = wL[i] = 0.f; mf[i] = 0.f; mc[i] = ms[i] = 0.f; mr[i] = mrDamp[i] = 0.f;
            continue;
        }
        nModes = i + 1;
        mf[i] = m.freq * pitchVar * handPitch;
        mr[i] = radiusFor(m.decay);
        mrDamp[i] = radiusFor(m.decay * spec.dampMul);
        for (int h = 0; h < 2; ++h) {
            float w = m.amp * (1.f + jitter * rng.bi());
            if (posH[h] >= 0.f && spec.position >= 0.f && m.bessel >= 0)
                w *= clampf(strikeGain(m.bessel, posH[h]) / strikeGain(m.bessel, spec.position), 0.25f, 4.f);
            (h == 0 ? wR : wL)[i] = w;
        }
        rotation(mf[i], mr[i], mc[i], ms[i]);
    }
    coefCount = 0; damped = false;
    tensionNow = 0.f;
    tensionCoef = std::exp(-1.f / (std::max(spec.tensionTime, 0.005f) * kSampleRate));
    pulseLen = 0; pulsePos = 0; pulseAmp = 0.f; pulseW = wR;
    noiseEnv = 0.f; noiseAge = 1.f; noiseLevel = 1.f;
    noiseCoef = std::exp(-6.9f / (std::max(spec.noiseDecay, 0.002f) * kSampleRate));
    for (int i = 0; i < 6; ++i) metalPh[i] = rng.uni();
    metalEnv = spec.metalAmp;
    metalCoef = std::exp(-6.9f / (std::max(spec.metalDecay, 0.002f) * kSampleRate));
    spec.metalBase *= pitchVar;
    clickEnv = 0.f; clickAge = 0.f;
    resEnv = resTarget = 0.f; resCoef = std::exp(-6.9f / (std::max(spec.resDecay, 0.002f) * kSampleRate));
    resF.reset(); resF.set(resFH[hand], 1.f - 0.5f / std::max(spec.resQ, 0.55f));
    noiseFilter.reset(); metalBp.reset(); metalHp.reset(); toneLp.reset();
    noiseFilter.set(noiseFH[hand], spec.noiseQ > 1.f ? 1.f - 0.5f / spec.noiseQ : 0.2f);
    metalBp.set(std::min(10000.f, spec.metalHp * 1.35f), 0.35f);
    metalHp.set(spec.metalHp, 0.1f);
    toneLp.set(spec.lofi > 0 ? 6500.f : 18000.f, 0.1f);
    burstLeft = spec.bursts - 1;
    burstTimer = spec.burstGap;
    burstIdx = 0;
    metalLeft = spec.metalBursts - 1;
    metalTimer = spec.metalGap * (0.7f + 0.6f * rng.uni());
    metalLevel = 1.f;
    buzzF.reset(); buzzF.set(spec.buzzFreq, 0.3f);
    modeNorm0 = 1e-6f;
    // jingle pairs: each pair's three modes, tuned per instrument (a fixed seed from the base pitch),
    // so the same riq always has the same zils; only the collisions change from hit to hit
    nJ = 0;
    jEnergy = 0.f;
    if (spec.jPairs > 0) {
        Rng jr2((uint32_t)(spec.jBase * 16.f) + 77u);
        const int pairs = std::min(spec.jPairs, kJingleModes / 3);
        for (int p = 0; p < pairs; ++p) {
            const float f0 = spec.jBase * (1.f + spec.jSpread * jr2.bi());
            const float fr[3] = {f0, f0 * spec.jRatio2 * (1.f + 0.02f * jr2.bi()), f0 * spec.jRatio3 * (1.f + 0.02f * jr2.bi())};
            const float dm[3] = {1.f, 0.8f, 0.6f};
            for (int k = 0; k < 3; ++k) {
                const int j = p * 3 + k;
                jx[j] = jy[j] = 0.f;
                jr[j] = radiusFor(spec.jDecay * dm[k]);
                rotation(fr[k] * pitchVar, jr[j], jc[j], js[j]);
            }
            jNext[p] = 0.f;
        }
        nJ = pairs * 3;
        jEnergyCoef = std::exp(-1.f / (std::max(spec.jTime, 0.005f) * kSampleRate));
        jClick = 0.f; jNoiseF.reset(); jNoiseF.set(std::min(16000.f, spec.jBase * 1.4f), 0.2f);
    }
    rolling = spec.roll || spec.shake;
    held = rolling;
    rollIdx = 0; rollT = 0.f;
    rollNext = 1.f / std::max(spec.rollRate, 1.f);
    holdCount = 0;
    fade = 1.f; choking = false;
    active = true;
    strike(1.f, hand);
}

void DrumVoice::throwJingles(float amount) {
    if (nJ == 0) return;
    jEnergy = std::min(1.5f, std::max(jEnergy, amount) + 0.15f * amount);
    // the frame moves at once: every pair's first collision follows within a few milliseconds
    for (int p = 0; p < nJ / 3; ++p) jNext[p] = std::min(jNext[p], 0.0005f + 0.004f * rng.uni());
}

// One stroke: amp relative to the note's velocity (rolls shape it), played by hand hnd.
void DrumVoice::strike(float amp, int hnd) {
    const float f = force * amp;
    if (!spec.shake) {
        const float c = contactH[hnd] * (1.15f - 0.3f * std::min(f, 1.f));   // harder: shorter contact, brighter
        pulseLen = std::max(1, (int)(c * kSampleRate));
        pulsePos = 0;
        pulseInc = 1.f / (float)pulseLen;
        // half-sine force normalised to unit area: a mode much slower than the contact gets amplitude w
        pulseNorm = pulseLen == 1 ? 1.f : kPi / (2.f * (float)pulseLen);
        pulseAmp = amp * levelH[hnd];
        pulseW = hnd == HAND_LEFT ? wL : wR;
        modeNorm0 = std::max(modeNorm0 * 0.5f, std::fabs(pulseW[0]) * pulseAmp);
        tensionNow += spec.tension * f * f;
        if (spec.noiseAmp > 0.f) {
            noiseLevel = amp * levelH[hnd];
            noiseAge = 0.f;
            if (rollIdx > 0) noiseFilter.set(noiseFH[hnd], spec.noiseQ > 1.f ? 1.f - 0.5f / spec.noiseQ : 0.2f);
        }
        if (spec.resAmp > 0.f && rollIdx > 0) resF.set(resFH[hnd], 1.f - 0.5f / std::max(spec.resQ, 0.55f));
        clickEnv = spec.clickAmp * amp; clickAge = 0.f;
        resTarget = std::max(resTarget, amp * levelH[hnd]);
    }
    if (nJ > 0) throwJingles(spec.jAmp * amp * levelH[hnd] * (0.85f + 0.3f * rng.uni()));
}

bool DrumVoice::render(float* L, float* R, int n) {
    if (!active) return false;
    static const float jZero[kJingleModes] = {0};
    static const float metalRatios[6] = {205.3f, 304.4f, 369.6f, 522.7f, 540.0f, 800.0f};
    const float dt = 1.f / kSampleRate;
    const float panL = std::sqrt(0.5f * (1.f - spec.pan));
    const float panR = std::sqrt(0.5f * (1.f + spec.pan));
    const float g = spec.gain * (0.25f + 0.75f * vel * vel) * 0.8f * level;
    const float attackTime = std::max(spec.noiseAttack, std::max(contactH[0], 0.0002f));
    const int holdLen = spec.lofi > 0 ? 3 : 1;
    const float noiseRes = spec.noiseQ > 1.f ? 1.f - 0.5f / spec.noiseQ : 0.2f;
    (void)noiseRes;
    int i = 0;
    if (delay > 0) { i = std::min(delay, n); delay -= i; }   // micro-timing: this hit lands a little late
    // modes that have died away (and will not be struck again in this block) are dropped from the top:
    // the high modes decay first. A roll or a stroke in progress keeps them all.
    int live = nModes;
    if (!rolling && pulsePos >= pulseLen) {
        while (live > 0 && std::fabs(mx[live - 1]) + std::fabs(my[live - 1]) < 1e-7f) { mx[live - 1] = my[live - 1] = 0.f; --live; }
    }
    float energy = 0.f;
    for (; i < n; ++i) {
        // ---- scheduled strokes (rolls alternate hands; shakes re-throw the jingles)
        if (rolling) {
            rollT += dt;
            rollNext -= dt;
            if (rollNext <= 0.f) {
                if ((held || rollIdx + 1 < spec.rollMin) && rollT < spec.rollMax) {
                    ++rollIdx;
                    const int h = (rollIdx & 1) ? 1 - spec.naturalHand : spec.naturalHand;
                    // a roll swells into the next beat; the hands are never quite even
                    const float shape = 0.72f + 0.28f * std::min(1.f, rollT / 0.35f);
                    const float a = shape * (spec.shake && (rollIdx & 1) ? 0.7f : 1.f) * (0.92f + 0.16f * rng.uni());
                    strike(a, h);
                    rollNext = (1.f / std::max(spec.rollRate, 1.f)) * (1.f + 0.1f * rng.bi()) * (h == HAND_LEFT ? 1.04f : 0.96f);
                } else {
                    rolling = false;
                }
            }
        }
        // ---- the head: modal resonators driven by the contact force
        float exc = 0.f;
        if (pulsePos < pulseLen) {
            exc = pulseLen == 1 ? pulseAmp : pulseAmp * pulseNorm * sin01(0.5f * ((float)pulsePos + 0.5f) * pulseInc);
            ++pulsePos;
        }
        if (glides && (coefCount++ & 15) == 0) {
            const float pe = spec.pitchEnv * std::exp(-t / spec.pitchTime) + tensionNow;
            for (int m = 0; m < live; ++m)
                if (mf[m] > 0.f) rotationFast(mf[m] * (1.f + spec.modes[m].glide * pe), damped ? mrDamp[m] : mr[m], mc[m], ms[m]);
        }
        tensionNow *= tensionCoef;
        if (!damped && spec.dampAt > 0.f && t >= spec.dampAt) {
            damped = true;
            for (int m = 0; m < nModes; ++m) if (mf[m] > 0.f) rotation(mf[m], mrDamp[m], mc[m], ms[m]);
            if (glides) coefCount = 0;
        }
        float x = modeBank(mx, my, mc, ms, pulseW, exc, live);
        const float y0 = my[0];
        // ---- contact noise: rises over the contact, then decays (skin, fingers, the stick's crack)
        if (spec.noiseAmp > 0.f) {
            if (noiseAge < attackTime) noiseEnv = std::min(noiseLevel, noiseEnv + noiseLevel * dt / attackTime);
            else noiseEnv *= noiseCoef;
            noiseAge += dt;
            x += noiseFilter.process(rng.bi(), spec.noiseMode) * noiseEnv * spec.noiseAmp;
        }
        if (resTarget > 1e-5f) {   // rises over ~1 ms (never a step), then rings down with the head
            resTarget *= resCoef;
            resEnv += (resTarget - resEnv) * (resTarget > resEnv ? 0.02f : 1.f);
            x += resF.process(rng.bi(), spec.resMode) * resEnv * spec.resAmp;
        }
        if (burstLeft > 0) {   // hand claps: the noise re-strikes
            burstTimer -= dt;
            if (burstTimer <= 0.f) {
                ++burstIdx;
                noiseEnv = 1.f;
                burstTimer = spec.burstGap;
                --burstLeft;
            }
        }
        // ---- snares against the head: they buzz while the head swings into them hard enough
        if (spec.buzzAmp > 0.f) {
            const float drive = std::max(0.f, y0 / modeNorm0 - spec.buzzThresh);
            x += buzzF.process(rng.bi(), 2) * spec.buzzAmp * std::min(1.f, drive * 2.f);
        }
        // ---- kit metal (hats, cymbals)
        if (metalLeft > 0) {
            metalTimer -= dt;
            if (metalTimer <= 0.f) {
                metalLevel *= 0.72f;
                metalEnv = std::max(metalEnv, spec.metalAmp * metalLevel);
                metalTimer = spec.metalGap * (0.6f + 0.8f * rng.uni());
                --metalLeft;
            }
        }
        if (metalEnv > 1e-5f) {
            float m = 0.f;
            for (int k = 0; k < 6; ++k) {
                metalPh[k] += metalRatios[k] * spec.metalBase * dt * 1.7f;
                if (metalPh[k] >= 1.f) metalPh[k] -= 1.f;
                m += metalPh[k] < 0.5f ? 1.f : -1.f;
            }
            m = metalHp.process(metalBp.process(m * 0.2f, 2), 1);
            x += m * metalEnv;
            metalEnv *= metalCoef;
        }
        // ---- jingles: random collisions while the frame's energy lasts, each one rings its pair
        if (nJ > 0) {
            if (jEnergy > 0.002f) {
                for (int p = 0; p < nJ / 3; ++p) {
                    jNext[p] -= dt;
                    if (jNext[p] <= 0.f) {
                        const float u = rng.uni();
                        const float a = jEnergy * (0.25f + 0.75f * u * u) * (rng.next() & 1 ? 1.f : -1.f);
                        jx[p * 3] += a; jx[p * 3 + 1] += 0.6f * a; jx[p * 3 + 2] += 0.35f * a;
                        jClick = std::max(jClick, std::fabs(a));
                        const float rate = spec.jRate * std::min(1.f, 0.25f + jEnergy * 2.f);
                        jNext[p] = -std::log(std::max(rng.uni(), 1e-4f)) / rate + 0.0007f;
                    }
                }
                jEnergy *= jEnergyCoef;
            }
            float j = modeBank(jx, jy, jc, js, jZero, 0.f, nJ);
            if (jClick > 1e-5f) { j += jNoiseF.process(rng.bi(), 1) * jClick * spec.jNoise; jClick *= 0.97f; }
            x += j * 0.5f;
        }
        if (clickEnv > 1e-4f) {
            x += clickEnv * (rng.bi() * 0.5f + (clickAge < 0.0004f ? 1.f : -0.3f));
            clickEnv *= 0.985f;
            clickAge += dt;
        }
        if (spec.drive > 0.f) x = fastTanh(x * (1.f + 3.f * spec.drive)) / (1.f + spec.drive);
        if (spec.lofi > 0.f) {
            if (holdCount++ % holdLen == 0) holdSample = std::round(x * 24.f) / 24.f;
            x = toneLp.process(holdSample, 0);
        }
        if (choking) { fade *= 0.995f; }
        x *= g * fade;
        L[i] += x * panL;
        R[i] += x * panR;
        energy += std::fabs(x);
        t += dt;
    }
    if (t > 0.05f && energy < 1e-5f * n && burstLeft <= 0 && metalLeft <= 0 && !rolling && jEnergy < 0.002f) active = false;
    if (choking && fade < 1e-3f) active = false;
    return active;
}

}  // namespace nigun
