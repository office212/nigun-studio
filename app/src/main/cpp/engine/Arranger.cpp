#include "Arranger.h"
#include <algorithm>
#include <climits>
#include <cmath>
#include <cstring>

namespace nigun {

// ChordType table, same order as Chords.kt (ChordTableTest parses the names and intervals below).
const ChordDef kChordDefs[] = {
    {"MAJ",      {0, 4, 7, -1},        {0, 4, 7, -1},   {0, 2, 4, 5, 7, 9, 11}},
    {"MIN",      {0, 3, 7, -1},        {0, 3, 7, -1},   {0, 2, 3, 5, 7, 8, 10}},
    {"DOM7",     {0, 4, 7, 10, -1},    {0, 4, 7, 10},   {0, 2, 4, 5, 7, 9, 10}},
    {"MAJ7",     {0, 4, 7, 11, -1},    {0, 4, 7, 11},   {0, 2, 4, 5, 7, 9, 11}},
    {"MIN7",     {0, 3, 7, 10, -1},    {0, 3, 7, 10},   {0, 2, 3, 5, 7, 9, 10}},
    {"DIM",      {0, 3, 6, -1},        {0, 3, 6, -1},   {0, 2, 3, 5, 6, 8, 9}},
    {"AUG",      {0, 4, 8, -1},        {0, 4, 8, -1},   {0, 2, 4, 5, 8, 9, 11}},
    {"SUS4",     {0, 5, 7, -1},        {0, 5, 7, -1},   {0, 2, 5, 5, 7, 9, 10}},
    {"SUS2",     {0, 2, 7, -1},        {0, 2, 7, -1},   {0, 2, 2, 5, 7, 9, 11}},
    {"MAJ6",     {0, 4, 7, 9, -1},     {0, 4, 7, 9},    {0, 2, 4, 5, 7, 9, 11}},
    {"MIN6",     {0, 3, 7, 9, -1},     {0, 3, 7, 9},    {0, 2, 3, 5, 7, 9, 10}},
    {"DIM7",     {0, 3, 6, 9, -1},     {0, 3, 6, 9},    {0, 2, 3, 5, 6, 8, 9}},
    {"M7B5",     {0, 3, 6, 10, -1},    {0, 3, 6, 10},   {0, 1, 3, 5, 6, 8, 10}},
    {"ADD9",     {0, 2, 4, 7, -1},     {0, 4, 7, 2},    {0, 2, 4, 5, 7, 9, 11}},
    {"MIN_MAJ7", {0, 3, 7, 11, -1},    {0, 3, 7, 11},   {0, 2, 3, 5, 7, 9, 11}},
    {"DOM7SUS4", {0, 5, 7, 10, -1},    {0, 5, 7, 10},   {0, 2, 5, 5, 7, 9, 10}},
    {"DOM9",     {0, 2, 4, 7, 10, -1}, {0, 4, 7, 10},   {0, 2, 4, 5, 7, 9, 10}},
    {"MIN9",     {0, 2, 3, 7, 10, -1}, {0, 3, 7, 10},   {0, 2, 3, 5, 7, 9, 10}},
    {"POWER",    {0, 7, -1},           {0, -1, 7, -1},  {0, 2, 4, 5, 7, 9, 10}},
    {"ROOT",     {0, -1},              {0, -1, 7, -1},  {0, 2, 4, 5, 7, 9, 10}},
};
const int kChordTypeCount = (int)(sizeof(kChordDefs) / sizeof(kChordDefs[0]));

namespace {
struct Reader {
    const uint8_t* p; size_t n, i = 0; bool ok = true;
    template <typename T> T get() {
        T v{};
        if (i + sizeof(T) > n) { ok = false; return v; }
        std::memcpy(&v, p + i, sizeof(T)); i += sizeof(T);
        return v;
    }
};
inline int wrap12(int d) { d = ((d % 12) + 12) % 12; return d > 5 ? d - 12 : d; }   // [-6, 5]
const int kIonian[7] = {0, 2, 4, 5, 7, 9, 11};
// C-major degree of a written pitch class, chromatic notes as the degree above minus a semitone
inline void degreeOf(int pc, int& k, int& c) {
    for (int j = 0; j < 7; ++j) if (kIonian[j] == pc) { k = j; c = 0; return; }
    for (int j = 0; j < 7; ++j) if (kIonian[j] == (pc + 1) % 12) { k = j; c = -1; return; }
    k = 0; c = 0;
}
}  // namespace

const ArrSection* ArrStyle::find(int kind, int index) const {
    for (auto& s : sections) if (s.kind == kind && s.index == index) return &s;
    for (auto& s : sections) if (s.kind == kind) return &s;
    return nullptr;
}

ArrStyle* ArrStyle::parse(const uint8_t* data, size_t size, std::string* err) {
    auto fail = [&](const char* m) -> ArrStyle* { if (err) *err = m; return nullptr; };
    Reader r{data, size};
    if (r.get<uint32_t>() != 0x5954534Eu) return fail("bad style magic");
    if (r.get<uint32_t>() != 1u) return fail("unsupported style version");
    auto* s = new ArrStyle();
    s->beatsPerBar = r.get<uint16_t>();
    s->beatUnit = r.get<uint16_t>();
    uint8_t flags = r.get<uint8_t>(), np = r.get<uint8_t>(), ns = r.get<uint8_t>();
    r.get<uint8_t>();
    if (!r.ok || s->beatsPerBar < 1 || s->beatsPerBar > 32 || (s->beatUnit != 1 && s->beatUnit != 2 && s->beatUnit != 4 && s->beatUnit != 8 && s->beatUnit != 16) ||
        np > kBandMaxParts) { delete s; return fail("bad style header"); }
    s->chordFollow = (flags & 1) != 0;
    s->rubato = (flags & 2) != 0;
    s->beatTicks = (int64_t)kPPQ * 4 / s->beatUnit;
    s->barTicks = s->beatTicks * s->beatsPerBar;
    for (int i = 0; i < np; ++i) {
        ArrPart p;
        p.role = r.get<uint8_t>(); p.low = r.get<uint8_t>(); p.high = r.get<uint8_t>(); r.get<uint8_t>();
        if (p.role > ROLE_PHRASE || p.low > 127 || p.high > 127 || p.low > p.high) { delete s; return fail("bad part"); }
        s->parts.push_back(p);
    }
    for (int k = 0; k < ns; ++k) {
        ArrSection sec;
        sec.kind = r.get<uint8_t>(); sec.index = r.get<uint8_t>(); sec.bars = r.get<uint16_t>();
        if (!r.ok || sec.kind > SEC_ENDING || sec.bars < 1 || sec.bars > 64) { delete s; return fail("bad section"); }
        sec.length = sec.bars * s->barTicks;
        for (int i = 0; i < np; ++i) {
            uint32_t cnt = r.get<uint32_t>();
            if (!r.ok || cnt > 100000) { delete s; return fail("bad note count"); }
            for (uint32_t j = 0; j < cnt; ++j) {
                ArrNote nt;
                nt.tick = r.get<int32_t>(); nt.length = r.get<int32_t>(); nt.note = r.get<uint8_t>(); nt.vel = r.get<float>();
                nt.part = (uint8_t)i;
                if (!r.ok) { delete s; return fail("truncated style"); }
                if (nt.tick < 0 || nt.tick >= sec.length || nt.note > 127 || nt.length <= 0) continue;
                nt.vel = clampf(nt.vel, 0.f, 1.f);
                sec.notes.push_back(nt);
                switch (nt.note % 12) {
                    case 0: s->parts[i].coreUsed |= 1; break;
                    case 4: s->parts[i].coreUsed |= 2; break;
                    case 7: s->parts[i].coreUsed |= 4; break;
                    case 11: s->parts[i].coreUsed |= 8; break;
                    default: break;
                }
            }
        }
        std::stable_sort(sec.notes.begin(), sec.notes.end(), [](const ArrNote& a, const ArrNote& b) { return a.tick < b.tick; });
        s->sections.push_back(std::move(sec));
    }
    if (!r.ok) { delete s; return fail("truncated style"); }
    return s;
}

// ------------------------------------------------------------------------------------------------
Arranger::Arranger() {
    std::memset(delta_, 0, sizeof(delta_));
    std::memset(evCount_, 0, sizeof(evCount_));
    for (auto& a : st_) a.store(0);
    st_[AST_NEXT_KIND].store(-1); st_[AST_CHORD].store(-1);
    st_[AST_SECTION_KIND].store(SEC_MAIN);
}

void Arranger::setStyle(const ArrStyle* s) { style_ = s; styleChanged_ = true; }

void Arranger::command(int cmd, int a, int b) {
    if (nCmds_ < 64) cmds_[nCmds_++] = {cmd, a, b};
}

void Arranger::emit(int part, int frame, bool on, int note, float vel) {
    if (part < 0 || part >= kBandMaxParts || evCount_[part] >= kBandMaxEvents) return;
    ev_[part][evCount_[part]++] = {frame, (uint8_t)(on ? 1 : 0), (uint8_t)note, vel};
}

int64_t Arranger::nextBar() const {
    const int64_t bar = style_ ? style_->barTicks : (int64_t)kPPQ * 4;
    return (int64_t)std::ceil(T_ / (double)bar - 1e-9) * bar;
}

void Arranger::beginSlice() {
    for (int& c : evCount_) c = 0;
    if (styleChanged_) {
        styleChanged_ = false;
        releaseAll(0);
        qOn_ = false;
        if (!style_) { stopNow(0); }
        else {
            computeMaps();
            if (style_->rubato && (run_ == ARS_RUNNING || run_ == ARS_RUBATO)) { run_ = ARS_RUBATO; strikeRubato(); }
            else if (run_ == ARS_RUBATO) { startBand(false, 0); }
            else if (run_ == ARS_RUNNING) {
                // continue in the new style without stopping: its main pattern from the current position in the bar
                const int64_t bar = style_->barTicks;
                const int64_t now = (int64_t)std::ceil(T_ - 1e-9);
                const int64_t barStart = (now / bar) * bar;
                enterSection(style_->find(SEC_MAIN, variation_), SEC_MAIN, variation_, now, now - barStart);
            }
        }
    }
    for (int i = 0; i < nCmds_; ++i) apply(cmds_[i].cmd, cmds_[i].a, cmds_[i].b);
    nCmds_ = 0;
    publish();
}

void Arranger::apply(int cmd, int a, int b) {
    switch (cmd) {
        case ARR_START:
            if (!style_ || run_ == ARS_RUNNING || run_ == ARS_RUBATO) break;
            if (style_->rubato) { run_ = ARS_RUBATO; strikeRubato(); }
            else startBand(a == 1, b);
            break;
        case ARR_STOP:
            if (run_ == ARS_WAIT_SYNC) { run_ = ARS_STOPPED; break; }
            if (run_ == ARS_RUBATO) { stopNow(0); break; }
            if (run_ != ARS_RUNNING) break;
            if (a == 1 && secKind_ != SEC_ENDING) {
                const ArrSection* e = style_->find(SEC_ENDING, b);
                if (e) { qOn_ = true; qKind_ = SEC_ENDING; qIndex_ = e->index; qTick_ = nextBar(); qEntry_ = 0; break; }
            }
            stopNow(0);
            break;
        case ARR_VARIATION: {
            const int v = std::max(0, std::min(3, a));
            if (run_ != ARS_RUNNING) { variation_ = v; fillTarget_ = v; break; }
            switch (secKind_) {
                case SEC_INTRO: variation_ = v; fillTarget_ = v; break;
                case SEC_FILL: case SEC_BREAK: fillTarget_ = v; variation_ = v; break;
                case SEC_ENDING: break;
                default:
                    if (b == 1 && style_->find(SEC_FILL, variation_)) queueFillLike(SEC_FILL, variation_, v);
                    else if (v != variation_ || qOn_) { qOn_ = true; qKind_ = SEC_MAIN; qIndex_ = v; qTick_ = nextBar(); qEntry_ = 0; }
                    break;
            }
            break;
        }
        case ARR_FILL: {
            if (run_ != ARS_RUNNING) break;
            // "same" = where the band is already heading: a variation change that is pending (queued main,
            // or the target of a fill/break in progress) must not be cancelled by pressing Fill
            int pending = variation_;
            if (secKind_ == SEC_FILL || secKind_ == SEC_BREAK) pending = fillTarget_;
            else if (qOn_ && qKind_ == SEC_MAIN) pending = qIndex_;
            else if (qOn_ && (qKind_ == SEC_FILL || qKind_ == SEC_BREAK)) pending = fillTarget_;
            const int target = a < 0 ? pending : std::max(0, std::min(3, a));
            if (secKind_ == SEC_FILL || secKind_ == SEC_BREAK) { fillTarget_ = target; break; }
            if (secKind_ == SEC_MAIN) queueFillLike(SEC_FILL, variation_, target);
            break;
        }
        case ARR_BREAK:
            if (run_ == ARS_RUNNING && (secKind_ == SEC_MAIN || secKind_ == SEC_FILL))
                queueFillLike(SEC_BREAK, 0, secKind_ == SEC_FILL || (qOn_ && qKind_ != SEC_MAIN) ? fillTarget_ : (qOn_ && qKind_ == SEC_MAIN ? qIndex_ : variation_));
            break;
        case ARR_SYNC_START:
            if (a == 1 && run_ == ARS_STOPPED) { run_ = ARS_WAIT_SYNC; syncIntro_ = b; }
            else if (a == 0 && run_ == ARS_WAIT_SYNC) run_ = ARS_STOPPED;
            break;
        case ARR_CHORD:
            setChord(a);
            if (run_ == ARS_WAIT_SYNC && chord_ >= 0 && style_) {
                if (style_->rubato) { run_ = ARS_RUBATO; strikeRubato(); }
                else startBand(syncIntro_ > 0, syncIntro_ - 1);
            }
            break;
        case ARR_LINK_TRANSPORT:
            if (a < 0) linkPending_ = false;
            else { linkPending_ = true; linkTick_ = (int64_t)a | ((int64_t)b << 31); }
            break;
        case ARR_SCALE:
            scaleRoot_ = ((a % 12) + 12) % 12;
            scaleMask_ = b & 0xFFF;
            computeMaps();
            break;
        default: break;
    }
}

void Arranger::queueFillLike(int kind, int index, int target) {
    const ArrSection* f = style_->find(kind, index);
    fillTarget_ = target;
    if (!f) {   // no fill written: switch at the bar line
        if (target != variation_) { qOn_ = true; qKind_ = SEC_MAIN; qIndex_ = target; qTick_ = nextBar(); qEntry_ = 0; }
        return;
    }
    const int64_t beat = style_->beatTicks, bar = style_->barTicks;
    const int64_t B = (int64_t)std::ceil(T_ / (double)beat - 1e-9) * beat;   // next beat
    const int64_t E = (B / bar) * bar + bar;                                    // bar line the fill ends on
    qOn_ = true; qKind_ = kind; qIndex_ = f->index; qTick_ = B;
    qEntry_ = std::max<int64_t>(0, f->length - (E - B));
}

void Arranger::startBand(bool intro, int introIndex) {
    releaseAll(0);
    T_ = 0.0; qOn_ = false;
    run_ = ARS_RUNNING;
    const ArrSection* in = intro ? style_->find(SEC_INTRO, introIndex) : nullptr;
    if (in) enterSection(in, SEC_INTRO, in->index, 0, 0);
    else enterSection(style_->find(SEC_MAIN, variation_), SEC_MAIN, variation_, 0, 0);
}

void Arranger::releaseAll(int frame) {
    for (int i = 0; i < nAct_; ++i) if (act_[i].sounding >= 0) emit(act_[i].part, frame, false, act_[i].sounding, 0.f);
    nAct_ = 0;
}

void Arranger::stopNow(int frame) {
    releaseAll(frame);
    run_ = ARS_STOPPED; T_ = 0.0; sec_ = nullptr; qOn_ = false;
    secKind_ = SEC_MAIN; secIndex_ = variation_;
}

void Arranger::enterSection(const ArrSection* s, int kind, int index, int64_t startTick, int64_t entryPos) {
    if (kind == SEC_MAIN) variation_ = index;
    sec_ = s; secKind_ = kind; secIndex_ = s ? s->index : index;
    secStart_ = startTick - entryPos;
    idx_ = 0;
    if (s) while (idx_ < s->notes.size() && s->notes[idx_].tick < entryPos) ++idx_;
}

// ------------------------------------------------------------------------------------------------
// chord following

void Arranger::computeMaps() {
    std::memset(delta_, 0, sizeof(delta_));
    if (!style_ || chord_ < 0) return;
    const int root = chord_ & 15, type = std::min((chord_ >> 4) & 255, kChordTypeCount - 1), bass = (chord_ >> 12) & 15;
    const ChordDef& cd = kChordDefs[type];
    const bool noThird = cd.core[1] < 0;
    const bool snap = scaleMask_ != 0 && (!style_->chordFollow || noThird);
    auto snapPitch = [&](int p) {
        auto in = [&](int x) { return (scaleMask_ >> (((x - scaleRoot_) % 12 + 12) % 12)) & 1; };
        if (in(p)) return p;
        for (int d = 1; d <= 6; ++d) { if (in(p - d)) return p - d; if (in(p + d)) return p + d; }
        return p;
    };
    const int s = root > 6 ? root - 12 : root;
    for (size_t pi = 0; pi < style_->parts.size() && pi < (size_t)kBandMaxParts; ++pi) {
        const ArrPart& part = style_->parts[pi];
        if (part.role == ROLE_DRUMS) continue;
        const bool voiced = part.role == ROLE_CHORD || part.role == ROLE_PAD;
        for (int pc = 0; pc < 12; ++pc) {
            int d;
            if (snap) d = snapPitch(pc + s) - pc;
            else { int k, c; degreeOf(pc, k, c); d = s + cd.scale[k] + c - pc; }
            if (voiced) d = wrap12(d);
            delta_[pi][pc] = (int8_t)d;
        }
        if (part.role == ROLE_BASS) {
            // written C is the bass note: the slash bass if one was played, otherwise the root
            delta_[pi][0] = (int8_t)(bass > 6 ? bass - 12 : bass);
        }
        if (voiced && !snap && part.coreUsed) {
            // Voice leading: the written chord tones C E G B are assigned to the held chord's tones
            // (not necessarily role for role) so the voicing stays close to the written one, every
            // tone of the chord is present when possible, and no two voices collapse into a unison.
            static const int kRoles[4] = {0, 4, 7, 11};
            static const float kMiss[4] = {2.f, 6.f, 1.f, 3.f};
            int tonePc[4], toneRole[4], m = 0;
            for (int j = 0; j < 4; ++j) {
                if (cd.core[j] < 0) continue;
                int pc = (root + cd.core[j]) % 12;
                bool dup = false;
                for (int q = 0; q < m; ++q) if (tonePc[q] == pc) dup = true;
                if (!dup) { tonePc[m] = pc; toneRole[m] = j; ++m; }
            }
            int used[4], nu = 0;
            for (int j = 0; j < 4; ++j) if (part.coreUsed & (1 << j)) used[nu++] = j;
            int total = 1; for (int j = 0; j < nu; ++j) total *= m;
            float best = 1e9f; int bestD[4] = {0, 0, 0, 0};
            for (int combo = 0; combo < total; ++combo) {
                int c = combo, pick[4], d[4], cnt[4] = {0, 0, 0, 0};
                float cost = 0.f;
                for (int j = 0; j < nu; ++j) {
                    pick[j] = c % m; c /= m;
                    const int r = kRoles[used[j]];
                    d[j] = wrap12(tonePc[pick[j]] - r);
                    cost += (float)std::abs(d[j]);
                    if (toneRole[pick[j]] == used[j]) cost -= 0.25f;
                    cnt[pick[j]]++;
                }
                for (int q = 0; q < m; ++q) {
                    if (cnt[q] == 0) cost += kMiss[toneRole[q]];
                    if (cnt[q] > 1 && toneRole[q] == 1) cost += 2.f * (float)(cnt[q] - 1);
                }
                for (int j = 0; j < nu; ++j)
                    for (int k = j + 1; k < nu; ++k)
                        if (kRoles[used[j]] + d[j] == kRoles[used[k]] + d[k]) cost += 4.f;
                if (cost < best - 1e-4f) { best = cost; for (int j = 0; j < nu; ++j) bestD[j] = d[j]; }
            }
            for (int j = 0; j < nu; ++j) delta_[pi][kRoles[used[j]]] = (int8_t)bestD[j];
        }
    }
}

int Arranger::mapNote(int part, int written) const {
    if (!style_ || part < 0 || part >= (int)style_->parts.size()) return -1;
    const ArrPart& p = style_->parts[part];
    if (p.role == ROLE_DRUMS) return written;
    if (chord_ < 0) return -1;
    int t = written + delta_[part][written % 12];
    while (t < p.low && t + 12 <= 127) t += 12;
    while (t > p.high && t - 12 >= p.low) t -= 12;
    return std::max(0, std::min(127, t));
}

void Arranger::setChord(int packed) {
    if (packed == -1) return;   // keep the last chord
    if (packed < 0) {
        // released with memory off: pitched parts fall silent until the next chord
        chord_ = -1;
        for (int i = 0; i < nAct_; ++i) {
            Active& a = act_[i];
            if (style_ && a.part < style_->parts.size() && style_->parts[a.part].role == ROLE_DRUMS) continue;
            if (a.sounding >= 0) emit(a.part, 0, false, a.sounding, 0.f);
            a.sounding = -1;
        }
        return;
    }
    if (packed == chord_) return;
    chord_ = packed;
    computeMaps();
    if (!style_) return;
    // re-strike: notes that change pitch are released first, then struck mapped to the new chord
    // for their remaining length (phrase notes only if more than a 16th remains)
    int16_t next[kBandMaxActive];
    for (int i = 0; i < nAct_; ++i) {
        Active& a = act_[i];
        next[i] = a.sounding;
        if (a.part >= style_->parts.size()) continue;
        const int role = style_->parts[a.part].role;
        if (role == ROLE_DRUMS) continue;
        if (role == ROLE_PHRASE && run_ != ARS_RUBATO && (double)a.end - T_ < kPPQ / 4) continue;
        next[i] = (int16_t)mapNote(a.part, a.written);
        if (next[i] != a.sounding) {
            if (a.sounding >= 0) emit(a.part, 0, false, a.sounding, 0.f);
            a.sounding = -2;
        }
    }
    for (int i = 0; i < nAct_; ++i) {
        Active& a = act_[i];
        if (a.sounding != -2) continue;
        bool clash = next[i] < 0;
        for (int j = 0; j < nAct_ && !clash; ++j) if (j != i && act_[j].part == a.part && act_[j].sounding == next[i]) clash = true;
        if (clash) { a.sounding = -1; continue; }
        a.sounding = next[i];
        emit(a.part, 0, true, a.sounding, a.vel);
    }
}

void Arranger::strikeRubato() {
    releaseAll(0);
    const ArrSection* m = style_ ? style_->find(SEC_MAIN, 0) : nullptr;
    if (!m) return;
    for (size_t pi = 0; pi < style_->parts.size(); ++pi) {
        const int role = style_->parts[pi].role;
        if (role != ROLE_BASS && role != ROLE_CHORD && role != ROLE_PAD) continue;
        int first = INT_MAX;
        for (auto& n : m->notes) if (n.part == pi) { first = n.tick; break; }
        if (first == INT_MAX) continue;
        for (auto& n : m->notes) if (n.part == pi && n.tick == first) noteOn((int)pi, n.note, n.vel, INT64_MAX, 0);
    }
}

void Arranger::noteOn(int part, int written, float vel, int64_t end, int frame) {
    if (nAct_ >= kBandMaxActive) return;
    const int s = mapNote(part, written);
    if (s >= 0) {
        for (int i = 0; i < nAct_; ++i)
            if (act_[i].part == part && act_[i].sounding == s) { emit(part, frame, false, s, 0.f); act_[i].sounding = -1; }
        emit(part, frame, true, s, vel);
    }
    act_[nAct_++] = {end, (int16_t)s, (uint8_t)part, (uint8_t)written, vel};
}

// ------------------------------------------------------------------------------------------------

int Arranger::framesUntilLink(double spt) const {
    if (!linkPending_ || !style_) return -1;
    if (run_ == ARS_RUBATO) return 0;
    if (run_ != ARS_RUNNING) return -1;
    double f = std::floor(((double)nextBar() - T_) * spt);
    return f <= 0 ? 0 : (int)std::min(f, 1e9);
}

void Arranger::run(int n, double spt) {
    if (!style_ || run_ != ARS_RUNNING || n <= 0) { publish(); return; }
    const double t0 = T_, t1 = T_ + (double)n / spt;
    (void)t1;
    for (int guard = 0; guard < 100000; ++guard) {
        int64_t e = INT64_MAX;
        for (int i = 0; i < nAct_; ++i) e = std::min(e, act_[i].end);
        if (sec_) {
            if (idx_ < sec_->notes.size()) e = std::min(e, secStart_ + sec_->notes[idx_].tick);
            e = std::min(e, secStart_ + sec_->length);
        }
        if (qOn_) e = std::min(e, qTick_);
        if (e == INT64_MAX) break;
        // frame of the event; the epsilon keeps whole-frame positions from rounding down a frame
        const double ef = std::floor(((double)e - t0) * spt + 1e-6);
        if (ef >= (double)n) break;
        const int frame = std::max(0, (int)ef);
        // 1. note-offs due now
        for (int i = 0; i < nAct_; ++i) {
            if (act_[i].end > e) continue;
            if (act_[i].sounding >= 0) emit(act_[i].part, frame, false, act_[i].sounding, 0.f);
            act_[i] = act_[--nAct_];
            --i;
        }
        // 2. section changes (queued switch wins over the end of the current section)
        if (qOn_ && qTick_ <= e) {
            qOn_ = false;
            enterSection(style_->find(qKind_, qIndex_), qKind_, qIndex_, qTick_, qEntry_);
        } else if (sec_ && secStart_ + sec_->length <= e) {
            switch (secKind_) {
                case SEC_ENDING: stopNow(frame); break;
                case SEC_FILL: case SEC_BREAK:
                    enterSection(style_->find(SEC_MAIN, fillTarget_), SEC_MAIN, fillTarget_, e, 0); break;
                default:
                    enterSection(style_->find(SEC_MAIN, variation_), SEC_MAIN, variation_, e, 0); break;
            }
        }
        if (run_ != ARS_RUNNING) { publish(); return; }
        // 3. pattern notes starting now
        while (sec_ && idx_ < sec_->notes.size() && secStart_ + sec_->notes[idx_].tick <= e) {
            const ArrNote& nt = sec_->notes[idx_++];
            noteOn(nt.part, nt.note, nt.vel, e + nt.length, frame);
        }
    }
    T_ = t1;
    publish();
}

void Arranger::publish() {
    const int64_t bar = style_ ? style_->barTicks : (int64_t)kPPQ * 4, beat = style_ ? style_->beatTicks : kPPQ;
    const int64_t t = (int64_t)std::floor(T_ + 1e-6);
    st_[AST_RUNNING].store(run_, std::memory_order_relaxed);
    st_[AST_SECTION_KIND].store(secKind_, std::memory_order_relaxed);
    st_[AST_SECTION_INDEX].store(secIndex_, std::memory_order_relaxed);
    st_[AST_NEXT_KIND].store(qOn_ ? qKind_ : -1, std::memory_order_relaxed);
    st_[AST_NEXT_INDEX].store(qOn_ ? qIndex_ : 0, std::memory_order_relaxed);
    st_[AST_BAR].store(run_ == ARS_RUNNING ? (int)(t / bar) : 0, std::memory_order_relaxed);
    st_[AST_BEAT].store(run_ == ARS_RUNNING ? (int)((t % bar) / beat) : 0, std::memory_order_relaxed);
    st_[AST_CHORD].store(chord_, std::memory_order_relaxed);
    st_[AST_VARIATION].store(variation_, std::memory_order_relaxed);
    st_[AST_TRANSPORT_LINKED].store(linkPending_ ? 1 : 0, std::memory_order_relaxed);
}

}  // namespace nigun
