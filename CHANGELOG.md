# Changelog

All notable changes to the **Mini DAYZ — Native Android Java Port (LibGDX)** are documented in this file.

Versioning scheme:
- **`1.x.y`** — Native Java/LibGDX port implementation, vanilla parity, performance optimization, and bug fixes.
- **`2.0.0+`** — Reserved for brand-new features and content expansions.

---

## [1.2.9] - 2026-12-11

### Changed
- **Full Android 7–16 (API 21–36) Toolchain & 16KB Page-Size Compliance (`build.gradle`, `android/build.gradle`, `.github/workflows/build-apk.yml`):**
  - Upgraded **LibGDX** from `1.12.1` to **`1.14.0`**, **Android Gradle Plugin (AGP)** from `8.2.2` to **`8.9.1`**, and CI **Gradle** from `8.5` to **`8.11.1`**.
  - Updated `compileSdk` and `targetSdk` from `34` (Android 14) to **`36` (Android 16)** while preserving `minSdk 21` (Android 5.0+, full Android 7–16 compatibility).
  - Enabled uncompressed 16KB-page-aligned native packaging (`packaging.jniLibs.useLegacyPackaging = false`), clean extraction of fresh `.so` binaries in `copyAndroidNatives`, automatic SDK 36 license acceptance, and automated `readelf -l` 16KB ELF LOAD alignment verification in CI.

### Added
- **Modern Edge-to-Edge, Display Cutout & Predictive Back (`AndroidLauncher.java`, `AndroidManifest.xml`, `MiniDayZGame.java`):**
  - Added API-isolated `WindowInsetsController` edge-to-edge immersive fullscreen on Android 11–16 (API 30–36) with sticky immersive fallback on Android 7–10 (API 21–29), re-applied automatically on `onWindowFocusChanged`, plus full-bleed Display Cutout (`LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES` / `ALWAYS`) support on Android 9–16 so punch-holes and notches never leave black bars.
  - Added Android 13–16 **Predictive Back** routing (`android:enableOnBackInvokedCallback="true"` + API-isolated `OnBackInvokedCallback` -> debounced `MiniDayZGame.handleSystemBack()`) so system Back gestures route safely to `Engine.backButton()` without double-firing or unexpectedly closing the game.
  - Hardened `AndroidManifest.xml` (`android:resizeableActivity="true"`, `<uses-feature android:glEsVersion="0x00020000"/>`, expanded `configChanges` including `density|uiMode|layoutDirection|fontScale|touchscreen`) and guarded `MiniDayZGame.resize()`/`render()` against zero-size multi-window/foldable transitions on Android 12–16.
- **Android 7–16 AudioFocus & Atomic Save Resilience (`AndroidAudio.java`, `AndroidLauncher.java`):**
  - Implemented API-isolated `AudioFocusRequest` (Android 8–16) and legacy `requestAudioFocus` (Android 5–7) in `AndroidAudio`, with automatic audio ducking/muting on incoming calls or notifications, `MediaPlayer.setAudioAttributes(USAGE_GAME)`, and `SoundPool.autoPause()`/`autoResume()` on background transitions.
  - Hardened `stateStore.put()` with per-slot `.tmp` files, `try/finally` stream closing, and safe replace fallback across legacy and modern Android filesystems.

---

## [1.2.8] - 2026-12-09

### Added
- **Authentic Night Lighting & Off-Screen Layer Textures (`GameData.java`, `Lib.java`, `Gfx.java`, `LayoutRenderer.java`, `LibGdxGfx.java`, `Engine.java`):**
  - Parsed Construct 2 per-instance blend modes (`wm[10]` -> `Inst.blendMode`) and per-layer `forceOwnTexture` (`ym[9]` -> `Layer.forceOwnTexture`), and implemented `system.acts.SetLayerForceOwnTexture` plus `SetEffect` blend-mode switching across world plugins and particles.
  - Added hardware-accelerated RGBA8888 off-screen `FrameBuffer` rendering (`beginLayerTexture` / `endLayerTexture`) and full Construct 2 OpenGL ES blend modes (`Normal`, `Additive`, `Copy`, `Destination-Over`, `Source-In`, `Destination-In`, `Source-Out`, `Destination-Out`, `Source-Atop`, `Destination-Atop`) using exact premultiplied-alpha FBO accumulation (`glBlendFuncSeparate`) and premultiplied screen compositing (`GL_ONE, GL_ONE_MINUS_SRC_ALPHA`).
  - Restores smooth, halo-free `Destination-Out` light cutouts carving through the `night` darkness overlay (`t231`) for flashlights, headlamps, campfires, flares, player ambient glow (`t252`), gunshot/explosion muzzle flashes (`t254`), military/radio light towers (`t657`), and UAZ/Volga headlights (`t822`), with automatic FBO activation whenever any destination-mask light is on-screen (including seamlessly after loading night saves).
- **Ultra-Wide Viewport Night & NVG Coverage (`Engine.java`):** Added `syncNightOverlayBounds()` so active night darkness (`t231`) and Night Vision Goggles (`t701`) overlays always cover the full screen width/height on ultra-wide Android displays with `t231` locked at the bottom of layer `night`.

### Fixed
- **Zombie & NPC Night Vision in OR-Blocks & Dawn/Dusk Brightness Threshold (`Engine.java`, `Lib.java`):** Implemented Construct 2's `sol.else_instances` fallback for `System` conditions and empty-union actions inside OR-blocks (`runBlock`). Previously, when the player stood in the dark (`t915 IsOverlapping t929` returned `false` and emptied `t915.sol`), the sibling OR-branch `distance(zombie, t915) <= 175` read `(0, 0)` and always failed, leaving zombies completely blind to players walking right next to them at night. Zombies and NPCs now properly detect nearby players (`<= 175px`) in the dark, lit players (`t929`) from full LOS range, and automatically regain full daytime vision whenever night darkness (`t231` opacity) is below `50%` during early dusk and dawn (while keeping the original `00:00`–`06:00` day/night schedule intact).
- **Zero-Delay Map/Notebook Pad Open & Close Audio (`Engine.java`, `Lib.java`, `AndroidAudio.java`):** Eliminated the ~200-300ms lag between tapping the Map Pad button (`t622`) and hearing `pad_open` by collapsing the two redundant `0.1s` open waits to a single-tick yield, triggering `pad_open` synchronously on `padReady` (open) and at `0ms` on `padClosing` (close) instead of inside delayed `Draw_pad`/`Clear_pad`, and preloading `pad_open`, `pad_page`, `geardrop1`, and `geardrop2` in `SoundPool` at startup.

---

## [1.2.7] - 2026-12-08

### Added
- **Full Construct 2 Particle System (`GameData.java`, `Lib.java`, `LayoutRenderer.java`, `Engine.java`):** Implemented the complete `cr.plugins_.Particles` emitter engine (`ParticleSystem` with zero-GC compact primitive arrays, continuous & one-shot spray modes, cone/speed/size/grow/gravity/acceleration/randomizer physics, fade/timeout/stopped destroy modes, bounding-box culling, and all `Particles` conditions, actions, and expressions). Restores all particle emitters in-game: grenade explosion sparks (`t262`), gunshot muzzle dust (`t519`), airdrop flare smoke (`t798`), car tire dirt trails (`t807`), damaged vehicle engine smoke (`t816`), and flying/ground Molotov flames (`t901`/`t903`).

### Fixed
- **Inverted Car Drift-Recovery Steering (`Lib.java`):** Fixed `angleClockwise(a1, a2)` in `carTick()` from an inverted sign (`sin(b - a) >= 0`) to exact Construct 2 `cos(a1) * sin(a2) - sin(a1) * cos(a2) <= 0`. Previously, steering left or right caused drift recovery to kick the car's movement vector away from the steering direction instead of aligning with it, causing erratic 90° sideways skids on every turn.
- **Car Wall-Normal Bounce, Reverse Impact Trap & Rotation Wedging (`Lib.java`):** Upgraded `carTick()` with sub-stepped movement (`<= 4px`), safe pre-move rotation checks (preventing rotated corners from wedging into walls), 16-direction surface normal estimation (`estimateSolidNormal`), and true outward velocity reflection across the wall normal for both forward and reverse collisions (fixing the reverse-into-wall trap where negative speed kept driving into walls).
- **Vehicle Obstacle Smashing & Crash Collision Events (`Lib.java`):** Added Construct 2-style `registerCollision()` tracking during `carTick()` checked by `Sprite.cnds.OnCollision`, restoring car smashing through park fences (`t310`), dumpsters (`t305`), benches (`t306`), and barricades (`t560`) with splinters & mild slowdown instead of bouncing off them, as well as high-speed crash sounds and HP damage against walls/trees.
- **Dynamic Vehicle Solid Hitboxes (`Lib.java`):** Excluded drivable vehicles (`t806` UAZ, `t812` Volga) from the static solid hash grid and evaluated their real-time rotated polygons live in `solidHitInst()` and `isPointInSolid()`, eliminating invisible ghost-car blockers left behind at car spawn spots with zero solid-grid rebuild lag while driving.
- **Safe Car Entry/Exit, Coupled Driving Pedals, Live HUD Bars, Upward Hood Smoke & Fluid Car Visuals (`Engine.java`, `GameData.java`, `Lib.java`):** Added `syncVehicleState()` and `syncVehicleVisuals()` to dismiss the floating joystick on entering a car, space gas (`t802`) and reverse (`t803`) pedals as a coupled vertical pair (`12px` gap) and steering buttons (`t800`/`t801`) cleanly inside screen margins, continuously sync Fuel (`t462`), HP (`t463`), and warning icons (`t25`/`t26`) every tick, anchor damaged-engine smoke (`t816`) to the live rotated `"smoke"` hood point above the car roof with upward-only velocity, add smooth sub-30° visual body tilt, steering lean, idle engine rumble, and speed-scaled road suspension bounce to UAZ (`t805`) and Volga (`t813`), push exiting players cleanly outside the car door onto solid-free ground, and exclude drivable cars from periodic runtime tree-overlap sweeps.

---

## [1.2.6] - 2026-12-08

### Changed
- **Clean Android Launcher Name (`android/AndroidManifest.xml`):** Set `android:label` to `Mini DayZ` so the installed app appears cleanly in the Android app drawer while keeping release APK filenames versioned.

### Removed
- **Complete External URL, Telemetry, OAuth & Social/Promo Link Scrub (`android/assets/data.js` & `OfflinePolicy.java`):**
  - Removed all 35 external network and browser actions from `android/assets/data.js`, including Treasure Data telemetry POSTs & `X-TD-Write-Key` headers (`Game_events`, `Menu_Events`, `Everywere`), DeltaDNA telemetry POSTs (`Game_events`), Bohemia Account OAuth token/user requests & embedded OAuth `client_id`/`client_secret` credentials (`Login_events`), and Bohemia Store / Account external browser redirects (`Login_events`).
  - Removed the 3 social/promo button click handlers (`v0=157` VK, `v0=158` Facebook, `v0=159` Arma Mobile Ops) from `Menu_Events`.
  - Cleaned up the external host-name list in `OfflinePolicy.java` comments while keeping `OfflinePolicy` runtime guards intact as defense-in-depth and preserving all 72 local `AJAX.RequestFile` localization loads and all 4 `Browser.Close` app-exit actions.

---

## [1.2.5] - 2026-12-07

### Added
- **Tactile Backpack, Map/Notebook Pad & Pause/Settings Menu Transitions (`Engine.java` & `Lib.java`):** Added `geardrop1` (open) and `geardrop2` (close) sound effects for the backpack (`t490`/`t22`), attenuated `pad_open` audio by 30% (`-3.1 dB`), added subtle `pad_page` feedback for the in-game Settings/Pause menu (`t279`/`t431`), and added a unified smooth darkened backdrop dim (`0 -> 45%`) with a crisp cubic ease-out rise & fade across all three overlays (using unscaled `rawDt` for the paused Settings menu; tracking `Draw_pad`/`Pad_load_page`/`Clear_pad` directly, disabling `t603`'s conflicting `Fade` behavior, smoothly fading & settling the full Map Pad on close, and locking the minimap red-X player marker `t624` directly to `t513` so it never flashes alone after closing or pops in late on open).

### Fixed
- **Berry Bush Layering & Harvesting (`Engine.java`):** Removed berry bushes (`t287`) from foreground depth-obstacle sorting (`DEPTH_OBSTACLE_TYPES`) and locked them onto the ground layer (`items_on_ground`) below the player in both fruiting (`frame 1`) and empty (`frame 0`) states so characters always walk cleanly over them (never underneath) and berry harvesting works seamlessly, while still relocating bushes clear of tall tree canopies.
- **Car Trunk / Hood Open Animation & Loot Drop in Joystick Mode (`Engine.java`):** Preserved explicitly narrowed SOL instances (`!t.solAll`) that are queued on `deathRow` until `clearDeathRow()` runs at the end of the top-level event (matching Construct 2's `DestroyInstance` semantics). Previously, `t232.Destroy()` inside the Joystick trunk-open event marked `t232` dead before the `IF t920.IsOverlapping(t232)` sub-event ran, causing trunks/hoods to play the open sound without animating open (`SetAnimFrame(1)`) or spawning loot (`Spawn_drop`).
- **Ammo Stacking `"Mismatch"` Corruption (`Values.java` & `Engine.java`):** Fixed `Values.cmp` relational comparisons (`<`, `<=`, `>`, `>=`) between `String` and `Number` to follow JavaScript / Construct 2 `ToNumber` semantics (`NaN` for non-numeric strings like `"Mismatch"` or `"zero"` -> always `false`) instead of lexicographic string comparison. Previously, `"Mismatch" > 0` evaluated to `true`, causing `init_item_activation` to overwrite ammo slot counters (such as 12cal shotgun shells) with `"Mismatch"`; also guarded `"Mismatch"` in `handleGroundSubMenuTap` so ground ammo is never destroyed.
- **Unlocks (`Characters` / `Weapons`) & Achievements Smooth Transitions (`Engine.java`):** Delayed hiding `menu_elements` until the overlay panel is actually on-screen (`isMenuOverlayVisible()`) so Unlocks buttons fade out smoothly before the panel appears, and added a smooth `0.18s` alpha fade-in / fade-out on the `achieves` layer for `Characters`, `Weapons`, and `Achievements`.
- **Persistent Top-Left Port Version Badge (`Engine.java`):** Moved `Port v1.2.5` (`t751`) onto the topmost `test` layer and kept it visible across all Main Menu sub-menus (shifting the Achievements description `t354` cleanly below it to avoid any overlap).
- **Trees Overlapping Car Textures, Forest Cluster Colliders & 2.5D Depth Layering (`Engine.java` & `Lib.java`):** Expanded `CAR_WRECK_TYPES` to cover all 35 static cars, wrecks, crash sites, and drivable vehicles, checked the full visual tree bounding box (canopy + trunk) via `treeVisualOverlapsCar()`, relocated berry bushes (`t287`) hidden inside tall tree canopies onto nearby clear grass, rebuilt all 4 multi-tree forest cluster (`t201`) solid polygons (`t339` frames `17/21/22/23`) to seal every trunk base tightly without walk-through gaps, added contour-matched `treeBlockBaseY()` depth thresholds so approaching clusters from below never draws trees on top of the player, and added in-place ascending ground-base Y sorting (`sortVisibleLayerObstacles`) on `Buildings` & `Buildings_bg`.
- **Zombie Spawning, Indoor/Alley Pursuit, Smart Fence Flanking & Ghost Zombie Cleanup (`Engine.java` & `Lib.java`):** Kept zombies strictly outdoor on spawn (including buried zombie mounds `t717` relocated clear of buildings/solids before emerge animations play) while allowing active pursuing zombies to chase players through narrow alleys between buildings and through open doorways into buildings; added 160px dual-side tangent probe & committed flanking steering (`pickFlankAngle`) so chasing zombies decisively run around the open ends of fences, cars, and building corners instead of running head-first into obstacles; and added an orphaned `FAM_t941` skin reaper in `syncNpcAndTargeter()` that eliminates frozen, untargetable ghost zombies (such as policeman shooter `t885` left behind when `t713` is destroyed on spawn overlap).
- **Vertical Fence Top-Corner Invisible Blocker (`Lib.java`):** Fixed `t336` frame 13 (vertical park / basketball-court fence `t310`) and `t339` frame 7 (vertical chainlink fence `t249`) collision bounds so topmost vertical segments align flush with the ground base of top horizontal fences (`y - 4` for `t336` fr13, vanilla `y - 17` for `t339` fr7) with zero invisible upward overhang when walking along top fence corners, while stacked segments below still extend upward to seal interior vertical seams cleanly.
- **Universal Nearest-Object Interaction Priority (`Engine.java` & `Lib.java`):** Added `syncNearestInteraction()` to evaluate all 8 interactable categories (ground items, gear, bunkers/boats, berry bushes, car trunks, waterpumps, drivable vehicles, and axe-choppable trees) by true Euclidean distance every tick instead of `loot_checker2`'s fixed overwrite order (which previously let farther trees or items overwrite a closer car/trunk/pump/bush), and added a 6px target-end LOS trim + overlap fallback for world interactables sitting flush against car bumpers or pump bases.
- **NPC & Quest-Survivor Campfire Flames (`GameData.java` & `Lib.java`):** Preserved Construct 2's animation declaration order via `LinkedHashMap` + `firstAnimName` so sprites whose default layout animation (`"Default"`) isn't a named key fall back to their genuine first animation (`"on"` for `t253` campfires) instead of `HashMap`'s arbitrary hash order (`"off"`), restoring burning flame animations on all survivor, quest-camp, and secret-location campfires.
- **Smooth Zombie Pursuit Around Obstacles (`Lib.java`):** Replaced pinball bounce-reflection for actively chasing zombies (`attack` bullet with live `Turret`/player target) with target-aware obstacle sliding along solids and building exteriors without flipping `in.angle` backwards out of `MainLook`'s 180° vision cone, eliminating sudden erratic veer-offs and abrupt mid-chase stops.

---

## [1.2.4] - 2026-12-06

### Added
- **HUD `SpriteFont2` Renderer (`GameData`, `LayoutRenderer`, `LibGdxGfx`, `Lib`):** Implemented full Construct 2 `SpriteFont2` (`P_SPRITEFONT = 13`) glyph-sheet parsing and rendering for the HUD temperature indicator (`t746` / `gui_heat_text.png`) and radiation indicator (`t877` / `gui_radiation_text.png`), including `AdjustHSL` hue-shift support (`#hue50`) so positive heat values (`+`) render in warm orange while cold values (`-`) render in icy blue.
- **Z-Order Placement (`Sprite.acts.ZMoveToObject` in `Lib.java`):** Implemented authentic in-front / behind Z-ordering relative to a target object so Achievement card backgrounds (`t272`) properly layer behind their medal icons (`t922`).

### Fixed
- **Achievements Click-Through & Vanishing Menu Bug (`Engine.java`):** Fixed a severe bug where hidden/delayed Main Menu buttons on `menu_elements` could sit directly behind the Achievements lock column (allowing lock taps to accidentally trigger `Start New Game`) and leave `menu_achieves_open` stuck at `1` across layout transitions (causing all menus to disappear when re-opening Achievements). Now `startLayout("Menu")` resets menu overlay globals, `menu_elements` is hidden and cleaned while Achievements/Characters/Weapons overlays are open, delayed `menu_draw_main` timers and rapid Close `X` (`t656`) transition taps are guarded, and `syncMenuUi` auto-heals any stale `menu_achieves_open` state.
- **Achievements Left-Panel Text Overlap (`TextLayout.estimate` & `Engine.syncMenuUi`):** Fixed `TextHeight` estimation to account for real word-wrapped lines against `in.w` (and cached rendered lines), eliminating the overlap where `Overall stats` (`t355`) and its counters (`t362`) rendered on top of the Achievement description paragraph (`t354`).
- **Achievements Titles Showing `"(2)"` (`Engine.eval` `X_COND`):** Fixed ternary conditional evaluation (`X_COND`) to treat non-empty strings as truthy (matching JavaScript / Construct 2 semantics), restoring all real localized Achievement titles instead of falling through to `"(2)"`.
- **Broken `LocalStorage.CheckItemExists` (`Lib.java`):** Fixed `LocalStorage.acts.CheckItemExists` to populate `pendingItem` (`ItemValue`) with the checked key's stored value (matching Construct 2), stopping stale values like `Survive_time` from corrupting `Player_skin_type` and `achieves` loads.

### Changed
- **All Characters & Weapons Unlocked by Default (`Engine.ensureAllUnlocksAndValidSkin` & `Lib.usePersist`):** Removed lock gates on all 15 playable characters (`char_4..15`) and all 5 unlockable firearms (`MAC-10`, `Saiga-12`, `AUG`, `SV-98`, `VSS`) so any character can be chosen right away and all 5 firearms spawn naturally in Survival world loot tables according to native rarity and difficulty.
- **Deferred Special Game Modes (`Engine.syncMenuUi` & `touchDown`):** Disabled and dimmed the Special Game Modes button (`t623 v0==1001`) in the New Game menu so focus stays 100% on completing and bug-fixing the core Survival mode first; Special Game Modes will be built cleanly on top of the finalized Survival base later.

---

## [1.2.3] - 2026-12-06

### Fixed
- **Local Map Black Title Background Flicker (`Engine.syncMapPadUi` & end-of-tick `updatePins`):** Hid the invisible `t513` (`minimap_dragger`) pin anchor on `Gui_counters` whose dark `320x30` box sat directly behind the `LOCAL MAP` title and bled through `t603`'s `0.2s` fade-in, synced all pad tabs/titles/tiles (`t607`, `t430`, `t606`, `t428`, `t512`, etc.) with `t603`'s fade opacity, and ran end-of-tick `updatePins()` so minimap tiles snap cleanly into place on frame 0.
- **Unlocks `Current` Button Re-Enabling on Character Switch (`Engine.syncMenuUi` & `touchDown`):** Enforced consistent disabled opacity (`45%`) on both the `Current` button (`t623`) and its label (`t408`) whenever viewing the currently equipped character (even after switching to another character and returning) and blocked tap/click activation while disabled.
- **Unlocks & Achievements Screen Layout, Button Text Alignment & Close `X` Fit (`Engine.syncMenuUi` & `Lib.refreshPinsTo`):** Preserved native `1.0` scale on the `achieves` layer (preventing shrink-flicker and keeping the Achievements panel intact), pulled Close `X` (`t656`) safely inside top-right screen margins (`12px` inset), aligned the `Select`/`Current` button label (`t408`) to `t623`'s exact `ImagePoint 1` so text sits centered inside the wooden button, centered Weapon cards (`t850`) and descriptions (`t677`), and immediately aligned the 15-character carousel (`t825`/`t595`) on creation without post-wait jumps.
- **Instant In-Game Pause Menu Dismissal (`Engine.invokeFunction`):** Immediately hides pause-menu panel chrome (`t654`, `t408`, `t633`, `t623`, etc.) on `clear_pause_menu` so tapping **Resume** dismisses the entire menu on frame 0 (no `0.1s` empty-panel flash) while preserving Construct 2's `Wait(0.1)` tap-absorption window.
- **Smooth In-Game "Go to menu" Loading Transition (`Engine.tick` & `Lib.java`):** Preserved the vanilla sliding sky/city/logo loading screen on `OnSaveComplete` while blocking `gui_scale = 1` HUD blow-up during `saveandexit` and calling `lib.updatePins()` immediately after `OnSaveComplete` so the dark city horizon (`t655`) never flashes at the bottom before sliding down smoothly.
- **Main Menu Copyright Footer Alignment & Persistence (`Engine.syncMenuUi`):** Moved the copyright footer onto the topmost `test` layer, raised it to vertical dead-center inside the bottom 48px black bar (`br[1] - 36`), and kept it visible across all Main Menu sub-menus (Settings, Unlocks, Modes, Achievements) until entering gameplay.

---

## [1.2.2] - 2026-12-06

### Added
- **Direct Ground-Ammo Loading (`Engine.handleGroundSubMenuTap`):** Dragging ammunition directly from the ground (`pickpile`) onto an equipped pistol (`load_pistol`) or primary firearm (`Use` / `Load`) now loads the weapon directly without requiring inventory pickup first, plays the reload/eject sound, updates the remaining stack on the ground (or destroys it when empty), and refreshes the ground loot pile immediately.
- **Universal Non-Building Obstacle Depth Sorting (`Engine.syncObstacleDepth`):** Extended dynamic North/South depth sorting (`Buildings` vs `Buildings_bg`) across all non-building movement-blocking world obstacles — benches (`t306`), trash dumpsters (`t305`), concrete blocks (`t309`), sandbags (`t860`), barricades (`t560`), Hesco barriers (`t887`/`t888`), fences (`t310`, `t248`, `t249`), tents (`t390`, `t691`), campfires (`t253`), waterpumps (`t435`), berry bushes (`t287`), and static/drivable vehicles — so approaching from above naturally renders the obstacle in front of the player while standing below renders the player in front.

### Fixed
- **Walkable Gap in Stacked Vertical Fences (`Lib.worldPoly`):** Restored the full vertical collision span on vertical park/court fences (`t336` frame 13: `y-24..y+30`, 54px over 49px segment spacing) and extended vertical chainlink fences (`t339` frame 7: `y-26..y+50`, 76px over 68px spacing) so players can no longer walk through mid-fence seams where the fence texture is visible.

---

## [1.2.1] - 2026-12-06

### Added
- **Automated CI Run & Artifact Cleanup (`.github/workflows/build-apk.yml`):** Automatically deletes completed previous workflow runs and their artifacts after each successful build (while keeping all GitHub Releases and Tags permanently intact).

### Fixed
- **Wolves Reacting Behind Walls (`Lib.turretTick`):** Gated `Turret` target acquisition and retention for wolves (`t468`) and dogs (`t894`) through real `LineOfSight` obstacle raycasting (`FAM_t927` building walls & `t339` large obstacles), so wolves no longer track, rotate toward, or bark at players moving inside buildings.
- **Outdoor NPC Spawning Inside Buildings (`Engine.findSafeNpcSpawn`):** Added an iterative expanding-ring outdoor clearance check (`>= 28px` perimeter outside all outdoor buildings and clear of solids) on `Map` NPC creation so neutral bots, bandits, zombies, and wolves never spawn inside houses or wedged in walls/doorways.
- **Overlapping Trees & Vehicles + Depth Popping (`Engine.relocateTreeToFreeSpot` & `syncObstacleDepth`):** Added iterative two-way world prop separation when trees, cars, or buildings spawn (plus a lightweight visible-area sweep for delayed vehicles and existing saves), relocating overlapping trees together with their paired `t336` trunk colliders to guaranteed-clear spots (or removing boxed-in duplicates cleanly), and widened `syncObstacleDepth()` to the full visible viewport (`520x340px`) so trees no longer pop in and out when moving.

---

## [1.2.0] - 2026-12-05

### Added
- **Complete Audio Playback (`Audio.acts.Play` & `Audio.acts.PlayAtObject`):** Wired `P_AUDIO` asset filename extraction in `Lib.java`, restoring 41 previously silent game sounds including Main Menu ambient music (`ambient.ogg`), campfire guitar (`guitar.ogg`), bunker doors (`bunker_door.ogg`), car doors & engine shutoff (`car_door_open`, `car_engine_stop_uaz`, `car_engine_stop_volga`), radio noise (`radio_noise.ogg`), refuel/repair SFX, chest/door open SFX, and tutorial death music (`tutor_death.ogg`).
- **3D Distance Attenuation & Stereo Directional Panning (`AudioOut`, `AndroidAudio`, `LibGdxAudio`, `Lib`, `GameData`):** Parsed Construct 2's authentic audio properties from `data.js` (`listenerZ=600`, `refDistance=600`, `maxDistance=10000`, `rolloffFactor=10`, inverse distance model) and added real-time left/right stereo panning with 18% crossfeed for positional sounds (gunshots, zombies, vehicles, campfires, radio).
- **`MediaPlayer` Playback Rate & Reliable Completion (`AndroidAudio.java`):** Added API 23+ `PlaybackParams` speed modulation for streamed audio, `OnCompletionListener` for exact `Audio.cnds.OnEnded` triggers, and expanded `SoundPool` capacity from 24 to 32 simultaneous streams.

### Fixed
- **Inverted `Audio.acts.SetMuted` Logic (`Lib.java`):** Fixed mute/unmute polarity so toggling Sound ON in Settings no longer mutes `day_loop` and `night_loop` ambient tracks, and restored live positional volume + stereo pan on unmute.
- **`Audio.acts.PlayByName` Looping & `SetSilent` Toggle (`Lib.java`):** Fixed `PlayByName` so folder selection (`Sounds` vs `Music`) no longer forces looping when `looping = 0`, added `SetSilent(2)` toggle support, and added empty-tag (`""`) targeting of the most recently played sound (`lastSound`).
- **`AndroidAudio` Resource & Async Load Safety:** Wrapped `MediaMetadataRetriever` in `finally` to prevent descriptor leaks, handled `SoundPool.play() == 0` gracefully, and respected pause state during async sound/stream loading.

---

## [1.1.5] - 2026-12-05

### Added
- Full project documentation in `README.md` (architecture, build instructions, versioning policy, credits, and donation wallet section).
- Organized version history in `CHANGELOG.md` tracking all port releases from `1.0.0` onward.

### Changed
- Upgraded Main Menu version badge (`Engine.PORT_VERSION`) from integer `Port v1` to semantic string **`Port v1.1.5`**, synchronized with `android/build.gradle` (`versionCode 24`, `versionName "1.1.5"`), `AndroidManifest.xml`, and GitHub Actions APK artifact naming.

---

## [1.1.4] - 2026-12-04

### Added
- Main Menu version badge (`Port v1`) replacing the legacy `1.4.1` text in the top-left corner (`Engine.syncMenuUi`).
- Centered bottom copyright & port credit footer on the Main Menu (`Mini DAYZ © Bohemia Interactive • Android Java Port`), automatically hidden inside sub-menus.

### Changed
- Removed legacy `Facebook`, `VK`, and `More games` buttons (`157`, `158`, `159`) cleanly from `menu_draw_main`.
- Reduced `loot_checker2` interaction polling from `0.5s` to `0.1s` for instant pickup button activation.
- Increased immediate pickup button radius from `17px` to `32px` so items dropped at the player's feet or next to indoor obstacles can be picked up immediately.
- Increased `Zeds_common` zombie chase/re-engage responsiveness from `1.0s` to `0.25s` (keeping authentic `1.0s` melee damage timing).

### Fixed
- **Zombie Chase & Aiming (`Lib.turretTick`):** Replaced approximate predictive lead with Construct 2's exact quadratic intercept solver so zombies no longer over-lead upward and run past the player without attacking.
- **Vertical Fence Tunneling (`Lib.updateBehaviors0` & `worldPoly`):** Added `2px` movement sub-stepping in `EightDir` and widened vertical park fence hitboxes (`t336` frame 13) from `3px` to `8px` (`x-4..x+4`) so players cannot pass through thin vertical fences from any direction.
- **Indoor Wall-Adjacent Item Pickup (`Lib.hasClearRay`):** Trimmed the final `8px` of `t184.interactor` LOS rays toward ground items (`FAM_t918`), fixing inability to pick up items resting against indoor walls or dropped near obstacles.

---

## [1.1.3] - 2026-12-04

### Fixed
- **Campfire & Fallback Sprite Animations (`GameData.java` & `Lib.animate`):** Normalized sprites whose initial layout animation name does not exist (e.g., `Default` on `t253 fireplace`) to fall back to their first defined animation, matching Construct 2's `Sprite.Instance.onCreate()`. Restored the 4-frame 15 FPS campfire flame animation, blood hit splashes (`t521`), ground dust impacts (`t584`), and corpse death animations (`t470`, `t473`, `t588`, `t610`, `t893`).

---

## [1.1.2] - 2026-12-04

### Fixed
- **Container Creation & `OnCreated` Ordering (`Engine.create`):** Allocated and linked all container partners (`partners`) and narrowed their SOL (including parent families) **before** firing `Sprite.cnds.OnCreated`. Fixed detached skins, detached floating HP bars, and invisible circling `eyes` on all container NPCs and animals (wolves, deer, rabbits, dogs, screamers, tanks, bandits, and friendly bots).
- **3-Pass Pin Chain Solver (`Lib.updatePins`):** Expanded pin resolution to 3 passes so 3-level chains (`eyes -> skin -> hp_bg -> hp_bar`) stay strictly locked regardless of type index order.
- **Strict NPC Skin & HP Bar Synchronization (`Engine.syncNpcAndTargeter`):** Enforced exact pinning of NPC skins and HP bars (`t601`/`t602`, `t524`/`t523`), clamped HP bar width `>= 0` to prevent inverted bars on overkill, and reaped orphaned bars immediately.
- **Off-Screen Map Template Isolation:** Prevented off-screen Map templates (`y < -400`) from ticking `Bullet`/`Turret` or being targeted by `LOS` / `PlayerAim`.

---

## [1.1.1] - 2026-12-04

### Fixed
- **Ghost Zombies & Stuck Target Reticle (`Engine.destroy` & `syncNpcAndTargeter`):** Destroying any `FAM_t941` zombie skin now immediately destroys its linked `eyes` controller (`t247`, `t714`, `t270`, `t393`, `t713`), reaps orphaned zombie eyes, and unlocks/re-targets `t500(gui_target)` immediately on kill so the red aim reticle switches smoothly to the next living enemy.
- **Accurate Enemy Combat Hitboxes (`Lib.worldPoly` & `Lib.overlaps`):** Tightened enemy combat hitboxes (`FAM_t941` zombies, `t847` tank, `t710` screamer, and enemy bots) from padded `30x30` squares to true body silhouettes (`16x22`, `18x22`, `24x28`), and applied a `16x22` combat box to `t172(player_collision_base)` exclusively for enemy melee/combat overlap while preserving `30x30` for looting and doors.
- **Enemy Melee Weapon Reach (`Lib.bulletTick`):** Capped enemy-owned `t195(melee_swing_general)` speed (`45px/s`) and travel distance (`10px`) so melee bandits only deal damage at genuine close-quarters contact.

---

## [1.1.0] - 2026-12-04

### Added
- **Real Line of Sight (`LOS`) with Obstacle Raycasting:** Implemented `AddObstacle`, `ClearObstacles`, `SetRange`, `SetCone`, and `SetObstacles` (shared per type+behavior) with true polygon-edge and tilemap raycasting in `HasLOSToObject`. NPCs and players can no longer see or shoot through building walls (`FAM_t927`), large obstacles (`t339`), forests (`t202`), or bunker walls (`t781`), while maintaining clear sight through open doorways.
- **Complete `Turret` Behavior (`K_TURRET`):** Implemented `AddTarget`, `ClearTargets`, `SetEnabled`, `SetRange`, `SetPredictiveAim`, `SetProjectileSpeed`, `SetRateOfFire`, `SetRotate`, `SetRotateSpeed`, `SetTargetMode`, `HasTarget`, `OnTargetAcquired`, and `TargetUID`.
- **Complete `Bullet` Solid Physics:** Implemented Construct 2 `bounceOffSolids` with sub-stepped movement, X/Y axis reflection, corner sliding, 8-direction diagonal normal probing, `Bullet.acts.Bounce(obj)` for grenades/flares/NPCs, and automatic `angleOfMotion` synchronization.
- **Spatial Hash Grid Broadphase (`160px` cells):** Added lazily-rebuilt spatial hashing for all solid sprites and direct tilemap checks to accelerate `solidHit()`, `Bullet` bouncing, and `LOS` raycasting.
- **Save/Load Format v3 (`0x4D445A33`):** Persists `LOS` obstacle lists and `Turret` target lists across save/load states (backward-compatible with `v1`/`v2` saves).

---

## [1.0.7] - 2026-12-04

### Fixed
- **Broken / Sharp-Cut Roads (`LayoutRenderer.java` & `Engine.java`):** Clipped `P_TILEMAP` rendering strictly to each instance's `(in.w, in.h)` bounds (matching Construct 2's `Tilemap.drawGL`) and normalized the Island 1 chunk template (`t475`) to exact `17x17` (`1020x1020`) so chunks align seamlessly without grass overwriting neighboring roads.
- **Utility Pole Directional Depth & Blocking (`Engine.syncObstacleDepth` & `Lib.worldPoly`):** Aligned `t432` utility pole depth-sorting (`Buildings` vs `Buildings_bg`) to `pb.y > baseY` and widened `t336` frame 23 pole base collision to `±7px` (`y-11..y+2`).

---

## [1.0.6] - 2026-12-04

### Fixed
- **Car Trunk Selection Highlight (`Sprite.acts.SetMirrored`):** Corrected `SetMirrored` polarity (`0 = Mirrored`, `1 = Not mirrored`) so white trunk outlines (`t232 car_loot_point`) on blue and red cars (`t204`, `t203`) align accurately on the trunk rather than projecting onto the ground.
- **Stuck Empty Inventory Sub-Menus (`Engine.touchDown`, `Lib.dragMove`, `hideEmptyOrStaleSubMenu`):** Prevented finger-up ghost taps onto emptied clothing slots after pressing `Tear`, auto-closed sub-menus when starting item drags, and cleaned up empty orphan `t642(sub_menu_title)` panels.
- **Park & Chainlink Fence Corners (`Lib.worldPoly`):** Trimmed 20px of top-rail air on vertical park fences (`t336` frame 13) and closed the 4px corner pocket on vertical chainlink fences (`t339` frame 7).

---

## [1.0.5] - 2026-12-04

### Changed
- **Coastal Map Generation Buffer (`generate_array_locations`):** Kept West and East shoreline columns (`col 0` and `col 15`) as natural coastal wilderness so towns, villages, cities, and hospitals generate ~1 chunk (~1020px) inland from the beach.
- **GitHub Actions CI Workflow:** Upgraded workflow actions to `checkout@v5`, `setup-java@v5`, `setup-gradle@v5`, and `upload-artifact@v6` for zero Node 24 deprecation warnings.

### Fixed
- **Joystick Blocking During Rain & Near Trees (`Engine.uiHit` & `floatStickDown`):** Excluded non-interactive fullscreen overlays (`t663 rain_fade`, `t333 fade_sprite`, text log/hint boxes, stat icons/bars) from blocking touch input and added stale `stickTouch` recovery.
- **Movement by Tap Direction (`Touch.exps.X` / `Y`):** Fixed no-layer `Touch.X` and `Touch.Y` expressions to return Construct 2 world/layout coordinates instead of raw screen coordinates.
- **Natural Rain Streaks (`t266 rain_particle`):** Synced `Bullet` angle of motion on `SetAngle` and scaled/softened rain streaks (`0.55x` scale and max opacity).
- **All 6 Tree Types Depth Sorting & Collision (`syncObstacleDepth` & `worldPoly`):** Unified North/South depth-sorting across all 6 tree types (`t175`, `t198`, `t200`, `t569`, `t570`, `t574`) with solid `±8px` trunk blocking.

---

## [1.0.4] - 2026-12-04

### Fixed
- **Family SOL Narrowing on Object Creation (`Engine.create1` & `Engine.prepare`):** Narrowed parent family SOLs to `[inst]` when creating/spawning instances (matching `c2runtime.js`). Stopped bot spawns (`bot.Spawn(FAM_t943)`) from pinning (`Pin2`), overriding animations (opposite running animation behind clothes), or detaching/destroying the player's own skin (`t736`).
- **Player Rig Integrity (`Engine.syncPlayerRig`):** Kept player skin (`t184.v0`) and hands (`t184.v1`) strictly locked to `t184(player_base)` free of `Pin2` interference.
- **Utility Pole & Tree Base Alignment:** Initial solid box refinement for narrow pole/tree bases (`t336` frames 10, 23, 27) and directional depth sorting for poles and tall trees.

---

## [1.0.3] - 2026-12-04

### Added
- Runtime `Text.acts.SetFontSize`, `SetFontColor`, and `SetFontFace` support in `Lib.java` (including regex escaping hotfix).
- +30% mobile readability scaling (`SUB_MENU_EXTRA = 1.30`) for item interaction sub-menus (`t283`, `t642`) and their text labels (`t284`, `t643`, `t783`, `t784`).

### Fixed
- **Phantom Roads on Island 1:** Fixed tilemap template selection (`tilemapTileKinds`) so `t475(ground_lvl1_tilemap)` selects the uniform grass template (`Polygon/Layer 0`) instead of `Polygon/bg` with baked-in road tiles.
- **Double / Ghost Player Running Animation:** Fixed `Sprite.acts.SetAnim`/`StartAnim` `from` parameter semantics, `AngleWithin` boundary epsilon, and added `syncIdlePlayerAnims()` to keep skin, hands, and worn clothing synchronized when stopping.

---

## [1.0.2] - 2026-12-03

### Fixed
- **Wall, Car & Obstacle Sticking (`Lib.pushOutSolidNearest`):** Implemented 8-directional solid push-out and binary-search surface sliding in `EightDir` and `Car` so rotating `t184(player_base)` next to solids never wedges the player.
- **Complete Inventory Drag-and-Drop & Ground Drop:** Fixed inverted picker conditions (`!IsOverlapping`, `!HasLOSToObject`, `!PickDistance`) across 65 events and restored exact `c2runtime.js` own-before-family trigger dispatch order.
- **Item Durability, Random Ammo & Ruined Logic:** Fixed `Function.cnds.CompareParam` out-of-bounds checks so `Spawn_drop` preserves randomized item condition (`25%..100%`) and magazine ammo counts.

---

## [1.0.1] - 2026-12-03

### Fixed
- **Clothing Alignment & Door/Obstacle Sizing (`Lib.applyFrameChange`):** Updated sprite dimensions proportionally and refreshed hotspots (`hx`, `hy`) on every frame/animation change, fixing misaligned worn clothes and oversized door blockers (`t339` frame 15) trapping players indoors.
- **Collision & Solid Toggling:** Implemented `Sprite.acts.SetCollisions`, `solid.acts.SetEnabled`, and initial `collisionsEnabled` handling.
- **Inventory Swap & Minimap Alignment:** Added per-call `Function` stack frames (`FuncFrame`), deferred `clearDeathRow()` across sibling triggers, fixed `system.cnds.PickAll`, synced container partners during picks/loops, and preserved `deathRow` readability for `generate_minimap`.

---

## [1.0.0] - 2026-12-01

### Added
- Initial native **Java + LibGDX** Android port architecture (`core/` + `android/`).
- Construct 2 runtime engine (`Engine`, `EventModel`, `GameData`, `Lib`, `Values`) executing `data.js` and `refs.txt` directly without WebView.
- Hardware-accelerated LibGDX renderer (`LayoutRenderer`, `LibGdxGfx`, `Tilemap`, `TextLayout`, `AndroidTextRasterizer`) supporting Sprites, Tilemaps, TiledBackgrounds, NinePatches, Text, parallax layers, and zoom.
- Core behaviors (`EightDir`, `Car`, `Bullet`, `Pin`, `Fade`, `Timer`, `DragnDrop`, `ScrollTo`, `BoundToLayout`, `DestroyOutsideLayout`, `Flash`, `Rotate`, `Sin`, `Anchor`, `Solid`).
- Native Android audio backend (`AndroidAudio`, `LibGdxAudio`), offline policy (`OfflinePolicy`), floating virtual joystick, binary GZIP save/load, and GitHub Actions signed Release APK pipeline.
