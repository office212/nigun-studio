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
verified from the source itself is included. All packs are mono, 48 kHz, 16-bit after decoding.

Licence texts: `licenses/CC0-1.0.txt`, `licenses/CC-BY-3.0.txt` (and the Salamander README with its
licence statement, `licenses/SalamanderGrandPiano-README.txt`).

### piano_grand.nsp — Salamander Grand Piano V3 (CC BY 3.0, attribution required)

- What: Yamaha C5 grand piano, sampled in minor thirds, 16 velocity layers in the original.
- Author: Alexander Holm (axeldenstore at gmail dot com). Licence: Creative Commons Attribution 3.0
  Unported, as stated in the README inside the archive ("Licence: CC-by
  http://creativecommons.org/licenses/by/3.0/ Author: Alexander Holm").
- Source URL: https://freepats.zenvoid.org/Piano/SalamanderGrandPiano/SalamanderGrandPianoV3+20161209_44khz16bit.tar.xz
  (FreePats mirror of the 44.1 kHz/16-bit edition; also at https://archive.org/details/SalamanderGrandPianoV3).
- Files used: all 30 notes (A0, C1, D#1, F#1 ... A7, C8) x layers v5, v9, v12, v15 = 120 files of
  `44.1khz16bit/*.wav`. Release and pedal samples are not used.
- Processing (`scripts/samples/build_piano.py`): channels averaged to mono; resampled to 48 kHz
  (SoX resampler); start trimmed to the onset; tail cut where it falls below -60 dB or at 2.5-9 s
  depending on register (soft layer 20 % shorter), with a cosine fade; one global gain; each note's
  tuning measured and stored in its zone (capped at +-25 cents) so the engine plays it exactly at the
  requested (equal-tempered or maqam) pitch; Ogg Vorbis q3.
- Attribution text (README, this file; the in-app credits screen should show it too): "Piano: Salamander Grand Piano V3 by Alexander Holm,
  CC BY 3.0. Modified (mono, trimmed, re-encoded)."
- Size 4.4 MB; 54.5 MB of memory when loaded.

### strings_ensemble.nsp — VS Chamber Orchestra: Community Edition (CC0 1.0)

- What: violin section and cello section, sustained with vibrato.
- Author: Versilian Studios LLC (Sam Gossner, Simon Dalzell; sample cutting Elan Hickler). Licence:
  CC0 1.0 Universal (repository LICENSE file).
- Source URL: https://github.com/sgossner/VSCO-2-CE (raw files from `master`).
- Files used: `Strings/Violin Section/susVib/VlnEns_susVib_{G2,A2,B2,D3,F#3,A3,C4,E4,G4,B4,D5}_v{1,2}.wav`
  and `Strings/Cello Section/susvib/susvib_{C1,E1,G1,B1,D2,F2}_v{1,3}_1.wav` (34 files). The
  library's note names are one octave below MIDI convention (its "G2" violin is the open G3 string);
  each sample's pitch was measured and the mapping corrected.
- Processing (`scripts/samples/build_strings.py`): mono, 48 kHz, onset trim, a 1.6-4 s sustain loop
  chosen by waveform correlation with a baked 0.25 s equal-power crossfade (notes can be held
  indefinitely), tuning measured on a harmonic near 700 Hz, each note levelled so the sections match
  (the cellos were recorded 13-15 dB louder), two velocity layers, Ogg Vorbis q3.
- Size 1.7 MB; 17.8 MB of memory when loaded.

### percussion.nsp — Versilian Community Sample Library (CC0 1.0)

- What: drum-kit pieces and hand percussion: modern snare (snares on), cross-stick, claps, hi-hat
  (closed, pedal, open), two toms (stick), suspended cymbal (stick hits as crash, bell), tambourines,
  cowbell, bongos, congas, small shaker, claves; Middle Eastern: darbuka (five strokes), frame drums
  (large, small), finger cymbals (sagat), cajon.
- Author: Versilian Studios LLC (Sam Gossner). Licence: CC0 1.0 Universal (repository LICENSE file;
  README: "This collection is under a Creative Commons 0 license").
- Source URL: https://github.com/sgossner/VCSL (raw files from `master`).
- Files used: 144 files from `Membranophones/Struck Membranophones/{Darbuka, Frame Drum, Snare Drum,
  Modern 1, Snare Drum, Modern 3, Tom 1/Stick, Tom 2/Stick, Bongos, Conga}` and `Idiophones/Struck
  Idiophones/{Hi-Hat Cymbal, Suspended Cymbal 1, Suspended Cymbal 2, Claps, Tambourine 1, Tambourine 2,
  Cowbells, Shaker, Small, Claves, Finger Cymbals, Cajon}`; the list per key is in
  `scripts/samples/build_percussion.py`.
- Processing: mono, 48 kHz, onset trim, tail cut at -60 dB or 0.4-3.5 s with a fade; velocity layers
  from the library's dynamics, round robins kept; each stroke scaled to a target peak so the kit is
  balanced; floor toms are the low tom tuned down; the closed sagat is the finger cymbal damped after
  60 ms; Ogg Vorbis q4. Strokes VCSL has no recording for (kick, ride, riq/daf/bendir/mazhar jingle
  drums, tabl, poyk ...) stay synthesised.
- Size 1.7 MB; 13.3 MB of memory when loaded.

### guitar_nylon.nsp — FreePats Spanish classical guitar (CC0 1.0)

- Author: Roberto (roberto@zenvoid.org) for the FreePats project, recorded 2008, version 2019-06-18.
  Licence: CC0 1.0 (`cc0.txt` and readme in the archive).
- Source URL: https://freepats.zenvoid.org/Guitar/SpanishClassicalGuitar/SpanishClassicalGuitar-SFZ-20190618.7z
- Files used: the 39 samples from E2 up (`samples/*.wav`); the detuned bass-string samples below E2
  are left out.
- Processing (`scripts/samples/build_sfz_simple.py`): mono, 48 kHz, onset trim, ring cut at -60 dB or
  4 s (2.8 s above C5) with a fade, tuning measured, note-to-note level evened out (at most +-6 dB),
  Ogg Vorbis q3. 0.8 MB; 9.7 MB in memory.

### clarinet.nsp — FreePats Clarinet (CC0 1.0)

- Authors: Tyler Dence (recording engineer) and Kaili Dence (performer), contributed to FreePats in
  2017; sound bank by Roberto (roberto@zenvoid.org), version 2019-08-18. Licence: CC0 1.0 (readme).
- Source URL: https://freepats.zenvoid.org/Reed/Clarinet1/Clarinet-SFZ-20190818.tar.xz
- Files used: all 9 samples (D3 ... Bb5).
- Processing: mono, 48 kHz, onset trim, new sustain loops found near the SFZ's loop points at 48 kHz
  with a 0.15 s baked crossfade, tuning measured, note-to-note level evened out, Ogg Vorbis q3.
  0.7 MB; 7.6 MB in memory.

### Instruments that stay synthesised

Oud, qanun and ney (and the other Middle Eastern melodic instruments) remain physical models: no
multisampled recording of them with a licence that could be verified from the source (CC0 or CC BY
with clear attribution) was reachable from here. Their models were improved instead (see
`docs/SOUND.md`).

## stb_vorbis (`app/src/main/cpp/engine/third_party/stb_vorbis.c`)

- Ogg Vorbis decoder v1.25 by Sean Barrett, https://github.com/nothings/stb (raw file from `master`).
- Licence: dual MIT / public domain (Unlicense), text at the end of the file and in
  `licenses/stb_vorbis-MIT-or-PublicDomain.txt`. Unmodified.
- SHA-256: `97a8febc738e6a29fafc8d8bc557c7f17ad3db7ba6544485f59395cc6008b764`
