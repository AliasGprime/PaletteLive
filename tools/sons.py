"""Fabrique les sons d'alerte de PaletteLive. Sons originaux, calculés de toutes pièces : aucun enregistrement."""
import math, random, struct, sys, wave
from pathlib import Path

RATE = 22050
OUT = Path(__file__).resolve().parent.parent / "app/src/main/res/raw"
TAU = 2 * math.pi


def render(seconds, f):
    return [f(i / RATE) for i in range(int(seconds * RATE))]


def env(t, length, attack=0.01, release=0.08):
    if t < 0 or t >= length:
        return 0.0
    return min(1.0, t / attack, (length - t) / release)


def horn(t, freq, partials=9):
    return sum(math.sin(TAU * freq * n * t) / n ** 0.9 for n in range(1, partials + 1))


def organ(t, freq):
    return sum(a * math.sin(TAU * freq * n * t) for n, a in ((1, 1), (2, .6), (3, .35), (4, .3), (6, .12), (8, .1)))


def notes(seq, voice, gap=0.0):
    """Suite de notes (début, durée, fréquence)."""
    return lambda t: sum(env(t - s, d - gap) * voice(t - s, f) for s, d, f in seq if s <= t < s + d)


def siren(t):
    return env(t, 2.2, .04, .25) * sum(horn(t, f) for f in (185, 233.1, 277.2))


def whistle(t):
    e = env(t, .22, .01, .03) + env(t - .32, .75, .01, .08)
    trill = .65 + .35 * math.sin(TAU * 32 * t)
    return e * trill * (math.sin(TAU * 2350 * t) + .6 * math.sin(TAU * 2480 * t) + .15 * random.uniform(-1, 1))


def ping(t, freq, decay):
    return sum(a * math.exp(-t * decay * d) * math.sin(TAU * freq * r * t)
               for r, a, d in ((1, 1, 1), (2.76, .6, 1.6), (5.4, .35, 2.4), (8.93, .2, 3.5)))


def post(t):
    knock = math.exp(-t * 60) * math.sin(TAU * 160 * t)
    return min(1, t / .001) * (ping(t, 740, 3.2) + 1.2 * knock) * min(1, (1.4 - t) / .1)


def bell(t):
    out = min(1, t / .003) * ping(t, 660, 3) if t < 1.7 else 0
    if t >= .45:
        out += min(1, (t - .45) / .003) * ping(t - .45, 523.3, 3)
    return out * min(1, (1.7 - t) / .15)


def drums(t):
    out = 0
    for s in (0, .2, .4, .52, .64, .9):
        u = t - s
        if u >= 0:
            out += math.exp(-u * 13) * math.sin(TAU * (95 * u + 6 * (1 - math.exp(-u * 25)))) + .25 * math.exp(-u * 70) * random.uniform(-1, 1)
            out += .35 * math.exp(-u * 16) * math.sin(TAU * 230 * u)
    return out * min(1, (1.5 - t) / .1)


SOUNDS = {
    "son_sirene": (2.2, siren),
    "son_sifflet": (1.1, whistle),
    "son_descente": (1.6, notes([(0, .35, 311.1), (.35, .35, 277.2), (.7, .85, 207.7)], lambda t, f: horn(t, f, 5), .03)),
    "son_orgue": (1.9, notes([(0, .16, 392), (.16, .16, 523.3), (.32, .16, 659.3), (.48, .3, 784), (.8, .16, 659.3), (.96, .9, 784), (.96, .9, 523.3)], organ, .02)),
    "son_cloche": (1.7, bell),
    "son_poteau": (1.4, post),
    "son_tambours": (1.5, drums),
}

# Les sons brefs et percussifs paraissent faibles : on les comprime davantage.
DRIVE = {"son_poteau": 5, "son_cloche": 3, "son_tambours": 3}

random.seed(8)
OUT.mkdir(parents=True, exist_ok=True)
for name, (seconds, f) in SOUNDS.items():
    data = render(seconds, f)
    peak = max(map(abs, data))
    data = [math.tanh(v / peak * DRIVE.get(name, 1)) for v in data]
    peak = max(map(abs, data))
    pcm = [int(v / peak * 0.85 * 32767) for v in data]
    rms = math.sqrt(sum(v * v for v in pcm) / len(pcm)) / 32767
    with wave.open(str(OUT / f"{name}.wav"), "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(RATE)
        w.writeframes(struct.pack(f"<{len(pcm)}h", *pcm))
    print(f"{name:14} {seconds:.1f} s  niveau {rms:.2f}  début {pcm[0]}  fin {pcm[-1]}")
