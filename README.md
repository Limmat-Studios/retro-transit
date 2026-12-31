# Retro Transit

Public transport for New York, Tokyo, London, Barcelona and Paris on the Sidephone SP-01, a small Android phone with real keys.
One app per city, all worked from the keypad.

![Departures in the five apps](docs/screens.png)

- The next metro, train, tram or bus from the stop nearest to you to your favourites, in the city's own time.
- Delays where the operator says where its trains are.
- 1 to 9 open a favourite, Left and Right go through them, `#` opens the menu, `*` goes back.
- Upright or with the phone on its side.
- No account, no advertising, no tracking, and free of charge.

## What it sends

The app asks [Transitous](https://transitous.org) for stops and trips. For that it sends the names you type, the stops you choose, and,
only if you allow the location, where you are, as the middle of a small square of map, to find the stops nearby. Transitous sees your
internet address too, as every server does. Nothing goes anywhere else, and your favourites stay on the phone. Without the location you choose the station yourself.

## Build

You need JDK 21 and the Android SDK (platform 36), with `ANDROID_HOME` set.

```bash
./gradlew assembleRelease
```

The apps are in `apps/<city>/build/outputs/apk/release/`. Without a signing key of your own in `keys/` they are signed with Android's
debug key, which is enough to try them. They run on Android 10 or newer; the screens are made for 480 × 640.

## What is where

| | |
| --- | --- |
| `apps/<city>` | One city: its name, icon and `City`, a few lines that say what is particular to it |
| `lib/transit` | The app itself: search, stops nearby, departures and trips |
| `lib/retro` | The look and the keypad: colours, dot display, keys, dialogs, typing on number keys |
| `design` | The icons as SVG |

Another city is a copy of one of the folders in `apps`, with its own `City`, added to the list in `settings.gradle.kts`. If you publish
your own version, change the `User-Agent` in `lib/transit/src/main/kotlin/TransitActivity.kt` to one that leads to you, and read
[Transitous' usage policy](https://transitous.org/api/): it serves open source, non-commercial apps.

## Data

Stops, timetables and delays: [Transitous](https://transitous.org/sources/), which joins the open data of the operators.
Map and walks: © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright), under the Open Database Licence.
Each app names its operators under `#` › SOURCES.

Independent, and not made by or connected with Sidephone, Transitous or any transport operator.

## Licence

Copyright © 2026 Limmat Studios. Free software under the [GNU General Public License](LICENSE), version 3 or any later version,
without any warranty.
