# Mélypont

An Android app for cavers: an offline map, the Hungarian national cave register and a caving
logbook in one. The name is Hungarian for "lowest point". It is in English and Hungarian.

## What it does

### Map

- About 2,050 cave entrances in Hungary, included in the app, so they are there without signal.
- **3D view** with the relief doubled, so small hills show too.
- Your position and heading. The map can follow you and turn with you.
- A distance scale: a ruler, or rings around your position.
- Several base maps (OpenTopoMap, Mapy.com, Esri topo and satellite, OpenStreetMap), with Hungarian
  and international hiking trails as overlays.

### Caves

- All 4,263 caves of the national register: search, filter by length, depth, settlement, protection
  or access, and sort by name, size or distance. Accents and hyphens don't matter: "palvolgy" finds
  Pál-völgyi-barlang.
- Each cave has its register data, visiting rules, description, photos and survey maps.
- The register publishes no coordinates. Positions come from OpenStreetMap, so roughly a third of
  its caves are on the map. You can enter a position yourself for the rest.

### Expedition caves

The 430 or so caves of the Hungarian Speleo Expedition Montenegro in the Lovćen mountains, from
[hse-montenegro.org](https://www.hse-montenegro.org/). Switch them on under *More → Montenegro
caves*, and tap *Sync caves* now and then for new ones.

### Directions

Hiking routes to a cave, with as many stops as you like, showing distance, walking time and climb.
Works without signal once the routing data for the region is downloaded.

### Logbook

- Visits with date, report, companions, time underground, rating and photos.
- The caves you have been to, and the ones you want to visit.
- Export and import as a zip file, photos included.

### Competition mode

For orienteering events between caves: a list of points to visit, progress, and the shortest order
to do them in. Off by default; switch it on under *More*.

## Install

Needs Android 8 or newer.

1. Download the APK from the [latest release](https://github.com/CPeti/LakatosMap/releases/latest).
2. Open it on the phone, and allow installing from that app if asked.

A new version installs over the old one and keeps your data. The app was called LakatosMap up to
version 1.0.0.

The Mapy.com map needs your own API key, free from
[developer.mapy.com](https://developer.mapy.com/). Enter it under *More → Mapy.com API key*.

## Before you lose signal

Cave positions and the register's list are always on the phone. For the rest, while you are online:

1. **Map:** go to the area, open the map layers and choose *Download map for offline use*. The app
   tells you which layers don't allow it. If two downloaded areas overlap, deleting one also removes
   the shared part from the other.
2. **Directions:** tick the routing data in the same place, or get it under *More → Offline maps*.
   It comes in large regions: about 124 MB for western Hungary, 65 MB for the east and 53 MB for
   Montenegro.
3. **Cave details:** open the caves you are going to. Their description, photos and surveys are
   saved once you have looked at them.

Relief in 3D is also only saved for places you have already viewed in 3D.

## Your data

The logbook, events and positions you enter are stored on your phone. There is no account. Android's
own backup covers them if it is switched on, but not the photos, so **export the logbook** (⋮ in the
Logbook) if you want to be sure of keeping it.

## Where the information comes from

| What | Source |
|---|---|
| Register data, descriptions, photos | [National cave register](https://termeszetvedelem.hu/) (Országos Barlangnyilvántartás) |
| Cave positions | [OpenStreetMap](https://www.openstreetmap.org/) contributors |
| Montenegro caves | [Hungarian Speleo Expedition Montenegro](https://www.hse-montenegro.org/) |
| Routes | [BRouter](https://brouter.de/), on the phone or online |
| 3D relief | Terrain Tiles (Mapzen, AWS Open Data) |

Positions can be wrong or out of date, and many caves are protected, locked or need a permit. Check
the rules before you go.

## Building it yourself

Kotlin and Jetpack Compose. You need the Android SDK (platform 35) and JDK 17 or newer; the one that
comes with Android Studio will do.

```
./gradlew testDebugUnitTest assembleRelease
```

- **Before a release**, refresh the cave data that ships with the app:
  `python tools/update_bundled_caves.py` and `python tools/update_bundled_register.py`.
- **To add a language**, translate `res/values/strings.xml` into a new `values-xx` folder and add it
  to `Language` in `Strings.kt`. A test fails if anything is missing.
