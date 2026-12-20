# Third-party assets

## hand_landmarker.task

- What: MediaPipe Hand Landmarker model bundle (float16): a palm detector plus a 21-point hand
  landmark model, used on the device for the camera "air instruments".
- Source URL: https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/latest/hand_landmarker.task
- Downloaded: 2026-12-18
- Size: 7,819,105 bytes
- SHA-256: `fbc2a30080c3c557093b5ddfc334698132eb341044ccee322ccf8bcf3607cde1`
- Contents: `hand_detector.tflite`, `hand_landmarks_detector.tflite`
- Licence: Apache License 2.0 (Google LLC, MediaPipe), as published with the model on
  https://ai.google.dev/edge/mediapipe/solutions/vision/hand_landmarker (see its model card).
  Apache-2.0 is compatible with distribution inside this MIT-licensed app; the licence text is at
  https://www.apache.org/licenses/LICENSE-2.0
- Runtime: loaded by `com.google.mediapipe:tasks-vision` (Apache-2.0). The model runs entirely on
  the phone; the app has no INTERNET permission and never stores or sends camera images.

To verify the file: `sha256sum app/src/main/assets/hand_landmarker.task`

## Sample packs (`samples/*.nsp`)

Recorded instruments, bundled as Nigun sample packs: a zone table plus one Ogg Vorbis stream per
sample (format in `app/src/main/cpp/engine/SampleSet.h`), decoded on the phone by stb_vorbis
(below). Every pack is built by a script in `scripts/samples/` from the original files, so the
selection and processing below can be reproduced exactly. Only material whose licence could be
verified from the source itself is included; the research behind each choice (and what was rejected
and why) is in `docs/SAMPLE_SOURCES.md`. Packs are 48 kHz, 16-bit after decoding; mono unless noted.

Licence texts: `licenses/CC0-1.0.txt`, `licenses/CC-BY-3.0.txt`, `licenses/CC-BY-4.0.txt`, and the
source READMEs carrying the licence statements (`licenses/SalamanderGrandPiano-README.txt`,
`licenses/MuldjordKit-README.txt`).

**Credits that must be shown** (CC BY): "Piano: Salamander Grand Piano V3 by Alexander Holm, CC BY 3.0
(modified: mono, trimmed, re-encoded)" and "Drum kit: MuldjordKit by Lars Muldjord (DrumGizmo; FreePats
stereo edition by roberto@zenvoid.org), CC BY 4.0 (modified: selected hits, trimmed, levelled,
re-encoded)". Both are in the app's About screen (`ab_sounds_desc`, English and Hebrew), in the README
and here. Four Freesound recordings are CC BY 4.0 too and are credited the same way: "Aluminium
doumbek by pjcohen (Freesound pack 23315)", "Riq rhythm by musicbrain (Freesound 394882)" and "Mazhar by
Metzik (Freesound 244152)" and "Ney scale of Huzzam makam by ajaysm (Freesound 194637)", all CC BY 4.0, modified (cut into strokes, trimmed, re-encoded). The CC0
sources are credited there too, though they do not require it.

Common processing (`scripts/samples/melodic.py` for the melodic packs): decode to 48 kHz (soxr
resampler), mono average (stereo kept where noted), start trimmed to the onset, DC and sub-15 Hz rumble
removed, 0.5-3 ms fade-in; each file's pitch measured (YIN, harmonic-series fit for the octave) and the
build stops if a file does not sound at the key it is mapped to; the measured tuning goes into its
zone so the engine plays the exact requested pitch; sustained notes get a loop with a baked
equal-power crossfade; plucked and struck notes keep their decay to -55..-62 dB (or a per-pack length)
with an exponential fade that continues it; notes evened out across the keyboard (at most +-6 dB) while
softer layers keep their recorded distance to the loudest; Ogg Vorbis q4 (piano q5).
Sustained notes also carry a measured legato offset (where a tied note enters the recording, past its
attack); release noises are release-trigger zones of pack format 2 (`docs/SAMPLER.md`).

| Pack | Source (author) | URL | Licence | Files used | Specific processing |
|---|---|---|---|---|---|
| piano_grand.nsp | Salamander Grand Piano V3, Yamaha C5 (Alexander Holm) | https://freepats.zenvoid.org/Piano/SalamanderGrandPiano/SalamanderGrandPianoV3+20161209_48khz24bit.tar.xz (also https://archive.org/details/SalamanderGrandPianoV3) | CC BY 3.0 (README in the archive: "Licence: CC-by http://creativecommons.org/licenses/by/3.0/ Author: Alexander Holm") | `48khz24bit/{A0,C1,D#1,F#1,A1 ... A7,C8}v{1,2,4,6,7,8,9,10,11,12,14,16}.wav`: 30 notes x 12 of 16 layers = 360 files; release: `harmS*`, `harmL*` (A0-D#6, 46 files) and `rel1..rel88` (one per note used, 30); `pedalD1/D2`, `pedalU1/U2` | velocity ranges from the SFZ's own layer bounds with +-8 crossfades; tails to -62 dB or 11 s (bass) .. 4 s (top), exponential fade; one global gain; tuning capped at +-25 cents; F#6 up undamped; release zones = harmS/harmL (-4 dB) + that key's rel noise (-37 dB), rt_decay 6-9 dB/s; pedal zones -20/-19 dB; q5 |
| strings_ensemble.nsp | VS Chamber Orchestra: Community Edition (Versilian Studios LLC: Sam Gossner, Simon Dalzell; cutting Elan Hickler) | https://github.com/sgossner/VSCO-2-CE | CC0 1.0 (repository LICENSE) | `Strings/Violin Section/susVib/VlnEns_susVib_{G2,A2,B2,D3,F#3,A3,C4,E4,G4,B4,D5}_v{1,2}.wav`, `Strings/Cello Section/susvib/susvib_{C1,E1,G1,B1,D2,F2}_v{1,3}_1.wav` | unchanged from round 3 (`build_strings.py`) |
| violin_solo.nsp | VSCO-2-CE, Solo Violin | same | CC0 1.0 | `Strings/Solo Violin/Arco Vib/LLVln_ArcoVib_{G3,A3,C4,E4,G4,A4,C5,E5,G5,A5,C6,E6,G6,A6,C7}_{p,f}.wav` (30) | loop >= 1 s with 0.2 s crossfade; soft layer raised to 15 dB under the loud one (recorded 20 dB under) |
| strings_pizz.nsp | VSCO-2-CE, Cello Section pizzT and Violin Section Pizz | same | CC0 1.0 | `Strings/Cello Section/pizzT/pizzT_{C1,E1,G1,B1,D2,F2,A2,C3}_v{1,2}_RR{1,2}.wav`, `Strings/Violin Section/Pizz/VlnEns_Pizz_{G2,A2,B2,D3,F#3,A3,C4,E4,G4,B4,D5}_v{1,2}_rr{1,2}.wav` (76) | library octave names +12 (measured); cellos below G3, violins above; tails to -55 dB or 2.2 s; pack gain 2.0 |
| trumpet.nsp | VSCO-2-CE, Trumpet | same | CC0 1.0 | `Brass/Trumpet/sus/Sum_SHTrumpet_sus_{F2,A2,C3,D#3,G3,A#3,D4,F4,A4,C5}_v{1,3}_rr1.wav` (20) | +12 (measured); looped; vibrato left to the engine |
| clarinet.nsp | VSCO-2-CE, Clarinet (susLong) | same | CC0 1.0 | `Woodwinds/Clarinet/susLong/DCClar_susLong_{D2,F2,A#2,D3,F3,A#3,D4,F4,A#4,D5,F#5}_v{1,2,3}_rr1_sum.wav` (33) | +12; the "F#5" files sound F and are mapped to F6 (measured on all three); looped. Replaces round 3's FreePats clarinet |
| cello_solo.nsp | Karoryfer x bigcat cello (Karoryfer Lecolds and bigcat instruments; cellist Kamila Borowiak) | https://github.com/sfzinstruments/karoryfer-bigcat.cello/releases/download/v1.001/Karoryfer_Bigcat_cello.v1.001.zip | CC0 1.0 (LICENSE in the release; readme: "open source, and you can do whatever you want with it") | `Samples/sus/{C1,Eb1,Gb1,A1 ... A4,C5}_{p,mp,mf,f}_{d,g}.wav` (136) | names +12 (measured); 4 layers; down/up bow as 2 round robins; loop >= 0.9 s, sample cut at the loop end (<= 4.5 s) |
| bass_upright.nsp | Karoryfer Meatbass (1958 Otto Rubner double bass; Drogomir Smolken, recorded by Ludwik Zamenhof) | https://github.com/sfzinstruments/karoryfer.meatbass/releases/download/v1.001/Karoryfer.Meatbass.v1.001.zip | CC0 1.0 (LICENSE in the release) | `Samples/pizz/{c1,eb1,gb1,a1,c2,eb2,gb2,a2,c3,eb3,gb3,a3,c4}_vl{1-4}_rr{1-4}.wav` (208) | names are MIDI octaves (measured); a0 left out (73 cents off A0); 4 layers x 4 round robins; tails 3 s; pack gain 2.5 |
| bass_electric.nsp | Karoryfer Growlybass (Squier Jazz Bass) | https://github.com/sfzinstruments/karoryfer.growlybass/releases/download/v1.002/Karoryfer.Growlybass.v1.002.zip | CC0 1.0 (LICENSE in the release) | `sustain/{e2,gb2,a2,c3,eb3,gb3,a3,c4,eb4,gb4,a4,c5,eb5}_{pp,p,f,ff}_rr{1-4}.wav` (208), `release/<same notes>_rel_rr{1-5}.wav` (65) | names -12 (measured); 4 layers x 4 round robins; tails 5 s; release zones -4 dB, rt_decay 7 dB/s (the library's mapping); pack gain 2.0 |
| sax_alto.nsp | Karoryfer Weresax (alto saxophone) | https://github.com/sfzinstruments/karoryfer.weresax/releases/download/v1.003/Karoryfer.Weresax.v.1.003.zip | CC0 1.0 (LICENSE in the release) | `Samples/alto/{db2,eb2,f2,g2,a2,b2,db3 ... g4}_{p,f}_rr{1,2}_cnd.wav` (64, condenser mic) | +12 (measured); whole tones; 2 layers x 2 round robins; looped |
| sax_tenor.nsp | Versilian Community Sample Library, Tenor Saxophone (Brett) | https://github.com/sgossner/VCSL | CC0 1.0 (repository LICENSE) | `Aerophones/Reed Aerophones/Tenor Saxophone/Non-Vibrato/BrettTenor_NV_Main_*_vl{2,3}_rr1.wav` (46) | +12 (measured); 2 layers; looped |
| guitar_steel.nsp | Meta Steel Guitar (Meta Open Sound, Meta Platforms) | https://github.com/facebookincubator/Meta-open-sound/releases/download/meta-steel-guitar-v1.0.0/meta-open-sound-meta-steel-guitar-wav.zip | CC0 1.0 (collection LICENSE and README) | `INSGuitarSteel_String{LowE,A,D,G,B,HighE}_Vel0{1,2,3}_{E2,Fs2,Gs2 ... C6}_01.wav`: every second semitone, first-position string (69) | each layer at least 3 dB over the one below (p and mf are recorded 1 dB apart); tails 5 s; pack gain 1.6 |
| guitar_nylon.nsp | Meta Nylon Guitar (Meta Open Sound) | https://github.com/facebookincubator/Meta-open-sound/releases/download/meta-nylon-guitar-v1.0.0/meta-open-sound-meta-nylon-guitar-wav.zip | CC0 1.0 | `INSGuitarNylon_String*_{Vel01Finger,Vel02Pick,Vel03Pick}_{E2 ... As5}_01.wav` (66) | as the steel guitar. Replaces round 3's FreePats nylon guitar |
| accordion.nsp | FreePats Button Accordion HN (Hohner; recorded by Jeff Stauffer, bank by michael02022) | https://github.com/freepats/button-accordion-HN/releases/download/2024-03-29/ButtonAccordionHN-SFZ+WAV-20240329.7z | CC0 1.0 (LICENSE.txt, README) | `Button Accordion HN {B3 ... G6}.wav` (17) and `rel/Button Accordion HN {B3 ... G6}_rel.wav` (17, release zones at -8 dB as in the bank's SFZ) | mapped an octave under the file names, as the bank's SFZ; the bank sits 7-38 cents flat: measured cents in the zones (+-45); looped |
| percussion.nsp: kit | MuldjordKit (Lars Muldjord, DrumGizmo), FreePats stereo edition (roberto@zenvoid.org) | https://github.com/freepats/muldjordkit/releases/download/2020-10-18/MuldjordKit-SFZ+FLAC-20201018.7z | **CC BY 4.0** (README: "released under the Creative Commons Attribution 4.0 International License") | `samples/KdrumL` (24 of 25 hits), `Snare1` (28 of 56), `HihatClosed` (20 of 29), `HihatOpen` (15 of 29), `Tom1` (8), `Tom2`, `Tom3`, `Tom4` (12 each), `CrashL` (9), `CrashR` (9), `RideL` (9), `RideR` (9), `RideLBell` (3), `China` (9) | hits (numbered soft to hard by the kit) split into 3-7 loudness layers, evenly picked hits of a layer as its round robins; cymbals and open hat stereo; kick/snare/toms mono with the toms panned; tails 0.55-3.2 s |
| percussion.nsp: darbuka, riq jingles | FreePats World Percussion (Xavimart, Gonzalo <humanogonzalo@gmail.com>, Roberto <roberto@zenvoid.org>) | https://github.com/freepats/world-percussion/releases/download/2020-09-05/WorldPercussion-SFZ+WAV-20200905.7z | CC0 1.0 (LICENSE.txt, README) | `samples/Darbuka/doom_01_{01-12}.wav`, `tak_02_{01-07}.wav`, `pa_03_{01-05,07}.wav`, `samples/Tambourine/{01_01 ... 10}.wav` | hits sorted by loudness into 2 layers, the rest round robins; the doum also plays the doholla a major third down |
| percussion.nsp: hand percussion | Versilian Community Sample Library (Versilian Studios, Sam Gossner) | https://github.com/sgossner/VCSL | CC0 1.0 | cross-stick, claps, pedal hi-hat, tambourine 1, cowbell, bongos, congas, small shaker, claves, cajon, darbuka ka (`Darbuka_3`) and pop (`Darbuka_5`), frame drums, finger cymbals (patterns in `build_percussion.py`) | library dynamics as layers, round robins kept |
| percussion.nsp: bendir | Freesound 140291 "bendir_basicStrokes.wav" (barisbozkurt / Barış Bozkurt; musician Eren Ergen; CompMusic project) | https://freesound.org/people/barisbozkurt/sounds/140291/ (public HQ preview, Ogg) | CC0 1.0 (sound page) | the doum and tek strokes, cut apart | one take each |
| percussion.nsp: riq doum and tak | Freesound 394882 "riq_rhythm-1.flac" (musicbrain) | https://freesound.org/people/musicbrain/sounds/394882/ (public HQ preview, Ogg) | **CC BY 4.0** (sound page) | 6 doum strokes (energy mostly under 300 Hz) and 6 tak strokes (bright, rim and jingles) cut out of the 28 s rhythm | each stroke runs to the next onset (0.25-0.6 s), faded; the previous stroke's jingles can ring under its start; 2 loudness layers x 3 round robins |
| percussion.nsp: mazhar doum and jingles | Freesound 244152 "Drum playing.wav" (Metzik; a mazhar played with hands and fingers) | https://freesound.org/people/Metzik/sounds/244152/ (public HQ preview) | **CC BY 4.0** (sound page) | 6 doum and 6 jingle strokes cut out of the 61 s rhythm | as the riq |
| darbuka_metal.nsp | Freesound pack 23315 "Doumbek" (pjcohen; Mid-East Percussion 12" x 20" aluminium doumbek) | https://freesound.org/people/pjcohen/packs/23315/ (sounds 413805-413807, 413797, 413798, 413804; public HQ previews) | **CC BY 4.0** (sound pages) | Doum1-3, Ka1-2, Mute1 | stereo; doum 3 round robins, tek = the two rim strokes, ka = the same 5 dB softer in the other order, slap = mute; q5 |
| qanun_rec.nsp | Freesound 211133 "kanun_moderate_Chromatic_moreIsolated.mp3" (barisbozkurt / Barış Bozkurt, CompMusic) | https://freesound.org/people/barisbozkurt/sounds/211133/ (public HQ preview, Ogg; the original is an MP3) | CC0 1.0 (sound page) | 33 notes F3-E6 cut at their onsets | partial: one take per semitone, one dynamic, lossy source; octave from the descending scale; measured cents kept (up to +-25) |
| ney_rec.nsp | Freesound 440815 "ney-1.wav", 440816 "ney-01.wav", 440817 "Ney Melody_09.wav" (avnonsen, "home record"); Freesound 194637 "Scale of Huzzam Makam" (ajaysm / Ajay Srinivasamurthy, recorded at the Galata Electroacoustic Orchestra programme, Genova 2013; the original is an MP3) | https://freesound.org/people/avnonsen/sounds/440815/ (and 440816, 440817), https://freesound.org/people/ajaysm/sounds/194637/ (public HQ previews) | CC0 1.0 (avnonsen); **CC BY 4.0** (ajaysm) (sound pages) | 16 steady notes (>= 0.9 s within +-0.25 semitone) cut out of the phrases and the scale, one per pitch, F4-D6 (5 from ajaysm: 73, 74, 81, 84, 86) | partial; each take's pitch measured over the held note and rounded to the nearer key; looped; the player's intonation (up to +-50 cents, the makam's own steps) kept in the zones |

Round 5 added no audio: the recordings found this round (an oud, an ud being tuned, the knuckle taps on
an oud's body, the CompMusic Istanbul session) were used only to measure the physical models; nothing
from them is in the app. See docs/SAMPLE_SOURCES.md section 7.

Sizes and decoded memory per pack, and the measurements (layers, round robins, loops, tails): see
`docs/SAMPLE_SOURCES.md`. Still synthesised (no clean recording found): oud, kamancheh, Arabic violin,
buzuq, saz, daf, katem, tabl, poyk, darbuka roll and pop of the metal darbuka; the instruments' physical models are
described in `docs/SOUND.md`.

Round 3's FreePats Spanish classical guitar (roberto@zenvoid.org, CC0) and FreePats Clarinet (Tyler and
Kaili Dence, CC0) are no longer in the app: their packs were replaced by the Meta nylon guitar and the
VSCO-2-CE clarinet (their build script `scripts/samples/build_sfz_simple.py` stays for reference).

## stb_vorbis (`app/src/main/cpp/engine/third_party/stb_vorbis.c`)

- Ogg Vorbis decoder v1.25 by Sean Barrett, https://github.com/nothings/stb (raw file from `master`).
- Licence: dual MIT / public domain (Unlicense), text at the end of the file and in
  `licenses/stb_vorbis-MIT-or-PublicDomain.txt`. Unmodified.
- SHA-256: `97a8febc738e6a29fafc8d8bc557c7f17ad3db7ba6544485f59395cc6008b764`

## Reverb spaces (`ir/*.wav`) — measured impulse responses (CC BY 4.0, attribution required)

The convolution reverb (engine: `Convolver.*`, the reverb send's "space") plays four measured
rooms. Each comes from a published research dataset whose licence is stated at the source as
Creative Commons Attribution 4.0 International (licence text: `licenses/CC-BY-4.0.txt`). Datasets
whose licence was unclear, contradictory or non-commercial were not used (see "Considered and not
used" below). The fifth space, the plate, is generated by code (`generatePlate` in `Convolver.cpp`)
and has no third-party material.

All four files are built by `scripts/ir/build_irs.py` from the original downloads (SHA-256 of
each download below), with the same processing: two channels (the dummy head's ears, or a stereo
pair decoded from B-format), resampled to 48 kHz where needed, 30 Hz high-pass (zero phase), start
trimmed 1 ms before the direct sound, the part of the tail below the measurement's noise floor
replaced by band-limited noise that continues each octave band's own measured decay, cut where the
decay reaches -70 dB with a raised-cosine fade, left/right late energy matched, normalised to unit
energy, 32-bit float WAV. The engine trims each space's level (`spaceTrimDb`) so all spaces sound
equally loud for the same send. These are modified versions of the original responses.

### ir/room.wav — meeting room "Spirit", TU Berlin (T30 0.57 s)

- Dataset: "Binaural room impulse responses recorded with KEMAR in a small meeting room",
  Hagen Wierstorf and Matthias Geier (Quality and Usability Lab, TU Berlin / Two!Ears project),
  doi:10.5281/zenodo.160751, https://zenodo.org/records/160751. Licence: CC BY 4.0 (Zenodo record
  and the `License` attribute inside the SOFA file: "Creative Commons Attribution 4.0").
- File used: `QU_KEMAR_spirit.sofa` (SHA-256 `0fc83347426206391a6cb1d4b26cd46f4c4de316dad1e57e478a8666afcabc46`):
  KEMAR head facing the loudspeaker straight ahead at 2 m (head azimuth 90 deg, emitter 2), both ears.
- Processing: as above; resampled from 44.1 kHz. 0.69 s, 263 kB.

### ir/small_hall.wav — Brahmssaal, Detmold University of Music (T30 1.29 s)

- Dataset: "Open Database of Spatial Room Impulse Responses at Detmold University of Music",
  Sebastià V. Amengual Garí, Banu Sahin, Dusty Eddy, Malte Kob, doi:10.5281/zenodo.4116247
  (https://zenodo.org/records/4116247; AES 149th Convention, 2020). Licence: CC BY 4.0 (Zenodo
  record and the database documentation).
- File used: `DetmoldSRIR_v01.zip` (SHA-256 `1212f79ca97c320dd219f810509d32c18a1f3a6f5bf8c28395315a32317e0d60`),
  `SetA_SingleSources/Data/Brahmssaal/DummyHead/C1S1R4.wav`: chamber music hall (~120 seats,
  750 m3), loudspeaker centre stage, Neumann KU100 dummy head in row 6.
- Processing: as above. 1.61 s, 619 kB.

### ir/big_hall.wav — "wedding hall": Konzerthaus Detmold (T30 1.52 s)

- Same dataset and download as the small hall (CC BY 4.0, Amengual Garí, Sahin, Eddy, Kob).
- Files used: `SetC_DenseKH_LSOrchestra/Data/DummyHead/S1R290.wav` and `S4R290.wav`: the concert
  hall (~600 seats, 4600 m3), two stage loudspeakers of the loudspeaker orchestra summed (a source as
  wide as a band on a stage), KU100 dummy head in the audience (R290).
- Honest label: a concert hall of the size of a large wedding hall; no measured wedding hall with a
  clean licence was found.
- Processing: as above (the two sources summed before it). 1.89 s, 726 kB.

### ir/stone.wav — "synagogue": St. Nicholas Chapel, Aachen Cathedral (decay shortened to ~2.4 s)

- Dataset: "Room acoustic measurement and decay analysis data of the St. Nicholas Chapel, Aachen
  Cathedral", Martin Zerwas and Selin Kayku, doi:10.5281/zenodo.23312556
  (https://zenodo.org/records/23312556). Licence: CC BY 4.0 (Zenodo record and the record's
  `LICENSE.txt`).
- File used: the record's `impulse_responses.zip` (SHA-256 `7fd376f3ad746476086b6e1d8bd46004304d0ca31dc13b3a1a5fab9b007cc588`),
  `Nikolauskapelle_Source2_BRIR/S2-Do_R7.wav`: late-Gothic two-storey stone hall chapel (3050 m3,
  T30 4.6 s), dodecahedron source in the apse at the altar wall, B-format (AMBEO) microphone in the
  main hall.
- Honest label: a stone sanctuary (a chapel) standing in for a synagogue; no measured synagogue with
  a clean licence was found.
- Processing: B-format decoded to a coincident stereo pair (two virtual first-order microphones,
  pattern 0.25 omni + 0.75 figure-of-eight, at +-60 deg, the pair turned to face the direct sound);
  the decay shortened from 4.6 s to 2.8 s by an exponential envelope (a 4.6 s tail drowns a band);
  then as above. 2.90 s, 1.1 MB.

### Attribution (shown in the app's About screen)

"Reverb spaces: meeting room Spirit, TU Berlin (H. Wierstorf, M. Geier); Brahmssaal and Konzerthaus,
Detmold University of Music (S. V. Amengual Garí, B. Sahin, D. Eddy, M. Kob); St. Nicholas Chapel,
Aachen Cathedral (M. Zerwas, S. Kayku). Impulse responses CC BY 4.0, modified (trimmed, resampled,
tail extended, normalised)."

### Considered and not used

- WDR broadcast studios compilation (Stade, Bernschütz, Rühl; zenodo 3930833): the Zenodo record
  says CC BY 4.0 but the SOFA files themselves say "CC 3.0 BY-SA": contradictory, not used.
- OpenAIR (University of York): the site was not reachable from the build machine, so no licence
  could be checked at the source; not used.
- MusicSphere St. Jakobus Ilmenau, Ambisonic RIRs (zenodo 1417727), CT-AudioLink, living-room and
  KEMAR position datasets: CC BY-NC / NC-SA, not used.
- ChurchIR, Cremona (zenodo 14901751, CC BY 4.0): clean and suitable, measured but not shipped (the
  Aachen chapel was chosen for the stone sanctuary).
- Konzerthaus with the hall's artificial reverberation system (same Detmold dataset, CC BY 4.0): only
  an omnidirectional array with 10 cm spacing, left/right correlation 0.91 below 800 Hz (a mono
  tail); not used.
