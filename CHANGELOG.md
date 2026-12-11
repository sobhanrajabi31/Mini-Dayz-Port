# Changelog

Notable changes to **Mini DAYZ — Native Android Java Port (LibGDX)**.
Versioning: `1.x.y` = native Java/LibGDX port & vanilla parity; `2.0.0+` = new features & content.

---

## [1.2.9] - 2026-12-11

### Toolchain & Packaging
- **SDK & Build (`build.gradle`, `android/build.gradle`, `gradle.properties`, `build-apk.yml`):** `compileSdk`/`targetSdk` `34 -> 36` (`minSdk 21`), LibGDX `1.12.1 -> 1.14.0`, AGP `8.2.2 -> 8.9.1`, CI Gradle `8.5 -> 8.11.1`, `android.useAndroidX=true`.
- **16KB Native Alignment (`android/build.gradle`, `build-apk.yml`):** Set `jniLibs.useLegacyPackaging = false`, delete stale `.so` files in `copyAndroidNatives`, auto-accept SDK 36 licenses, and verify 64-bit `.so` `LOAD` alignment via `readelf -l` in CI.

### Android 7–16 Runtime
- **Display & Fullscreen (`AndroidLauncher.java`):** `WindowInsetsController` edge-to-edge immersive mode (API 30–36) + `IMMERSIVE_STICKY` fallback (API 21–29), re-applied in `onWindowFocusChanged`; Display Cutout `SHORT_EDGES` (API 28–29) / `ALWAYS` (API 30+), isolated with `@TargetApi`.
- **Predictive Back (`AndroidLauncher.java`, `AndroidManifest.xml`, `MiniDayZGame.java`):** Enabled `enableOnBackInvokedCallback="true"` and routed API 33+ `OnBackInvokedCallback` to debounced `handleSystemBack()` (`120ms`) -> `Engine.backButton()`.
- **Multi-Window & Manifest (`AndroidManifest.xml`, `MiniDayZGame.java`):** Added `resizeableActivity="true"`, `glEsVersion="0x00020000"`, `density|uiMode|layoutDirection|fontScale|touchscreen` to `configChanges`, and zero-size guards in `resize()`/`render()`.
- **AudioFocus (`AndroidAudio.java`):** Added `@TargetApi(26)` `AudioFocusRequest` (API 26+) and legacy `requestAudioFocus` (API 21–25) with call/notification ducking & mute, `USAGE_GAME` on `MediaPlayer`, and `SoundPool.autoPause()`/`autoResume()`.
- **Save Writes (`AndroidLauncher.java`):** Per-slot `.tmp` files with `try/finally` close and delete-then-rename / direct-write fallback in `stateStore.put()`.

---

## [1.2.8] - 2026-12-09

### Added
- **Night Lighting FBO & Blend Modes (`GameData.java`, `Lib.java`, `Gfx.java`, `LayoutRenderer.java`, `LibGdxGfx.java`):** Parsed instance `blendMode` (`wm[10]`) and layer `forceOwnTexture` (`ym[9]`); implemented `SetLayerForceOwnTexture` and `SetEffect`; added RGBA8888 off-screen `FrameBuffer` (`beginLayerTexture`/`endLayerTexture`) with premultiplied `glBlendFuncSeparate` accumulation and `GL_ONE, GL_ONE_MINUS_SRC_ALPHA` screen compositing across all 10 Construct 2 blend modes.
- **Light Cutouts (`LayoutRenderer.java`, `LibGdxGfx.java`):** Restored `Destination-Out` (`bm=8`) light cutouts through `night` (`t231`) for flashlights/headlamps/campfires/flares/player glow (`t252`), muzzle/explosion flashes (`t254`), military light towers (`t657`), and UAZ/Volga headlights (`t822`), with auto-FBO activation on screen (including loaded night saves).
- **Ultra-Wide Night & NVG Coverage (`Engine.java`):** Added `syncNightOverlayBounds()` to size active `t231` (night) and `t701` (NVG) overlays to full viewport width/height and lock `t231` at index 0 of layer `night`.

### Fixed
- **Night AI Vision & Dawn/Dusk Threshold (`Engine.java`, `Lib.java`):** Added Construct 2 `sol.else_instances` fallback for `System` conditions and empty-union actions in OR-blocks (`runBlock`) so night zombie checks (`t915 IsOverlapping t929 OR distance <= 175`) no longer read `(0, 0)` when unlit; enemies now spot players within `175px` in the dark, full LOS when lit (`t929`), and full daytime vision whenever `t231` opacity `< 50%` (early dusk/dawn, preserving `00:00`–`06:00` cycle).
- **Map Pad Audio Lag (`Engine.java`, `Lib.java`, `AndroidAudio.java`):** Removed ~200–300ms delay on `t622` by collapsing the two `0.1s` open waits to 1-tick yields, playing `pad_open` synchronously on `padReady` (open) and `0ms` on `padClosing` (close), and preloading `pad_open`, `pad_page`, `geardrop1`, `geardrop2` in `SoundPool`.

---

## [1.2.7] - 2026-12-08

### Added
- **Construct 2 Particle System (`GameData.java`, `Lib.java`, `LayoutRenderer.java`, `Engine.java`):** Implemented `cr.plugins_.Particles` (`ParticleSystem` with zero-GC primitive arrays, continuous/one-shot modes, cone/speed/size/grow/gravity/accel/randomizer physics, fade/timeout/stopped destroy modes, bbox culling, and all conditions/actions/expressions). Restores grenade sparks (`t262`), muzzle dust (`t519`), airdrop smoke (`t798`), car tire dirt (`t807`), engine smoke (`t816`), and Molotov flames (`t901`/`t903`).

### Fixed
- **Inverted Car Drift-Recovery (`Lib.java`):** Fixed `angleClockwise(a1, a2)` in `carTick()` to Construct 2's `cos(a1)*sin(a2) - sin(a1)*cos(a2) <= 0` (eliminating 90° sideways steering kicks).
- **Car Collisions & Bounce (`Lib.java`):** Added `<= 4px` sub-steps, pre-move rotation checks, 16-direction `estimateSolidNormal()`, and outward normal reflection for forward/reverse wall hits (fixing reverse-into-wall traps and corner wedging).
- **Car Obstacle Smashing & Crash Events (`Lib.java`):** Added `registerCollision()` checked by `Sprite.cnds.OnCollision` so cars smash park fences (`t310`), dumpsters (`t305`), benches (`t306`), and barricades (`t560`) and trigger high-speed crash SFX/damage on walls/trees.
- **Dynamic Vehicle Solids (`Lib.java`):** Excluded `t806` (UAZ) and `t812` (Volga) from the static solid grid and evaluated live rotated polygons in `solidHitInst()`/`isPointInSolid()` (fixing ghost spawn blockers with zero grid rebuilds).
- **Car Controls, HUD, Smoke & Body Motion (`Engine.java`, `GameData.java`, `Lib.java`):** Added `syncVehicleState()`/`syncVehicleVisuals()` to hide the joystick in-car, pair gas (`t802`) and reverse (`t803`) pedals (`12px` gap) and steering (`t800`/`t801`) inside margins, sync Fuel (`t462`), HP (`t463`), and warning icons (`t25`/`t26`) every tick, anchor `t816` upward smoke to the live rotated `"smoke"` hood point, add sub-30° tilt/lean/rumble/bounce on `t805`/`t813`, push exiting players onto solid-free door ground, and exclude drivable cars from runtime tree sweeps.

---

## [1.2.6] - 2026-12-08

### Changed
- **App Launcher Label (`android/AndroidManifest.xml`):** Set `android:label="Mini DayZ"` (versioning stays on release APK filenames).

### Removed
- **External Network, Telemetry, OAuth & Social Links (`android/assets/data.js`, `OfflinePolicy.java`):**
  - Stripped all 35 external network/browser actions from `data.js`: Treasure Data POSTs & `X-TD-Write-Key` (`Game_events`, `Menu_Events`, `Everywere`), DeltaDNA POSTs (`Game_events`), Bohemia Account OAuth token/user calls & embedded `client_id`/`client_secret` (`Login_events`), and Bohemia Store/Account redirects (`Login_events`).
  - Removed the 3 social/promo handlers (`v0=157` VK, `158` Facebook, `159` Arma Mobile Ops) from `Menu_Events`.
  - Removed host lists from `OfflinePolicy.java` comments while keeping runtime guards, all 72 local `AJAX.RequestFile` localization loads, and all 4 `Browser.Close` exits.

---

## [1.2.5] - 2026-12-07

### Added
- **Overlay Transitions & Audio (`Engine.java`, `Lib.java`):** Added `geardrop1`/`geardrop2` for backpack (`t490`/`t22`), `-3.1 dB` (30% softer) `pad_open`, `pad_page` for Pause/Settings (`t279`/`t431`), and unified `0 -> 45%` backdrop dim + cubic ease-out rise/fade (using `rawDt` while paused; disabled `t603` `Fade`; synced Map Pad open/close directly to `Draw_pad`/`Pad_load_page`/`Clear_pad`; locked minimap red-X `t624` to `t513`).

### Fixed
- **Berry Bush Layering & Harvest (`Engine.java`):** Removed `t287` from `DEPTH_OBSTACLE_TYPES` and locked both fruiting (`fr1`) and empty (`fr0`) bushes to `items_on_ground` below the player while relocating bushes out of tree canopies.
- **Joystick Car Trunk Loot & Animation (`Engine.java`):** Preserved explicitly narrowed SOLs (`!t.solAll`) on `deathRow` until top-level `clearDeathRow()` so `t232.Destroy()` no longer blocks `IF t920.IsOverlapping(t232)` trunk `SetAnimFrame(1)` and `Spawn_drop`.
- **Ammo `"Mismatch"` Corruption (`Values.java`, `Engine.java`):** Changed `Values.cmp` `<, <=, >, >=` between `String` and `Number` to JS/C2 `ToNumber` (`NaN -> false`) so `"Mismatch" > 0` no longer overwrites ammo stacks; guarded `"Mismatch"` in `handleGroundSubMenuTap`.
- **Unlocks & Achievements Fades (`Engine.java`):** Hid `menu_elements` only once `isMenuOverlayVisible()` is true and added `0.18s` alpha fades on `achieves` for Characters, Weapons, and Achievements.
- **Persistent Version Badge (`Engine.java`):** Moved `t751` onto layer `test` across all Main Menu sub-menus and shifted `t354` below it.
- **Tree/Car Separation, Forest Colliders & 2.5D Depth (`Engine.java`, `Lib.java`):** Expanded `CAR_WRECK_TYPES` to all 35 vehicles/wrecks/crashes, checked full tree canopy+trunk bbox (`treeVisualOverlapsCar`), rebuilt `t201` forest cluster solids (`t339` fr17/21/22/23), added contour-matched `treeBlockBaseY()`, and added ground-base Y sorting (`sortVisibleLayerObstacles`) on `Buildings`/`Buildings_bg`.
- **Zombie Spawning, Flanking & Ghost Cleanup (`Engine.java`, `Lib.java`):** Kept zombie/mound (`t717`) spawns outdoor while allowing alley/doorway pursuit, added 160px dual-tangent flanking (`pickFlankAngle`), and reaped orphaned `FAM_t941` skins (e.g. `t885` when `t713` dies on spawn).
- **Vertical Fence Top-Corner Blocker (`Lib.java`):** Aligned topmost `t336` fr13 (`t310`: `y - 4`) and `t339` fr7 (`t249`: `y - 17`) colliders flush with top horizontal fences while sealing stacked interior seams below.
- **Nearest-Object Interaction (`Engine.java`, `Lib.java`):** Added `syncNearestInteraction()` to rank all 8 interactable categories by Euclidean distance every tick (replacing `loot_checker2` overwrite order) + 6px LOS target trim & overlap fallback.
- **Campfire Default Flames (`GameData.java`, `Lib.java`):** Used `LinkedHashMap` + `firstAnimName` so `"Default"` falls back to the first declared animation (`"on"` on `t253`) instead of `HashMap` order (`"off"`).
- **Obstacle-Sliding Zombie Pursuit (`Lib.java`):** Replaced pinball bounce on chasing `attack` bullets with target-aware sliding without flipping `in.angle` out of `MainLook`'s 180° cone.

---

## [1.2.4] - 2026-12-06

### Added
- **HUD `SpriteFont2` (`GameData.java`, `LayoutRenderer.java`, `LibGdxGfx.java`, `Lib.java`):** Implemented `P_SPRITEFONT = 13` glyph rendering for temperature (`t746` / `gui_heat_text.png`) and radiation (`t877` / `gui_radiation_text.png`) with `AdjustHSL` hue shift (`#hue50`: warm orange `+`, icy blue `-`).
- **Z-Order Placement (`Lib.java`):** Implemented `Sprite.acts.ZMoveToObject` so Achievement cards (`t272`) layer behind medals (`t922`).

### Fixed
- **Achievements Click-Through & Stuck Menu (`Engine.java`):** Reset menu overlay globals on `startLayout("Menu")`, hid/cleaned `menu_elements` under overlays, guarded delayed `menu_draw_main` timers & rapid Close `X` (`t656`) taps, and auto-healed stale `menu_achieves_open`.
- **Achievements Text Overlap (`TextLayout.java`, `Engine.java`):** Counted real wrapped lines against `in.w` in `TextHeight` estimation so `t355`/`t362` stop overlapping `t354`.
- **Achievement Titles Showing `"(2)"` (`Engine.java`):** Made `X_COND` treat non-empty strings as truthy (JS/C2 semantics).
- **`LocalStorage.CheckItemExists` (`Lib.java`):** Populated `pendingItem` (`ItemValue`) with the checked key's value, fixing `Player_skin_type` and `achieves` corruption from stale `Survive_time`.

### Changed
- **Default Unlocks (`Engine.java`, `Lib.java`):** Unlocked all 15 characters (`char_4..15`) and 5 firearms (`MAC-10`, `Saiga-12`, `AUG`, `SV-98`, `VSS`) by default (`ensureAllUnlocksAndValidSkin` / `usePersist`).
- **Deferred Special Game Modes (`Engine.java`):** Disabled/dimmed Special Game Modes (`t623 v0==1001`) until core Survival is complete.

---

## [1.2.3] - 2026-12-06

### Fixed
- **Local Map Flicker (`Engine.java`):** Hid `t513` (`minimap_dragger`) dark box behind `LOCAL MAP`, synced all pad elements (`t607`, `t430`, `t606`, `t428`, `t512`) to `t603` fade opacity, and ran end-of-tick `updatePins()`.
- **Unlocks `Current` Button (`Engine.java`):** Kept `t623`/`t408` disabled (`45%` opacity) and non-clickable for the equipped character after switching views.
- **Unlocks & Achievements Layout (`Engine.java`, `Lib.java`):** Kept `achieves` layer scale `1.0`, inset Close `X` (`t656`) `12px` inside margins, aligned `t408` to `t623` `ImagePoint 1`, centered Weapon cards (`t850`/`t677`), and aligned character carousel (`t825`/`t595`) immediately on creation.
- **Instant Pause Dismiss (`Engine.java`):** Hid pause panel chrome (`t654`, `t408`, `t633`, `t623`) on frame 0 in `clear_pause_menu` while keeping `Wait(0.1)` tap absorption.
- **"Go to menu" Transition (`Engine.java`, `Lib.java`):** Blocked `gui_scale = 1` HUD blow-up during `saveandexit` and ran `lib.updatePins()` right after `OnSaveComplete` so `t655` city horizon doesn't flash at the bottom.
- **Copyright Footer (`Engine.java`):** Moved footer to layer `test`, vertically centered at `br[1] - 36`, persistent across all Main Menu sub-menus.

---

## [1.2.2] - 2026-12-06

### Added
- **Direct Ground-Ammo Loading (`Engine.java`):** Dragging ground ammo (`pickpile`) onto equipped pistol (`load_pistol`) or primary firearm (`Use`/`Load`) loads directly with reload/eject SFX and updates/destroys the ground stack.
- **Obstacle Depth Sorting (`Engine.java`):** Extended `syncObstacleDepth()` (`Buildings` vs `Buildings_bg`) to benches (`t306`), dumpsters (`t305`), concrete blocks (`t309`), sandbags (`t860`), barricades (`t560`), Hesco (`t887`/`t888`), fences (`t310`/`t248`/`t249`), tents (`t390`/`t691`), campfires (`t253`), waterpumps (`t435`), berry bushes (`t287`), and vehicles.

### Fixed
- **Vertical Fence Mid-Seam Gaps (`Lib.java`):** Extended `t336` fr13 (`y-24..y+30`, 54px/49px spacing) and `t339` fr7 (`y-26..y+50`, 76px/68px spacing) in `worldPoly()`.

---

## [1.2.1] - 2026-12-06

### Added
- **CI Cleanup (`.github/workflows/build-apk.yml`):** Auto-deletes completed previous workflow runs/artifacts after each successful build (keeps all Releases and Tags).

### Fixed
- **Wolves Seeing Through Walls (`Lib.java`):** Gated wolf (`t468`) and dog (`t894`) `Turret` target acquisition/retention via `LOS` raycasting against `FAM_t927` and `t339`.
- **Outdoor NPC Spawning Inside Buildings (`Engine.java`):** Added expanding-ring `findSafeNpcSpawn()` (`>= 28px` outside buildings, clear of solids) on `Map`.
- **Tree/Vehicle Overlap & Depth Popping (`Engine.java`):** Added two-way prop separation (`relocateTreeToFreeSpot()` moving paired `t336` colliders) and widened `syncObstacleDepth()` to `520x340px`.

---

## [1.2.0] - 2026-12-05

### Added
- **Full Audio Playback (`Lib.java`):** Wired `P_AUDIO` filenames in `Audio.acts.Play` & `PlayAtObject`, restoring 41 silent sounds (`ambient.ogg`, `guitar.ogg`, `bunker_door.ogg`, `car_door_open`, `car_engine_stop_uaz`/`volga`, `radio_noise.ogg`, refuel/repair, chest/door, `tutor_death.ogg`).
- **3D Attenuation & Stereo Panning (`AudioOut.java`, `AndroidAudio.java`, `LibGdxAudio.java`, `Lib.java`, `GameData.java`):** Parsed `data.js` audio props (`listenerZ=600`, `refDistance=600`, `maxDistance=10000`, `rolloffFactor=10`, inverse model) + left/right panning with 18% crossfeed.
- **`MediaPlayer` Rate & Completion (`AndroidAudio.java`):** Added API 23+ `PlaybackParams` rate, `OnCompletionListener` -> `Audio.cnds.OnEnded`, and `SoundPool` streams `24 -> 32`.

### Fixed
- **`Audio.acts.SetMuted` Polarity (`Lib.java`):** Fixed inverted mute/unmute on `day_loop`/`night_loop` and restored positional volume + pan on unmute.
- **`PlayByName` Looping & `SetSilent` (`Lib.java`):** Stopped folder selection from forcing loops when `looping=0`, added `SetSilent(2)` toggle, and supported `""` tag targeting `lastSound`.
- **`AndroidAudio` Safety:** Closed `MediaMetadataRetriever` in `finally`, handled `SoundPool.play() == 0`, and respected pause during async loads.

---

## [1.1.5] - 2026-12-05

### Added
- Project docs in `README.md` and full release history in `CHANGELOG.md`.

### Changed
- Semantic version badge `Port v1 -> Port v1.1.5` (`Engine.PORT_VERSION`, `android/build.gradle` `versionCode 24`, `AndroidManifest.xml`, CI APK names).

---

## [1.1.4] - 2026-12-04

### Added
- Top-left `Port v1` badge replacing `1.4.1` and bottom Main Menu credit footer (`Engine.syncMenuUi`).

### Changed
- Removed `Facebook`/`VK`/`More games` buttons (`157`/`158`/`159`) from `menu_draw_main`.
- Tuning: `loot_checker2` polling `0.5s -> 0.1s`, immediate pickup radius `17px -> 32px`, `Zeds_common` re-engage `1.0s -> 0.25s` (kept `1.0s` melee hit cadence).

### Fixed
- **Zombie Lead Aiming (`Lib.java`):** Replaced approximate lead in `turretTick()` with C2's exact quadratic intercept solver.
- **Vertical Fence Tunneling (`Lib.java`):** Added `2px` `EightDir` sub-steps and widened `t336` fr13 hitbox `3px -> 8px` (`x-4..x+4`).
- **Wall-Adjacent Loot Pickup (`Lib.java`):** Trimmed final `8px` of `t184.interactor` LOS ray toward `FAM_t918` in `hasClearRay()`.

---

## [1.1.3] - 2026-12-04

### Fixed
- **Fallback Sprite Animations (`GameData.java`, `Lib.java`):** Normalized missing layout animation names (e.g. `"Default"` on `t253`) to first defined animation (matching C2 `onCreate`), restoring 4-frame 15 FPS campfires, blood splashes (`t521`), dust (`t584`), and corpse animations (`t470`/`t473`/`t588`/`t610`/`t893`).

---

## [1.1.2] - 2026-12-04

### Fixed
- **Container `OnCreated` Ordering (`Engine.java`):** Allocated/linked all `partners` and narrowed SOL (with parent families) before firing `OnCreated`, fixing detached skins/HP bars/circling eyes on container NPCs and animals.
- **3-Pass Pin Solver (`Lib.java`):** Resolved 3-level chains (`eyes -> skin -> hp_bg -> hp_bar`) in `updatePins()`.
- **NPC Skin & HP Bar Sync (`Engine.java`):** Locked `t601`/`t602` & `t524`/`t523`, clamped width `>= 0`, and reaped orphans in `syncNpcAndTargeter()`.
- **Template Isolation:** Excluded off-screen Map templates (`y < -400`) from `Bullet`/`Turret`/`LOS`/`PlayerAim`.

---

## [1.1.1] - 2026-12-04

### Fixed
- **Ghost Zombies & Stuck Targeter (`Engine.java`):** Destroying `FAM_t941` skins destroys linked `eyes` (`t247`/`t714`/`t270`/`t393`/`t713`), reaps orphans, and immediately re-targets `t500(gui_target)`.
- **Combat Hitboxes (`Lib.java`):** Tightened enemy combat polygons from `30x30` to silhouettes (`16x22`, `18x22`, `24x28`); applied `16x22` to `t172` for enemy combat only (kept `30x30` for loot/doors).
- **Enemy Melee Reach (`Lib.java`):** Capped enemy `t195` speed (`45px/s`) and travel (`10px`) in `bulletTick()`.

---

## [1.1.0] - 2026-12-04

### Added
- **Real `LOS` Raycasting (`Lib.java`):** Implemented `AddObstacle`, `ClearObstacles`, `SetRange`, `SetCone`, `SetObstacles` with polygon-edge & tilemap raycasting in `HasLOSToObject` against `FAM_t927`, `t339`, `t202`, `t781`.
- **`Turret` (`K_TURRET`):** Implemented `AddTarget`, `ClearTargets`, `SetEnabled`, `SetRange`, `SetPredictiveAim`, `SetProjectileSpeed`, `SetRateOfFire`, `SetRotate`, `SetRotateSpeed`, `SetTargetMode`, `HasTarget`, `OnTargetAcquired`, `TargetUID`.
- **`Bullet` Solid Physics:** Implemented sub-stepped `bounceOffSolids`, X/Y reflection, corner slide, 8-dir normal probe, `Bullet.acts.Bounce(obj)`, and `angleOfMotion` sync.
- **Spatial Hash Grid:** `160px`-cell lazy spatial grid for `solidHit()`, `Bullet` bounce, and `LOS`.
- **Save/Load v3 (`0x4D445A33`):** Persists `LOS` obstacles and `Turret` target lists (backward-compatible with `v1`/`v2`).

---

## [1.0.7] - 2026-12-04

### Fixed
- **Broken Roads (`LayoutRenderer.java`, `Engine.java`):** Clipped `P_TILEMAP` draws to `(in.w, in.h)` and normalized Island 1 chunk template (`t475`) to `17x17` (`1020x1020`).
- **Utility Poles (`Engine.java`, `Lib.java`):** Set `t432` depth threshold to `pb.y > baseY` and widened `t336` fr23 collider to `±7px` (`y-11..y+2`).

---

## [1.0.6] - 2026-12-04

### Fixed
- **Car Trunk Highlight (`Lib.java`):** Fixed `SetMirrored` polarity (`0 = Mirrored`, `1 = Not mirrored`) for `t232` on `t204`/`t203`.
- **Stuck Empty Sub-Menus (`Engine.java`, `Lib.java`):** Blocked ghost taps after `Tear`, closed sub-menus on drag start, and cleaned empty `t642` panels (`hideEmptyOrStaleSubMenu`).
- **Fence Corners (`Lib.java`):** Trimmed 20px top-rail air on `t336` fr13 and closed 4px corner pocket on `t339` fr7.

---

## [1.0.5] - 2026-12-04

### Changed
- **Coastal Buffer (`generate_array_locations`):** Kept shoreline `col 0` and `col 15` wilderness (~1020px inland buffer).
- **CI Actions:** Upgraded to `checkout@v5`, `setup-java@v5`, `setup-gradle@v5`, `upload-artifact@v6` (Node 24 ready).

### Fixed
- **Touch Blocking (`Engine.java`):** Excluded `t663`, `t333`, text logs, and stat icons from `uiHit()` + stale `stickTouch` recovery.
- **Tap Movement (`Lib.java`):** Returned world/layout coordinates for no-layer `Touch.X`/`Touch.Y`.
- **Rain Streaks (`Lib.java`):** Synced `Bullet` angle on `SetAngle`; scaled/softened `t266` (`0.55x`).
- **Tree Depth & Collision (`Engine.java`, `Lib.java`):** Unified North/South depth sorting + `±8px` trunk solids across all 6 tree types (`t175`/`t198`/`t200`/`t569`/`t570`/`t574`).

---

## [1.0.4] - 2026-12-04

### Fixed
- **Family SOL on Creation (`Engine.java`):** Narrowed parent family SOLs to `[inst]` in `create1`/`prepare`, stopping bot spawns (`FAM_t943`) from `Pin2`-ing or overwriting player skin `t736`.
- **Player Rig (`Engine.java`):** Locked skin (`t184.v0`) and hands (`t184.v1`) to `t184` in `syncPlayerRig()`.
- **Pole/Tree Solids:** Refined narrow base colliders (`t336` fr10/23/27) and directional depth sorting.

---

## [1.0.3] - 2026-12-04

### Added
- Runtime `Text.acts.SetFontSize`, `SetFontColor`, `SetFontFace` (`Lib.java`).
- `SUB_MENU_EXTRA = 1.30` (+30%) scaling for item sub-menus (`t283`/`t642`) and labels (`t284`/`t643`/`t783`/`t784`).

### Fixed
- **Phantom Roads on Island 1:** Fixed `tilemapTileKinds` so `t475` picks uniform grass (`Polygon/Layer 0`) over `Polygon/bg`.
- **Ghost Player Run Anim:** Fixed `SetAnim`/`StartAnim` `from` semantics, `AngleWithin` epsilon, and added `syncIdlePlayerAnims()`.

---

## [1.0.2] - 2026-12-03

### Fixed
- **Solid Sticking (`Lib.java`):** Added 8-dir `pushOutSolidNearest()` and binary-search sliding in `EightDir`/`Car`.
- **Inventory Drag & Drop:** Fixed inverted pickers (`!IsOverlapping`, `!HasLOSToObject`, `!PickDistance`) across 65 events and restored own-before-family trigger dispatch.
- **Item Durability & Ammo:** Fixed `Function.cnds.CompareParam` bounds so `Spawn_drop` keeps random condition (`25%..100%`) and mag counts.

---

## [1.0.1] - 2026-12-03

### Fixed
- **Clothing & Door Sizing (`Lib.java`):** Scaled sprite dimensions and refreshed hotspots (`hx`/`hy`) in `applyFrameChange()`, fixing worn clothes and oversized door blockers (`t339` fr15).
- **Solid Toggling:** Implemented `Sprite.acts.SetCollisions`, `solid.acts.SetEnabled`, and initial `collisionsEnabled`.
- **Inventory Swap & Minimap:** Added `FuncFrame` stacks, deferred `clearDeathRow()`, fixed `PickAll`, container sync in picks/loops, and `deathRow` reads for `generate_minimap`.

---

## [1.0.0] - 2026-12-01

### Added
- Initial **Java + LibGDX** Android port (`core/` + `android/`).
- Native C2 event-sheet VM (`Engine`, `EventModel`, `GameData`, `Lib`, `Values`) loading `data.js`/`refs.txt` without WebView.
- OpenGL ES renderer (`LayoutRenderer`, `LibGdxGfx`, `Tilemap`, `TextLayout`, `AndroidTextRasterizer`) for Sprites, Tilemaps, TiledBg, NinePatch, Text, parallax, and zoom.
- Behaviors: `EightDir`, `Car`, `Bullet`, `Pin`, `Fade`, `Timer`, `DragnDrop`, `ScrollTo`, `BoundToLayout`, `DestroyOutsideLayout`, `Flash`, `Rotate`, `Sin`, `Anchor`, `Solid`.
- Audio (`AndroidAudio`, `LibGdxAudio`), `OfflinePolicy`, floating joystick, GZIP binary saves, and GitHub Actions signed APK CI.
