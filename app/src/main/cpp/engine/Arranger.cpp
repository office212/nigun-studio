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
inline uint32_t mix32(uint32_t x) {   // integer hash (lowbias32): deterministic "randomness" for the band
    x ^= x >> 16; x *= 0x7feb352dU; x ^= x >> 15; x *= 0x846ca68bU; x ^= x >> 16; return x;
}
inline float unit(uint32_t h) { return (float)(h & 0xFFFFFF) / (float)0x7FFFFF - 1.f; }   // [-1, 1]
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
    s->feel = std::min<int>(200, r.get<uint8_t>());
    if (!r.ok || s->beatsPerBar < 1 || s->beatsPerBar > 32 || (s->beatUnit != 1 && s->beatUnit != 2 && s->beatUnit != 4 && s->beatUnit != 8 && s->beatUnit != 16) ||
        np > kBandMaxParts) { delete s; return fail("bad style header"); }
    s->chordFollow = (flags & 1) != 0;
    s->rubato = (flags & 2) != 0;
    s->ritLevel = (flags >> 2) & 3;
    s->qafla = (flags & 16) != 0;
    s->beatTicks = (int64_t)kPPQ * 4 / s->beatUnit;
    s->barTicks = s->beatTicks * s->beatsPerBar;
    for (int i = 0; i < np; ++i) {
        ArrPart p;
        p.role = r.get<uint8_t>(); p.low = r.get<uint8_t>(); p.high = r.get<uint8_t>(); p.lag = r.get<uint8_t>();
        p.listen = (uint8_t)((p.lag >> 5) & 3);
        p.lag &= 0x9F;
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
    // alternates of each main (same index and length as the first one)
    size_t mostNotes = 0;
    for (int v = 0; v < 4; ++v) {
        const ArrSection* first = nullptr;
        size_t total = 0;
        for (size_t k = 0; k < s->sections.size(); ++k) {
            const ArrSection& sec = s->sections[k];
            if (sec.kind != SEC_MAIN || sec.index != v) continue;
            if (!first) first = &sec;
            else if (sec.bars != first->bars) continue;
            s->alts[v].push_back((int)k);
            total += sec.notes.size();
        }
        mostNotes = std::max(mostNotes, total);
    }
    s->mixed.notes.reserve(mostNotes + 1);
    return s;
}

// ------------------------------------------------------------------------------------------------
Arranger::Arranger() {
    std::memset(delta_, 0, sizeof(delta_));
    std::memset(evCount_, 0, sizeof(evCount_));
    for (int& a : altPrev_) a = -1;
    for (auto& r : altPrevBar_) for (auto& x : r) x = -1;
    std::memset(stage_, 0, sizeof(stage_)); std::memset(modTune_, 0, sizeof(modTune_)); std::memset(tune_, 0, sizeof(tune_));
    for (auto& a : st_) a.store(0);
    st_[AST_NEXT_KIND].store(-1); st_[AST_CHORD].store(-1);
    for (int i = 0; i < kBandMaxParts; ++i) { supFrom_[i] = 0; supTo_[i] = 0; }
    for (int i = 0; i < 128; ++i) { heldSince_[i] = 0.0; ornamented_[i] = true; }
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
        // the same band rebuilt (another maqam after a modulation): the bridge and the answers in
        // progress (direct notes, absolute pitches) carry on; everything else is released
        Active keep[kBandMaxActive]; int nk = 0;
        Pend keepP[kBandMaxActive]; int nkp = 0;
        if (style_) {
            for (int i = 0; i < nAct_; ++i) if (act_[i].written == 255 && act_[i].part < style_->parts.size()) keep[nk++] = act_[i];
            for (int i = 0; i < nPend_; ++i) if (pend_[i].direct && pend_[i].part < style_->parts.size()) keepP[nkp++] = pend_[i];
        }
        for (int i = 0; i < nAct_; ++i) if (act_[i].written == 255 && act_[i].part < (style_ ? style_->parts.size() : 0)) act_[i].sounding = -1;
        releaseAll(0);
        for (int i = 0; i < nk; ++i) act_[nAct_++] = keep[i];
        for (int i = 0; i < nkp; ++i) pend_[nPend_++] = keepP[i];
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
                enterMain(variation_, now, now - barStart);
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
            if (a == 0) resetPlayer();   // a hard stop (panic, a test's reset): nothing of the player is followed any more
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
            userVar_ = v; lift_ = 0; liftAt_ = nowTick();   // the player's choice rules: the band's own lift starts again from it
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
            // a key chosen by hand (not the modulation's own key coming back from the project) ends the modulation's tuning
            if (tuneOn_ && (scaleRoot_ != modRoot_ || scaleMask_ != modMask_)) tuneOn_ = false;
            computeMaps();
            break;
        case ARR_STAGE:
            if (a >= 0 && a < 12) { stage_[a] = clampf((float)b / 100.f, -200.f, 200.f); staged_ = true; }
            else if (a == 12) stageChord_ = b;
            else if (a == 13 && nStageBridge_ < 24) stageBridge_[nStageBridge_++] = b;
            break;
        case ARR_MODULATE:
            modRoot_ = ((a % 12) + 12) % 12;
            modMask_ = b & 0xFFF;
            modTuneSet_ = staged_;
            if (staged_) std::memcpy(modTune_, stage_, sizeof(modTune_));
            modChord_ = stageChord_;
            staged_ = false; stageChord_ = -1;
            nModBridge_ = nStageBridge_; std::memcpy(modBridge_, stageBridge_, sizeof(int32_t) * (size_t)nStageBridge_); nStageBridge_ = 0;
            if (style_ && run_ == ARS_RUNNING) {
                modOn_ = true; modTick_ = nextBar();
                // a transition needs room before the bar line: less than a beat left lands on the bar after
                if (nModBridge_ > 0 && (double)modTick_ - T_ < (double)style_->beatTicks) modTick_ += style_->barTicks;
                if (nModBridge_ > 0) startTransition();
            }
            else applyModulation();
            break;
        case ARR_TUNE_CLEAR:
            tuneOn_ = false;
            break;
        case ARR_PLAYER:
            if (a < 0) playerAllOff();
            else playerNote(a & 127, (float)b / 1000.f, b > 0);
            break;
        case ARR_FOLLOW:
            followEnergy_ = (a & 1) != 0;
            followAnswers_ = (a & 2) != 0;
            if (!followEnergy_ && lift_ != 0 && run_ == ARS_RUNNING && secKind_ == SEC_MAIN) {
                lift_ = 0;   // back to the player's own variation at the next bar line
                if (userVar_ != variation_) { qOn_ = true; qKind_ = SEC_MAIN; qIndex_ = userVar_; qTick_ = nextBar(); qEntry_ = 0; }
            }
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
    mainCount_ = 0;
    for (int& p : altPrev_) p = -1;
    for (auto& r : altPrevBar_) for (auto& x : r) x = -1;
    userVar_ = variation_; lift_ = 0; liftAt_ = 0; rate_ = 1.0;
    lastAnswerEnd_ = -(int64_t)1 << 40; trOn_ = false;
    for (int i = 0; i < kBandMaxParts; ++i) { supFrom_[i] = 0; supTo_[i] = 0; }
    const ArrSection* in = intro ? style_->find(SEC_INTRO, introIndex) : nullptr;
    if (in) enterSection(in, SEC_INTRO, in->index, 0, 0);
    else enterMain(variation_, 0, 0);
}

void Arranger::enterMain(int index, int64_t startTick, int64_t entryPos) {
    const ArrSection* base = style_ ? style_->find(SEC_MAIN, index) : nullptr;
    const int v = base ? base->index : index;
    if (!base || v < 0 || v > 3 || style_->alts[v].size() < 2) {
        enterSection(base, SEC_MAIN, index, startTick, entryPos);
        ++mainCount_;
        return;
    }
    // every part picks its own alternate: deterministic per main cycle, never the one it just played
    const std::vector<int>& al = style_->alts[v];
    ArrSection& m = style_->mixed;
    m.kind = SEC_MAIN; m.index = (uint8_t)v; m.bars = base->bars; m.length = base->length;
    m.notes.clear();
    const int n = (int)al.size();
    // round 6: every part picks per BAR (not per cycle): the ornaments change from bar to bar, and the
    // drums' and the melody's choices are independent, so the bars combine afresh on every pass
    const int64_t bt = style_->barTicks;
    for (int p = 0; p < (int)style_->parts.size() && p < kBandMaxParts; ++p) {
        for (int b = 0; b < base->bars; ++b) {
            const int slot = std::min(b, kAltBars - 1);
            int pick = (int)(mix32((uint32_t)mainCount_ * 2654435761u + (uint32_t)p * 40503u + (uint32_t)v * 97u + (uint32_t)b * 7919u + 17u) % (uint32_t)n);
            if (pick == altPrevBar_[p][slot]) pick = (pick + 1) % n;
            altPrevBar_[p][slot] = pick;
            if (b == 0) altPrev_[p] = pick;
            const int64_t from = b * bt, to = (b + 1) * bt;
            for (const ArrNote& nt : style_->sections[(size_t)al[(size_t)pick]].notes)
                if (nt.part == p && nt.tick >= from && nt.tick < to && m.notes.size() < m.notes.capacity()) m.notes.push_back(nt);
        }
    }
    std::sort(m.notes.begin(), m.notes.end(), [](const ArrNote& a, const ArrNote& b) {
        return a.tick != b.tick ? a.tick < b.tick : (a.part != b.part ? a.part < b.part : a.note < b.note);
    });
    enterSection(&m, SEC_MAIN, v, startTick, entryPos);
    ++mainCount_;
}

void Arranger::applyModulation() {
    modOn_ = false;
    scaleRoot_ = modRoot_;
    scaleMask_ = modMask_;
    if (modTuneSet_) { std::memcpy(tune_, modTune_, sizeof(tune_)); tuneOn_ = true; }
    computeMaps();
    if (modChord_ >= 0) {
        const int c = modChord_; modChord_ = -1;
        if (run_ == ARS_RUBATO) { chord_ = c; computeMaps(); }   // struck afresh just below
        else if (c != chord_) setChord(c);
    }
    // held drones (taqsim) take the new maqam and its tuning at once
    if (run_ == ARS_RUBATO) strikeRubato();
    ++modulations_;
}

int Arranger::framesUntilModulation(double spt) const {
    if (!modOn_ || run_ != ARS_RUNNING) return -1;
    double f = std::floor(((double)modTick_ - T_) * spt / rate_);
    return f <= 0 ? 0 : (int)std::min(f, 1e9);
}

int Arranger::lagTicks(int part, int64_t tick, int note, double tpm) const {
    if (!style_ || style_->feel <= 0 || part >= (int)style_->parts.size()) return 0;
    const ArrPart& p = style_->parts[part];
    // delay behind the grid in ms: a steady lag per role (drums lead, the pad breathes behind) and a jitter
    static const float kBias[5] = {2.f, 5.f, 7.f, 9.f, 6.f};
    static const float kJit[5] = {3.f, 3.f, 5.f, 3.f, 6.f};
    const int role = std::min<int>(p.role, 4);
    const float bias = (p.lag & 0x80) ? (float)std::min(25, p.lag & 0x1F) : kBias[role];
    const float u = unit(mix32((uint32_t)tick * 2246822519u ^ (uint32_t)(part * 131 + note) * 3266489917u));
    const float ms = clampf((bias + kJit[role] * u) * (float)style_->feel / 100.f, 0.f, 25.f);
    return (int)std::lround(ms * tpm);
}

float Arranger::humanVel(int part, int64_t tick, int note, float vel) const {
    if (!style_ || style_->feel <= 0 || part >= (int)style_->parts.size()) return vel;
    const float amt = (style_->parts[part].role == ROLE_DRUMS ? 0.08f : 0.06f) * (float)style_->feel / 100.f;
    const float u = unit(mix32((uint32_t)tick * 668265263u ^ (uint32_t)(part * 977 + note * 7) * 374761393u));
    return clampf(vel * (1.f + amt * u), 0.02f, 1.f);
}

void Arranger::releaseAll(int frame) {
    for (int i = 0; i < nAct_; ++i) if (act_[i].sounding >= 0) emit(act_[i].part, frame, false, act_[i].sounding, 0.f);
    nAct_ = 0;
    nPend_ = 0;
}

void Arranger::stopNow(int frame) {
    releaseAll(frame);
    run_ = ARS_STOPPED; T_ = 0.0; sec_ = nullptr; qOn_ = false;
    if (modOn_) applyModulation();   // a modulation asked for just before the stop still happens
    // the band's own lift ends with the song: the next start is the player's variation again
    if (lift_ != 0) { variation_ = userVar_; fillTarget_ = userVar_; lift_ = 0; }
    rate_ = 1.0; trOn_ = false;
    secKind_ = SEC_MAIN; secIndex_ = variation_;
}

void Arranger::enterSection(const ArrSection* s, int kind, int index, int64_t startTick, int64_t entryPos) {
    if (kind == SEC_MAIN) variation_ = index;
    // a maqam band's ending is a qafla: it lands on the maqam's tonic, wherever the drone stood
    if (kind == SEC_ENDING && style_ && style_->qafla && scaleMask_ != 0)
        setChord(scaleRoot_ | (kChordRootType << 4) | (scaleRoot_ << 12));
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
            if (a.written == 255) continue;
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
        if (role == ROLE_DRUMS || a.written == 255) continue;   // drums and direct notes (bridges, echoes) keep their pitch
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

void Arranger::noteOnDirect(int part, int pitch, float vel, int64_t end, int frame) {
    if (nAct_ >= kBandMaxActive || pitch < 0 || pitch > 127) return;
    for (int i = 0; i < nAct_; ++i)
        if (act_[i].part == part && act_[i].sounding == pitch) { emit(part, frame, false, pitch, 0.f); act_[i].sounding = -1; }
    emit(part, frame, true, pitch, vel);
    act_[nAct_++] = {end, (int16_t)pitch, (uint8_t)part, (uint8_t)255, vel};
}

// ------------------------------------------------------------------------------------------------

int Arranger::framesUntilLink(double spt) const {
    if (!linkPending_ || !style_) return -1;
    if (run_ == ARS_RUBATO) return 0;
    if (run_ != ARS_RUNNING) return -1;
    double f = std::floor(((double)nextBar() - T_) * spt / rate_);
    return f <= 0 ? 0 : (int)std::min(f, 1e9);
}

void Arranger::run(int n, double sptSong) {
    if (n > 0 && sptSong > 0.0) P_ += (double)n / sptSong;   // the player's clock runs while the band is stopped too
    if (!style_ || run_ != ARS_RUNNING || n <= 0) { rate_ = 1.0; publish(); return; }
    tpm_ = fixedTpm_ > 0.0 ? fixedTpm_ : ((double)kSampleRate / 1000.0) / sptSong;
    control(n, sptSong);
    // an ending's ritardando: the band's own clock slows (rate_ < 1) towards the final stroke
    rate_ = 1.0;
    if (ritOn_ && secKind_ == SEC_ENDING && sec_ && style_->ritLevel > 0 && sec_->length > style_->barTicks) {
        static const double kRit[4] = {0.0, 0.08, 0.18, 0.30};
        const double span = (double)(sec_->length - style_->barTicks);
        const double x = std::max(0.0, std::min(1.0, (T_ - (double)secStart_) / span));
        rate_ = 1.0 - kRit[style_->ritLevel] * x * x;
    }
    const double spt = sptSong / rate_;
    const double t0 = T_, t1 = T_ + (double)n / spt;
    for (int guard = 0; guard < 100000; ++guard) {
        int64_t e = INT64_MAX;
        for (int i = 0; i < nAct_; ++i) e = std::min(e, act_[i].end);
        if (sec_) {
            if (idx_ < sec_->notes.size()) e = std::min(e, secStart_ + sec_->notes[idx_].tick);
            e = std::min(e, secStart_ + sec_->length);
        }
        if (qOn_) e = std::min(e, qTick_);
        if (modOn_) e = std::min(e, modTick_);
        for (int i = 0; i < nPend_; ++i) e = std::min(e, pend_[i].due);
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
        // 1b. a modulation lands on its bar line, before the bar's notes
        if (modOn_ && modTick_ <= e) applyModulation();
        // 2. section changes (queued switch wins over the end of the current section)
        if (qOn_ && qTick_ <= e) {
            qOn_ = false;
            if (qKind_ == SEC_MAIN) enterMain(qIndex_, qTick_, qEntry_);
            else enterSection(style_->find(qKind_, qIndex_), qKind_, qIndex_, qTick_, qEntry_);
        } else if (sec_ && secStart_ + sec_->length <= e) {
            switch (secKind_) {
                case SEC_ENDING: stopNow(frame); break;
                case SEC_FILL: case SEC_BREAK: enterMain(fillTarget_, e, 0); break;
                default: enterMain(variation_, e, 0); break;
            }
        }
        if (run_ != ARS_RUNNING) { publish(); return; }
        // 3. pattern notes starting now
        // (humanised: a little behind the grid per part, velocity varied; late ones wait in pend_)
        while (sec_ && idx_ < sec_->notes.size() && secStart_ + sec_->notes[idx_].tick <= e) {
            const ArrNote& nt = sec_->notes[idx_++];
            const int lag = lagTicks(nt.part, e, nt.note, tpm_);
            const float vel = shape(nt.part, nt.note, humanVel(nt.part, e, nt.note, nt.vel), e);
            if (vel <= 0.f) continue;   // the band leaves room (a quiet player, a run, an answer in progress)
            if (lag <= 0 || nPend_ >= kBandMaxActive) noteOn(nt.part, nt.note, vel, e + nt.length, frame);
            else pend_[nPend_++] = {e + lag, nt.length, nt.part, nt.note, vel, false, 0};
        }
        // 4. humanised notes whose moment has come
        for (int i = 0; i < nPend_; ++i) {
            if (pend_[i].due > e) continue;
            const Pend p = pend_[i];
            pend_[i] = pend_[--nPend_];
            --i;
            if (p.direct) {
                if (p.tag == 1 && followDue_ == p.due) followDue_ = -1;
                noteOnDirect(p.part, p.note, p.vel, p.due + p.length, frame);
            } else noteOn(p.part, p.note, p.vel, p.due + p.length, frame);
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
    st_[AST_MODULATIONS].store(modulations_, std::memory_order_relaxed);
    st_[AST_ENERGY].store((int)std::lround(E_ * 1000.f), std::memory_order_relaxed);
    st_[AST_LIFT].store(lift_ + 4, std::memory_order_relaxed);
    st_[AST_ANSWERS].store(answers_, std::memory_order_relaxed);
    st_[AST_TRANSITION].store(trOn_ && (double)trTo_ > T_ ? 1 : 0, std::memory_order_relaxed);
    st_[AST_RUN].store(P_ < runUntil_ ? 1 : 0, std::memory_order_relaxed);
}

// ------------------------------------------------------------------------------------------------
// listening to the player (round 6)

void Arranger::resetPlayer() {
    nHits_ = 0; hitHead_ = 0; held_[0] = held_[1] = 0; heldCount_ = 0;
    lastOn_ = lastOff_ = -1e18; inPhrase_ = false; phraseNotes_ = 0; motifN_ = 0;
    E_ = 0.5f; lift_ = 0; runUntil_ = -1e18; followDue_ = -1; followNote_ = -1;
    for (int i = 0; i < 128; ++i) ornamented_[i] = true;
}

void Arranger::playerAllOff() {
    held_[0] = held_[1] = 0; heldCount_ = 0;
    if (lastOn_ > lastOff_) lastOff_ = P_;
    followNote_ = -1;
}

int Arranger::partWith(int listen) const {
    if (!style_) return -1;
    for (size_t i = 0; i < style_->parts.size() && i < (size_t)kBandMaxParts; ++i) if (style_->parts[i].listen == listen) return (int)i;
    return -1;
}

int Arranger::bridgePart() const {
    if (!style_) return -1;
    static const int kPrefer[3] = {ROLE_PHRASE, ROLE_CHORD, ROLE_PAD};
    for (int r : kPrefer)
        for (size_t i = 0; i < style_->parts.size() && i < (size_t)kBandMaxParts; ++i) if (style_->parts[i].role == r) return (int)i;
    return -1;
}

int Arranger::placeInRange(int part, int pc, int near) const {
    const ArrPart& p = style_->parts[part];
    int best = -1, bd = 1 << 20;
    for (int x = ((pc % 12) + 12) % 12; x <= 127; x += 12) {
        if (x < p.low || x > p.high) continue;
        const int d = std::abs(x - near);
        if (d < bd) { bd = d; best = x; }
    }
    if (best < 0) { best = ((pc % 12) + 12) % 12 + 12 * (near / 12); best = std::max(0, std::min(127, best)); }
    return best;
}

int Arranger::scaleStep(int note, int dir) const {
    // the neighbouring degree of the maqam / key (a whole tone, or a semitone above when no scale is known)
    if (scaleMask_ == 0) return note + (dir > 0 ? 2 : -1);
    for (int d = 1; d <= 3; ++d) {
        const int x = note + dir * d;
        if ((scaleMask_ >> ((((x - scaleRoot_) % 12) + 12) % 12)) & 1) return x;
    }
    return note + dir * 2;
}

void Arranger::suppress(int part, int64_t from, int64_t to) {
    if (part < 0 || part >= kBandMaxParts || to <= from) return;
    if (supTo_[part] >= from && supFrom_[part] <= to && (double)supTo_[part] > T_) {
        supFrom_[part] = std::min(supFrom_[part], from); supTo_[part] = std::max(supTo_[part], to);
    } else { supFrom_[part] = from; supTo_[part] = to; }
}

void Arranger::schedule(int part, int pitch, int64_t due, int32_t length, float vel, uint8_t tag) {
    if (part < 0 || nPend_ >= kBandMaxActive) return;
    pend_[nPend_++] = {due, std::max<int32_t>(1, length), (uint8_t)part, (uint8_t)std::max(0, std::min(127, pitch)), clampf(vel, 0.02f, 1.f), true, tag};
}

void Arranger::playerNote(int note, float vel, bool on) {
    if (note < 0 || note > 127) return;
    const uint64_t bit = 1ull << (note & 63);
    uint64_t& w = held_[note >> 6];
    const int fp = partWith(LISTEN_FOLLOW);
    if (!on) {
        if (w & bit) { w &= ~bit; --heldCount_; }
        lastOff_ = P_;
        if (note == followNote_ && fp >= 0) {
            // the heterophony lets go with the player (a 32nd later at the earliest)
            const int64_t until = nowTick() + kPPQ / 8;
            for (int i = 0; i < nAct_; ++i) if (act_[i].part == fp && act_[i].written == 255 && act_[i].end > until) act_[i].end = until;
            for (int i = 0; i < nPend_; ++i) if (pend_[i].direct && pend_[i].tag == 1) pend_[i].length = std::min<int32_t>(pend_[i].length, kPPQ / 4);
            followNote_ = -1;
        }
        return;
    }
    vel = clampf(vel, 0.f, 1.f);
    if (!(w & bit)) { w |= bit; ++heldCount_; }
    hits_[hitHead_] = {P_, vel, (uint8_t)note};
    hitHead_ = (hitHead_ + 1) % 64; nHits_ = std::min(64, nHits_ + 1);
    if (!inPhrase_) { inPhrase_ = true; phraseStart_ = P_; phraseNotes_ = 0; motifN_ = 0; }
    ++phraseNotes_;
    if (motifN_ == 4) { for (int i = 0; i < 3; ++i) { motif_[i] = motif_[i + 1]; motifVel_[i] = motifVel_[i + 1]; } motifN_ = 3; }
    motif_[motifN_] = (uint8_t)note; motifVel_[motifN_] = vel; ++motifN_;
    lastOn_ = P_;
    heldSince_[note] = P_; ornamented_[note] = false;
    // heterophony: the FOLLOW part (the takht's qanun) plays the player's note a 48th behind
    if (followAnswers_ && style_ && run_ == ARS_RUNNING && fp >= 0 && !(trOn_ && (double)trTo_ > T_)) {
        // a constant step behind the player (a 48th: 52 ms at 96 BPM), as a qanun follows a singer
        const int64_t due = nowTick() + kPPQ / 12;
        // a newer note replaces one still waiting: in a fast run the qanun takes the latest note on the grid
        for (int i = 0; i < nPend_; ++i) if (pend_[i].direct && pend_[i].tag == 1) { pend_[i] = pend_[--nPend_]; --i; }
        for (int i = 0; i < nAct_; ++i) if (act_[i].part == fp && act_[i].written == 255 && act_[i].end > due) act_[i].end = due;
        const ArrPart& p = style_->parts[fp];
        const int pitch = placeInRange(fp, note % 12, note < p.low ? note + 12 : note);
        schedule(fp, pitch, due, kPPQ, vel * 0.72f, 1);
        followDue_ = due; followNote_ = note;
    }
}

float Arranger::shape(int part, int written, float vel, int64_t tick) const {
    if (!style_ || part < 0 || part >= (int)style_->parts.size()) return vel;
    const ArrPart& p = style_->parts[part];
    if (tick >= supFrom_[part] && tick < supTo_[part]) return 0.f;   // an answer, an ornament or a bridge plays here
    float v = vel;
    const double beat = (double)kPPQ;
    if (followAnswers_) {
        if (p.listen == LISTEN_FOLLOW && P_ - lastOn_ < 2 * beat) return 0.f;   // the qanun is with the player
        if (P_ < runUntil_) {   // a run: the band leaves the melody to the player
            if (p.role == ROLE_PHRASE && p.listen != LISTEN_FOLLOW) return 0.f;
            if (p.role == ROLE_CHORD) v *= 0.75f;
            if (p.role == ROLE_PAD) v *= 0.85f;
        }
    }
    if (followEnergy_) {
        v *= 1.f + 0.5f * (E_ - 0.5f);
        if (E_ < 0.4f) {   // a quiet player: the band thins its ghost notes and its own phrases
            const float pdrop = (0.4f - E_) / 0.4f * 0.8f;
            const float u = 0.5f * (unit(mix32((uint32_t)tick * 2654435761u ^ (uint32_t)(part * 31 + written) * 2246822519u)) + 1.f);
            if (p.role == ROLE_DRUMS && vel < 0.5f && u < pdrop) return 0.f;
            if (p.role == ROLE_PHRASE && u < pdrop * 0.6f) return 0.f;
        }
    }
    return clampf(v, 0.02f, 1.f);
}

void Arranger::scheduleFillTail(int64_t from, int64_t to) {
    const ArrSection* f = style_ ? style_->find(SEC_FILL, variation_) : nullptr;
    if (!f || to <= from) return;
    const int64_t L = to - from;
    const int64_t src = std::max<int64_t>(0, f->length - L);
    const float g = followEnergy_ ? 1.f + 0.5f * (E_ - 0.5f) : 1.f;
    int fillStrokes = 0, mainStrokes = 0, rollPart = -1, rollNote = -1;
    int64_t used[64]; int nUsed = 0;
    for (const ArrNote& nt : f->notes) {
        if (nt.tick < src || nt.part >= style_->parts.size() || style_->parts[nt.part].role != ROLE_DRUMS) continue;
        const int64_t due = from + (nt.tick - src);
        if (due >= to || nPend_ >= kBandMaxActive) continue;
        const float v = clampf(humanVel(nt.part, due, nt.note, nt.vel) * g, 0.02f, 1.f);
        pend_[nPend_++] = {due + lagTicks(nt.part, due, nt.note, tpm_), (int32_t)std::min<int64_t>(nt.length, to - due + kPPQ), nt.part, nt.note, v, false, 4};
        ++fillStrokes;
        if (nUsed < 64) used[nUsed++] = due;
        if (rollNote < 0 || nt.note > rollNote) { rollPart = nt.part; rollNote = nt.note; }   // the highest sound: a tek, a snare, the jingles
    }
    if (sec_) for (const ArrNote& nt : sec_->notes) {
        const int64_t at = secStart_ + nt.tick;
        if (at >= from && at < to && nt.part < style_->parts.size() && style_->parts[nt.part].role == ROLE_DRUMS) {
            ++mainStrokes;
            if (rollNote < 0) { rollPart = nt.part; rollNote = nt.note; }
        }
    }
    // a fill sparser than the groove (a riq's fill ending in open strokes) would not sound like an
    // answer: sixteenths on its highest sound, crescendo, where the fill leaves room
    if (fillStrokes <= mainStrokes && rollPart >= 0) {
        const int64_t g16 = to - from <= kPPQ ? kPPQ / 8 : kPPQ / 4;   // 32nds over a beat, 16ths over more
        const int nr = (int)((to - from) / g16);
        for (int k = 0; k < nr && nPend_ < kBandMaxActive; ++k) {
            const int64_t due = from + k * g16;
            bool taken = false;
            for (int u = 0; u < nUsed; ++u) if (std::llabs(used[u] - due) < g16 / 2) taken = true;
            if (taken) continue;
            const float v = clampf((0.4f + 0.45f * (float)k / (float)std::max(1, nr - 1)) * g, 0.02f, 1.f);
            pend_[nPend_++] = {due, (int32_t)(g16 * 9 / 10), (uint8_t)rollPart, (uint8_t)rollNote, v, false, 4};
        }
    }
    for (size_t i = 0; i < style_->parts.size() && i < (size_t)kBandMaxParts; ++i)
        if (style_->parts[i].role == ROLE_DRUMS) suppress((int)i, from, to);
}

void Arranger::answerPhrase() {
    if (!style_ || run_ != ARS_RUNNING || secKind_ != SEC_MAIN || qOn_ || (trOn_ && (double)trTo_ > T_)) return;
    const int64_t bar = style_->barTicks, grid = kPPQ / 2;
    const int64_t now = nowTick();
    if (now < lastAnswerEnd_ + bar) return;   // one answer a bar at most
    const int64_t B = ((now + grid - 1) / grid) * grid;
    const int64_t barEnd = (B / bar + 1) * bar;
    const int64_t rem = barEnd - B;
    const int64_t L = rem <= 2 * kPPQ ? rem : kPPQ;   // to the bar line when it is near, else a beat
    scheduleFillTail(B, B + L);
    // the ANSWER part (the takht's strings) echoes the phrase's last notes in the gap
    const int ap = partWith(LISTEN_ANSWER);
    if (ap >= 0 && motifN_ > 0) {
        int prev = -1;
        for (int i = 0; i < motifN_; ++i) {
            const int pitch = placeInRange(ap, motif_[i] % 12, prev < 0 ? motif_[i] : prev);
            const int32_t len = i == motifN_ - 1 ? kPPQ * 3 / 2 : grid * 9 / 10;
            schedule(ap, pitch, B + i * grid, len, clampf(motifVel_[i] * 0.7f, 0.3f, 0.8f), 3);
            prev = pitch;
        }
        suppress(ap, B, B + motifN_ * grid + kPPQ * 3 / 2);
    }
    lastAnswerEnd_ = B + L;
    ++answers_;
}

void Arranger::control(int n, double spt) {
    const double beat = (double)kPPQ;
    // 1. the player's energy: velocity and density over the last 8 beats, smoothed over a bar
    if (followEnergy_) {
        const double W = 8 * beat;
        int cnt = 0; double sv = 0.0;
        for (int i = 0; i < nHits_; ++i) if (hits_[i].t > P_ - W) { ++cnt; sv += hits_[i].vel; }
        float target = 0.5f;
        if (cnt > 0) {
            const double dens = cnt / 8.0, mv = sv / cnt;
            const double dn = std::max(0.0, std::min(1.0, (dens - 0.5) / 2.5));
            const double vn = std::max(0.0, std::min(1.0, (mv - 0.3) / 0.6));
            const double w = std::min(1.0, cnt / 4.0);   // a note or two is not yet a player
            target = (float)(0.5 + w * (0.5 * dn + 0.5 * vn - 0.5));
        }
        const double dt = (double)n / spt;
        float d = (target - E_) * (float)(1.0 - std::exp(-dt / (double)style_->barTicks));
        // never jumpy: at most 0.15 a bar (the band's gain moves at most 7.5 % a bar)
        const float lim = (float)(0.15 * dt / (double)style_->barTicks);
        E_ += std::max(-lim, std::min(lim, d));
    } else E_ = 0.5f;
    // 2. the band steps up (through a fill) or down by itself when the energy stays there
    if (followEnergy_ && secKind_ == SEC_MAIN && !qOn_ && !(trOn_ && (double)trTo_ > T_)) {
        int want = lift_;
        if (lift_ >= 2) { if (E_ < 0.74f) want = 1; }
        else if (lift_ == 1) { if (E_ > 0.84f) want = 2; else if (E_ < 0.58f) want = 0; }
        else if (lift_ == 0) { if (E_ > 0.68f) want = 1; else if (E_ < 0.26f) want = -1; }
        else if (E_ > 0.38f) want = 0;
        const int64_t bar = style_->barTicks, now = nowTick();
        if (want != lift_ && now - liftAt_ >= 2 * bar && now % bar >= bar / 2) {
            const int target = std::max(0, std::min(3, userVar_ + want));
            lift_ = want; liftAt_ = now;
            if (target != variation_) {
                if (target > variation_ && style_->find(SEC_FILL, variation_)) queueFillLike(SEC_FILL, variation_, target);
                else { qOn_ = true; qKind_ = SEC_MAIN; qIndex_ = target; qTick_ = nextBar(); qEntry_ = 0; }
            }
        }
    }
    // 3. a run (4+ notes within a beat): the band drops back until a beat after it
    int fast = 0;
    for (int i = 0; i < nHits_; ++i) if (hits_[i].t > P_ - beat) ++fast;
    if (fast >= 4) runUntil_ = P_ + beat;
    // 4. a phrase ended (all keys up, half a beat of rest): the band answers in the gap
    if (inPhrase_ && heldCount_ == 0 && P_ - lastOff_ >= beat * 0.5 && P_ - lastOn_ >= beat * 0.75) {
        inPhrase_ = false;
        if (followAnswers_ && phraseNotes_ >= 3 && lastOn_ - phraseStart_ >= beat * 0.9) answerPhrase();
    }
    // 5. a note held for a beat: the ORNAMENT part (the oud) turns around it
    if (followAnswers_ && heldCount_ > 0) {
        const int op = partWith(LISTEN_ORNAMENT);
        for (int k = 0; k < 128 && op >= 0; ++k) {
            if (!((held_[k >> 6] >> (k & 63)) & 1) || ornamented_[k] || P_ - heldSince_[k] < beat) continue;
            ornamented_[k] = true;
            const int64_t g = kPPQ / 4;
            const int64_t at = (nowTick() / g + 1) * g;
            const ArrPart& p = style_->parts[op];
            const int c = placeInRange(op, k % 12, (p.low + p.high) / 2);
            const int seq[4] = {scaleStep(c, 1), c, scaleStep(c, -1), c};
            for (int j = 0; j < 4; ++j) schedule(op, seq[j], at + j * g, j == 3 ? 2 * g : g * 9 / 10, j == 3 ? 0.55f : 0.45f, 2);
            suppress(op, at - g, at + 6 * g);
            break;
        }
    }
}

void Arranger::startTransition() {
    trOn_ = true;
    const int64_t L = modTick_, q16 = kPPQ / 4;
    const int mp = bridgePart();
    int bp = -1;
    for (size_t i = 0; i < style_->parts.size() && i < (size_t)kBandMaxParts; ++i) if (style_->parts[i].role == ROLE_BASS) { bp = (int)i; break; }
    int prev[2] = {-1, -1};
    int64_t from[2] = {INT64_MAX, INT64_MAX}, to[2] = {0, 0};
    int64_t last = L;
    for (int i = 0; i < nModBridge_; ++i) {
        const int32_t b = modBridge_[i];
        const int pc = b & 15, off = ((b >> 4) & 127) - 64, len = std::max(1, (b >> 11) & 63);
        const float vel = (float)((b >> 17) & 127) / 100.f;
        const int voice = (b >> 24) & 1;
        const int part = voice ? bp : mp;
        if (part < 0 || pc > 11) continue;
        const int64_t due = L + (int64_t)off * q16;
        if ((double)due < T_) continue;   // asked late: the part of the bridge already past is left out
        const ArrPart& ap = style_->parts[part];
        const int near = prev[voice] >= 0 ? prev[voice] : (voice ? ap.low + (ap.high - ap.low) / 3 : (ap.low + ap.high) / 2);
        const int pitch = placeInRange(part, pc, near);
        schedule(part, pitch, due, (int32_t)(len * q16 * 19 / 20), vel, 5);
        prev[voice] = pitch;
        from[voice] = std::min(from[voice], due); to[voice] = std::max(to[voice], due + len * q16);
        last = std::max(last, due + len * q16);
    }
    if (mp >= 0 && from[0] < to[0]) suppress(mp, std::min(from[0], nowTick()), to[0]);
    if (bp >= 0 && from[1] < to[1]) suppress(bp, from[1], to[1]);
    // the drums lead into the new maqam: the fill's last beats up to the bar line
    const int64_t grid = kPPQ / 2;
    const int64_t fillFrom = std::max<int64_t>(((nowTick() + grid - 1) / grid) * grid, L - 2 * kPPQ);
    if (fillFrom < L) scheduleFillTail(fillFrom, L);
    trTo_ = last;
}

}  // namespace nigun
