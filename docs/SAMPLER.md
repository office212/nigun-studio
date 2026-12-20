# The sampled-instrument engine (round 4)

What `KIND_SAMPLED` (and the recorded strokes of the drum kits) does with a sample pack, what each
behaviour was measured to do, and how to build packs that use it. Code: `engine/SampleSet.*` (packs,
memory), `engine/Instrument.cpp` (voices). Tests: `engine-tests/sampler_tests.inc`. Nothing was
listened to: every line below is a measurement.

## Playback

**Velocity layers crossfade.** Adjacent velocity layers of the same keys overlap by up to +-8 velocity
units around their boundary (automatically for every pack; explicitly in format v2). Two things make the
fade smooth:
- *Phase alignment.* Two layers of one note are separate recordings, and can be half a period apart: the
  piano's C5 layers 3 and 4 correlate at -0.77 as recorded (they cancel in a crossfade: -4.7 dB) and
  at +0.99 after a 42-sample shift. When a pack loads, every crossfading pair is aligned by FFT
  cross-correlation (within +-0.6 period) and each layer gets a start shift of a few ms.
- *A crossfade law from the measured correlation* rho of the aligned pair: the power of a*A + b*B is
  a^2 + b^2 + 2 rho a b, so the gains are scaled to keep it constant (linear for identical waveforms,
  equal power for unrelated ones). Each layer's velocity curve also continues past its own range, so the
  two levels meet on one line.

| Velocity 1..127, one note per velocity | largest level step between neighbours | largest brightness step |
|---|---|---|
| Piano C3: without crossfade / with | 0.81 dB / **0.21 dB** | 25.9 % / **1.8 %** |
| Piano C4 | 0.73 dB / **0.18 dB** | 21.2 % / **1.3 %** |
| Piano C5 | 1.24 dB / **0.28 dB** | 16.5 % / **1.5 %** |
| Synthetic 4 layers (levels matched by the pack) | 0.39 / 0.39 dB, never falling as velocity rises | 71.5 % / **5.2 %** |

**Round robins and hit-to-hit variation.** Round robins are picked at random, never the same recording
twice in a row on a key (16 hits on 4 round robins: no repeat, all 4 used). On top of that every stroke
varies: level +-1.5 dB x amount, pitch +-10 cents (drums) / +-4 cents (melodic) x amount, a tone tilt of
+-2 dB above 2.5 kHz, and for one-shots a start point up to 0.5 ms later. Drums use a fixed amount (0.6);
melodic instruments the preset's K4. Measured on 16 equal hits: level spread 1.8 dB, pitch spread 11
cents, neighbouring hits never identical (correlation 0.004 with round robins, 0.993 for one
recording; the bundled darbuka and snare strokes 0.07-0.97).

**Release.** Note-off starts an exponential release (measured within 0.13 dB of a straight line in dB);
low notes release a little longer (x0.75 .. x1.5 from the key); voices end below -100 dB, never with a
cut (last 5 ms at -99 dB under the held level). A one-shot whose recording ends at full level is faded
over its last 4 ms by the engine. **Release samples** (v2 `TRIG_RELEASE`) play at note-off, quieter by
`rtDecay` dB per second the note was held (measured 9.0 dB for 6 dB/s over 1.5 s); with the sustain
pedal they play when the pedal lets the note go.

**Legato (mono tracks).** A note that starts while the previous one is held hands over: the new
recording starts past its attack (its legato offset), at the old note's pitch, fading in while the old
one fades out (equal power, 35-200 ms from GLIDE), and both glide to the new pitch (GLIDE, 40 ms when 0).
The envelope and the vibrato carry on. Measured: no new attack (5 ms envelope 1.06 x the sustain,
against 1.93 x for a detached note), no click, glide on pitch within 0.05 cent. A recorded legato onset
(v2 `TRIG_LEGATO`) replaces the hand-over when the pack has one. The physical models (violin, kamancheh,
ney) keep sounding through a legato note (0.70 / 0.86 of the sustain level in the first 50 ms, against
0.15 / 0.01 detached).

**Vibrato grows in.** With LFO_DELAY d: nothing for d/2, then a smooth rise over about d; the rate
settles from 12 % slower. Measured (40 cents, d = 0.5 s): 0.0 cents in the first 0.2 s, 21 cents at
0.4-0.6 s, 39.4 cents after 1 s, and still 39.4 cents after a legato note.

**Sustain pedal and sympathetic strings.** The pedal holds notes as on a piano; for packs with dampers
(`PACK_DAMPERS`, or any pack with undamped zones like the piano's top octaves), 48 comb "strings"
(A1..G#5, tuned to the maqam) ring with what is played while the pedal is down, except the string of a
note that is itself sounding. Amount: track parameter SYMPATHY (default 0.3). Measured: after a short
note under the pedal the strings ring 37 dB under the note (466 Hz partial 48 dB under); they add 1.9 dB
to a long note's pedalled tail; pedal up damps them in ~0.1 s; 0.6-0.9 % of one host core while active.
Pedal-down/up noises (v2 `TRIG_PEDAL_DOWN/UP`) play when a pack has them.

**Quarter tones.** The zone whose root is nearest the *tuned* pitch plays (an E half-flat nearer D#
uses the D# recording). Rast's E half-flat is 50.02 / 49.97 / 50.00 cents under E on the recorded piano,
strings and clarinet (measured at the same moments of the recording). The largest shift any bundled
pack needs to reach a key or quarter tone inside its range: piano 2.50, strings 2.49, guitar 2.52,
clarinet 2.66 semitones (histograms in the test output). Shifts up to 2.7 semitones keep 20 kHz content
under Nyquist (no aliasing); the clarinet's 9 recordings are the sparsest, and denser zones would help
its timbre most.

**Voice stealing.** 64 sounding voices per track; beyond that the quietest released voice goes first,
then pedal-held, then held ones, oldest first, and a voice in its first 50 ms only when nothing else can.
A stolen voice fades over 6 ms (equal power) in one of 32 spare slots. Measured: 200 overlapping notes
-> 64 steals, none in an attack, none cut short, clickiness 0.0007 (4th-difference spike / peak; a cut
gives ~1); 40 notes at once over 50 sounding -> 26 steals at the same instant, all faded, 0.0019. The
same key struck again fades its previous note over 60 ms instead of restarting it.

**The first note.** A track whose pack is not loaded yet plays a light synthesised stand-in (a struck
or sustained tone, by pack) from the first callback; a held stand-in note crossfades into the recording
when the pack arrives (80 ms), and later notes play the recording. Measured: first 4 ms callback audible,
no silent callback, hand-over click-free (0.0012). Through the app: a pack unloaded by onTrimMemory and
chosen again sounds in its first 4 ms block (0.067 peak) and never goes silent while it loads.

No allocation on the audio thread in any of these paths (counted by the tests).

## Building packs for it (format v2)

`scripts/samples/nsp.py` writes v2 automatically when a v2 field is used (`write_pack(..., version=None)`);
the fields are documented in `Zone` and at the top of `engine/SampleSet.h`. Version-1 packs load as before.

- **More velocity layers**: give adjacent layers the same key range and contiguous velocities
  (`lovel`/`hivel`); the engine crossfades and phase-aligns them. Set `vel_lo` of each layer so that its
  bottom matches the top of the layer below (the level curve is continuous then). Explicit overlaps:
  `xf_in_hi` / `xf_out_lo`.
- **Round robins**: `rr_count`/`rr_index` on zones with the same key and velocity range.
- **Release samples**: zones with `trigger=TRIG_RELEASE` (key range, velocity range), `rt_decay` dB/s,
  usually `flags=FIXED_PITCH` for noises; `encode_pcm()` (lossless "NPCM" stream) for short noises and
  sharp transients that Vorbis would smear.
- **Legato onsets**: `trigger=TRIG_LEGATO` zones keyed by the destination note.
- **Pedal noises**: `TRIG_PEDAL_DOWN` / `TRIG_PEDAL_UP`.
- **Start points**: `offset` (trimmed pre-roll), `offset_rand` (random extra per note), `legato_offset`.
- **Pianos**: `flags=PACK_DAMPERS` in `write_pack` turns on the sympathetic strings.
- A new pack id goes into `kPacks` in `engine/SampleSet.cpp` (asset name and stand-in kind) and
  `SampleSetIds` in `instruments/Presets.kt` (ids are stored in projects: append only).

Size: the APK keeps the compressed streams; the phone keeps the decoded PCM in its cache directory
(about 11x the Ogg size) and only the parts in use in RAM (docs/PERFORMANCE.md).
