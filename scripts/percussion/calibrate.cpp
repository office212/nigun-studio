// Fits a synthesised stroke's band profile to a VCSL recording's (1/3 octaves 63 Hz - 12.5 kHz in two
// windows, 0-30 ms and 30-150 ms, dB of the total): mode amplitudes per band (bounded to x1/8..x8 of
// the current spec), then the residual noise (filter type, centre, Q, decay on a grid; amplitude
// fitted). Prints the fitted values to copy into Drums.cpp. See docs/PERCUSSION.md.
//   g++ -O2 -ffast-math -std=c++17 -I app/src/main/cpp/engine scripts/percussion/calibrate.cpp \
//       app/src/main/cpp/engine/Drums.cpp -o calibrate
//   python3 scripts/percussion/vcsl_profiles.py <VCSL dir> > vcsl.txt; ./calibrate vcsl.txt 85 1
#include <complex>
#include <cstdio>
#include <cstdlib>
#include <fstream>
#include <sstream>
#include <string>
#include <vector>
#include "Drums.h"
#include "Fft.h"
using namespace nigun;
static const int NB = 48;
static std::vector<double> profile(DrumSpec sp) {
    sp.varPitch = sp.varLevel = sp.varPos = sp.varForce = sp.varTime = 0.f;
    DrumVoice v; v.trigger(sp, 0.9f, 4242u);
    std::vector<float> L(7200 + 256, 0.f), R(7200 + 256, 0.f);
    for (int i = 0; i < 7200; i += 256) v.render(L.data() + i, R.data() + i, 256);
    int on = 0; float pk = 0; for (int i = 0; i < 7200; ++i) pk = std::max(pk, std::fabs(L[i] + R[i]));
    while (on < 7200 && std::fabs(L[on] + R[on]) < 0.05f * pk) ++on;
    std::vector<double> b; double tot = 0;
    for (int w = 0; w < 2; ++w) {
        std::vector<std::complex<float>> buf(8192);
        const int a = on + (w ? 1440 : 0), n = w ? 5760 : 1440;
        for (int i = 0; i < n && a + i < 7200; ++i) buf[i] = 0.5f * (L[a + i] + R[a + i]);
        fft(buf, false);
        for (int k = 1; k <= 24; ++k) {
            double fc = 50 * std::pow(2.0, k / 3.0), lo = fc / std::pow(2.0, 1 / 6.0), hi = fc * std::pow(2.0, 1 / 6.0), p = 1e-20;
            for (int j = (int)std::ceil(lo * 8192 / 48000); j < hi * 8192 / 48000 && j < 4096; ++j) p += std::norm(buf[j]);
            b.push_back(p); tot += p;
        }
    }
    for (auto& v2 : b) v2 = 10 * std::log10(v2 / tot);
    return b;
}
static float baseAmp(const DrumSpec& b, long i) { return b.modes[i].amp; }
static int bandOf(double f) { int k = (int)std::lround(3 * std::log2(f / 50.0)); return std::min(std::max(k - 1, 0), 23); }
static double err(const std::vector<double>& a, const std::vector<double>& t) {
    double s = 0; for (int i = 0; i < NB; ++i) { double d = std::max(a[i], -60.0) - std::max(t[i], -60.0); s += d * d; } return std::sqrt(s / NB);
}
int main(int argc, char** argv) {
    int note = atoi(argv[2]); bool fitModes = argc > 3 ? atoi(argv[3]) : 1;
    std::ifstream in(argv[1]); std::string line; std::vector<double> T;
    while (std::getline(in, line)) { std::istringstream ss(line); int n; ss >> n; if (n != note) continue; double v; while (ss >> v) T.push_back(v); }
    if ((int)T.size() != NB) { fprintf(stderr, "no profile\n"); return 1; }
    DrumSpec sp; makeDrumSpec(note, KIT_ORIENTAL, 0.f, 1.f, 0.5f, 0.9f, sp);
    DrumSpec base = sp;
    printf("note %d: error before %.2f dB\n", note, err(profile(sp), T));
    double bestE = 1e9; DrumSpec best = sp;
    const float freqs[] = {400, 800, 1500, 2200, 3200, 4500, 6500}; const float qs[] = {0.5f, 1.2f}; const float decs[] = {0.015f, 0.03f, 0.06f, 0.12f, 0.25f};
    for (int rm : {0, 2}) for (float rf : freqs) for (float rq : qs) for (float rd : decs) {
        DrumSpec s = base; s.resMode = rm; s.resFreq = rf; s.resQ = rq; s.resDecay = rd; if (s.resAmp <= 0) s.resAmp = 0.5f;
        for (int it = 0; it < 12; ++it) {
            auto P = profile(s);
            // residual: bands above 2 kHz without a mode
            double hd = 0; int hc = 0;
            for (int b = 0; b < NB; ++b) { bool hasMode = false; for (auto& m : s.modes) if (m.amp > 0 && bandOf(m.freq) == b % 24) hasMode = true; if (!hasMode) { hd += T[b] - P[b]; ++hc; } }
            if (hc) s.resAmp *= std::pow(10.f, (float)(hd / hc) / 20.f * 0.8f);
            s.resAmp = std::min(std::max(s.resAmp, 1e-4f), 3000.f);
            if (fitModes) for (auto& m : s.modes) if (m.amp > 0) { double d = 0.5 * (T[bandOf(m.freq)] - P[bandOf(m.freq)] + T[24 + bandOf(m.freq)] - P[24 + bandOf(m.freq)]); m.amp *= std::pow(10.f, (float)std::max(-6.0, std::min(6.0, d)) / 20.f * 0.6f); m.amp = std::min(std::max(m.amp, 0.125f * baseAmp(base, &m - s.modes)), 8.f * baseAmp(base, &m - s.modes)); }
        }
        double e = err(profile(s), T);
        if (e < bestE) { bestE = e; best = s; }
    }
    printf("note %d: error after %.2f dB  res mode %d amp %.3f freq %.0f q %.1f decay %.3f\n", note, bestE, best.resMode, best.resAmp, best.resFreq, best.resQ, best.resDecay);
    printf("  amps:"); for (int i = 0; i < kDrumModes; ++i) if (base.modes[i].amp > 0) printf(" %.3gf,", best.modes[i].amp); printf("\n");
    printf("  mode amp multipliers:");
    for (int i = 0; i < kDrumModes; ++i) if (base.modes[i].amp > 0) printf(" %.0f:%.2f", base.modes[i].freq, best.modes[i].amp / base.modes[i].amp);
    printf("\n  target: "); for (double v : T) printf("%4.0f", v);
    printf("\n  ours:   "); for (double v : profile(best)) printf("%4.0f", v);
    printf("\n  before: "); for (double v : profile(base)) printf("%4.0f", v);
    printf("\n");
}
