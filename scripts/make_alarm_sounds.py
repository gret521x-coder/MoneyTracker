#!/usr/bin/env python3
"""Regenerate the Wife Waker 3000 alarm loops (v2.10: zero-silence relentless).

- wakeup_siren.wav: fast yelp-style wail, 700-1400 Hz sweep at 2.5 Hz, 8 s.
- wakeup_beeps.wav: machine-gun dual-tone 660/990 Hz swapping every 125 ms, 8 s.

Phase is computed ANALYTICALLY (not accumulated per-sample) so the total
cycle count over 8 s is an exact integer (siren 8400, beeps 6600) — the
MediaPlayer loop seam is sample-continuous and inaudible.
No fades, no gaps, peak ~0.95. Run: python3 scripts/make_alarm_sounds.py
"""
import math
import struct
import wave
from pathlib import Path

SR = 22050
DUR = 8.0
N = int(SR * DUR)
OUT = Path(__file__).resolve().parent.parent / "app/src/main/res/raw"


def timbre(phase):
    # Harsh alarm tone: fundamental + harmonics.
    return (math.sin(phase)
            + 0.30 * math.sin(2 * phase)
            + 0.15 * math.sin(3 * phase)) / 1.45


def render_phase(phase_fn):
    out = [timbre(phase_fn(i / SR)) for i in range(N)]
    peak = max(abs(x) for x in out) or 1.0
    return [int(x / peak * 0.95 * 32767) for x in out]


def write(name, samples):
    OUT.mkdir(parents=True, exist_ok=True)
    with wave.open(str(OUT / name), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(struct.pack("<" + "h" * len(samples), *samples))
    print("wrote", name, f"{len(samples) / SR:.1f}s")


def siren_phase(t):
    # 700-1400 Hz triangle sweep at 2.5 Hz => 20 sweeps in 8 s.
    # Mean 1050 Hz * 8 s = 8400 cycles (integer) + periodic part => seamless.
    c = (t * 2.5) % 1.0
    d_int = c * c - 0.5 * c if c < 0.5 else 1.5 * c - c * c - 0.5
    return 2 * math.pi * (1050 * t + 280 * d_int)


def beeps_phase(t):
    # 660/990 Hz square swap every 125 ms => 32 periods in 8 s.
    # Mean 825 Hz * 8 s = 6600 cycles (integer) + periodic part => seamless.
    p = t % 0.25
    s = -p if p < 0.125 else p - 0.25
    return 2 * math.pi * (825 * t + 165 * s)


if __name__ == "__main__":
    write("wakeup_siren.wav", render_phase(siren_phase))
    write("wakeup_beeps.wav", render_phase(beeps_phase))
    print("CRAZY_OK")
