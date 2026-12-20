# Recordings for the "Build an instrument" tests

All real recordings, all with a clean licence. Each file is a take as the app would receive it from the
microphone or from an imported file (a WAV), cut from the source as listed; nothing else was done to the audio
(mono mix, 16-bit).

| File | Source | Licence | What was done |
|---|---|---|---|
| `kanun-free-take.wav` | Freesound 211133 "kanun_moderate_Chromatic_moreIsolated" by Barış Bozkurt (barisbozkurt), CompMusic, recorded in Üsküdar, Istanbul. https://freesound.org/people/barisbozkurt/sounds/211133/ (public HQ preview, MP3) | **CC0 1.0** (stated on the sound page, checked 2026-12-20) | 22.2 s to 53.9 s of the recording: one take, 12 kanun notes struck one after the other (G#5 down to A4) plus two stray touches of the strings. 44.1 kHz. Lossy source (MP3). |
| `guitar-<midi>-soft.wav`, `guitar-<midi>-loud.wav` | Meta Open Sound "Meta Steel Guitar" v1.0.0, `INSGuitarSteel_StringA_Vel01_<note>_01.wav` (soft) and `..._Vel03_...` (loud), E3 G3 A#3 C#4 E4. https://github.com/facebookincubator/Meta-open-sound | **CC0 1.0** (collection LICENSE) | First 1.6 s of each note (the string still rings when the take stops). `guitar-61-loud.wav` is the A-string C#4 (first 1.2 s) followed by the D-string C#4 (1.6 s): one take in which the player strikes the note twice. 48 kHz. |
| `clarinet-74.wav`, `clarinet-77.wav` | VSCO-2 Community Edition, Woodwinds/Clarinet/susLong `DCClar_susLong_D4_v2_rr1_sum.wav` and `..._F4_...` (Versilian Studios). https://github.com/sgossner/VSCO-2-CE | **CC0 1.0** | First 4.5 s (held note; cut before its release). The files are named D4/F4 but sound D5/F5 (measured 588 / 700 Hz); the tests name them by what they sound. 44.1 kHz. |

The kanun take is the main proof: a real plucked oriental instrument, many notes in one take, no preparation.
There is still no oud recording with a verifiable clean licence (docs/SAMPLE_SOURCES.md); the app's answer is
the flow these files test: record your own.
