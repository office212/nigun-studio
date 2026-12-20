// Round 6: playing that feels like an instrument. The live path from a key press to the first sample.
// Included by tests.cpp (uses its framework and helpers).
#include <thread>

TEST(live_queue_is_lock_free_and_loses_nothing) {
    // four threads post notes at once (a touch, MIDI, the band, the quarter-tone buttons) while the
    // audio thread drains: every event arrives exactly once, in order per producer
    Mpsc<LiveEvent, 2048> q;
    const int perThread = 20000, threads = 4;
    std::atomic<bool> go{false};
    std::vector<std::thread> ps;
    for (int t = 0; t < threads; ++t)
        ps.emplace_back([&, t] {
            while (!go.load()) {}
            for (int i = 0; i < perThread; ++i) {
                LiveEvent e{LiveEvent::NoteOn, (uint8_t)t, (uint8_t)(i & 127), (float)i};
                while (!q.push(e)) std::this_thread::yield();   // full: the consumer is behind
            }
        });
    std::vector<int> next(threads, 0);
    int got = 0, outOfOrder = 0;
    go = true;
    auto t0 = std::chrono::steady_clock::now();
    while (got < perThread * threads) {
        LiveEvent e;
        while (q.pop(e)) {
            if ((int)e.value != next[e.track]) ++outOfOrder;
            next[e.track] = (int)e.value + 1;
            ++got;
        }
        if (std::chrono::steady_clock::now() - t0 > std::chrono::seconds(20)) break;
    }
    for (auto& th : ps) th.join();
    std::printf("    %d events from %d threads, %d out of order\n", got, threads, outOfOrder);
    CHECK(got == perThread * threads, "events lost: %d of %d", got, perThread * threads);
    CHECK(outOfOrder == 0, "%d events out of order", outOfOrder);
    CHECK(std::atomic<uint32_t>{}.is_lock_free(), "atomics are lock-free on this target");
}

TEST(live_limiter_window_is_1ms_and_still_never_over_ceiling) {
    // the live renderer's limiter delays the audio by 59 samples (1.2 ms) instead of 155 (3.2 ms) and
    // keeps its guarantee: hot material stays under the -1 dBTP ceiling (16x reference)
    Limiter live; live.setLookahead(Limiter::kLiveLook);
    Limiter exp;
    std::printf("    limiter delay: live %d samples (%.2f ms), export %d samples (%.2f ms)\n", live.delaySamples(),
                live.delaySamples() * 1000.0 / kSampleRate, exp.delaySamples(), exp.delaySamples() * 1000.0 / kSampleRate);
    CHECK(live.delaySamples() == 59 && exp.delaySamples() == 155, "delays %d / %d", live.delaySamples(), exp.delaySamples());
    // measured delay: a click through each, under the ceiling (no gain reduction)
    for (Limiter* l : {&live, &exp}) {
        std::vector<float> L(1024, 0.f), R(1024, 0.f);
        L[100] = R[100] = 0.25f;
        l->process(L.data(), R.data(), 1024, -1.f, 0.f);
        int pk = 0; for (int i = 0; i < 1024; ++i) if (std::fabs(L[i]) > std::fabs(L[pk])) pk = i;
        CHECK(pk - 100 == l->delaySamples() || std::abs(pk - 100 - l->delaySamples()) <= 1, "click delayed %d samples (expected %d)", pk - 100, l->delaySamples());
    }
    Rng rng(9);
    const int n = kSampleRate * 2;
    std::vector<float> L(n), R(n);
    for (int i = 0; i < n; ++i) { int k = i % 9000; L[i] = (k < 2 ? 0.95f : 0.f) + 0.6f * std::exp(-k / 500.f) * rng.bi() + 0.4f * std::sin(kTwoPi * 80.f * i / kSampleRate); R[i] = 0.9f * L[i]; }
    for (int i = 0; i < n; i += 192) live.process(L.data() + i, R.data() + i, std::min(192, n - i), -1.f, 15.f);
    const double tp = std::max(fxt::truePeakRef(L), fxt::truePeakRef(R));
    std::printf("    live window, drums + bass driven +15 dB: true peak %.2f dBTP\n", tp);
    CHECK(tp <= -1.0 + 0.02, "true peak %.3f dBTP over the ceiling", tp);
}

TEST(live_note_sounds_in_the_first_burst) {
    // A note posted between two callbacks sounds in the very next callback. Measured from the start of
    // that callback (master chain and limiter included) at a 96-frame (2 ms) burst: the first non-zero
    // sample (above -100 dBFS) and the first above -60 dBFS (where the instrument's own attack shows).
    // "before" = the same with the 3 ms limiter window that live playing used until round 6 (the
    // export renderer still uses it).
    struct Case { const char* name; int kind; };
    const Case cases[] = {{"analog synth", KIND_ANALOG}, {"FM e-piano", KIND_FM}, {"plucked string", KIND_PLUCK},
                          {"bowed string", KIND_BOWED}, {"reed", KIND_REED}, {"flute", KIND_FLUTE}, {"lute", KIND_LUTE},
                          {"hammered", KIND_HAMMERED}, {"free reed", KIND_FREEREED}};
    auto onset = [](int kind, bool live, int& first60) {
        ParamStore ps; SamplePool pool;
        modelSetup(ps, 0, kind);
        auto ren = std::make_unique<Renderer>(&ps, &pool, live);
        ren->ensureTrack(0);
        Song s = makeSong({});
        ren->setSong(&s);
        std::vector<float> L(96), R(96);
        for (int i = 0; i < 20; ++i) ren->process(L.data(), R.data(), 96);   // idle stream
        ren->handleLive({LiveEvent::NoteOn, 0, 64, 0.8f});
        int first = -1; first60 = -1;
        for (int b = 0; b < 20 && first60 < 0; ++b) {
            ren->process(L.data(), R.data(), 96);
            for (int i = 0; i < 96; ++i) {
                const float a = std::max(std::fabs(L[i]), std::fabs(R[i]));
                if (first < 0 && a > 1e-5f) first = b * 96 + i;
                if (first60 < 0 && a > 1e-3f) first60 = b * 96 + i;
            }
        }
        return first;
    };
    for (const Case& c : cases) {
        int a60 = 0, b60 = 0;
        const int a = onset(c.kind, true, a60), b = onset(c.kind, false, b60);
        std::printf("    %-15s first non-zero sample: frame %3d (%.2f ms; before %3d = %.2f ms); above -60 dBFS: %.2f ms (before %.2f ms)\n",
                    c.name, a, a * 1000.0 / kSampleRate, b, b * 1000.0 / kSampleRate, a60 * 1000.0 / kSampleRate, b60 * 1000.0 / kSampleRate);
        // the instrument itself starts inside the first burst; the limiter then delays everything by 59 samples
        // (the hammered model's own hammer travel takes 93 frames: still inside the burst)
        Limiter liveLim; liveLim.setLookahead(Limiter::kLiveLook);
        CHECK(a >= 0 && a - liveLim.delaySamples() < 96, "%s: first sound at frame %d, the instrument not in the first 96-frame burst", c.name, a);
        CHECK(b - a >= 90, "%s: the live limiter window saves %d frames", c.name, b - a);
    }
}

