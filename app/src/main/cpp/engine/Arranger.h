// Arranger keyboard band: plays a style (drums, bass, chords, pad, phrases) on its own clock and
// re-maps every pitched pattern note to the chord the left hand holds. Runs on the audio thread
// inside Renderer::process, before the tracks render; its notes go to the reserved band slots
// 56..63 sample-accurately. CONTRACT with app/src/main/java/studio/nigun/arranger/ArrangerApi.kt
// (command ids, state layout, slots) and StyleEncoder.kt (the style blob below).
//
// Style blob (little endian), version 1:
//   u32 magic 'NSTY' (0x5954534E), u32 version = 1
//   u16 beatsPerBar, u16 beatUnit
//   u8 flags (1 = chordFollow, 2 = rubato, bits 2-3 = the ending's ritardando: 0 none, 1 slight (8 %),
//     2 broad (18 %), 3 classical (30 %: the last bar's tempo), 16 = qafla: the ending lands on the
//     maqam's tonic whatever chord is held), u8 nParts (<= 8), u8 nSections, u8 feel
//     (feel: humanisation amount in percent, 0 = none: notes exactly on the grid)
//   nParts x  { u8 role (PartRole ordinal), u8 low, u8 high, u8 lag
//     (lag: bit 7 set = this part's own delay behind the grid in ms (bits 0-4, at most 25);
//      clear = the role's default; bits 5-6 = how the part listens to the player (ArrListen)) }
//   nSections x { u8 kind (SectionKind ordinal), u8 index, u16 bars,
//                 nParts x { u32 count, count x { i32 tick, i32 length, u8 note, f32 velocity } } }
// Pitched patterns are written over C major 7 in C; drum notes are never transposed.
// Several MAIN sections with the same index (and bar count) are ALTERNATES: each time the band enters
// (or repeats) that main, every part independently picks one of them (deterministic per main cycle,
// never the same twice in a row), so the band does not loop one block.
// The project's scale (for maqam styles) comes separately with ARR_SCALE.
//
// The band listens to the player (round 6): the Play screen's own instrument (slot 55) reports its
// notes (Renderer::handleLive -> playerNote; offline: ARR_PLAYER). From them the band
// - follows the player's ENERGY (velocity and note density over the last 8 beats, smoothed over a
//   bar): its velocities rise and fall (x0.75 .. x1.25), it thins its ghost notes when the player is
//   quiet, and it steps the main up (through a fill) or down by itself when the energy stays high or
//   low; a player who plays nothing leaves the band exactly as written (energy 0.5 = neutral);
// - ANSWERS a phrase: a phrase (3+ notes over a beat or more) followed by a rest gets a short drum
//   fill in the gap (the variation's own fill, its last beats, from the next eighth); parts that
//   ANSWER echo the phrase's last notes there;
// - drops back for a RUN (4+ notes within a beat): the band's own melodic phrases rest, chords soften;
// - listening parts (ArrListen): FOLLOW plays the player's melody in heterophony a 48th behind (about 50 ms)
//   (the takht's qanun), ANSWER echoes phrases (the strings), ORNAMENT turns around a held note (the oud).
// A modulation with a staged bridge (ARR_STAGE 13) is a TRANSITION, not a switch: pivot notes shared
// by both maqamat before the bar line, a drum fill into it, the new jins after it, the bass walking.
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
    ARR_MODULATE = 11,   // a: new root, b: new scale mask; staged tuning/chord (ARR_STAGE) go with it; at the next bar line (now if not running)
    ARR_STAGE = 12,      // a: 0..11 pitch class, b: cents x 100 for the next ARR_MODULATE; a = 12: b = packed chord the band takes with it
    ARR_TUNE_CLEAR = 13, // the project's tuning changed by hand: drop the modulation's tuning
    ARR_PLAYER = 14,     // a player note (offline / tests; live notes come from the renderer): a = note (-1 = all off), b = velocity x 1000 (0 = note off)
    ARR_FOLLOW = 15,     // a: bit 0 = the band follows the player's energy, bit 1 = it answers phrases (fills, echoes, heterophony); default 3
};
// ARR_STAGE a = 13: one bridge note of the next modulation, b packed:
//   bits 0-3 pitch class, 4-10 position in 16ths from the landing bar line + 64, 11-16 length in 16ths,
//   17-23 velocity x 100, bit 24 = the bass voice (else the melodic voice: the first phrase part)
enum ArrListen : uint8_t { LISTEN_NONE = 0, LISTEN_FOLLOW = 1, LISTEN_ANSWER = 2, LISTEN_ORNAMENT = 3 };
// ArrangerApi.ST_*
enum ArrStateIndex {
    AST_RUNNING = 0, AST_SECTION_KIND, AST_SECTION_INDEX, AST_NEXT_KIND, AST_NEXT_INDEX, AST_BAR, AST_BEAT,
    AST_CHORD, AST_VARIATION, AST_TRANSPORT_LINKED, AST_MODULATIONS,
    AST_ENERGY,          // the player's energy as the band follows it, x 1000 (500 = neutral)
    AST_LIFT,            // variations the band moved by itself (+4: 4 = none, 5 = one up, 3 = one down)
    AST_ANSWERS,         // phrases the band has answered (counter)
    AST_TRANSITION,      // 1 while a modulation's transition plays
    AST_RUN,             // 1 while the player plays a run (the band drops back)
    AST_COUNT = 16,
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
struct ArrPart { uint8_t role = ROLE_DRUMS, low = 0, high = 127; uint8_t coreUsed = 0; /* bits: written C, E, G, B */ uint8_t lag = 0; uint8_t listen = LISTEN_NONE; };

struct ArrStyle {
    int beatsPerBar = 4, beatUnit = 4;
    bool chordFollow = true, rubato = false;
    int ritLevel = 0;                 // the ending's ritardando (flags bits 2-3)
    bool qafla = false;               // the ending lands on the maqam's tonic
    int feel = 0;                     // humanisation amount, percent (0 = none)
    int64_t beatTicks = kPPQ, barTicks = kPPQ * 4;
    std::vector<ArrPart> parts;
    std::vector<ArrSection> sections;
    std::vector<int> alts[4];         // per main index: the sections that are its alternates (first = the one find() gives)
    mutable ArrSection mixed;         // the main as the band plays it: one alternate per part (audio thread; reserved at parse)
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

    // the tuning a modulation brought (cents per pitch class), or null: the song's tuning applies
    const float* tuningOverride() const { return tuneOn_ ? tune_ : nullptr; }
    void clearTuningOverride() { tuneOn_ = false; }
    // frames until a queued modulation lands (-1 none); the renderer cuts its slice there so the
    // new tuning starts exactly on the bar
    int framesUntilModulation(double spt) const;
    // humanisation timebase for offline arranging (one frame = one tick): ticks per millisecond
    void setTicksPerMs(double tpm) { fixedTpm_ = tpm; }
    // the player's instrument (slot 55): a note began (on) or ended; audio thread
    void playerNote(int note, float vel, bool on);
    void playerAllOff();
    // the band's own tempo factor (1 = the song's tempo; below 1 in an ending's ritardando)
    double rate() const { return rate_; }
    void setRitardando(bool on) { ritOn_ = on; }

private:
    struct Active { int64_t end; int16_t sounding; uint8_t part, written; float vel; };   // written 255: a direct note (absolute pitch)
    struct Pend { int64_t due; int32_t length; uint8_t part, note; float vel; bool direct; uint8_t tag; };   // a humanised (or scheduled) note waiting for its moment
    void apply(int cmd, int a, int b);
    void startBand(bool intro, int introIndex);
    void stopNow(int frame);
    void releaseAll(int frame);
    void enterSection(const ArrSection* s, int kind, int index, int64_t startTick, int64_t entryPos);
    void enterMain(int index, int64_t startTick, int64_t entryPos);
    void applyModulation();
    int lagTicks(int part, int64_t tick, int note, double tpm) const;
    float humanVel(int part, int64_t tick, int note, float vel) const;
    void queueFillLike(int kind, int index, int target);
    void setChord(int packed);
    void computeMaps();
    void strikeRubato();
    void noteOn(int part, int written, float vel, int64_t end, int frame);
    void noteOnDirect(int part, int pitch, float vel, int64_t end, int frame);
    // listening
    void control(int n, double spt);
    void resetPlayer();
    float shape(int part, int written, float vel, int64_t tick) const;
    void answerPhrase();
    void scheduleFillTail(int64_t from, int64_t to);
    void schedule(int part, int pitch, int64_t due, int32_t length, float vel, uint8_t tag);
    void suppress(int part, int64_t from, int64_t to);
    int partWith(int listen) const;
    int bridgePart() const;
    int placeInRange(int part, int pc, int near) const;
    int scaleStep(int note, int dir) const;
    void startTransition();
    int64_t nowTick() const { return (int64_t)std::ceil(T_ - 1e-9); }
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

    int mainCount_ = 0;              // mains entered since the band started (seeds the alternates)
    int altPrev_[kBandMaxParts];     // the alternate each part played last
    static constexpr int kAltBars = 16;
    int altPrevBar_[kBandMaxParts][kAltBars];   // ... per bar of the main
    Pend pend_[kBandMaxActive];
    int nPend_ = 0;
    double tpm_ = 1.92, fixedTpm_ = 0.0;   // ticks per millisecond (from the slice's samples per tick)
    bool modOn_ = false; int64_t modTick_ = 0; int modRoot_ = 0, modMask_ = 0, modChord_ = -1;
    float stage_[12]; bool staged_ = false; int stageChord_ = -1;
    float modTune_[12]; bool modTuneSet_ = false;
    float tune_[12]; bool tuneOn_ = false;
    int modulations_ = 0;
    int chord_ = -1;                 // packed root | type << 4 | bass << 12
    int scaleRoot_ = 0, scaleMask_ = 0;
    int8_t delta_[kBandMaxParts][12];

    // ---- listening (round 6)
    double P_ = 0.0;                 // the player's clock in ticks (runs while the band is stopped too)
    struct Hit { double t; float vel; uint8_t note; };
    Hit hits_[64]; int nHits_ = 0, hitHead_ = 0;
    uint64_t held_[2] = {0, 0}; int heldCount_ = 0;
    double heldSince_[128]; bool ornamented_[128];
    double lastOn_ = -1e18, lastOff_ = -1e18, phraseStart_ = 0.0;
    bool inPhrase_ = false; int phraseNotes_ = 0;
    uint8_t motif_[4]; float motifVel_[4]; int motifN_ = 0;
    bool followEnergy_ = true, followAnswers_ = true;
    float E_ = 0.5f;                 // smoothed energy (0.5 = neutral)
    int lift_ = 0, userVar_ = 0;
    int64_t liftAt_ = -(int64_t)1 << 40;
    double runUntil_ = -1e18;
    int64_t supFrom_[kBandMaxParts], supTo_[kBandMaxParts];   // a part's pattern rests here (answers, ornaments, bridges)
    int64_t lastAnswerEnd_ = -(int64_t)1 << 40;
    int answers_ = 0;
    int64_t followDue_ = -1;         // the pending heterophony note's moment
    int followNote_ = -1;            // the player note the heterophony is on
    double rate_ = 1.0;              // ritardando factor
    bool ritOn_ = true;
    // modulation transition
    int32_t stageBridge_[24]; int nStageBridge_ = 0;
    int32_t modBridge_[24]; int nModBridge_ = 0;
    bool trOn_ = false; int64_t trTo_ = 0;
    Active act_[kBandMaxActive];
    int nAct_ = 0;
    BandEvent ev_[kBandMaxParts][kBandMaxEvents];
    int evCount_[kBandMaxParts];
    std::atomic<int> st_[AST_COUNT];
};

}  // namespace nigun
