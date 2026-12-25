"""Every sound in the game. Real recorded instruments, played by the phrases below.

Instruments: FluidR3 GM by Frank Wen, CC BY 3.0, note files from github.com/gleitz/midi-js-soundfonts.
The tunes are original. Only gunpowder, wind and snaps are made from noise, which is what they are.
"""
from pathlib import Path
import subprocess
import urllib.request
import numpy as np

ROOT = Path(__file__).parent
OUT = ROOT.parent / "app/src/main/res/raw"
LIB = ROOT / "instruments"
URL = "https://raw.githubusercontent.com/gleitz/midi-js-soundfonts/gh-pages/FluidR3_GM/"
SR = 44100
rng = np.random.default_rng(7)
NAMES = ["C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B"]
HARP, BANJO, STEEL, TWANG, MUTED, WHISTLE, BELL, GUN, WOOD, JINGLE, TAIKO, FIDDLE, FRET = (
    "harmonica", "banjo", "acoustic_guitar_steel", "electric_guitar_clean", "electric_guitar_muted", "whistle", "tubular_bells",
    "gunshot", "woodblock", "tinkle_bell", "taiko_drum", "fiddle", "guitar_fret_noise")
cache = {}


def midi(n):
    i = 2 if n[1] == "b" else 1
    return NAMES.index(n[:i]) + 12 * (int(n[i:]) + 1)


def raw(inst, n):
    if (inst, n) not in cache:
        f = LIB / f"{inst}-{n}.mp3"
        if not f.exists():
            f.write_bytes(urllib.request.urlopen(f"{URL}{inst}-mp3/{n}.mp3", timeout=30).read())
        x = np.frombuffer(subprocess.run(["ffmpeg", "-v", "error", "-i", str(f), "-ac", "1", "-ar", str(SR), "-f", "s16le", "-"],
                                         capture_output=True, check=True).stdout, "<i2") / 32768
        loud = np.abs(x) > 0.02 * np.abs(x).max()
        cache[inst, n] = x[max(0, loud.argmax() - 40):] / np.abs(x).max()  # no silence at the front, or cues feel late
    return cache[inst, n]


def play(inst, n, dur=None, vol=1.0, bend=None, shift=0.0, attack=0.0):
    """One note. bend is semitones over the note, as (start, end) or a list of points."""
    x = raw(inst, n)
    m = int((dur or len(x) / SR) * SR)
    curve = np.interp(np.linspace(0, 1, m), np.linspace(0, 1, len(bend)), bend) if bend else np.zeros(m)
    pos = np.cumsum(2 ** ((curve + shift) / 12))
    y = np.interp(pos, np.arange(len(x)), x, right=0) * vol
    fade = min(int(.06 * SR), m // 3)
    y[-fade:] *= np.linspace(1, 0, fade) ** 1.5
    if attack:
        a = int(attack * SR); y[:a] *= np.linspace(0, 1, a)
    return y


class Track:
    def __init__(self, seconds):
        self.x = np.zeros(int(seconds * SR))

    def add(self, at, y, vol=1.0):
        i = int(at * SR); n = min(len(y), len(self.x) - i)
        if n > 0:
            self.x[i:i + n] += y[:n] * vol
        return self


def low(x, hz):
    f = np.fft.rfftfreq(len(x), 1 / SR)
    return np.fft.irfft(np.fft.rfft(x) / np.sqrt(1 + (f / hz) ** 4), len(x))


def band(x, a, b):
    return low(x, b) - low(x, a)


def canyon(x, wet=.35, size=1.6, slap=.0):
    """A big empty place: a dusty echo, and one slap off the far wall."""
    n = int(size * SR); t = np.arange(n) / SR
    tail = band(rng.standard_normal(n), 250, 3800) * np.exp(-t * 4.2 / size)
    tail[:int(.018 * SR)] = 0
    tail /= np.sqrt((tail ** 2).sum())
    size2 = 1 << int(np.ceil(np.log2(len(x) + n)))
    y = np.fft.irfft(np.fft.rfft(x, size2) * np.fft.rfft(tail, size2), size2)[:len(x)]
    out = x + wet * y * (np.abs(x).max() / max(1e-9, np.abs(y).max())) * 1.2
    if slap:
        for k, g in ((.21, slap), (.43, slap * .5)):
            i = int(k * SR); out[i:] += g * low(x, 1500)[:-i]
    return out


def shiver(x, rate=7.2, depth=.55):  # the amp tremolo every western guitar has
    t = np.arange(len(x)) / SR
    return x * (1 - depth * (.5 + .5 * np.sin(2 * np.pi * rate * t)))


def noise(sec):
    return rng.standard_normal(int(sec * SR))


def fall(sec, k):
    return np.exp(-np.arange(int(sec * SR)) / SR * k)


def save(name, x, loud=.95, level=None):
    x = x - x.mean()
    end = int(.05 * SR); x[-end:] *= np.linspace(1, 0, end)
    x = np.tanh(1.6 * x / np.abs(x).max()) / np.tanh(1.6) * loud  # a little tape warmth, never clips
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "s16le", "-ar", str(SR), "-ac", "1", "-i", "-", "-c:a", "libvorbis", "-q:a", "5",
                    str(OUT / f"{name}.ogg")], input=(x * 32767).astype("<i2").tobytes(), check=True)
    made[name] = x


made = {}


def strum(tr, at, notes, inst=STEEL, vol=.5, gap=.022, dur=1.6):
    for i, n in enumerate(notes):
        tr.add(at + i * gap, play(inst, n, dur, vol * (1 - .06 * i)))


def twang(n, dur=1.4, vol=1.0, bend=None):
    """Low guitar, played near the bridge with the tremolo on."""
    return shiver(play(TWANG, n, dur, vol, bend) + .5 * play(STEEL, n, dur, vol, bend), 6.6, .4)


def spurs(vol=.5):
    t = Track(.5)
    for d, v in ((0, 1), (.05, .5), (.11, .75)):
        t.add(d, band(play(JINGLE, "C6", .3, v, shift=rng.uniform(5, 9)), 2500, 12000))
    return t.x * vol


def gun(vol=1.0):
    t = Track(1.6)
    t.add(0, noise(.25) * fall(.25, 55) * 1.0).add(0, play(GUN, "C4", 1.2, 1.3)).add(0, play(GUN, "C3", 1.4, .9)).add(.004, play(TAIKO, "C3", .6, 1.0))
    return canyon(np.tanh(2.2 * t.x), .4, 1.5, .28) * vol


def everything():
    # ---- the theme: whistle over guitar, original tune in D minor
    t = Track(9.2)
    for bar, chord in enumerate((["D3", "A3", "D4", "F4"], ["D3", "A3", "D4", "F4"], ["Bb2", "F3", "Bb3", "D4"], ["C3", "G3", "C4", "E4"])):
        for beat, v in ((0, .42), (.6, .2), (.9, .26), (1.2, .34), (1.5, .2)):
            strum(t, .5 + bar * 1.8 + beat, chord, vol=v, dur=.8)
        t.add(.5 + bar * 1.8, twang(chord[0][:-1] + "2" if chord[0][0] != "B" else "Bb2", 1.7, .55))
    tune = [("D5", .0, .85), ("E5", .9, .28), ("F5", 1.2, 1.1), ("C5", 2.4, .5), ("A4", 3.0, .55), ("Bb4", 3.6, .85), ("D5", 4.5, .28), ("F5", 4.8, .55), ("G5", 5.4, .75), ("E5", 6.2, .4), ("D5", 6.65, 1.6)]
    for n, at, d in tune:
        t.add(.5 + at, play(WHISTLE, n, d + .1, .62, bend=[-.7, 0, 0, 0, 0, -.15], attack=.03))
    strum(t, .5 + 7.2, ["D3", "A3", "D4", "F4", "A4"], vol=.45, gap=.05, dur=1.5)
    t.add(0, play(BELL, "D4", 2.5, .5)).add(7.7, play(BELL, "D4", 1.4, .4))
    save("theme", canyon(t.x, .3, 2.2), .8)

    # ---- the standoff: chimes, a shivering low guitar, one harmonica
    t = Track(6.2)
    for i, n in enumerate(["A4", "F4", "E4", "A4", "Bb4", "A4", "E4", "F4"]):
        t.add(i * .55, play(BELL, n, 1.6, .3))
    for at, n in ((0, "D2"), (2.2, "Bb2"), (3.85, "A2")):
        t.add(at, twang(n, 2.0, .85))
    t.add(1.1, play(HARP, "A4", 1.5, .42, bend=[-1.2, 0, 0, .15, 0], attack=.08)).add(2.75, play(HARP, "F4", .8, .36, bend=[0, 0, -.4], attack=.05))
    t.add(3.6, play(HARP, "E4", 2.0, .44, bend=[-.8, 0, .1, -.1, 0, -1.4], attack=.08))
    save("standoff", canyon(t.x, .4, 2.4), .85)

    # ---- cues
    t = Track(.95)  # cocking the hammer, then the string it sets humming
    for d, v, s in ((0, .8, 4), (.10, 1.2, -3)):
        t.add(d, play(WOOD, "C5", .09, v * .5, shift=s)).add(d, band(noise(.07) * fall(.07, 95), 1400, 7000) * v * .55).add(d, band(play(JINGLE, "C5", .12, v * .5, shift=s), 1500, 9000))
    t.add(.13, twang("A2", .8, .55))
    save("lock", canyon(t.x, .15, .8))

    t = Track(1.9)  # two steps in spurs, and two low notes: settle in
    t.add(0, twang("D3", .7, .8)).add(0, play(TAIKO, "C3", .3, .35)).add(.02, spurs(.55)).add(.42, twang("A2", 1.4, 1.0)).add(.42, play(TAIKO, "A2", .3, .4)).add(.45, spurs(.7))
    save("set", canyon(t.x, .3, 1.4))

    t = Track(.35).add(0, play(WOOD, "G4", .2, .9, shift=-5)).add(0, play(WOOD, "C5", .08, .35))
    save("tick", canyon(t.x, .25, .5), .6)

    t = Track(2.8)  # noon
    t.add(0, play(BELL, "D4", 2.7, 1.0)).add(0, play(BELL, "D3", 2.7, .9)).add(0, play(BELL, "A4", 1.6, .35)).add(0, play(WOOD, "C4", .06, .5)).add(0, play(TAIKO, "D3", .7, .6))
    save("bell", canyon(t.x, .2, 1.8), 1.0)

    # two bells that are not the bell: one too low, one cracked and choked
    t = Track(2.2).add(0, play(BELL, "Bb3", 2.1, 1.0, shift=-1)).add(0, play(BELL, "Bb2", 2.1, .8, shift=-1)).add(0, play(WOOD, "C4", .06, .4))
    save("fake_low", canyon(t.x, .2, 1.6), .95)
    t = Track(1.1).add(0, play(BELL, "D4", .28, 1.0)).add(0, play(BELL, "Ab4", .22, .7)).add(0, play(WOOD, "C4", .08, .7)).add(0, play(TAIKO, "D3", .3, .5))
    save("fake_dull", canyon(t.x, .15, .8), .95)

    save("shot", gun(), 1.0)

    t = Track(1.9)  # after the bang: a hard minor chord
    strum(t, .16, ["D3", "A3", "D4", "F4", "A4"], TWANG, .5, .012, 1.5)
    strum(t, .16, ["D2", "D3", "A3"], STEEL, .5, .012, 1.5)
    t.add(.15, play(TAIKO, "D2", .8, .9)).add(.16, play(BELL, "D5", 1.0, .25))
    save("hit", canyon(t.x, .3, 1.5))

    n = int(.95 * SR); s = np.arange(n) / SR  # a bullet singing off a rock
    f = 2100 * np.exp(-s * 1.5) + 260 * np.exp(-s * 3) * np.sin(2 * np.pi * (31 * s + 9 * s * s))
    ph = 2 * np.pi * np.cumsum(f) / SR
    whine = (np.sin(ph) + .35 * np.sin(2.01 * ph) + .5 * low(rng.standard_normal(n), 60) * np.sin(ph * 1.003)) * np.minimum(1, s / .02) * np.exp(-s * 3.6)
    t = Track(1.6).add(.10, band(noise(.05) * fall(.05, 120), 1200, 9000) * 1.6).add(.11, whine * .8)
    save("ricochet", canyon(t.x, .45, 1.4, .25), .8)

    t = Track(3.4)  # knees, then dirt, while a harmonica gives up
    t.add(0, twang("D2", 2.8, .8)).add(.05, play(HARP, "A4", .55, .7, bend=[0, 0, -.3], attack=.03)).add(.6, play(HARP, "F4", .5, .65, bend=[.3, 0, -.4]))
    t.add(1.1, play(HARP, "D4", 1.7, .75, bend=[.5, 0, 0, -.6, -2.6])).add(1.75, play(TAIKO, "C2", .8, 1.0)).add(1.9, play(TAIKO, "G2", .6, .6)).add(1.76, low(noise(.4), 700) * fall(.4, 14) * 1.2)
    save("die", canyon(t.x, .35, 2.0))

    t = Track(4.0)  # the winner walks off whistling
    for at, ch, v in ((0, ["D3", "A3", "D4", "F4"], .5), (.45, ["D3", "A3", "D4", "F4"], .3), (.9, ["C3", "G3", "C4", "E4"], .45), (1.35, ["C3", "G3", "C4", "E4"], .3), (1.8, ["D3", "A3", "D4", "Gb4", "A4"], .6)):
        strum(t, at, ch, vol=v, dur=2.0 if at == 1.8 else .7)
        strum(t, at, ch[1:], BANJO, v * .45, .035, .5)
    for n_, at, d in (("A4", 0, .22), ("D5", .22, .42), ("F5", .67, .22), ("E5", .9, .42), ("C5", 1.35, .4), ("D5", 1.8, 1.7)):
        t.add(at, play(WHISTLE, n_, d + .08, .7, bend=[-.6, 0, 0, 0], attack=.02))
    t.add(1.8, play(BELL, "D4", 2.0, .5)).add(1.8, play(TAIKO, "D2", .8, .6))
    save("win", canyon(t.x, .28, 1.8))

    t = Track(1.6)  # hopping on one leg
    for i, n_ in enumerate(["E5", "Eb5", "C5", "A4", "Bb4", "E4"]):
        t.add(.18 + i * .09 + (.05 if i > 3 else 0), play(BANJO, n_, .3, .85, bend=[.6, 0]))
    t.add(.85, play(BANJO, "A3", .7, 1.0, bend=[0, -1, .8, -.8, .5, -.4]))
    save("foot", canyon(t.x, .2, .9))

    t = Track(1.25)  # a bow slipping off the string: embarrassing
    t.add(0, play(FIDDLE, "Eb5", .22, .8, bend=[0, 1.2, -1])).add(.2, play(FIDDLE, "D5", .2, .7, bend=[0, -1.5])).add(.42, play(FIDDLE, "Ab4", .7, .9, bend=[.5, -.5, -3.5]))
    save("cluck", canyon(t.x, .2, .9))

    t = Track(.75).add(0, play(MUTED, "A2", .3, 1.0)).add(.17, play(MUTED, "Ab2", .5, 1.0)).add(0, play(TAIKO, "G2", .25, .4)).add(.17, play(TAIKO, "E2", .3, .5))
    save("nope", canyon(t.x, .15, .7))

    t = Track(1.0)  # knuckles on the bar
    for d, v in ((0, .8), (.16, .7), (.34, 1.0)):
        t.add(d, play(WOOD, "C4", .16, v, shift=-9)).add(d, play(TAIKO, "C4", .14, v * .6))
    save("knock", canyon(t.x, .2, .8))

    save("empty", canyon(Track(.3).add(0, play(WOOD, "C6", .05, .6)).add(.004, band(noise(.04) * fall(.04, 160), 2500, 9000) * .8).x, .12, .4), .6)

    # ---- things that try to make you flinch
    t = Track(2.0)  # somebody's harmonica, far off
    t.add(0, play(HARP, "D5", .25, .7)).add(.24, play(HARP, "C5", .25, .6)).add(.5, play(HARP, "A4", 1.1, .8, bend=[-.6, 0, .1, -1]))
    save("crow", canyon(low(t.x, 2600), .8, 2.0), .75)
    n = int(2.4 * SR); s = np.arange(n) / SR
    gust = low(rng.standard_normal(n), 480) * np.sin(np.pi * s / 2.4) ** 2 * (1 + .4 * np.sin(2 * np.pi * 1.3 * s))
    t = Track(2.4).add(0, gust / np.abs(gust).max()).add(.7, play(WHISTLE, "A4", 1.2, .16, bend=[-3, 0, 1, -4], attack=.25))
    save("wind", canyon(t.x, .3, 1.6), .8)
    t = Track(.6)
    for d, v in ((0, 1), (.03, .5), (.085, .8)):
        t.add(d, band(noise(.05) * fall(.05, 200), 900, 9000) * v).add(d, play(WOOD, "C6", .04, v * .4, shift=rng.uniform(-3, 3)))
    save("twig", canyon(t.x, .3, .8), .9)


def pitch(x, at, sec=.25):
    y = x[int(at * SR):int((at + sec) * SR)]
    y = y * np.hanning(len(y))
    sp = np.abs(np.fft.rfft(y, 1 << 17)); f = np.fft.rfftfreq(1 << 17, 1 / SR); k = (f > 70) & (f < 2500)
    return NAMES[int(round(69 + 12 * np.log2(f[k][sp[k].argmax()] / 440))) % 12]


if __name__ == "__main__":
    LIB.mkdir(exist_ok=True)
    everything()
    print(f"made {len(made)} sounds, {sum(f.stat().st_size for f in OUT.glob('*.ogg')) // 1024} KB, {len(list(LIB.glob('*.mp3')))} recorded notes used")
    for k, x in made.items():
        first = (np.abs(x) > .15 * np.abs(x).max()).argmax() / SR * 1000
        print(f"  {k:9s} {len(x) / SR:4.1f} s  starts after {first:4.0f} ms  loudness {20 * np.log10(np.sqrt((x ** 2).mean()) + 1e-9):6.1f} dB  main note {pitch(x, min(.45, len(x) / SR / 3))}")
