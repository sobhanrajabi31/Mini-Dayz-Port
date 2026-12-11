# Mini DAYZ — Native Android Java Port (LibGDX)

> **Current Version:** `Port v1.2.10` · [CHANGELOG.md](CHANGELOG.md)

## Overview

The original Android release of **Mini DAYZ (v1.4.1)** ran as an HTML5/Construct 2 app inside Cordova/WebView, which breaks and underperforms on newer Android versions. This port replaces the JavaScript/WebView layer with a native **Java + LibGDX (OpenGL ES)** runtime while loading the original game data (`data.js`, event sheets, sprites, tilemaps, audio, and localizations) directly.

---

## Core Specs

| Area | Details |
| :--- | :--- |
| **Engine & Render** | Native Java event-sheet VM (`Engine`, `EventModel`, `Lib`: families, containers, SOL, nested function stacks) + LibGDX `1.14.0` OpenGL ES renderer, FBO night lighting (`Destination-Out`), `SpriteFont2`, `Particles`, 160px spatial hash grid |
| **Android Support** | `minSdk 21` / `compileSdk 36` / `targetSdk 36` (Android 7–16), 16KB page-size `.so` alignment, Edge-to-Edge + Display Cutout, Predictive Back, `AudioFocus` |
| **Gameplay Parity** | Procedural islands, inventory drag-and-drop, vehicles, campfires, weather, day/night cycle, `LOS` raycasting, `Turret` quadratic aim, `Bullet` solid bounce, floating joystick & tap movement |
| **Audio & Saves** | `AndroidAudio` (`SoundPool` + `MediaPlayer`, 3D attenuation + stereo panning), GZIP binary Save/Load (`v3`, backward-compatible with `v1`/`v2`), 8 localizations (`EN/RU/DE/ES/FR/IT/CZ/PT`) |
| **Offline Policy** | Zero telemetry, ads, OAuth, or external links (`data.js` scrubbed + `OfflinePolicy` runtime guards) |

---

## Versioning

- **`1.0.x`** — Core runtime, rendering, map generation, controls, inventory.
- **`1.1.x`** — `LOS`/`Turret`/`Bullet` physics, spatial grid, combat hitboxes, containers.
- **`1.2.x`** *(Current)* — Audio, UI/HUD, `SpriteFont2`, particles, vehicles, night FBO, Android 7–16, WebGL shaders, Save/Load v4, Special Game Modes.
- **`2.0.0+`** *(Planned)* — New features, mechanics, and Windows PC build (mouse & keyboard).

Active version (`Port v1.2.10`) is synced across `Engine.PORT_VERSION`, `android/build.gradle`, and [CHANGELOG.md](CHANGELOG.md).

---

## Project Structure

```text
.
├── .agents/skills/concise-release-docs/  # Repo writing style skill
├── .github/workflows/
│   ├── build-apk.yml                     # Signed Release APK CI (JDK 17, Gradle 8.11.1, AGP 8.9.1)
│   └── sync-release-notes.yml            # Syncs GitHub Release descriptions from CHANGELOG.md
├── core/src/main/java/com/minidayz/port/
│   ├── Engine.java                       # Event-sheet VM, SOL/containers, save/load, tick loop
│   ├── Lib.java                          # C2 plugins & behaviors (LOS, Turret, Bullet, EightDir, Car, Pin, Particles)
│   ├── EventModel.java / GameData.java   # Event sheets & data.js model loader
│   ├── LayoutRenderer.java / LibGdxGfx.java  # Parallax/zoom renderer, ShelfAtlas glTexSubImage2D atlases, FBO & blend modes
│   ├── BenchmarkRunner.java              # 15s 3-phase CPU/GPU/FBO Main Menu benchmark & results overlay
│   ├── LibGdxAudio.java / AudioOut.java  # Positional & tagged audio interfaces
│   ├── MiniDayZGame.java / PlatformBridge.java # LibGDX ApplicationAdapter & platform bridge
│   ├── Tilemap.java / TextLayout.java    # Tilemap RLE/polygons & text wrapping
│   └── OfflinePolicy.java / Values.java / Json.java
├── android/
│   ├── AndroidManifest.xml               # minSdk 21, targetSdk 36, cutout/back/multi-window config
│   ├── build.gradle                      # ABI natives (armeabi-v7a, arm64-v8a, x86, x86_64) & 16KB packaging
│   ├── assets/                           # data.js, refs.txt, XML localizations, sprites, audio
│   └── src/main/java/com/minidayz/port/  # AndroidLauncher, AndroidAudio, AndroidTextRasterizer
├── CHANGELOG.md
└── README.md
```

---

## Build & Release

### Prerequisites & Local Build
- **JDK 17** · **Android SDK 36** · **Gradle 8.11.1**

```bash
git clone https://github.com/sobhanrajabi31/Mini-Dayz-Port.git
cd Mini-Dayz-Port
gradle :android:assembleRelease --no-daemon
```
Output APK: `android/build/outputs/apk/release/android-release.apk`

### CI Release Flow (`.github/workflows/build-apk.yml`)
1. **Staging (`feat/**`, `stage/**`, `hotfix/**`):** Builds signed APK and creates/updates `v<version>-test` Pre-Release.
2. **Production (`main` / `master`):** Publishes verified `v<version>` Tag + Release, deletes `v<version>-test`, and cleans completed older workflow runs/artifacts.

---

## Roadmap

- [x] **1.0.x:** Core native C2 runtime, LibGDX renderer, world generation, inventory & controls
- [x] **1.1.x:** `LOS` raycasting, `Turret` AI, `Bullet` solid physics, spatial grid, hitboxes & containers
- [x] **Stage 1 (`1.2.0`):** Full audio (`Play`/`PlayAtObject`), `SetMuted` fix, 3D attenuation & stereo pan
- [x] **Hotfix (`1.2.1`):** Wolf wall-LOS, outdoor NPC spawns, tree/car separation, CI cleanup
- [x] **QoL (`1.2.2`):** Direct ground-ammo loading (`pickpile`), obstacle depth sorting, fence seams
- [x] **Stage 2 (`1.2.3`):** Local Map flicker fix, Unlocks/Pause/Go-to-menu polish, footer alignment
- [x] **Stage 3 (`1.2.4`):** HUD `SpriteFont2` (heat/radiation), `ZMoveToObject`, Achievements fixes, default unlocks
- [x] **Hotfix (`1.2.5`):** Trunk loot `deathRow` SOL fix, `"Mismatch"` ammo fix, fence/forest colliders, flanking AI, overlay transitions
- [x] **Stage 4 (`1.2.6`):** Full external URL/telemetry/OAuth/social scrub (`data.js`) & `Mini DayZ` app label
- [x] **Stage 5 (`1.2.7`):** Construct 2 `Particles` engine & `Car` steering/bounce/smashing/HUD/visual overhaul
- [x] **Stage 6 (`1.2.8`):** Night lighting RGBA8888 FBO, `Destination-Out` cutouts, night/dawn AI vision, zero-delay Map Pad audio
- [x] **Stage 7 (`1.2.9`):** Android 7–16 compatibility (`LibGDX 1.14.0`, `AGP 8.9.1`, `SDK 36`, 16KB libs, cutout/insets, Predictive Back, `AudioFocus`)
- [x] **Stage 8 (Priority 1):** Project skill `concise-release-docs` (`.agents/skills/concise-release-docs/SKILL.md`)
- [x] **Stage 9 (Priority 2):** Rewrite `CHANGELOG.md`, `README.md`, git tags & GitHub Release notes via `concise-release-docs`
- [x] **Stage 10 (`1.2.10`):** Main Menu Benchmark Mode, incremental `ShelfAtlas` sprite/text atlases, event-sheet VM & solid-grid optimization, Main Menu vertical centering & building bottom-edge depth fix
- [ ] **Stage 11 (`1.2.11`):** WebGL shader effects (`Grayscale`, `Hit_effect`, `AdjustHSL`, `Outline`, `Tint`/`SetColor`, `Overlay`)
- [ ] **Stage 12 (`1.2.12`):** Stability, Save/Load v4 (particles/effects) & Special Game Modes (`List`)
- [ ] **Stage 13+ (`2.0.0+`):** Custom features & Windows PC cross-platform build (mouse & keyboard)

---

## Credits & Legal

- **Mini DAYZ** is created and owned by **Bohemia Interactive**. Original assets and data belong to their copyright holders.
- Unofficial, non-commercial technical port for preservation and Android 7–16 compatibility.
