"""Writes v2_pack.nsp, the fixture of the engine test sample_pack_v2_format, with scripts/samples/nsp.py
(so the writer and the C++ parser are tested against each other). Run from the repository root:
    python3 engine-tests/fixtures/make_v2_pack.py"""
import os
import sys

import numpy as np

sys.path.insert(0, os.path.join(os.path.dirname(__file__), "..", "..", "scripts", "samples"))
import nsp  # noqa: E402

t = np.arange(4800) / nsp.SR
soft = 0.3 * np.sin(2 * np.pi * 261.63 * t)
loud = 0.6 * (np.sin(2 * np.pi * 261.63 * t) + 0.3 * np.sin(2 * np.pi * 523.25 * t))
noise = 0.2 * np.random.default_rng(1).standard_normal(2400) * np.exp(-np.arange(2400) / 300)
slur = 0.4 * np.sin(2 * np.pi * 261.63 * t)
samples = [(nsp.encode_pcm(x), 0, 0) for x in (soft, loud, noise, slur)]
zones = [
    nsp.Zone(0, 0, 127, 60, lovel=0, hivel=71, xf_out_lo=56, offset=48, offset_rand=24),
    nsp.Zone(1, 0, 127, 60, lovel=56, hivel=127, xf_in_hi=71),
    nsp.Zone(2, 0, 127, 60, trigger=nsp.TRIG_RELEASE, rt_decay=3.0, flags=nsp.FIXED_PITCH),
    nsp.Zone(3, 0, 127, 60, trigger=nsp.TRIG_LEGATO, legato_offset=0),
]
out = os.path.join(os.path.dirname(__file__), "v2_pack.nsp")
print(out, nsp.write_pack(out, samples, zones, gain=1.0, flags=nsp.PACK_DAMPERS, auto_xfade=-1.0), "bytes")
