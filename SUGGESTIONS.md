# Suggestions — NOT built

Everything on this list is an idea only. None of it exists in the app, and nothing in the UI
pretends otherwise.

1. **Multi-core rendering.** The engine renders all tracks on one audio thread. Rendering
   tracks on worker threads (Snapdragon 8 Elite has 8 cores) would allow far heavier projects.
2. **Time-stretching audio clips** when the tempo changes (audio regions stay locked to the
   sample clock; only their start follows the tempo).
3. **MIDI file import** (export exists).
4. **Tempo and time-signature changes inside a song** (one tempo and signature per project).
5. **MP3 export** via an MIT/BSD-licensed encoder, if one of acceptable quality appears.
6. **A sampled piano** from a verified CC0 source as an alternative to the modal piano.
7. **Per-note pitch bend / MPE** from MIDI controllers (bend is per track today).
8. **Audio input effects while recording** (monitoring is dry; effects apply on playback).
9. **Comping / takes**: multiple takes in one lane with a take chooser.
10. **Group tracks / buses beyond the two send buses**, and sidechain compression.
11. **Automation for every parameter** (today: volume, pan and filter are drawn in the piano
    roll; the engine already accepts any track parameter).
12. **Chord detection from audio** and **audio-to-MIDI** for recorded melodies.
13. **Ableton Link** style sync with other devices (would need networking, which the app
    deliberately does not have).
14. **Tablet / foldable two-pane layouts** (arrange and piano roll side by side).
15. **Instrumented UI tests on a device farm** (only JVM and native unit tests run in CI).
16. **Sampled oriental instruments** from verified CC0 recordings, as an alternative to the
    physical models.
17. **Maqam modulation inside a song** (one tuning per project today) and an upper/lower jins that
    differs between ascent and descent (e.g. Saba, Bayati's descent).
18. **Tuning import** from Scala (.scl) files.
19. **Per-note ornaments in the piano roll** (trill/vibrato are live-play and composer notes today).
20. **Camera: two-hand modes** (e.g. one hand plays, the other bends) and an on-device test
    recording mode to replay a hand session for debugging.
21. **Rhythm editor for new user rhythms** saved to a personal library (editing today happens in
    the drum clip after applying a rhythm).
