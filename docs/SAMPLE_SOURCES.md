# Sample sources (round 4): research, decisions and measured proof

Round 4's goal for recorded instruments: real velocity layers, different strokes per hit, natural
releases, and every pack built from material whose licence can be verified at its source. This file
records the research (what was looked at, its licence, what was taken and why), the packs built, and
the measurements that prove the layers, round robins, loops and tails. The per-file source table is in
[THIRD_PARTY_ASSETS.md](../app/src/main/assets/THIRD_PARTY_ASSETS.md); licence texts in `licenses/`.

**Nobody here can listen.** Everything below is measured (with `scripts/samples/measure_pack.py` on the
bundled packs, and through the real engine in `SamplePackTest`) or is a property of the source.

## 1. Licence policy

Accepted: CC0 1.0 (public domain dedication), CC BY 3.0 / 4.0 (credit shown in the app and in the
docs). Rejected: anything NonCommercial (an MIT app may be sold or redistributed commercially), "free for
personal use", "royalty free" pages without a licence text, CC BY-SA for bundled audio (the share-alike
obligation would attach to the app's asset files and possibly to derived sounds; avoided as the task
asked), Creative Commons Sampling Plus 1.0 (forbids distributing the whole work commercially), and any
CC0 upload whose material looks lifted from a commercial product (a CC0 label cannot clean that).

## 2. Research: candidates per instrument

| Instrument | Candidate (author) | Licence (where verified) | Layers / RR / articulations | Decision |
|---|---|---|---|---|
| Grand piano | **Salamander Grand Piano V3** (Alexander Holm), [FreePats mirror](https://freepats.zenvoid.org/Piano/acoustic-grand-piano.html) | CC BY 3.0 (README in the archive) | Yamaha C5, 30 notes (minor thirds) x **16 layers**, 88 release noises, 3x30 string-resonance releases, pedal noises; 48 kHz/24-bit | **Used: 12 layers** (round 3 had 4; section 5 says why not 16) |
| | VCSL Grand Piano Steinway B / Kawai (Versilian) | CC0 (repo LICENSE) | 352 / 229 files | Not used: Salamander has more layers and a consistent set |
| | Meta Piano ([Meta Open Sound](https://github.com/facebookincubator/Meta-open-sound)) | CC0 (collection LICENSE) | upright, 88 keys x 4 layers | Not used: an upright with 4 layers; the grand is the flagship |
| | Headroom Piano (Bengt Nilsson) | CC BY 4.0 (sfzinstruments listing) | Yamaha C3 | Not downloaded: Salamander already covers the role |
| Orchestral strings | **VSCO-2-CE** (Versilian Studios), [github.com/sgossner/VSCO-2-CE](https://github.com/sgossner/VSCO-2-CE) | CC0 (repo LICENSE) | violin/viola/cello sections sustain-vibrato (2 layers), pizzicato (2 layers x 2 RR), spiccato, tremolo; solo violin arco/pizz (p, f); solo contrabass | **Used**: sections (sustain, unchanged), **pizzicato (new)**, **solo violin (new)** |
| | Sonatina Symphonic Orchestra | CC Sampling Plus 1.0 | full orchestra | **Rejected**: Sampling Plus forbids commercial distribution of the whole work |
| | Virtual Playing Orchestra (Paul Battersby) | mixed: built on SSO, VSCO and others | | **Rejected**: inherits Sampling Plus parts |
| | Philharmonia Orchestra sound samples | site terms: not for redistribution as samples | | **Rejected** |
| | University of Iowa MIS | page says "may be downloaded and used for any projects, without restrictions"; no licence text | pp/mf/ff chromatic, solo strings, winds, brass | **Not used**: CC0 sources cover the same instruments; the statement is permissive but is not a licence, so kept as a fallback only |
| Solo violin | VSCO-2-CE Solo Violin | CC0 | arco vibrato 15 notes (thirds G3-C7) x p/f; pizz 2 RR | **Used** (arco) |
| Cello | **Karoryfer x bigcat cello** ([sfzinstruments](https://github.com/sfzinstruments/karoryfer-bigcat.cello)) | CC0 (LICENSE in the release) | 17 notes (minor thirds) x **4 dynamics x 2 bow strokes**, staccato 4 dyn x 4 RR, pizz | **Used** (sustain) |
| Clarinet | VSCO-2-CE Clarinet susLong | CC0 | 11 notes x **3 layers**, staccato | **Used** (replaces the 9-note single-layer FreePats clarinet) |
| Accordion | **FreePats Button Accordion HN** (Hohner, recorded by Jeff Stauffer) | CC0 (LICENSE.txt in the archive) | 17 notes, release samples | **Used** |
| | Freesound "real master accordeon" (hammondman) | CC0 label | 32 kHz files named like keyboard presets | **Rejected**: looks taken from a keyboard ROM |
| Trumpet | VSCO-2-CE Trumpet | CC0 | sus 10 notes x 2 layers, sus-vibrato, staccato, mutes | **Used** (sus) |
| | Northern Trumpets (VGTrumpet) | "Free" (no licence) | | Rejected |
| Saxophone | **VCSL Tenor Saxophone** (Versilian) | CC0 | 23 notes (whole tones) x 2 layers, vibrato, staccato | **Used** |
| | **Karoryfer Weresax** (alto) | CC0 (LICENSE) | 32 notes chromatic x p/f x 2 RR x 2 mics | **Used** (condenser mic, whole tones) |
| | MTG Solo Sax | CC BY 4.0 | soprano/alto/tenor/baritone | Not needed (two CC0 saxes) |
| | FreePats Tenor Saxophone | CC0 (from VCSL) | | Same source as VCSL |
| Steel acoustic guitar | **Meta Steel Guitar** (Meta Open Sound) | CC0 (collection LICENSE, README) | 6 strings chromatic E2-C6 x **3 layers** | **Used** |
| | FreePats FSS Steel String Guitar | GPL-3 with a special exception | | **Rejected** (copyleft on the samples) |
| Classical guitar | **Meta Nylon Guitar** | CC0 | 6 strings E2-B5 x 3 (finger, light pick, firm pick) | **Used** (replaces FreePats' single-layer guitar) |
| Acoustic bass | **Karoryfer Meatbass** (1958 Otto Rubner double bass) | CC0 (LICENSE) | pizz 14 notes x **4 layers x 4 RR**; arco 3-5 layers x 2 RR | **Used** (pizz, 3 of the 4 RR) |
| | VSCO-2-CE Solo Contrabass pizz | CC0 | 1-2 layers x 2 RR | Not used (fewer layers; one file measured off its name) |
| Electric bass | **Karoryfer Growlybass** (Squier Jazz Bass) | CC0 (LICENSE) | 14 notes x **4 layers x 4 RR**, staccato 5 RR, **release samples 5 RR** | **Used** (sustain, 3 of the 4 RR) |
| | FreePats Electric Bass YR (finger, pick) | CC0 | 12-13 notes, one octave | Not used (one octave, large shifts) |
| | Karoryfer Black And Blue Basses | CC0 | 5-string, >2000 samples, 1 GB | Not downloaded (Growlybass enough) |
| Drum kit | **MuldjordKit** (Lars Muldjord, DrumGizmo), [FreePats stereo edition](https://freepats.zenvoid.org/Percussion/acoustic-drum-kit.html) | **CC BY 4.0** (README) | 2 kicks, snare (56 hits), hi-hat (29+29), 4 toms, 2 crashes, 2 rides, china; every hit recorded separately | **Used** (kick, snare, hats, toms, cymbals) |
| | DRSKit (DrumGizmo) | CC BY 4.0 | 16 mics | Not used: multi-mic, Muldjord's stereo mix is ready |
| | Naked Drums (Wilkinson Audio) | CC BY 4.0 | 10 RR, 5 layers | Not downloaded (1.3 GB); good alternative for a pop kit later |
| | Salamander Drumkit | CC BY-SA 3.0 | | Rejected (share-alike) |
| | SM Drums | "Public Domain" listing | 2.2 GB | Not checked further |
| | Karoryfer Big Rusty / Swirly / Unruly Drums | CC0 | | Not used (character kits) |
| Darbuka | **FreePats World Percussion** (Xavimart, Gonzalo, Roberto) | CC0 (LICENSE.txt) | doum 12 hits, tek 7, slap ("pa") 6 | **Used** |
| | VCSL Darbuka | CC0 | 5 strokes x 2 layers x 2 RR | **Used** for ka (left hand) and pop |
| | Freesound loops (goldendiaphragm, qubodup ...) | CC0 | loops, not strokes | Not used (grooves, not single strokes) |
| Darbuka (aluminium) | **Freesound pack 23315 "Doumbek"** (pjcohen; Mid-East 12" x 20" aluminium doumbek) | CC BY 4.0 (sound pages) | Doum x3, Ka x2, Mute x1 (+ loops) | **Used**: its own pack for the Egyptian darbuka preset |
| | Freesound pack 2335 (Schalkalwis, two metal darbukas, 5 unlabelled hits each) | CC BY 4.0 | | Not used (strokes unlabelled; a third drum would mix timbres) |
| | Freesound 252806 (volkoaudio, one "nut darbuka dum") | CC BY 3.0 | one hit | Not used |
| Riq | **Freesound 394882 "riq_rhythm-1"** (musicbrain, "no editing, no effects") | CC BY 4.0 (sound page) | a 28 s played rhythm | **Used**: 6 doum + 6 tak strokes cut out (partial: each stroke ends where the next was played) |
| | no single-stroke riq set with a clean licence | | | the jingles key keeps 10 recorded tambourine hits (FreePats) |
| Mazhar | **Freesound 244152 "Drum playing"** (Metzik, a mazhar, 96 kHz original) | CC BY 4.0 (sound page) | a 61 s played rhythm | **Used**: 6 doum + 6 jingle strokes cut out (partial) |
| Daf, katem, tabl | none found (Freesound "daf" hits are trucks and cars; 427706 is a processed groove) | | | **Synthesised** |
| Bendir | **Freesound 140291** (barisbozkurt; CompMusic; musician Eren Ergen) | CC0 (sound page) | doum + tek, one take each | **Used** (partial) |
| | Freesound 218920 (xserra, bendir dum/tek), 394880 (musicbrain, bendir rhythm) | CC BY 4.0 | | Not used yet (would add round robins from other drums) |
| Frame drums | VCSL Frame Drum | CC0 | 2 drums x 2 layers x 2 RR | Kept (tof, frame drum keys) |
| Sagat | VCSL Finger Cymbals | CC0 | one file | Kept |
| Qanun / kanun | **Freesound 211133** "kanun_moderate_Chromatic_moreIsolated" (Barış Bozkurt, CompMusic) | CC0 (sound page) | chromatic single notes, one dynamic; MP3 original | **Used** (partial: 33 notes, lossy source) |
| | Freesound 580755 "Kanun hit" (aliaref), 690455 loop (muri_kuri) | CC0 | effects / loops | Not used |
| Ney | **Freesound 440815/440816/440817** (avnonsen, "home record") | CC0 (sound pages) | phrases, 4 min | **Used** (partial: 11 sustained notes cut out) |
| | **Freesound 194637 "Scale of Huzzam Makam"** (ajaysm / Ajay Srinivasamurthy, CompMusic; Galata Electroacoustic Orchestra programme 2013) | CC BY 4.0 (sound page) | the makam's scale up and down, MP3 original | **Used** (5 notes) |
| | Freesound 328744 (yurci, "taken from a song of TUMATA") | CC BY 3.0 label | an excerpt of someone else's recording | **Rejected** (the uploader is not the rights holder) |
| | other Freesound ney items | CC0 / CC BY | melodies mixed with other instruments, course exercises | Not used |
| Kemençe, bağlama | Freesound 194700 (ajaysm, an uşşak motif on kemençe, 10 s), 194702 (tarama on bağlama, 6 s) | CC BY 4.0 | short motifs | Not used (no single held notes to build from) |
| Field recordings | xserra (Istanbul, Tangier, Tetouan, Abu Dhabi ensembles), kevp888 (Morocco), RTB45 | CC BY 4.0 | full performances | Not usable as instrument samples |
| Oud | Freesound 172682-4 (hammondman) and 328871 (MG_NYC, derived) | CC0 label | 3 notes at 32 kHz from a sampler-style set | **Rejected**: same uploader posts keyboard-preset-named sets at 32 kHz; provenance doubtful |
| | Freesound 550880 ("Oud Motif") | CC0 label | converted from a Yamaha Motif keyboard | **Rejected**: a commercial instrument's samples |
| | Freesound 200317 (Persian tar) | CC0 label | "originally for an Emu sampler" | **Rejected** |
| | barisbozkurt's other 71 uploads (makam recordings) | CC BY-NC | | **Rejected** (NonCommercial) |
| | archive.org searches (oud, qanun, ney, darbuka, riq, kamancheh) | mostly no licence or BY-NC-ND | performances | Rejected; the "2X Productions AKAI Sample CD Archive" is marked Public Domain Mark but is a commercial sample CD: rejected |
| | Wikimedia Commons | mostly CC BY-SA performances; the search API refused automated queries from here | | Not usable from here |
| Kamancheh, Arabic violin, buzuq, saz | nothing with a clean licence as single notes (Karoryfer's kemençe and rebab are commercial) | | | **Synthesised** (physical models) |
| | Freesound 719281 "Baglama_D1N" (fcerim) | CC0 | one note | Not used (a single note) |

Searches on Freesound used the site's own CC0 filter and then its "Attribution" (CC BY) filter; each used
sound's licence was then read on its own page. Freesound originals need a login; the packs use the public high-quality previews (Ogg Vorbis,
~110-190 kb/s) and say so.

**Oriental instruments, honestly:** no multisampled oud, qanun, ney, kamancheh, Arabic violin, buzuq,
saz, riq, daf, mazhar or katem with a verifiable clean licence was found. **No clean oud recording of
any kind was found** (the CC0-labelled oud notes on Freesound look lifted from keyboards; everything else
is NonCommercial or a full performance). What exists and is clean is packaged as partial material:
- a chromatic kanun (33 notes F3-E6, one take per note, one dynamic, from an MP3);
- 16 ney notes F4-D6 (with their real, non-tempered intonation: several sit 25-50 cents from the
  tempered note, i.e. the makam steps the players were in; the measured cents go into the zones so the
  engine still plays the requested pitch);
- darbuka: two drums. A clay/wood darbuka (FreePats) with 12 doum, 7 tek and 6 slap hits, plus VCSL's
  ka (a real left-hand stroke, from another drum) and pop; an aluminium doumbek (pjcohen) with 3 doum, 2
  rim and 1 mute stroke. Right and left hand: the clay set's ka is a different recorded stroke; the
  aluminium set's ka reuses its two rim strokes 5 dB softer (no separate left-hand recording exists);
- riq: 6 doum and 6 tak strokes cut from a played rhythm (the previous stroke's jingles can still ring
  under a stroke's start), jingles from 10 tambourine hits;
- mazhar: 6 doum and 6 jingle strokes cut from a played rhythm;
- bendir: one doum and one tek.

## 3. Packs (all in `app/src/main/assets/samples/`)

Sections 3 and 4 describe round 4's first build. Section 5 rebuilt the piano, both basses and the
accordion: with its sizes the 18 packs take 69.8 MB in the APK and about 720 MB decoded.

| Pack (id) | Source | Content | On disk | Decoded (memory) |
|---|---|---|---|---|
| piano_grand.nsp (1) | Salamander V3 | 30 notes x 8 layers, mono, tails to -62 dB (up to 12 s) | 15.2 MB (q5) | 165.1 MB |
| strings_ensemble.nsp (2) | VSCO-2-CE sections | unchanged from round 3 | 1.7 MB | 17.8 MB |
| percussion.nsp (3) | MuldjordKit, VCSL, FreePats, Freesound | 51 keys, 334 hits, cymbals and open hat stereo | 5.8 MB | 59.9 MB |
| guitar_nylon.nsp (4) | Meta Nylon Guitar | 22 notes x 3 layers | 2.2 MB | 24.4 MB |
| clarinet.nsp (5) | VSCO-2-CE | 11 notes x 3 layers, looped | 2.0 MB | 20.7 MB |
| guitar_steel.nsp (6) | Meta Steel Guitar | 23 notes x 3 layers | 2.8 MB | 30.4 MB |
| violin_solo.nsp (7) | VSCO-2-CE | 15 notes x 2 layers, looped | 2.4 MB | 21.4 MB |
| cello_solo.nsp (8) | Karoryfer x bigcat | 17 notes x 4 layers x 2 bow strokes, looped | 5.3 MB | 47.3 MB |
| strings_pizz.nsp (9) | VSCO-2-CE | 19 notes x 2 layers x 2 RR | 1.1 MB | 10.2 MB |
| bass_upright.nsp (10) | Meatbass | 13 notes (C1-C4) x 4 layers x 3 RR | 3.9 MB | 43.1 MB |
| bass_electric.nsp (11) | Growlybass | 13 notes x 4 layers x 3 RR | 4.2 MB | 44.9 MB |
| trumpet.nsp (12) | VSCO-2-CE | 10 notes x 2 layers, looped | 1.2 MB | 11.9 MB |
| sax_tenor.nsp (13) | VCSL | 23 notes x 2 layers, looped | 2.8 MB | 24.8 MB |
| sax_alto.nsp (14) | Weresax | 16 notes x 2 layers x 2 RR, looped | 3.5 MB | 30.1 MB |
| accordion.nsp (15) | FreePats HN | 17 notes, looped | 0.35 MB | 2.5 MB |
| qanun_rec.nsp (16) | Freesound 211133 | 33 notes F3-E6, partial | 0.9 MB | 8.0 MB |
| ney_rec.nsp (17) | Freesound 440815-7, 194637 | 16 notes F4-D6, looped, partial | 0.4 MB | 2.4 MB |
| darbuka_metal.nsp (18) | Freesound pack 23315 (pjcohen) | doum x3, rim x2, mute, stereo | 0.3 MB | 2.5 MB |
| **Total** | | | **55.9 MB** | **567 MB if every pack were loaded at once** |

The app maps every pack at start from its unpacked cache file, and only the parts in use take RAM
([PERFORMANCE](PERFORMANCE.md) section 2). With section 5's packs a typical band project (piano, strings,
electric bass, kit, steel guitar) covers about 456 MB of samples, 246.5 MB of them the piano (12 layers x
30 notes, mono 16-bit).
Ogg Vorbis q4 for everything (q5 for the piano: its long soft decays are where lower quality shows first).
Round 3's packs were 9 MB; the APK grows by about 47 MB of sample data (the packs are already
compressed, so the APK's zip does not shrink them further).

## 4. Measured proof (scripts/samples/measure_pack.py on the bundled packs)

Columns per velocity layer, soft to loud: median RMS of the first 0.5 s (dBFS) / median spectral
centroid of the first 0.3 s (Hz). Rising centroid = the loud layer is brighter, a different timbre.

| Pack | Layers: RMS dB / centroid Hz | Notes, spacing, max shift |
|---|---|---|
| piano_grand | -35.5/563, -28.9/622, -25.7/713, -23.9/778, -22.7/828, -20.6/866, -19.0/931, -14.6/1124 | 30, minor thirds, 1 semitone |
| guitar_steel | -28.5/838, -26.0/1659, -23.1/3322 | 23, whole tones, 1 |
| guitar_nylon | -30.7/657, -27.5/1063, -23.0/2233 | 22, whole tones, 1 |
| cello_solo | -33.9/1744, -26.1/2093, -21.8/2347, -17.0/2597 | 17, minor thirds, 1 |
| violin_solo | -37.5/2666, -17.6/4057 | 15, 2-4 semitones, 2 |
| strings_pizz | -35.8/1107, -25.9/1164 | 19, 1-4 semitones, 2 |
| bass_upright | -36.3/269, -31.5/259, -28.8/353, -26.5/474 | 13, minor thirds, 1 |
| bass_electric | -35.2/748, -31.7/1644, -28.4/1761, -25.8/2218 | 13, minor thirds, 1 |
| trumpet | -30.0/1431, -16.8/1968 | 10, 3-4 semitones, 2 |
| clarinet | -27.9/1840, -23.6/1671, -19.9/1660 | 11, 3-5 semitones, 2 |
| sax_tenor | -23.8/1951, -19.2/2333 | 23, whole tones, 1 |
| sax_alto | -18.0/1898, -14.9/2350 | 16, whole tones, 1 |

The clarinet is the exception: its soft layer measures slightly *brighter* at the attack (breath noise
in a quiet take raises the centroid); its layers differ in level and, by ear presumably, in tone colour
in ways the centroid does not capture. Reported as measured.

**Round robins** (spectral distance = mean |difference| of 1/3-octave band levels over the first 0.2 s
between alternatives of one cell; cross-correlation 1.0 would mean identical takes):

| Pack / stroke | Alternatives per cell | Spectral distance (median) | Attack cross-correlation (median) |
|---|---|---|---|
| percussion (all cells) | up to 6 | 2.6 dB | 0.65 |
| kick (6 layers) | 4 | 1.3-2.9 dB | 0.90-0.97 |
| snare (7 layers) | 4 | 1.2-2.1 dB | 0.82-0.97 |
| closed hi-hat (5 layers) | 4 | 2.2-3.1 dB | 0.15-0.50 |
| darbuka doum (2 layers) | 6 | 2.6-3.1 dB | 0.61-0.65 |
| darbuka tek (2 layers) | 3-4 | 3.7-4.2 dB | 0.61-0.76 |
| darbuka slap (2 layers) | 3 | 3.8-4.2 dB | 0.39-0.43 |
| riq jingles (tambourine, 2 layers) | 5 | 3.0-3.5 dB | 0.27-0.30 |
| riq doum (2 layers) | 3 | 3.3 dB | 0.77-0.85 |
| riq tak (2 layers) | 3 | 4.3-4.6 dB | 0.50-0.57 |
| mazhar doum (2 layers) | 3 | 5.3-7.1 dB | 0.64-0.70 |
| mazhar jingles (2 layers) | 3 | 4.6-5.0 dB | 0.46-0.47 |
| aluminium darbuka doum | 3 | 3.3 dB | 0.83 |
| aluminium darbuka rim | 2 | 4.6 dB | 0.50 |
| cello_solo (down/up bow) | 2 | 4.8 dB | 0.55 |
| strings_pizz | 2 | 4.0 dB | 0.64 |
| bass_electric | 3 | 2.6 dB | 0.91 |
| bass_upright | 3 | 2.1 dB | 0.97 |
| sax_alto | 2 | 2.6 dB | 0.93 |

Kit velocity layers (per key: RMS dB / centroid Hz, soft to loud): kick -25.9/4130 ... -15.9/1658 (6),
snare -33.6/3514 ... -16.4/3065 (7), closed hat -45.9/7335 ... -23.8/8778 (5), crash -41.2/5955 ...
-25.3/6389 (3).

**Loops** (click test: high-frequency energy of the 2 ms around the loop seam against the median 2 ms
window of the loop body; 0 dB = the seam is like any other moment, a click is +10 dB or more):

| Pack | Loops | Seam HF median / max | Level step across the seam, max |
|---|---|---|---|
| violin_solo | 30 | -0.6 / +4.0 dB | 3.9 dB |
| cello_solo | 136 | -0.3 / +8.2 dB | 2.1 dB |
| trumpet | 20 | +1.4 / +6.3 dB | 0.9 dB |
| clarinet | 33 | +0.7 / +4.6 dB | 0.8 dB |
| sax_tenor | 46 | +0.8 / +4.6 dB | 1.3 dB |
| sax_alto | 64 | +0.3 / +6.8 dB | 1.4 dB |
| accordion | 17 | -0.2 / +2.7 dB | 5.0 dB (bellows swell inside the crossfade) |
| ney_rec | 16 | -2.1 / +2.4 dB | 3.8 dB |
| strings_ensemble (round 3) | 34 | +0.2 / +7.5 dB | 4.6 dB |

No seam reaches the +10 dB click mark; the worst (cello, +8.2 dB) is a candidate for the ears.

**Tails** (unlooped packs: the level 75 % into the sample, before the fade, relative to the peak;
round 3's piano measured -37.7 dB there, i.e. it was cut while clearly audible):

| Pack | Length median / max | Level before the fade | End |
|---|---|---|---|
| piano_grand | 7.0 / 12.0 s | -50.4 dB | -78 dB |
| guitar_steel / nylon | 5.0 / 4.3 s | -49 / -53 dB | -78 dB |
| bass_upright | 3.0 s | -49.9 dB | -77 dB |
| bass_electric | 3.0 s | **-30.8 dB** | -59 dB |
| strings_pizz | 1.4 s | -50 dB | -80 dB |
| qanun_rec | 2.0 / 5.0 s | -56 dB (cut where the next note was struck) | -80 dB |
| percussion | 0.9 / 3.2 s | -50 dB | -82 dB |

The electric bass is cut at 3 s with a decay-shaped fade while still at -31 dB (memory: 156 samples).
Held bass notes longer than 3 s fade early: listed under what is still weak.

**Through the engine** (`SamplePackTest`, host build of the real engine): every sampled preset is
rendered across its range, soft (velocity 0.3) then hard (0.95). Results, copied to
[sample-packs-engine.tsv](sample-packs-engine.tsv):

| Preset | Worst pitch error | Soft -> hard level | Example: attack centroid soft -> hard |
|---|---|---|---|
| piano.grand | 7.5 cents | +10.1 .. +17.8 dB | A3 441 -> 946 Hz |
| gtr.steel / gtr.nylon | 7.0 / 2.1 cents | +5.2 .. +6.0 / +6.0 .. +19.0 dB | E4 884 -> 2666 Hz |
| str.violin / str.cello.solo | 4.2 / 2.4 cents | +19.5 .. +27.1 / +8.9 .. +11.6 dB | |
| str.pizz | 5.8 cents | +5.3 .. +12.2 dB | |
| bass.upright / bass.finger | 7.5 / 1.5 cents | +8.0 .. +12.0 / +5.6 .. +8.2 dB | D2 (electric) 211 -> 1894 Hz |
| wind.trumpet / clarinet / sax / altosax | 4.9 / 5.4 / 1.0 / 0.8 cents | +9.1 .. +16.8 / +6.1 .. +10.6 / +5.3 .. +11.6 / +3.7 .. +4.9 dB | |
| wind.accordion | 1.1 cents | +1.8 dB (one layer, low velocity sensitivity by design) | |
| qanun.recorded / ney.recorded | 1.6 / 23.3 cents (live intonation, 25 allowed) | +3.4 / +1.5 .. +1.8 dB (one layer) | |

Every first note sounds within 0.2-2.5 ms of its start (bowed and blown attacks rise gradually by
nature), so no first note is lost once the pack is loaded.

**Level balance:** `PresetLevelTest` passes with every preset within -20 +-1.5 LUFS; the quiet recorded
packs got a pack gain (basses +6/+8 dB, pizzicato +6 dB, steel guitar +4 dB, the kit +3 dB) so no preset
needs more than the +12 dB preset-gain limit (one, the rock kit, sits at it).

**Wrong names caught by measurement:** VSCO-2-CE's clarinet "F#5" files all sound F (measured 89.0 on all
three layers): mapped where they sound. The libraries' octave conventions differ (VSCO-2-CE, VCSL, bigcat
and Weresax names are an octave low, Growlybass and the FreePats accordion an octave high, Meatbass uses
MIDI octaves): every mapping is checked by the measured pitch and by the harmonic series of the
partials (a file sounding an octave off fits the wrong series), and the build stops on a mismatch. A
first Meatbass build that trusted a guessed offset was an octave high; this check caught it. Meatbass's
"a0" measures 73 cents flat of A0 and was left out. Where the octave test cannot decide (the accordion's
several reed ranks, the kanun's triple courses, the ney's vibrato) it is switched off for that pack and
the reason is written in its build script.

## 5. Second loop (pack format 2): releases, crossfades, legato, more round robins

With the sampler's format 2 (zone triggers, velocity crossfade ranges, rt_decay, legato offsets; see
`docs/SAMPLER.md`) the packs were rebuilt with what the sources had but format 1 could not carry.
percussion.nsp and darbuka_metal.nsp were left unchanged.

| Pack | Change | On disk | Decoded |
|---|---|---|---|
| piano_grand | 12 velocity layers (was 8) with explicit crossfades; 53 release zones; 4 pedal-noise zones; PACK_DAMPERS | 22.9 MB | 246.5 MB (cap ~250) |
| bass_electric | 4 round robins (was 3); decays kept to 5 s (was 3 s); 65 release zones (5 per note) | 9.0 MB | 101.3 MB |
| bass_upright | 4 round robins (was 3) | 5.2 MB | 57.7 MB |
| accordion | 17 release zones (valves and bellows) | 0.5 MB | 3.1 MB |
| violin, cello, clarinet, trumpet, tenor and alto sax, accordion | measured legato offset per zone | unchanged | unchanged |

**Why 12 piano layers, not 16:** 16 layers at the same tail lengths would decode to about 330 MB. The 4
left out (v3, v5, v13, v15) are the narrowest velocity bands of the original mapping (2-3 velocity
units each). Tails in the bass were shortened from 12 to 11 s, and the three softest layers fade 15 %
sooner, to stay under 250 MB with the releases.

**Legato offsets** (where a tied note enters the recording: after the level first reaches within 4 dB
of the sustain, plus any overshoot right after it has settled, +20 ms; between 30 and 250 ms; before
the loop). Median per pack: violin 193 ms, clarinet 165 ms, accordion 95 ms, cello 85 ms, trumpet
70 ms, tenor sax 60 ms, alto sax 45 ms. The engine's automatic value was the loop start, at most 90 ms.
A first version that also waited for any overshoot anywhere in the attack gave medians up to 1.7 s
(late swells and vibrato counted as "attack"). It was replaced by this rule.

**Proof through the engine** (`SamplePackV2Test`, results in [sample-packs-v2-engine.tsv](sample-packs-v2-engine.tsv)):

| Check | Result |
|---|---|
| Piano release fires on note-off: level 0.35-0.8 s after note-off, held 0.4 s, against the same note held so long (4.6-6 s) that rtDecay silences the release | C4 -60.2 dB vs -166.3 dB; A2 -53.9 vs -102.4; G5 -37.8 vs -153.3 |
| Bass release fires: 80-300 ms after note-off (20 ms note release), against the upright bass, which has no release zones | E2 -30.9 dB vs -127.7; E3 -21.8 vs -150.0 |
| Accordion release fires, against the tenor sax | -29.2 dB vs -204.0 |
| Piano velocity crossfade: one note at every velocity 1..127, largest level step between neighbours | C3 0.90 dB, C4 0.90 dB, C5 1.00 dB (with 6-unit overlaps the first build had 1.7-2.4 dB steps at the narrow layers; overlaps now up to 8 units) |
| Legato skips the attack: in the first 60 ms the new note is at its sustain level (legato / detached, x the louder sustain) | violin 0.76 / 0.23, cello 0.88 / 0.57, clarinet 1.22 / 0.02, tenor sax 0.86 / 0.94, trumpet 0.86 / 0.51, alto sax 0.91 / 0.93, accordion 0.81 / 0.21 |
| Clicks (2 ms high-frequency burst against the 100 ms around it; a click is +12 dB) | piano note-off and release -2.4 .. +1.7 dB; legato hand-overs +1.4 .. +5.8 dB |

Two numbers in that table need a word:
- The clarinet's legato start is 1.22 x the sustain. While the two recordings hand over they are at the
  same pitch and partly correlated, so their equal-power sum can rise by up to about 2 dB. The test
  allows 1.3 x.
- The electric bass's release reads +14 dB on the click measure. That transient is the finger noise in
  the recording itself: the raw Growlybass release files measure +4 to +24 dB by the same test at their
  onset.

Still not used: Salamander's harmV3 resonance group (the engine plays one release zone per note-off, so
it would have needed mixing into the other two with a different decay), the cello's staccato and
Muldjord's second kick (percussion unchanged by request), and recorded legato transitions (no source
has them).

## 6. What the engine could use (round 4 list; items 1-4 done in section 5)


- **Release samples**: Salamander has 88 damper/hammer-release noises and string-resonance releases;
  Growlybass has release noises (5 RR per note); the FreePats accordion has a release sample per note.
  The .nsp format has no release-trigger zone, so none are packed (needs: a zone flag "plays on
  note-off", with the note's elapsed time to scale its level).
- **More than 8 layers**: Salamander has 16; the pack carries 8 (the format allows any number; memory
  is the limit: 16 layers would be about 330 MB).
- **Layer crossfade**: the layers are already ordered and level-matched (each zone's velGainLo is the
  level of the layer below), so a crossfade between the two neighbouring layers needs no new data.
- **Legato transitions**: none of the sources has recorded note-to-note transitions; Karoryfer's legato
  programs only skip the attack of the next sample (sample start offset). An engine "legato start
  offset" per zone (skip the attack when a note is tied) would do the same with these packs.
- **Round robins already available but not packed**: Meatbass and Growlybass have 4 RR (3 packed),
  bigcat cello staccato 4 RR, Muldjord's second kick (KdrumR) and second snare mic (Snare2).
- **Stereo piano**: Salamander is an AB pair; `build_piano.py --stereo` keeps it (twice the memory).
- **Streaming / compressed-in-memory**: the long piano tails are what cost memory; decoding the
  tails on demand would allow 16 layers in stereo.
- **Load time** (decodeSamplePack on this host, 3 threads / 1 thread): piano 626 / 1414 ms, percussion
  296 / 680 ms, cello 238 / 485 ms, electric bass 154 / 425 ms, steel guitar 94 / 271 ms. The piano took
  about 0.2 s in round 3; with 8 layers a phone will need on the order of a second, so the current
  instrument, the band and the likely next ones should be requested ahead of the first note (the
  bank's requestAsync), and a "loading" state shown while a big pack decodes. A pack could also be
  split (attack portions first) if the engine wants to play before the whole pack is decoded.

## 7. Round 5: searched again for the oud and the Arabic instruments

Same policy as section 1 (unclear licence = not used). Round 4's rejections were not redone. Searched:
Freesound (site search with and without the CC0 / Attribution filters, by uploader for every CompMusic
recordist, and by sound id around the CompMusic Istanbul sessions), Wikimedia Commons (categories: the
search API refused this host, and the file server rate-limited it after the first download), the
Internet Archive (advanced search by title and subject, licence read from each item's metadata),
Zenodo / CompMusic Dunya, sfzinstruments.github.io (Karoryfer, Versilian, others), VCSL's file tree.

| Candidate (author) | Licence (where verified) | What it is | Decision |
|---|---|---|---|
| **Freesound 115399 "oud.wav"** (xserra / Xavier Serra, CompMusic; musician Hamza Zeytinoglu, Istanbul, 20 Feb 2011, Sony PCM-D50) | CC BY 4.0 (sound page) | 56 s of solo oud, close, quiet room | **Measurement reference** (oud.turkish fit). As samples: 204 notes, 15 ring >= 0.6 s before the next stroke (6 >= 1 s), on 9 semitones, makam intonation (median 14 cents off equal temperament): not enough for an instrument; kept as the candidate for a hybrid (recorded attacks) |
| Freesound 115393 bouzouki, 115394/115395 cümbüş, 115400 tanbur, 115401 yaylı tanbur, 115398 ney, 115392 bendir, 115396 darbuka, 115397 kudüm (same session) | CC BY 4.0 | solo phrases | **Measurement references** (bouzouki, buzuq/saz via the tanbur, kamancheh via the yaylı tanbur, ney). Percussion left to the rhythm worker |
| **Freesound 162410 "Fez-ud_tuning.flac"** (hieronyme; Zoom H2, Fez, 2010) | CC BY 4.0 | an ud being tuned: open strings plucked and left to ring | **Measurement reference** (world.oud fit: decay of open strings). As samples: 19 notes >= 0.6 s on 8 semitones, drifting while tuned; a field recording (room noise -44 dB) |
| **Freesound 640582 "Oud_Body_Moving_Hits.wav"** (gokalp_gonen; two AKG CK93, Zoom H6) | CC0 (sound page; a foley recordist's own session) | knuckle taps on an oud's body | **Measured: the oud's body modes** (91, 138, 208, 250-330, 440-885 Hz) now in the model. Not bundled |
| Freesound 194700 (ajaysm, uşşak motif on kemençe, 10 s) | CC BY 4.0 | short motif | measurement reference for the kamancheh (a proxy) |
| Freesound 338238 (brightonmatt2, "Old guy playing the rebab", Morocco) | CC0 | field recording, a performer who is not the uploader | measurement reference only (a proxy); not bundled (the performer's consent is not stated) |
| Freesound 128355 (kafokafo "oud and ney"), 386064 (processed oud), 424388 | CC0 | mixes, effects | not usable |
| Freesound 160461 "Oud.wav" (deleted user) | CC0 | "the original samples ... I put them into my Akai 2000, looped them": a sampler set of unknown origin | **Rejected** (provenance) |
| Wikimedia Commons "Oud open Strings.ogg" (Bottomline), "Oud music by Andy R. Jordan" (WMF commission) | CC BY-SA 3.0 (+ GFDL) | open strings, 6 notes, 22 kHz; a performance | **Rejected for bundling** (share-alike); "Oud open Strings" used for measurement only (not in the repository) |
| Zenodo 1291776 Arab-Andalusian corpus (CompMusic) | CC BY-NC 4.0 | 164 concert recordings | **Rejected** (NonCommercial; the rights holders of the audio are not named) |
| Internet Archive "Egypt Oud Challenge" (ChrisK) | CC public domain (old deed) | oud over a drum machine, MP3 | not usable as samples (the drum loop runs under every note) |
| Internet Archive "turkish-instrumental-music" | CC0 label | re-uploads of stock-music tracks by a throwaway account | **Rejected** (the uploader is not the rights holder) |
| Internet Archive aporee "Duo Oud/Darbouka", Bahrain | Public Domain Mark (by the recordist) | field recording of street performers with a generator behind | **Rejected** (performers' rights; noise) |
| Karoryfer "Kemençe Of The Black Sea", "Turkish Rebab" | commercial | | **Rejected** |
| Pianobook instruments | free download; its terms do not allow redistributing the samples | | **Rejected** |
| VCSL (Versilian) | CC0 | no oud, kamancheh, qanun or ney; plucked strumstick, dan tranh, psaltery | nothing for the Arabic instruments |

**Result:** no new pack this round. What exists with a clean licence is either too few sustained notes
(the Istanbul and Fez ouds) or not the instrument (proxies for the kamancheh). Those recordings were
used to **measure** the models (docs/SOUND_RANKING.md, section 3), which is where they moved the most:
the oud's long-term spectrum from 12.4-15.8 dB to 5.0-8.6 dB of real ouds.

## 8. Round 6: the oud, the ney, the kamancheh, searched once more

Same policy (unclear licence = not used); round 4's and round 5's decisions were not redone. Searched:
Freesound (site search for oud / ud / Arabic lute / oud note / oud sample / oud string / oud multisample,
kamancheh / kamanche / kemençe / rebab / spike fiddle / Arabic violin), Zenodo (API: oud, Arabic lute,
kamancheh, kemençe, qanun, ney, makam instrument samples, Turkish makam isolated notes), CompMusic Dunya
(the server answered 503; its audio is behind an account and the commercial recordings' rights in any
case), the Internet Archive (advanced search: oud with sample / notes / multisample / sfz / soundfont,
kamancheh, kamanche), Europeana (API: oud, sound), the Library of Congress (audio: oud).

| Candidate | Licence (as found) | What it is | Decision |
|---|---|---|---|
| Freesound 550875, 550882 "#10 Oud Motif C#4" ... (tarane468) | CC0 label | "I found this sound somewhere in the net as a free sound for Yamaha Motif": keyboard-ROM samples, three per octave | **Rejected** (provenance: a keyboard maker's samples re-uploaded) |
| Freesound 172682-4 (hammondman), 328871 (MG_NYC) | CC0 label | (round 4 already rejected them: 3 notes, keyboard-preset-style set) | unchanged |
| Zenodo 16296758 "Subset of MICM: Persian Dastgah Music Audio Dataset" | CC BY 4.0 label | 7,134 eight-second cuts of commercial Persian classical recordings (tar, setar, santur, kamancheh, ney, oud, ensembles), 32 kHz | **Rejected** (the uploader is not the rights holder of the recordings; ensembles, not single notes) |
| Zenodo 1284501, 1283344, 1287656, 168208 (CompMusic Turkish makam datasets) | CC BY 4.0 / CC BY-NC-ND 4.0 | annotations and scores (audio not included, or NC-ND) | not audio / **Rejected** (NC-ND) |
| Zenodo 22843268 "Geometry and measured intonation of 62 historical nays" | CC BY 4.0 | bore and hole measurements, no audio | not samples (noted for a later ney-intonation round) |
| Europeana: BnF 78 rpm sides (Bichi Slama "Taksim Arbi, solo de aoûd", Oudi Nevress Bey, Kemal Bey kemençe ...) | Public Domain Mark on Europeana, but the BnF's own record says "No Copyright - Other Known Legal Restrictions" (Gallica: commercial reuse under its own terms) | 1910s-1920s shellac transfers: surface noise, ~5 kHz bandwidth, accompanied | **Rejected** (licence not clean for an app; not usable as samples) |
| Europeana: Internet Culturale oud taqsims | In Copyright | | **Rejected** |
| Library of Congress, California folk music project 1939 ("Tuning of oud belonging to Mrs. Goshtigian and a modal scale") | no licence: "not aware of any U.S. copyright" | aluminium-disc field recording | **Rejected** (no licence statement for the performance; quality) |
| Internet Archive (oud, kamancheh) | mostly none; some CC BY-NC-ND | performances, radio, re-uploads of albums | **Rejected** |
| Freesound 348175 "Rebab" (redafs), 253960 Javanese rebab, erhu / huqin uploads | | other instruments | not the kamancheh |

**Result:** still no oud, kamancheh or ney multisample with a clean licence. The recordings of round 5
(Istanbul and Fez ouds, the CompMusic Istanbul session, avnonsen's ney, ajaysm's kemençe) remain the
**measurement references** (not bundled); round 6 used them to fit the oud body, the ney's radiated
partials and the Arabic violin (docs/SOUND_RANKING.md, round 6). A recorded oud pack needs a recording
made for the purpose (an oud played note by note, every course, two dynamics or more), which no public
archive searched here has with a clean licence.
