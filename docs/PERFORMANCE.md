# Performance

## Sound chain under full load (round 4: convolution reverb, effects, master, recording)

Measured by the engine test `full_band_with_convolution_and_recording_cpu`
(`engine-tests/fx_tests.inc`) on the build host: an x86-64 virtual machine with 4 shared cores,
the engine built `-O3 -ffast-math` as for the app. **These are host numbers, not phone numbers**; the
phone reports its own load in Settings (AudioController `StreamInfo.cpuLoad`).

The load: the 8-part arranger band (drums, bass, two chord parts, pad, three phrases; drum synth,
analog, piano model, bowed, accordion, plucked, reed and lute models) with the live melody slot, every
part through its EQ, compressor and insert reverb and sending to the reverb bus, a chord change every
0.4 s, a melody note every 0.2 s, the default master chain (EQ, glue compressor, true-peak limiter),
MIDI recording of the band and audio capture of the microphone input to a WAV file, 192-frame
callbacks (4 ms at 48 kHz), 15 s.

| Configuration | Time per 4 ms callback (mean) | Share of one host core |
|---|---|---|
| Band, classic (FDN) reverb | 553 us | 13.8 % |
| Band + convolution reverb (wedding hall, 1.9 s response) | 581 us | 14.5 % |
| + phone-speaker profile + MIDI and audio recording | 581 us | 14.5 % |

No allocation in the audio callback in any of them (checked by the test's allocation counter). The
worst single callback on this shared machine varied between 1.2 and 3.9 ms from run to run (other
jobs on the same cores); the mean is the stable figure.

The pieces on their own (one host core, per second of stereo audio):

| Piece | ms of CPU per second of audio |
|---|---|
| Convolution, room (0.69 s response) | 6.9 |
| Convolution, small hall (1.61 s) | 9.5 |
| Convolution, wedding hall (1.89 s) | 10.4 |
| Convolution, plate (2.60 s) | 12.4 |
| Convolution, stone sanctuary (2.90 s) | 13.1 |
| True-peak limiter (20 kHz band limit, 8x detector) | 4.0 |
| Classic FDN reverb | 4.8 |
| Distortion, 4x oversampled (only when switched on) | 8.2 |

The convolution's work per 256-sample block is even: the head (16 partitions of 256) is computed
every block, the tail (2048-sample partitions) one eighth per block, so there is no burst every
2048 samples.

### Memory

| What | Size |
|---|---|
| Reverb spaces in the APK (`assets/ir/*.wav`, float) | 2.7 MB |
| One loaded space (kernel spectra): room / small hall / wedding hall / stone / plate | 0.6 / 1.2 / 1.5 / 2.2 / 2.0 MB |
| All five loaded | 7.5 MB |
| Convolver state (input spectra for up to 4.2 s, output ring) | 1.6 MB per renderer |

Only the space in use is loaded (in the background, 2-10 ms of work on the host); the classic
reverb plays until it is ready.

### Estimate for the S25 Ultra

Not measured on the phone. The Snapdragon 8 Elite's performance cores are at least as fast per core
as this virtual machine's, and the engine's inner loops (the convolution's multiply-accumulate over
split complex arrays, the limiter's interpolator) are plain loops that the NDK's clang vectorises
for NEON. Expect the shares above or lower; the convolution adds about 1 % of one core, the whole
round-4 chain (convolution, limiter, speaker profile) about 2 %.
