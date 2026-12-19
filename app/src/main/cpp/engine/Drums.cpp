#include "Drums.h"

namespace nigun {

static inline float semis(float s) { return std::exp2(s / 12.f); }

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
    auto jingles = [&](float amp, float dec, float base, int hits, float gap) {
        s.metalAmp = amp; s.metalDecay = dec * decayMul; s.metalBase = base * tr; s.metalHp = 6000.f * bright;
        s.metalBursts = hits; s.metalGap = gap;
    };
    auto metal = [&](float amp, float dec, float base, float hp) {
        s.metalAmp = amp; s.metalDecay = dec * decayMul; s.metalBase = base * tr; s.metalHp = hp * bright;
    };
    auto noise = [&](float amp, float dec, float f, float q, int mode) {
        s.noiseAmp = amp; s.noiseDecay = dec * decayMul; s.noiseFreq = f * bright; s.noiseQ = q; s.noiseMode = mode;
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
            if (wedding) { membrane(205.f, 0.1f, 0.7f, 0.008f, 1.68f, 0.45f); noise(1.0f, 0.15f, 6500, 0.5f, 2); s.clickAmp = 0.5f; }
            else if (jazz) { membrane(240.f, 0.09f, 0.3f, 0.01f, 1.68f, 0.3f); noise(0.8f, 0.3f, 5200, 0.4f, 2);
                s.noiseAttack = 0.006f; s.clickAmp = 0.1f; s.gain = 0.8f; }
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
            const float tk = jazz ? 1.25f : rock ? 0.9f : wedding ? 1.12f : 1.f;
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
            metal(0.5f, jazz ? 2.8f : 1.8f, jazz ? 1.28f : 1.35f, 6000); noise(0.18f, 0.9f, 9000, 0.6f, 1);
            s.modes[0] = {2650.f * tr, 1.2f * decayMul, 0.12f}; s.gain = 0.45f; s.pan = 0.4f;
            break;
        case 53:  // ride bell
            s.modes[0] = {1180.f * tr, 1.1f * decayMul, 0.8f}; s.modes[1] = {2650.f * tr, 0.8f * decayMul, 0.4f};
            s.modes[2] = {1730.f * tr, 0.7f * decayMul, 0.3f}; metal(0.25f, 0.9f, 1.4f, 5000); s.gain = 0.4f; s.pan = 0.4f;
            break;
        case 54: case 88:  // tambourine / riq jingles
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
        // ---- Middle Eastern and world percussion (outside the General MIDI map)
        case 84: {  // darbuka doum: deep ringing centre stroke, Bessel overtones, palm thump
            const float ring = oriental ? 1.35f : 1.f;   // aluminium (Egyptian) body rings longer than clay
            mode(0, 104.f, 1.f, 0.62f * ring); mode(1, 165.f, 0.32f, 0.3f * ring); mode(2, 224.f, 0.16f, 0.18f); mode(3, 352.f, 0.08f, 0.1f);
            s.pitchEnv = 0.12f; s.pitchTime = 0.035f;
            noise(0.09f, 0.025f, 700, 0.8f, 0); s.clickAmp = 0.1f; s.gain = 1.05f;
            break;
        }
        case 85:  // darbuka tek: edge stroke, high head modes and (aluminium) shell ring
            mode(0, 1180.f, 0.5f, 0.09f); mode(1, 1760.f, 0.45f, 0.07f); mode(2, 2650.f, 0.3f, 0.05f);
            mode(3, oriental ? 3420.f : 610.f, oriental ? 0.28f : 0.22f, oriental ? 0.3f : 0.06f);
            noise(0.5f, 0.02f, 5200, 1.f, 2); s.clickAmp = 0.45f; s.gain = 0.7f; s.pan = 0.15f;
            break;
        case 86:  // darbuka ka: the other hand, softer and a little lower
            mode(0, 1080.f, 0.32f, 0.07f); mode(1, 1630.f, 0.26f, 0.05f); mode(2, 2450.f, 0.14f, 0.04f);
            noise(0.28f, 0.016f, 3800, 1.f, 2); s.clickAmp = 0.18f; s.gain = 0.5f; s.pan = -0.15f;
            break;
        case 87:  // darbuka slap ("pa"): closed hand, short membrane, loud crack
            membrane(330.f, 0.06f, 0.6f, 0.006f, 1.7f, 0.4f); noise(0.95f, 0.045f, 3000, 0.8f, 2); s.clickAmp = 0.55f;
            s.gain = 0.72f;
            break;
        case 89: case 90:  // frame drum (tof) low / high
            membrane(note == 89 ? 72.f : 150.f, note == 89 ? 0.7f : 0.3f, 0.15f, 0.02f, 1.62f, 0.3f);
            noise(0.12f, 0.05f, 1200, 0.7f, 2); s.gain = 0.9f;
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
        // ---- oriental frame drums, cymbals and wedding drums (96-113)
        case 96:  // riq doum: small fish-skin frame drum, short, with its jingles
            mode(0, 192.f, 0.8f, 0.17f); mode(1, 305.f, 0.3f, 0.08f); mode(2, 410.f, 0.12f, 0.05f);
            jingles(0.32f, 0.16f, 2.3f, 2, 0.016f); s.clickAmp = 0.15f; s.gain = 0.75f; s.pan = -0.1f;
            break;
        case 97:  // riq tak: rim stroke, bright skin edge and a burst of jingles
            mode(0, 920.f, 0.35f, 0.05f); mode(1, 1480.f, 0.2f, 0.03f);
            noise(0.45f, 0.02f, 4500, 1.f, 2); jingles(0.7f, 0.2f, 2.5f, 3, 0.013f); s.clickAmp = 0.3f; s.gain = 0.55f; s.pan = 0.1f;
            break;
        case 98:  // daf doum: large Persian frame drum, deep, with the ring jingles sizzling inside
            mode(0, 66.f, 1.f, 0.75f); mode(1, 105.f, 0.35f, 0.4f); mode(2, 141.f, 0.15f, 0.25f); mode(3, 152.f, 0.12f, 0.2f);
            s.pitchEnv = 0.08f; s.pitchTime = 0.05f;
            noise(0.12f, 0.04f, 600, 0.8f, 0); jingles(0.22f, 0.4f, 1.9f, 4, 0.022f); s.gain = 1.1f;
            break;
        case 99:  // daf tak: fingers at the edge, the ring jingles answer
            mode(0, 320.f, 0.6f, 0.12f); mode(1, 512.f, 0.3f, 0.06f); mode(2, 690.f, 0.15f, 0.04f);
            noise(0.4f, 0.025f, 3000, 0.9f, 2); jingles(0.5f, 0.3f, 1.9f, 3, 0.02f); s.gain = 0.7f; s.pan = 0.12f;
            break;
        case 100:  // daf jingle shake
            jingles(0.65f, 0.45f, 1.9f, 7, 0.028f); noise(0.25f, 0.25f, 8000, 0.7f, 1); s.noiseAttack = 0.01f;
            s.gain = 0.45f; s.pan = 0.2f;
            break;
        case 101:  // bendir doum: frame drum with snares under the skin, buzzing with the head
            mode(0, 86.f, 1.f, 0.6f); mode(1, 137.f, 0.3f, 0.3f); mode(2, 184.f, 0.14f, 0.2f);
            s.buzzAmp = 0.55f; s.buzzFreq = 2600.f; s.clickAmp = 0.12f; s.gain = 1.0f;
            break;
        case 102:  // bendir tak: edge stroke, buzz on top
            mode(0, 300.f, 0.6f, 0.1f); mode(1, 472.f, 0.3f, 0.06f);
            s.buzzAmp = 0.75f; s.buzzFreq = 3300.f; noise(0.3f, 0.02f, 3500, 0.9f, 2); s.gain = 0.7f; s.pan = 0.1f;
            break;
        case 103:  // mazhar doum: big frame drum with heavy jingles
            mode(0, 78.f, 1.f, 0.5f); mode(1, 124.f, 0.3f, 0.25f); mode(2, 168.f, 0.12f, 0.15f);
            jingles(0.55f, 0.35f, 1.55f, 3, 0.02f); s.gain = 1.0f;
            break;
        case 104:  // mazhar jingles: dense heavy zils
            jingles(0.85f, 0.5f, 1.55f, 6, 0.024f); noise(0.3f, 0.3f, 6500, 0.7f, 1); s.gain = 0.45f; s.pan = -0.15f;
            break;
        case 105:  // sagat open: finger cymbals ringing, two plates beating
            mode(0, 2420.f, 0.6f, 1.4f); mode(1, 2466.f, 0.5f, 1.25f); mode(2, 5870.f, 0.35f, 0.8f); mode(3, 8930.f, 0.2f, 0.5f);
            noise(0.2f, 0.01f, 9000, 0.8f, 1); s.gain = 0.32f; s.pan = 0.3f;
            break;
        case 106:  // sagat closed: plates pressed together, a short clack
            mode(0, 2420.f, 0.5f, 0.07f); mode(1, 2466.f, 0.4f, 0.06f); mode(2, 5870.f, 0.3f, 0.05f);
            noise(0.5f, 0.03f, 6000, 0.8f, 2); s.gain = 0.38f; s.pan = 0.3f;
            break;
        case 107:  // darbuka roll: fast tek strokes alternating hands ("trrr")
            mode(0, 1150.f, 0.45f, 0.06f); mode(1, 1730.f, 0.35f, 0.05f); mode(2, 2600.f, 0.2f, 0.04f);
            noise(0.4f, 0.015f, 4800, 1.f, 2); s.clickAmp = 0.25f;
            s.bursts = 8; s.burstGap = 0.031f; s.burstModes = true; s.burstAlt = 0.68f; s.gain = 0.6f;
            break;
        case 108:  // darbuka pop / snap: high closed slap, finger snap
            mode(0, 640.f, 0.7f, 0.045f); mode(1, 1310.f, 0.5f, 0.03f); mode(2, 2080.f, 0.25f, 0.02f);
            noise(0.95f, 0.028f, 2600, 1.2f, 2); s.clickAmp = 0.9f; s.gain = 0.65f; s.pan = 0.1f;
            break;
        case 109:  // poyk: klezmer bass drum, loose head beaten with a padded stick
            membrane(58.f, 0.7f, 0.3f, 0.04f, 1.47f, 0.3f); noise(0.25f, 0.05f, 320, 0.8f, 0); s.clickAmp = 0.3f;
            s.gain = 1.15f;
            break;
        case 110:  // poyk cymbal: the plate mounted on the bass drum, struck with a rod
            metal(0.6f, 0.45f, 1.05f, 4500); mode(0, 380.f, 0.15f, 0.2f); noise(0.3f, 0.2f, 7000, 0.6f, 1);
            s.gain = 0.45f; s.pan = 0.25f;
            break;
        case 111:  // doholla doum: the bass darbuka
            mode(0, 74.f, 1.f, 0.85f); mode(1, 118.f, 0.3f, 0.4f); mode(2, 160.f, 0.12f, 0.25f); mode(3, 250.f, 0.06f, 0.12f);
            s.pitchEnv = 0.1f; s.pitchTime = 0.05f; noise(0.1f, 0.03f, 500, 0.8f, 0); s.gain = 1.15f;
            break;
        case 112:  // tabl doum: big double-headed drum, wooden beater
            membrane(55.f, 0.6f, 0.5f, 0.03f, 1.52f, 0.3f); s.clickAmp = 0.6f; noise(0.25f, 0.04f, 400, 0.8f, 0);
            s.drive = 0.2f; s.gain = 1.2f;
            break;
        case 113:  // tabl tak: thin stick on the other head
            mode(0, 262.f, 0.5f, 0.08f); mode(1, 432.f, 0.3f, 0.05f); noise(0.9f, 0.05f, 3500, 0.9f, 2); s.clickAmp = 0.5f;
            s.gain = 0.7f; s.pan = 0.15f;
            break;
        default: {  // anything else: a tuned membrane following the note, so every pad makes sound
            float f = midiToHz((float)note) * 0.5f;
            membrane(f, 0.25f, 0.3f, 0.01f, 1.59f, 0.3f); s.clickAmp = 0.2f; s.gain = 0.6f;
            break;
        }
    }
    if (kit == KIT_LOFI) { s.noiseFreq *= 0.6f; s.metalHp *= 0.7f; }
    // Harder hits are brighter, as on a real drum head.
    s.noiseFreq *= 0.75f + 0.35f * vel;
    s.pitchEnv *= 0.7f + 0.5f * vel;
}

void DrumVoice::trigger(const DrumSpec& s, float velocity, uint32_t seed) {
    spec = s;
    vel = velocity;
    t = 0.f;
    rng = Rng(seed);
    for (int i = 0; i < 4; ++i) {
        modePh[i] = 0.f;
        modeEnv[i] = s.modes[i].amp;
        modeCoef[i] = std::exp(-6.9f / (std::max(s.modes[i].decay, 0.002f) * kSampleRate));
    }
    noiseEnv = 0.f;
    noiseCoef = std::exp(-6.9f / (std::max(s.noiseDecay, 0.002f) * kSampleRate));
    for (int i = 0; i < 6; ++i) metalPh[i] = rng.uni();
    metalEnv = s.metalAmp;
    metalCoef = std::exp(-6.9f / (std::max(s.metalDecay, 0.002f) * kSampleRate));
    clickEnv = s.clickAmp;
    noiseFilter.reset(); metalBp.reset(); metalHp.reset(); toneLp.reset();
    noiseFilter.set(s.noiseFreq, s.noiseQ > 1.f ? 1.f - 0.5f / s.noiseQ : 0.2f);
    metalBp.set(std::min(10000.f, s.metalHp * 1.35f), 0.35f);
    metalHp.set(s.metalHp, 0.1f);
    toneLp.set(s.lofi > 0 ? 6500.f : 18000.f, 0.1f);
    burstLeft = s.bursts - 1;
    burstTimer = s.burstGap;
    burstIdx = 0;
    metalLeft = s.metalBursts - 1;
    metalTimer = s.metalGap * (0.7f + 0.6f * rng.uni());
    metalLevel = 1.f;
    buzzF.reset(); buzzF.set(s.buzzFreq, 0.3f);
    holdCount = 0;
    fade = 1.f; choking = false;
    active = true;
}

bool DrumVoice::render(float* L, float* R, int n) {
    if (!active) return false;
    static const float metalRatios[6] = {205.3f, 304.4f, 369.6f, 522.7f, 540.0f, 800.0f};
    const float dt = 1.f / kSampleRate;
    const float panL = std::sqrt(0.5f * (1.f - spec.pan));
    const float panR = std::sqrt(0.5f * (1.f + spec.pan));
    const float g = spec.gain * (0.25f + 0.75f * vel * vel) * 0.8f;
    const float attackRate = dt / std::max(spec.noiseAttack, 0.0002f);
    const int holdLen = spec.lofi > 0 ? 3 : 1;
    float energy = 0.f;
    for (int i = 0; i < n; ++i) {
        float x = 0.f;
        float pe = 1.f + spec.pitchEnv * std::exp(-t / spec.pitchTime);
        for (int m = 0; m < 4; ++m) {
            if (modeEnv[m] < 1e-5f) continue;
            float f = spec.modes[m].freq * pe;
            modePh[m] += f * dt;
            if (modePh[m] >= 1.f) modePh[m] -= 1.f;
            x += sin01(modePh[m]) * modeEnv[m];
            modeEnv[m] *= modeCoef[m];
        }
        if (spec.noiseAmp > 0.f) {
            // attack ramp then exponential decay; bursts retrigger (hand claps)
            if (t < spec.noiseAttack) noiseEnv = std::min(1.f, noiseEnv + attackRate);
            else noiseEnv *= noiseCoef;
            x += noiseFilter.process(rng.bi(), spec.noiseMode) * noiseEnv * spec.noiseAmp;
        }
        if (burstLeft > 0) {
            burstTimer -= dt;
            if (burstTimer <= 0.f) {
                ++burstIdx;
                float lvl = (burstIdx & 1) ? spec.burstAlt : 1.f;
                noiseEnv = lvl;
                if (spec.burstModes) {
                    for (int m = 0; m < 4; ++m) modeEnv[m] = spec.modes[m].amp * lvl * (0.85f + 0.3f * rng.uni());
                    clickEnv = spec.clickAmp * lvl;
                }
                burstTimer = spec.burstGap * (spec.burstModes ? 0.85f + 0.3f * rng.uni() : 1.f);
                --burstLeft;
            }
        }
        if (spec.buzzAmp > 0.f) x += buzzF.process(rng.bi(), 2) * spec.buzzAmp * std::min(1.f, modeEnv[0] * 1.5f);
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
        if (clickEnv > 1e-4f) {
            x += clickEnv * (rng.bi() * 0.5f + (t < 0.0004f ? 1.f : -0.3f));
            clickEnv *= 0.985f;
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
    if (t > 0.05f && energy < 1e-5f * n && burstLeft <= 0 && metalLeft <= 0) active = false;
    if (choking && fade < 1e-3f) active = false;
    return active;
}

}  // namespace nigun
