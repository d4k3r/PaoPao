# PaoPao

A native Android version of *Kawai Lianliankan 2*, the 2002 Windows tile-matching puzzle that many people know as Pao Pao, Onet Connect or Kawaii 2003.

The old APKs of this game no longer install on current phones, and newer remakes use different tiles. This one follows the original: the rules were read from the machine code of the Windows game, and the tests compare the new code with answers recorded from the old one.

## The game

Match two equal tiles that can be connected by a line with at most two turns. Clear the board within ten minutes to reach the next level. What changes between levels is where the remaining tiles go after each pair:

| Level | 1 | 2 | 3 | 4 | 5 | 6 | 7 |
|---|---|---|---|---|---|---|---|
| Tiles move | nowhere | up | down | left | right | apart | together |

A pair is worth 20 points, a finished level one point for each second left. When no move is possible the tiles are reshuffled. There are ten reshuffles, plus one for each finished level, and any left at the end are worth 50 points each. [The original game](docs/original-game.md) has the details, including which levels are actually hard and why.

Added on top of the original:

- unlimited hints, which prefer the tile that is already selected;
- a clock instead of the shrinking bar;
- pause, and a game that survives closing the app;
- optional dark tiles;
- English and Russian texts, chosen by the language of the phone (Russian on a Russian phone, English on any other) or for the game alone in the system settings.

One thing works differently: after a wrong pair the second tile stays selected instead of clearing both, which suits a touch screen better.

## Building

The artwork and sounds belong to their authors and are not in this repository. They are extracted from your own copy of the game, once:

```bash
python3 -m venv .venv
.venv/bin/pip install -r tools/requirements.txt
.venv/bin/python tools/extract_assets.py path/to/PAOPAO.EXE
```

The tool unpacks the executable by emulating its unpacker, so it needs neither Windows nor the game running.

Then build with JDK 17 or newer and Android SDK 36:

```bash
./gradlew :app:assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

The app needs Android 11 or newer. It has no native code and asks for no permissions.

Release builds are signed with `signing/paopao.p12` if `signing/signing.properties` exists (`store`, `alias` and `password`), and with the debug key otherwise. Android only installs an update that is signed with the same key, so keep a backup of that folder.

## Tests

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest
```

The first command runs the rules on the JVM, including the comparison with the original. The second plays all seven levels by touching the real screen. It removes the app and its saved game afterwards, so run it on an emulator.

`tools/make_fixtures.py` records the reference answers again.

## Battery

There is no game loop. The screen is drawn when something changes and stays untouched otherwise:

| Situation | Frames drawn |
|---|---|
| Thinking about a move | 1 per second, for the clock |
| Removing a pair | about 13 |
| Paused | 0 |

On a Pixel 8 Pro with Android 17 the whole phone, screen and Wi-Fi included, drew this much:

| Situation | Power | Battery per hour |
|---|---|---|
| Thinking, original colours | 770 mW | 3.9 % |
| Thinking, dark tiles | 690 mW | 3.5 % |
| Removing a pair every 1.7 seconds | 1260 mW | 6.4 % |

These are averages of 20 to 30 second runs on battery, in a dim room, with wireless debugging on. The battery gauge is noisy, so expect an error of about 0.3 points. The last row was measured with a slightly brighter screen and includes some mobile data traffic.

The energy meters inside the phone are more precise. By them dark tiles save about 60 mW; the gap should grow with brightness, which was not measured. The ticking clock costs about 40 mW, not for the drawing but because every new frame wakes the display from its low refresh rate. All processor cores together took about 65 mW, including the system and the debugging connection.

## Layout

| Path | Content |
|---|---|
| `app/src/main/kotlin/.../game` | rules: board, lines, shifts, score; no Android code |
| `app/src/main/kotlin/.../ui` | the screen, drawn with plain Android views |
| `tools` | extraction of artwork and reference data from the original |
| `docs/original-game.md` | what is known about the original and how it works |
