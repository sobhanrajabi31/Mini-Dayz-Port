# Mini DAYZ — Native Android Java Port (LibGDX)

A native **Java + LibGDX** Android port of **Mini DAYZ (v1.4.1)**, rebuilt directly from the original Construct 2 runtime specification (`c2runtime.js` + `data.js`) without any WebView, Cordova, or browser wrapper overhead.

> **Current Release:** `Port v1.2.9` — see [CHANGELOG.md](CHANGELOG.md) for the complete version history.

---

## Overview

The original mobile release of Mini DAYZ was packaged as an HTML5/Construct 2 web app running inside a WebView container, which suffers from compatibility breaks and performance issues on modern Android devices. This project replaces the JavaScript/WebView layer with a lightweight, purpose-built Java runtime engine powered by **LibGDX** and **OpenGL ES**, while loading the original game data, event sheets, sprites, tilemaps, audio, and localizations natively.

### Key Highlights

- **Native Performance:** Built on LibGDX (`1.14.0`) with hardware-accelerated OpenGL ES rendering, 16KB page-size native compliance (Android 7–16), and a 160px spatial hash grid broadphase for collisions and raycasting.
- **Full Event-Sheet Runtime:** Executes the original Construct 2 event model (`EventModel`, `Engine`, `Lib`) natively in Java — including families, containers, SOL snapshotting, nested function call stacks, timers, waits, arrays, dictionaries, and XML localization.
- **Complete Gameplay Parity (`1.x` Series):**
  - Procedural island generation with clean tilemap clipping, coastal wilderness buffers, roads, towns, military bases, and underground bunkers.
  - Full inventory drag-and-drop, item durability, crafting, clothing/equipment rendering, campfires, vehicles, weather, and day/night cycles.
  - True Line of Sight (`LOS`) raycasting against building walls and obstacles, exact quadratic `Turret` targeting, and sub-stepped `Bullet` solid bouncing for zombies, bandits, and wildlife.
  - Responsive mobile controls supporting both a **floating virtual joystick** and **Movement by Tap**, plus readable scaled interaction menus.
- **100% Offline & Privacy-Friendly:** Telemetry, ad SDKs, and external social links are cleanly stripped via `OfflinePolicy` and main menu cleanup.
- **Binary Save/Load System:** Fast GZIP-compressed local state persistence (`v3` format, backward-compatible with `v1`/`v2` saves) including `LOS` obstacles and `Turret` target lists.
- **Multi-Language Support:** Supports all 8 original localizations (`EN`, `RU`, `DE`, `ES`, `FR`, `IT`, `CZ`, `PT`).

---

## Versioning Policy

This repository uses semantic-style versioning tailored to the port roadmap:

- **`1.0.x`** — Core native runtime foundation, rendering, map generation, controls, and inventory parity.
- **`1.2.x`** *(Current)* — Full audio parity, UI/Menu polish, HUD SpriteFont2, particle effects, night lighting FBO, and WebGL shader effects for the core Survival experience.
- **`1.1.x`** — NPC AI, real `LOS`/`Turret`/`Bullet` physics, spatial collision optimization, combat balance, and UI polish.
- **`1.x.y`** — Ongoing stability fixes, audio/particle polish, and 100% vanilla parity improvements.
- **`2.0.0+`** *(Planned)* — Reserved for **brand-new features, mechanics, and content expansions** beyond the original 1.4.1 release.

The active version (`Port v1.2.9`) is displayed in the top-left corner of the Main Menu and kept in sync with `Engine.PORT_VERSION`, `android/build.gradle`, and [CHANGELOG.md](CHANGELOG.md).

---

## Project Structure

```text
.
├── .github/workflows/
│   └── build-apk.yml                # Automated signed Release APK CI (JDK 17, Gradle 8.11.1, AGP 8.9.1)
├── core/
│   └── src/main/java/com/minidayz/port/
│       ├── Engine.java              # Event-sheet VM, SOL/container manager, save/load, tick loop
│       ├── Lib.java                 # Construct 2 plugins, behaviors (LOS, Turret, Bullet, EightDir, Car, Pin, DragDrop)
│       ├── EventModel.java          # Parsed event sheets, conditions, actions, expressions
│       ├── GameData.java            # Asset/layout/type/family/container model loader from data.js
│       ├── LayoutRenderer.java      # Multi-layer parallax & zoom renderer (Sprites, clipped Tilemaps, NinePatch, Text)
│       ├── LibGdxGfx.java           # LibGDX OpenGL ES drawing backend
│       ├── LibGdxAudio.java         # Positional & tagged audio backend
│       ├── MiniDayZGame.java        # LibGDX ApplicationAdapter & touch/input bridge
│       ├── Tilemap.java             # Tilemap RLE decoding, flags, and collision polygons
│       ├── TextLayout.java          # Word-wrapping & font rasterization layout
│       ├── OfflinePolicy.java       # Offline redirect & external SDK neutralization
│       └── Values.java / Json.java  # Dynamic C2 value coercion & fast JSON parser
├── android/
│   ├── AndroidManifest.xml          # Android configuration (minSdk 21, targetSdk 36 — Android 7–16 hardened)
│   ├── build.gradle                 # Android build & native ABI packaging (armeabi-v7a, arm64-v8a, x86, x86_64)
│   ├── assets/                      # Game data (data.js, refs.txt, XML localizations, sprites, audio)
│   └── src/main/java/com/minidayz/port/
│       ├── AndroidLauncher.java     # Android entry point
│       ├── AndroidAudio.java        # Android audio implementation
│       └── AndroidTextRasterizer.java
├── CHANGELOG.md                     # Detailed version history
└── README.md
```

---

## Building from Source

### Prerequisites
- **JDK 17** (Temurin / OpenJDK)
- **Android SDK** (Platform 36 & Build-Tools)
- **Gradle 8.11.1** (or Android Studio)

### Local Build
```bash
git clone https://github.com/sobhanrajabi31/Mini-Dayz-Port.git
cd Mini-Dayz-Port
gradle :android:assembleRelease --no-daemon
```
The signed APK will be generated at:
```text
android/build/outputs/apk/release/android-release.apk
```

### Automated Build & Release Flow (GitHub Actions)
This project uses a two-stage **Pre-Release → Verified Release** pipeline via `.github/workflows/build-apk.yml`:
1. **Test Pre-Release (`feat/**`, `stage/**`, `hotfix/**`):** Every push to a feature, stage, or hotfix branch builds a signed APK and publishes/updates a **`v<version>-test` Pre-Release** in GitHub Releases for on-device testing.
2. **Verified Stable Release (`main` / `master`):** Once tested and approved on device, merging the branch into `main` publishes the official **`v<version>`** Tag + GitHub Release with the verified APK, automatically removes the temporary `v<version>-test` pre-release, and cleans up completed previous workflow runs & artifacts.

---

## Roadmap

- [x] Core native Construct 2 runtime & LibGDX renderer (`1.0.x`)
- [x] Full inventory drag-and-drop, world generation, controls & visual depth sorting (`1.0.x`)
- [x] Real `LOS` obstacle raycasting, `Turret` AI, `Bullet` solid physics & spatial grid broadphase (`1.1.x`)
- [x] Combat hitboxes, container sync, campfire/corpse animations & menu cleanup (`1.1.x`)
- [x] **Stage 1 (`1.2.0`):** Complete Audio Parity — `Audio.Play` / `Audio.PlayAtObject` (menu music, campfire guitar, car doors/engines, bunker doors, radio, refuel/repair), `SetMuted` fix & stereo directional panning
- [x] **Hotfix (`1.2.1`):** Wolf wall-LOS gating, outdoor NPC building-clearance spawning, iterative tree/vehicle overlap resolution, viewport-wide obstacle depth sorting & automated CI run/artifact cleanup
- [x] **QoL & Visuals (`1.2.2`):** Direct ground-ammo loading onto pistols & rifles (`pickpile`), universal non-building obstacle depth sorting & vertical fence seam fix
- [x] **Stage 2 (`1.2.3`):** Menu, Unlocks & Map UI Polish — Zero-flicker Local Map open, Unlocks `Current` button lock, responsive Unlocks centering/Close `X` safe inset, clean "Go to menu" transition & persistent vertically-centered Menu copyright footer
- [x] **Stage 3 (`1.2.4`):** HUD SpriteFont2, Achievements & Unlocks Overhaul — Temperature (`gui_heat_text` with warm/cold HSL hue) & Radiation (`gui_radiation_text`) renderers, `Sprite.acts.ZMoveToObject`, wrapped `TextHeight` overlap fix, `X_COND` Achievement title fix, Achievements click-through & `menu_achieves_open` reset fix, `LocalStorage.CheckItemExists` fix, all 15 characters & 5 unlockable firearms unlocked by default, and temporary lock on Special Game Modes until core Survival is complete
- [x] **Hotfix (`1.2.5`):** Car trunk animation & loot drop fix (`deathRow` SOL parity), `"Mismatch"` ammo counter coercion fix (`Values.cmp`), smooth Unlocks/Achievements fade transitions, persistent top-left version badge, full-canopy tree/car separation, and zombie building-perimeter & wall-unstuck enforcement
- [x] **Stage 4 (`1.2.6`):** External Links & Online References Complete Removal — Full audit and complete scrubbing of all remaining external URLs, telemetry endpoints, account/store links, and Main Menu social/promo buttons (`Facebook`, `VK`, `Arma Mobile Ops`) across Java sources and bundled game assets (`data.js`) so the port contains zero external web references
- [x] **Stage 5 (`1.2.7`):** Full Construct 2 Particle System & Vehicle Physics Overhaul — All particle emitters (Molotov flames, grenade sparks, muzzle dust, airdrop smoke, car tire dirt & engine smoke) plus complete `Car` steering/drift-recovery fix (`angleClockwise`), true wall-normal bounce, obstacle smashing (`registerCollision`), live rotated vehicle solids, safe car-exit door placement, and driving UI/tree-sweep fixes
- [x] **Stage 6 (`1.2.8`):** Authentic Night Lighting & Blend Modes — Off-screen FBO (`SetLayerForceOwnTexture`) + `Destination-Out` light cutouts (flashlights, headlamps, campfires, flares, muzzle flashes, car headlights, light towers), ultra-wide night/NVG coverage, zombie night OR-block & dawn/dusk vision fixes, and zero-delay Map Pad audio
- [x] **Stage 7 (`1.2.9`):** Complete Android 7–16 (API 21–36) Compatibility — LibGDX `1.14.0`, AGP `8.9.1`, Gradle `8.11.1`, `compileSdk`/`targetSdk 36`, 16KB memory page-size `.so` compliance, Edge-to-Edge & Display Cutout (`WindowInsetsController`), Predictive Back (`OnBackInvokedCallback`), foldable/multi-window `configChanges`, Android 7–16 `AudioFocus`, and atomic save hardening
- [x] **Stage 8 (Priority 1):** Project Skill for Concise, Zero-Slop Docs — Added `.agents/skills/concise-release-docs/SKILL.md` for all commits, `CHANGELOG.md`, `README.md`, tags, and release notes
- [ ] **Stage 9 (Priority 2):** Repository Docs & Release Notes Overhaul — Rewrite all `CHANGELOG.md`, `README.md`, git tag, and GitHub Release descriptions using `concise-release-docs` without losing technical details
- [ ] **Stage 10 (`1.2.10`):** WebGL Shader Effects Parity — `Grayscale` / `Hit_effect` low-blood desaturation, `AdjustHSL` color shifting, `Outline` highlights, `Tint` / `SetColor`, and `Overlay`
- [ ] **Stage 11 (`1.2.11`):** Stability, Save/Load v4 & Special Game Modes — Full particle/effect state persistence, interactive Special Game Modes (`List` dropdown) built on top of the finalized Survival base, TextBox/input cleanup & final 100% vanilla parity verification
- [ ] **Stage 12+ (`2.0.0+`):** New custom features, mechanics & cross-platform Windows PC build (mouse & keyboard) beyond 1.4.1

---

## Credits & Legal Notice

- **Mini DAYZ** is an original game created and owned by **Bohemia Interactive**. All original game assets, sprites, sounds, and data belong to their respective copyright holders.
- This project is an **unofficial, non-commercial technical port** created for preservation, learning, and modern Android compatibility.

---
