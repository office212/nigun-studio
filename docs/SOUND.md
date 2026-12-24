# Sound: what changed in round 3, and before/after recordings

The verdict on 0.1.9 was "nothing sounds good". This round answered it in four parts: recorded
samples where synthesis sounded cheap, better physical models where no free recordings exist, a
level balance across every preset, and a default chain (reverb, master compressor, limiter) that
flatters instead of drowning or crushing.

**Nobody here can listen.** Every judgement below is a measurement (loudness, true peak, crest
factor, pitch, gain reduction) or a property of the source material (a professional multisampled
recording versus a model). Whether it now *sounds good* is for the phone and the ears: the
before/after files below are there to make that judgement quick.

## 1. Recordings: synthesis alone was not enough for these

This section describes round 3's five packs. Since round 4 the app has 18: the piano in 12 velocity
layers, a recorded drum kit, riq, bendir and mazhar strokes, and some recorded qanun and ney notes.
They are unpacked once into a cache file: see [SAMPLE_SOURCES](SAMPLE_SOURCES.md) and
[PERFORMANCE](PERFORMANCE.md) section 2.

| Pack | Plays | Source | Licence | APK | Memory when loaded |
|---|---|---|---|---|---|
| `piano_grand.nsp` | piano.grand, .bright, .felt, .dark, .stage, .mellow | Salamander Grand Piano V3 (Yamaha C5), Alexander Holm: 30 notes x 4 velocity layers | CC BY 3.0 | 4.4 MB | 54.5 MB |
| `strings_ensemble.nsp` | str.ensemble, str.slow, str.cello | VSCO-2-CE violin and cello sections, sustain with vibrato, looped: 17 notes x 2 layers | CC0 | 1.7 MB | 17.8 MB |
| `percussion.nsp` | drums.acoustic/.tight/.rock/.oriental, perc.darbuka/.riq/.tof/.sagat, klezmer.drums | VCSL: snare, cross-stick, claps, hi-hat (closed/pedal/open), toms, suspended cymbal, tambourines, cowbell, bongos, congas, shaker, claves, **darbuka (doum, tek, ka, slap, pop)**, **frame drums**, **finger cymbals**, cajon; velocity layers and round robins | CC0 | 1.7 MB | 13.3 MB |
| `guitar_nylon.nsp` | gtr.nylon | FreePats Spanish classical guitar, 39 notes | CC0 | 0.8 MB | 9.7 MB |
| `clarinet.nsp` | wind.clarinet.sampled (new) | FreePats clarinet (Tyler and Kaili Dence), 9 notes, looped | CC0 | 0.7 MB | 7.6 MB |

Every file's source URL, author, licence, the exact files used and the processing are in
[THIRD_PARTY_ASSETS.md](../app/src/main/assets/THIRD_PARTY_ASSETS.md); the build scripts in
`scripts/samples/` reproduce the packs from the original downloads. Packs load in the background the
first time a track uses them (decode measured on this host: piano 0.2 s, strings 0.1 s) and are
kept while the app runs; only the packs a project uses take memory.

Drum kits are hybrid: a kit with the percussion pack plays the recorded strokes it has and
synthesises the rest, so every rhythm and step-sequencer row still plays. The **kick, ride, riq,
daf, bendir, mazhar, tabl, poyk** and the darbuka roll stay synthesised: VCSL has no recording of
them (its bass drums are orchestral). The synthesised Arabic strokes (modal models calibrated
against the VCSL darbuka and frame drums, left and right hands, rolls that last as long as their note,
levels matched to the recorded strokes) are described and measured in [PERCUSSION.md](PERCUSSION.md).

**Oud, qanun and ney stay synthesised.** No multisampled oud, qanun or ney with a licence that could
be verified at the source (CC0, or CC BY with clear attribution) was reachable from here, and
nothing whose licence could not be verified was included. Their models were improved instead (2).

The synthesised versions of the replaced presets are still in the app under new ids (piano.modal,
piano.modal.bright, str.ensemble.analog, str.slow.analog, str.cello.analog, gtr.nylon.model,
drums.acoustic.synth); wind.clarinet stays the reed model. Saved projects keep the parameters they
were saved with, so they sound as before until a preset is chosen again.

### The sampler engine (`engine/SampleSet.*`, `KIND_SAMPLED`)

Zones by key and velocity, round robins, sustain loops (crossfaded when the pack is built),
one-shots and choke groups for drums, notes without dampers (the piano's top octaves) ringing
through note-off. Pitch is resampled with 4-point Hermite interpolation from the recording's
*measured* tuning, so every note follows the quarter-tone table exactly, together with bend, glide,
vibrato and trills. Velocity moves smoothly inside a layer from the level of the layer below to its
own. A small early-reflection room gives the mono recordings width; per-hit variation adds a little
level and pitch scatter. Measured (engine tests): pitch error under 0.001 cent for equal-tempered
notes, Rast's half-flat E and a half-semitone bend; no allocation in the audio callback; about 0.8 ms
of host CPU per voice-second for the piano (a physical model costs 2.5-4 ms).

## 2. Models that stay synthesised

- **A room for every model.** The plucked, hammered, bowed and blown models rendered a dry, mono
  voice (left = right) in the middle of the mix. They now get the same early-reflection room as the
  recordings (lutes and santur 0.3, bowed and flutes 0.28, reeds and brass 0.2).
- **Oud, qanun, buzuq, saz, santur: stroke-to-stroke variation.** Each stroke's plectrum position
  (+-12 %), hardness (+-8 %) and decay (+-8 %) vary a little, as a hand never strikes twice alike.
- **Qanun: a sympathetic course** (the open C an octave below) rings with what is played.
- **Ney and flutes: breath.** The air noise was white hiss; it is now coloured by the bore (a band
  around the low partials, rolled off above 7 kHz) and its intensity wanders slowly like a real air
  stream. The rise into the note varies from note to note.
- The tonewheel organ was checked on all 61 keys C2-C7: 8' pitch within 0.01 cent, full
  registration within -1.0/+0.1 dB of the median level (engine test `tonewheel_organ_every_key_sounds`).

## 3. Level balance and the default chain

**Balance.** `PresetLevelTest` plays every preset's typical phrase (five melody notes and a held
chord in its own register, or its own strokes) through the real engine at a 0 dB fader and measures
its loudness (ITU-R BS.1770). Before the balance table the same measurement spread from **-40.1 to
-2.2 LUFS** across the 186 presets (38 LU: a ney 12 LU louder than an oud). Now 176 presets sit at
**-20.0 LUFS +-0.3 LU** (window +-1.5), with the gain stored in each preset (`PresetLevels.kt`, the
GAIN parameter, so it travels with the preset and not with the mixer fader). Ten very spiky presets
(dry drum kits, muted and jazz guitar, harpsichord lute stop, riq, upright bass, combo organ) reach
-1 dBFS peaks before -20 LUFS and are set to that peak instead: -22 to -26 LUFS. No preset clips at
its track output.

**Reverb.** The insert reverbs no longer take the bass (a 180 Hz high-pass on the reverb input), and
sit lower in the presets: room 0.18 -> 0.14, hall 0.30 -> 0.22, church 0.42 -> 0.34. A buffer
indexing bug in the reverb, delay and chorus that could read one sample past the end of the line
(garbage or NaN into the mix, found by AddressSanitizer this round) is fixed, and a track that ever
produces NaN/Inf is now silenced and reset instead of silencing the master.

**Limiter.** The ceiling is now a true-peak ceiling (4x oversampled detection), with 3 ms lookahead
and a program-dependent release (60 ms after isolated peaks, up to 300 ms while it works hard
continuously), so dense passages are held down without pumping. On dense material
(`MixHeadroomTest`, default master chain):

| Passage | Loudness | True peak | Limiter gain reduction: mean / max / time over 1 dB |
|---|---|---|---|
| 7-part band (piano, strings, nylon guitar, bass, drums, darbuka, oud) | -18.6 LUFS | -0.97 dBTP | 0.20 dB / 4.7 dB / 7 % |
| Demo song (6 parts, mastered loud: limiter driven +3 dB) | -15.1 LUFS | -0.97 dBTP | 0.25 dB / 6.1 dB / 8 % |

The demo song's drums sit 3 dB lower (-6 dB fader): the recorded snare and crash have sharper
transients than the synthesised ones, and at -3 dB the limiter held them down 14 % of the time.

## 4. Before/after recordings

The same passages, played by **v0.1.9** (engine and presets of commit 92efa36) and by this round,
through each version's default master chain. 96 kbps MP3, 10-23 s each, `docs/audio/before-after/`.
Rendered by `scripts/demos/render_demos.sh` from the specs written by `SoundDemoSpec`
(`scripts/demos/specs/before.spec` is the frozen v0.1.9 side). The piano recordings contain the
Salamander Grand Piano by Alexander Holm (CC BY 3.0).

Measured on the rendered 24-bit WAVs (ffmpeg ebur128: integrated loudness, true peak, loudness
range; crest = sample peak over RMS):

| Passage | v0.1.9 | This round | What changed |
|---|---|---|---|
| Piano ballad phrase ([before](audio/before-after/piano-before.mp3), [after](audio/before-after/piano-after.mp3)) | -20.6 LUFS, -4.3 dBTP, LRA 8.7, crest 19.7 | -18.8 LUFS, -2.1 dBTP, LRA 8.4, crest 19.2 | modal synthesis -> Salamander recording |
| Strings chord progression ([before](audio/before-after/strings-before.mp3), [after](audio/before-after/strings-after.mp3)) | -12.0, -1.3, 2.7, 14.4 | -13.7, -1.8, 2.3, 14.9 | detuned saws -> violin and cello sections |
| Drum groove with fill ([before](audio/before-after/drums-before.mp3), [after](audio/before-after/drums-after.mp3)) | -19.1, -1.0, 3.9, 21.2 | -16.0, -0.8, 6.5, 18.2 | recorded snare, hats, toms, crash (synthesised kick) |
| Darbuka maqsum ([before](audio/before-after/darbuka-before.mp3), [after](audio/before-after/darbuka-after.mp3)) | -19.8, -2.0, 4.9, 20.7 | -17.8, -2.5, 4.6, 18.4 | recorded doum, tek, ka, slap |
| Oud taqsim, Rast ([before](audio/before-after/oud-before.mp3), [after](audio/before-after/oud-after.mp3)) | -20.0, -9.9, 3.7, 14.8 | -20.7, -10.2, 3.7, 15.0 | model: room, stroke variation |
| Qanun runs, Rast ([before](audio/before-after/qanun-before.mp3), [after](audio/before-after/qanun-after.mp3)) | -15.9, -1.0, 13.1, 19.6 | -18.3, -2.7, 13.3, 19.3 | model: room, variation, sympathetic course, level |
| Ney phrase, Rast ([before](audio/before-after/ney-before.mp3), [after](audio/before-after/ney-after.mp3)) | **-7.5**, -2.8, 5.4, 6.6 | -18.7, -14.6, 3.8, 6.5 | model: coloured breath, room; 11 LU quieter (it was far louder than everything else) |
| Band passage, 7 parts ([before](audio/before-after/band-before.mp3), [after](audio/before-after/band-after.mp3)) | -18.9, -0.8, 2.6, 20.7 | -18.7, -0.9, 2.7, 19.9 | all of the above, balance, chain |
| App demo song ([before](audio/before-after/demo-song-before.mp3), [after](audio/before-after/demo-song-after.mp3)) | -15.0, **-0.4**, 0.8, 17.1 | -15.1, -0.9, 1.1, 16.8 | recorded drum strokes (3 dB lower), true-peak limiter (v0.1.9 went over its -1 dB ceiling between samples) |

Loudness numbers are given so the comparison is fair: when one side is louder, listen at matched
level (the louder one usually seems "better" for that reason alone).

## What waits for the phone

- Listening, on the S25 Ultra's speakers and in headphones: piano, strings, kit, darbuka, and the
  oud/qanun/ney models against the before files.
- How long the first pack takes to load on the phone (0.1-0.2 s per pack on this host) and whether
  the first notes after choosing a sampled preset are ever missed.
- Memory with every pack loaded (18 packs, about 720 MB of samples, read from a cache file instead of
  held in RAM: see [PERFORMANCE](PERFORMANCE.md) section 2).
- The in-app credits line for the piano (CC BY 3.0 requires it; the text is in THIRD_PARTY_ASSETS.md).

## Round 4: the sound chain (reverb spaces, effects, master, output profiles, style balance)

Everything below is measured by tests (engine tests `engine-tests/fx_tests.inc`, JVM tests
`OutputProfileTest`, `StyleLevelTest`, `MixHeadroomTest`). Nobody here has listened to it.

### Reverb: measured spaces by convolution

The reverb send (bus A) now plays a real room's impulse response instead of only the algorithmic
FDN. Space is a master setting (`MasterParam.BUS_A_TYPE`, `audio/ReverbSpace.kt`), default **small
hall**:

| Space | Source (all CC BY 4.0, see THIRD_PARTY_ASSETS.md) | T30 | Kernel memory |
|---|---|---|---|
| 0 Classic | the original 8-line FDN (also plays while a space loads) | ~3.3 s at the default size | none |
| 1 Room | meeting room "Spirit", TU Berlin, KEMAR dummy head | 0.57 s | 0.6 MB |
| 2 Small hall (default) | Brahmssaal, Detmold University of Music (120 seats), dummy head | 1.29 s | 1.2 MB |
| 3 Wedding hall | Konzerthaus Detmold (600 seats, 4600 m3), dummy head, two stage sources | 1.52 s | 1.5 MB |
| 4 Synagogue (stone sanctuary) | St. Nicholas Chapel, Aachen Cathedral, B-format decoded to stereo, decay shortened 4.6 -> 2.8 s | 2.37 s | 2.2 MB |
| 5 Plate | generated in code (four bands of decaying noise, dense from the first ms) | 1.84 s | 2.0 MB |

Honest labels: no measured wedding hall or synagogue with a verifiable free licence was found; the
wedding hall is a concert hall of that size and the synagogue a stone chapel. The responses were
processed by `scripts/ir/build_irs.py` (resampled, trimmed, noise floor replaced by a continuation of
each octave band's measured decay, unit energy); 2.7 MB of float WAV in the APK.

The engine (`engine/Convolver.*`): the send is summed to mono, low-cut at 120 Hz (the reverb never
muddies the bass), pre-delayed (`BUS_A_PREDELAY`, default 12 ms), convolved with the stereo
response by a two-level partitioned FFT convolution (256-sample head blocks; 2048-sample tail blocks
whose work is spread evenly over eight callbacks, so no callback carries a burst), then damped (high
shelf at 4.5 kHz from `BUS_A_DAMP`; 0.45 = as measured) and widened (`BUS_A_WIDTH`). `BUS_A_SIZE`
below 0.7 shortens the decay (an exponential envelope over the partitions) without re-computing
anything. Measured:

- correctness: an impulse in gives the response out within 3.6e-7 (one 256-sample block late, which
  the pre-delay absorbs); random input matches direct convolution within 2e-7 relative at every
  partition seam (256, 2048, the head/tail seam at 4096);
- level: every space's wet signal is within 0.1 dB of the classic reverb's for the same send (pink
  noise), so choosing a space never jumps; tail L/R correlation 0.02-0.44 (stereo, not mono);
- size: the stone space at size 0.2 decays in 1.1 s instead of 2.7 s;
- no allocation in the audio callback, with the band, the convolution, both recordings and switching
  spaces; a space change is click-free: the old space ramps down (S-curve, 20 ms), the convolver takes
  the new response at its next tail boundary while silent, the new space ramps up; the largest
  high-frequency transient across four space changes and two profile switches is within 5.4 dB of a
  steady tone's own (78 dB below the tone).

### Effects without noises

| Effect | Fix | Measured before -> after |
|---|---|---|
| Distortion | 4x oversampled (97-tap Kaiser FIRs, latency 24 samples, dry path delayed to match) | aliasing on a 3.1 kHz sine 19.7 -> 53.5 dB below the harmonics |
| Saturation | 4x oversampled | 31.4 -> 52.9 dB |
| Compressor make-up | glides (20 ms) | zipper noise while the knob moves -37.1 -> -94.4 dB |
| Distortion mix / drive | glide | -50.4 -> -103.1 dB |
| Saturation drive / mix | glide | -49.0 -> -85.4 dB |
| Chorus depth / mix | glide; cubic interpolation of the modulated reads | -38.7 -> -91.0 dB |
| Delay mix / feedback | glide; repeats filtered in the loop (high-pass 120 Hz added to the 6.5 kHz low-pass) | -37.4 -> -92.1 dB |
| Reverb (insert) mix | glide | -38.9 -> -95.6 dB |
| Rotary mix | glide | -43.7 -> -99.8 dB |
| EQ | gain, frequency and Q glide, filters re-computed every 32 samples while moving | -60.5 -> -70.0 dB |

(Zipper noise: energy above 6 kHz, relative to the output, of a 150 Hz sine while the knob jumps
between 0.1 and 0.9 every 4 blocks; the sine has nothing up there.) Silence in gives silence out for
every effect after loud material: -240 dBFS (exact zero) for all but the delay (-176 dBFS) and the
classic reverb (-138 dBFS) after 10 s.

### Master

- **EQ**: the user's shelves plus two fixed, gentle moves: -1 dB at 300 Hz (Q 0.8: a band's parts
  pile up there) and +1 dB of air at 14 kHz (a wide bell).
- **Glue compressor**: unchanged (threshold -12 dB, ratio 1.5, 25/250 ms, automatic make-up).
- **True-peak limiter at -1 dBTP**, rebuilt: the input is band-limited to 20 kHz (8th-order; what lies
  above makes peaks between samples unpredictable), the needed gain is estimated 8x oversampled and
  held at its minimum over the 3 ms lookahead, then averaged over the same window, so the gain reaches
  every peak's need exactly when the delayed peak passes (a guarantee), in a smooth ramp; release
  stays program-dependent (60-300 ms). On hot material driven +3 to +18 dB (noise, 11 kHz sine, fs/4
  sine at 45 degrees, square wave, drum clicks, Nyquist pattern) the output's true peak measured by an
  independent 16x reference is -1.03 to -3.85 dBTP: never over. The previous limiter, measured the same
  way on the same six: +0.38, -0.98, -0.83, -0.77, -0.08 and -1.00 dBTP (over the ceiling in five).
  Cost 4 ms per second of audio.
- **Output profiles** (`MasterParam.OUTPUT_PROFILE`, chosen by `AudioController` from the output
  device): the phone's speaker gets a 4th-order high-pass at 165 Hz, a mono low end (side high-passed
  at 220 Hz), +1.5 dB at 3 kHz and +2 dB into the limiter; headphones, USB, Bluetooth and every other
  external output get the mix untouched. Measured on the demo song: 16.9 dB less energy at 40-120 Hz
  at -0.3 dB overall level. Switching is a 60 ms S-curve cross-fade (click-free, see above); exports
  never use the speaker profile.

### Band and styles at one loudness

`StyleLevelTest` plays every style's Main A over a held C major chord through the real stack (with
the master's compressor and limiter bypassed, so the measurement is linear) and measures BS.1770
loudness. Before: the 25 named styles spread **-5.5 to +7.9 LU** around their median (jazz swing at
-23.0 LUFS, bossa nova at -9.6 LUFS: 13.4 LU apart), all 295 styles (with the 270 rhythm bands) **-8.3
to +14.3 LU**; only 87 of 295 were within +-1.5 LU. Now a per-style gain (`arranger/StyleLevels.kt`,
generated: run the test with `NIGUN_WRITE_STYLE_LEVELS=1`) brings all 295 to the named styles' median,
-17.6 LUFS: measured spread **-1.0 to +0.1 LU** (294 within +-0.5 LU; the one at -1.0 LU, the jazz
ballad ride band, needs more boost than the mixer's +6 dB fader allows). Between styles the
measurement clears the reverb tails and selects Main A explicitly, so it does not depend on what
played before. The check runs the 25 named
styles and every 9th rhythm band against +-1.5 LU. Instruments were already balanced (PresetLevels,
-20 LUFS +-0.3), so changing instrument or style no longer jumps.

The band now also plays in one room: every part sends to the reverb space by role (drums 0.08, bass
0.02, chords 0.14, pad 0.22, phrases 0.18, the Play screen's instrument 0.16; `arranger/BandMix.kt`);
the presets' own insert reverbs stay. A recorded take's tracks get the same volume (with the style
gain), pan and send, so the recording sounds like what was heard.

### What waits for the phone

- Listening to the five spaces against the classic reverb, on the speaker and in headphones.
- The speaker profile on the S25 Ultra's own speakers (does 165 Hz suit them? the corner is one
  constant, `spkHp_` in Renderer.cpp).
- CPU on the phone (`docs/PERFORMANCE.md`: measured here on the host only).
