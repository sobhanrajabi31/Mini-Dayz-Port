<div align="center">

<img src="android/assets/images/main_menu_logo-sheet0.png" alt="Mini DAYZ Logo" width="280" />

# Mini DAYZ — Native Android Port

**A native Java + LibGDX (OpenGL ES) port of Mini DAYZ (v1.4.1) for Android 7–16.**

[![Latest Release](https://img.shields.io/badge/release-v1.2.13-3DDC84?style=flat-square&logo=github)](https://github.com/sobhanrajabi31/Mini-Dayz-Port/releases/tag/v1.2.13)
[![Android](https://img.shields.io/badge/Android-7–16%20(API%2021–36)-3DDC84?style=flat-square&logo=android&logoColor=white)](https://github.com/sobhanrajabi31/Mini-Dayz-Port/releases)
[![Engine](https://img.shields.io/badge/Engine-Java%20%2B%20LibGDX%201.14.0-E76F00?style=flat-square)](https://libgdx.com/)
[![Offline](https://img.shields.io/badge/Offline-100%25%20%7C%20No%20Ads-1E88E5?style=flat-square)](#overview)

**English** · [فارسی](README.fa.md)

</div>

---

## Overview

The original Android release of **Mini DAYZ (v1.4.1)** ran as an HTML5/Construct 2 app inside Cordova/WebView, which breaks and underperforms on newer Android versions. This port replaces the WebView layer with a native **Java + LibGDX (OpenGL ES)** runtime while loading the original game data (`data.js`, event sheets, sprites, tilemaps, audio, and localizations) directly.

## Key Features

- **Android 7–16 Ready:** Full-screen notch/cutout support, modern predictive back gestures, split-screen safety, and 16KB native library alignment.
- **Smooth OpenGL ES Graphics:** Shared runtime sprite/text atlases, crisp integer pixel scaling, real night lighting cutouts, particles, and classic visual effects (grayscale, hit flash, outlines).
- **Full 3D Audio:** Restored sound effects with stereo panning, distance fade, and proper call/notification audio focus.
- **100% Offline & Private:** Zero telemetry, ads, OAuth, or external links.
- **Save / Load & Unlocks:** Binary GZIP saves (preserving active timed actions in v4), 8 languages (`EN/RU/DE/ES/FR/IT/CZ/PT`), and all 15 characters + 5 unlockable firearms ready by default.

## Install (Android)

1. Download the latest APK from [GitHub Releases](https://github.com/sobhanrajabi31/Mini-Dayz-Port/releases).
2. Enable **Install from unknown sources** when prompted by Android.
3. Install and launch **Mini DayZ** (app icon label: `Mini DayZ`).

---

## Technical Specs

| Area | Details |
| :--- | :--- |
| **Engine & Render** | Native Java event-sheet VM (`Engine`, `EventModel`, `Lib`: families, containers, SOL, nested function stacks) + LibGDX `1.14.0` OpenGL ES renderer, `ShelfAtlas` runtime atlases, FBO night lighting (`Destination-Out`), `SpriteFont2`, `Particles`, `160px` spatial hash grid |
| **Android Support** | `minSdk 21` / `compileSdk 36` / `targetSdk 36` (Android 7–16), 16KB `.so` alignment, Edge-to-Edge + Display Cutout, Predictive Back, `AudioFocus` |
| **Gameplay Parity** | Procedural islands, inventory drag-and-drop, vehicles, campfires, weather, day/night cycle, `LOS` raycasting, `Turret` quadratic aim, `Bullet` solid bounce, floating joystick & tap movement |
| **Audio & Saves** | `AndroidAudio` (`SoundPool` + `MediaPlayer`, 3D attenuation + stereo pan), GZIP binary Save/Load (`v4`, backward-compatible with `v1`–`v3`), 8 localizations (`EN/RU/DE/ES/FR/IT/CZ/PT`) |
| **Offline Policy** | Zero telemetry, ads, OAuth, or external links (`data.js` scrubbed + `OfflinePolicy` runtime guards) |

## Build & Release

### Prerequisites & Local Build
- **JDK 17** · **Android SDK 36** · **Gradle 8.11.1** · **Python 3** (for release notes validation/rendering)

```bash
git clone https://github.com/sobhanrajabi31/Mini-Dayz-Port.git
cd Mini-Dayz-Port
gradle :android:assembleRelease --no-daemon
```
Output APK: `android/build/outputs/apk/release/android-release.apk`

Validate changelog audience separation locally:
```bash
python scripts/render_release_notes.py --changelog CHANGELOG.md --check-all
```

### CI Release Flow
1. **Staging (`feat/**`, `stage/**`, `hotfix/**`):** Builds signed APK, renders user-friendly notes via `scripts/render_release_notes.py`, and creates/updates `v<version>-test` Pre-Release.
2. **Production (`main` / `master`):** Publishes `v<version>` Tag + Release, deletes `v<version>-test`, and cleans older completed workflow runs/artifacts.
3. **Notes Sync (`sync-release-notes.yml`):** Re-renders published GitHub Release descriptions from `CHANGELOG.md` `### Highlights` whenever `CHANGELOG.md` or `scripts/render_release_notes.py` changes.

## Project Structure

```text
.
├── .agents/skills/concise-release-docs/  # Two-audience docs & release style skill
├── .github/workflows/
│   ├── build-apk.yml                     # Signed Release APK CI (JDK 17, Gradle 8.11.1, AGP 8.9.1)
│   └── sync-release-notes.yml            # Syncs GitHub Release notes from CHANGELOG Highlights
├── scripts/
│   └── render_release_notes.py           # Renders end-user GitHub Release notes & checks rules
├── core/src/main/java/com/minidayz/port/ # Pure-Java VM, physics, LibGDX renderer, audio interfaces
├── core/src/test/java/qa/                # Deterministic headless QA regression tests
├── android/                              # Manifest, Gradle, assets (data.js/sprites/audio), launcher
├── qa/                                   # QA plan, invariants, bug records, traces
├── CHANGELOG.md                          # Two-audience history (Highlights + Technical Changes)
├── README.md                             # English README
└── README.fa.md                          # Persian README
```

## Roadmap

- [x] **1.0.x:** Core native C2 runtime, LibGDX renderer, world generation, inventory & controls
- [x] **1.1.x:** `LOS` raycasting, `Turret` AI, `Bullet` solid physics, spatial grid, hitboxes & containers
- [x] **1.2.0–1.2.8:** Full 3D audio, UI/HUD, `SpriteFont2`, particles, vehicles, night lighting FBO, full offline scrub
- [x] **1.2.9:** Android 7–16 compatibility (`LibGDX 1.14.0`, `AGP 8.9.1`, `SDK 36`, 16KB libs, cutout/back/AudioFocus)
- [x] **1.2.10:** Runtime `ShelfAtlas` atlases, VM/grid perf, menu/unlocks/Perks transitions, 3-tier NPC depth
- [x] **1.2.11:** WebGL shader effects (`Grayscale`, `Hit_effect`, `AdjustHSL`, `Outline`, `Tint`, `Overlay`)
- [x] **1.2.12:** Ground item conservation fix, pre-release `-test` version badge
- [x] **1.2.13:** Save/Load `v4` (`Wait` timer preservation), zombie tent attack & staggered AI, two-audience docs & release renderer
- [ ] **2.0.0+** *(Planned)*: New features & Windows PC cross-platform build (mouse & keyboard)

## Limitations

- **Special Game Modes** are temporarily disabled until core Survival parity is finalized.
- **Unofficial Port:** Requires no internet or Bohemia account login; online features are intentionally removed.

## Credits & Legal

- **Mini DAYZ** is created and owned by **Bohemia Interactive**. Original assets and data belong to their copyright holders.
- Unofficial, non-commercial technical port for preservation and Android 7–16 compatibility.
