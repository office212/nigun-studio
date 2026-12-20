// Arranger keyboard band: plays a style (drums, bass, chords, pad, phrases) on its own clock and
// re-maps every pitched pattern note to the chord the left hand holds. Runs on the audio thread
// inside Renderer::process, before the tracks render; its notes go to the reserved band slots
// 56..63 sample-accurately. CONTRACT with app/src/main/java/studio/nigun/arranger/ArrangerApi.kt
// (command ids, state layout, slots) and StyleEncoder.kt (the style blob below).
//
// Style blob (little endian), version 1:
//   u32 magic 'NSTY' (0x5954534E), u32 version = 1
//   u16 beatsPerBar, u16 beatUnit
//   u8 flags (1 = chordFollow, 2 = rubato), u8 nParts (<= 8), u8 nSections, u8 reserved
//   nParts x  { u8 role (PartRole ordinal), u8 low, u8 high, u8 reserved }
//   nSections x { u8 kind (SectionKind ordinal), u8 index, u16 bars,
//                 nParts x { u32 count, count x { i32 tick, i32 length, u8 note, f32 velocity } } }
// Pitched patterns are written over C major 7 in C; drum notes are never transposed.
// The project's scale (for maqam styles) comes separately with ARR_SCALE.
#pragma once
#include <atomic>
#include <cstdint>
#include <string>
#include <vector>
#include "Common.h"

namespace nigun {

constexpr int kLiveSlot = 55;        // the Play screen's own instrument (right hand, left-hand voice)
constexpr int kBandFirstSlot = 56;   // band part i plays on slot 56 + i
constexpr int kBandMaxParts = 8;
constexpr int kBandMaxEvents = 256;  // per part and slice
constexpr int kBandMaxActive = 256;  // pattern notes in progress

enum ArrRole : uint8_t { ROLE_DRUMS = 0, ROLE_BASS = 1, ROLE_CHORD = 2, ROLE_PAD = 3, ROLE_PHRASE = 4 };
enum ArrSectionKind : uint8_t { SEC_INTRO = 0, SEC_MAIN = 1, SEC_FILL = 2, SEC_BREAK = 3, SEC_ENDING = 4 };

// ArrangerApi.CMD_*
enum ArrCommand {
    ARR_START = 1, ARR_STOP = 2, ARR_VARIATION = 3, ARR_FILL = 4, ARR_BREAK = 5, ARR_SYNC_START = 6,
    ARR_CHORD = 7, ARR_LINK_TRANSPORT = 8, ARR_TEMPO_FOLLOW = 9, ARR_SCALE = 10,
};
// ArrangerApi.ST_*
enum ArrStateIndex {
    AST_RUNNING = 0, AST_SECTION_KIND, AST_SECTION_INDEX, AST_NEXT_KIND, AST_NEXT_INDEX, AST_BAR, AST_BEAT,
    AST_CHORD, AST_VARIATION, AST_TRANSPORT_LINKED, AST_COUNT = 16,
};
enum ArrRunState { ARS_STOPPED = 0, ARS_RUNNING = 1, ARS_WAIT_SYNC = 2, ARS_RUBATO = 3 };

// Chord qualities, same order as studio.nigun.arranger.ChordType (checked by ChordTableTest).
struct ChordDef {
    const char* name;
    int8_t intervals[6];   // -1 terminated
    int8_t core[4];        // root, third, fifth, seventh relative to the root (-1 = absent)
    int8_t scale[7];       // chord scale; degree k replaces C-major degree k of the written pattern
};
extern const ChordDef kChordDefs[];
extern const int kChordTypeCount;
constexpr int kChordRootType = 19;   // ChordType.ROOT

struct ArrNote { int32_t tick, length; uint8_t part, note; float vel; };
struct ArrSection {
    uint8_t kind = SEC_MAIN, index = 0;
    int32_t bars = 1;
    int64_t length = 0;               // ticks
    std::vector<ArrNote> notes;       // all parts, sorted by tick
};
struct ArrPart { uint8_t role = ROLE_DRUMS, low = 0, high = 127; uint8_t coreUsed = 0; /* bits: written C, E, G, B */ };

struct ArrStyle {
    int beatsPerBar = 4, beatUnit = 4;
    bool chordFollow = true, rubato = false;
    int64_t beatTicks = kPPQ, barTicks = kPPQ * 4;
    std::vector<ArrPart> parts;
    std::vector<ArrSection> sections;
    const ArrSection* find(int kind, int index) const;
    static ArrStyle* parse(const uint8_t* data, size_t size, std::string* err);
};

struct BandEvent { int32_t frame; uint8_t on; uint8_t note; float vel; };

class Arranger {
public:
    Arranger();
    // ---- audio thread
    void setStyle(const ArrStyle* s);            // adopted at the next beginSlice (notes released)
    void command(int cmd, int a, int b);         // queued, applied at the next beginSlice
    void beginSlice();                           // clears this slice's events, applies commands
    int framesUntilLink(double spt) const;       // -1 none; 0 = start the transport now; >0 cut the slice there
    int64_t linkTick() const { return linkTick_; }
    void linkDone() { linkPending_ = false; }
    void run(int n, double spt);                 // advances the band clock over n frames, emits events
    bool ownsSlot(int slot) const { return style_ && slot >= kBandFirstSlot && slot < kBandFirstSlot + (int)style_->parts.size(); }
    int eventCount(int part) const { return evCount_[part]; }
    const BandEvent* events(int part) const { return ev_[part]; }
    int state(int i) const { return st_[i].load(std::memory_order_relaxed); }
    const ArrStyle* style() const { return style_; }
    double clock() const { return T_; }

    // pure mapping (also used by the tests): the sounding pitch of a written pattern note
    // for chord (root, type, bass), or -1 when no chord is held.
    int mapNote(int part, int written) const;

private:
    struct Active { int64_t end; int16_t sounding; uint8_t part, written; float vel; };
    void apply(int cmd, int a, int b);
    void startBand(bool intro, int introIndex);
    void stopNow(int frame);
    void releaseAll(int frame);
    void enterSection(const ArrSection* s, int kind, int index, int64_t startTick, int64_t entryPos);
    void queueFillLike(int kind, int index, int target);
    void setChord(int packed);
    void computeMaps();
    void strikeRubato();
    void noteOn(int part, int written, float vel, int64_t end, int frame);
    void emit(int part, int frame, bool on, int note, float vel);
    void publish();
    int64_t nextBar() const;

    const ArrStyle* style_ = nullptr;
    bool styleChanged_ = false;
    struct Cmd { int cmd, a, b; };
    Cmd cmds_[64];
    int nCmds_ = 0;

    int run_ = ARS_STOPPED;
    double T_ = 0.0;                 // band clock (ticks since the band started; bar lines at multiples of barTicks)
    const ArrSection* sec_ = nullptr;
    int secKind_ = SEC_MAIN, secIndex_ = 0;
    int64_t secStart_ = 0;
    size_t idx_ = 0;
    int variation_ = 0, fillTarget_ = 0;
    bool qOn_ = false; int qKind_ = 0, qIndex_ = 0; int64_t qTick_ = 0, qEntry_ = 0;
    int syncIntro_ = 0;
    bool linkPending_ = false; int64_t linkTick_ = 0;

    int chord_ = -1;                 // packed root | type << 4 | bass << 12
    int scaleRoot_ = 0, scaleMask_ = 0;
    int8_t delta_[kBandMaxParts][12];

    Active act_[kBandMaxActive];
    int nAct_ = 0;
    BandEvent ev_[kBandMaxParts][kBandMaxEvents];
    int evCount_[kBandMaxParts];
    std::atomic<int> st_[AST_COUNT];
};

}  // namespace nigun
