<p align="center"><a href="https://yaqzans.github.io/phone-duel/"><img src="docs/duel.svg" width="100%" alt="Two friends in cowboy hats face each other, phones in hand. The bell rings, both raise their phones, one is quicker. The other falls over and the hat lands on a cat."></a></p>

<h1 align="center">Phone Duel</h1>

<p align="center">A Wild West quick draw duel with real phones. Arm down, wait for the bell, draw.</p>

<p align="center"><a href="https://github.com/yaqzans/phone-duel/releases/latest/download/PhoneDuel.apk"><b>Download for Android (3.2 MB)</b></a><br>
Android 6 or newer, with a gyro. Free, no ads, no accounts, no internet needed.<br>
<a href="https://yaqzans.github.io/phone-duel/">See the website and try a duel in your browser</a></p>

## How it works

1. **Point once.** At the start of a match, point your phone at the other person and press a volume button.
2. **Arm down.** Drop your arm, or pocket the phone. It buzzes when it's ready.
3. **Draw.** The bell rings. Raise, aim, press a volume button. First to hit wins.

<img src="docs/demo.webp" width="230" align="right" alt="The app: the menu cylinder spins, two players point at each other, the bell rings, a shot, and a slow motion replay">

You never have to look at the screen. Everything is told by sound and vibration, and direction counts: aim at the wall
and you miss. Afterwards both draws play again in slow motion.

## Six games

| Game | The twist |
|---|---|
| Standoff | No bell. A pot grows every second, and the first hit takes it |
| Quick draw | Wait for the bell, first to hit wins |
| Fake out | Some bells are fake. Only the real one buzzes |
| Rusty gun | It jams. Keep pressing until it fires |
| Dead eye | Speed doesn't matter, the best aim wins |
| High noon | Four ticks, then silence. Fire on the seventh |

Play first to three, or last one standing when there are three or more of you. Everybody sees the same cylinder, and
anybody can turn it, spin it hard to let it choose, or press Play.

**Nobody around?** Hunt six outlaws on your own. They hide to your left, to your right or straight ahead, and once you
caught them all they come back faster.

<p align="center">
<img src="docs/shots/modes.webp" width="200" alt="Picking a game from the cylinder">
<img src="docs/shots/wanted-2.webp" width="200" alt="Wanted poster of The Librarian, who hides to your left">
<img src="docs/shots/saloon-six.webp" width="200" alt="Six players at the bar">
<img src="docs/shots/replay.webp" width="200" alt="The slow motion replay">
</p>

## Install

1. [Download PhoneDuel.apk](https://github.com/yaqzans/phone-duel/releases/latest/download/PhoneDuel.apk) on every phone and open it.
2. Android warns about apps from outside the Play Store. Allow it once.
3. One person taps **Start a duel**, the others **Join a duel**. If a phone doesn't show up, use the same Wi-Fi or one
   phone's hotspot.

From far away it looks like drawing a gun, so keep it silly and don't play it near police or strangers.

## Privacy

The app talks to no server. Your name, your best time and the outlaws you caught stay on your phone. It asks for nearby
devices (called location on older Android) only to find the other phone, and never reads where you are.

## Build from source

Needs JDK 17 and the Android SDK (platform 35).

```
./gradlew testDebugUnitTest assembleRelease
```

- `core/` is the game without Android: the arm, the modes, the rounds and the messages between phones. The tests play
  whole duels between pretend phones with different clocks and bad connections.
- `Looks.kt` draws every screen in code. There are no image files.
- `scripts/make_sounds.py` plays all the music and sounds from recorded instruments.

## Credits

Original music on instruments from FluidR3 GM by Frank Wen, [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/us/).
Lettering: Anton, Bevan, Bowlby One, Old Standard, Rye, Smokum, Ultra, UnifrakturMaguntia and Yellowtail. Their
licences are in `app/src/main/assets/licences`.
