# Changelog

Notable changes to **Mini DAYZ — Native Android Java Port (LibGDX)**.
Versioning: `1.x.y` = native Java/LibGDX port & vanilla parity; `2.0.0+` = new features & content.

---

## [1.2.13] - 2026-12-17

### Fixed
- **Zombie Tent `b_warn` Attack & Staggered Movement (`Lib.java`, `Engine.java`):** Stopped `bulletTick()` (`chaseTarget == null` branch) from bouncing `b_warn` zombies off destructible obstacles (`t391` tent / `t560` barricade), keeping them facing and damaging the tent every `0.70s`; staggered tent `noice(..., 1000)` `warn_zed` calls (`0–1.8s` random delay for zombies >`48px` away) so nearby zombies no longer march in synchronized lockstep; deduplicated `Engine.touches` by pointer ID, cleared touches on `pageVisibility(false)`, and fixed the Crossbow reload ID (`15` -> `14`).
- **Zombie Tent-Attack Focus (`Lib.java`):** Stopped `bulletTick()` from triggering a `1.25s` sideways flank when a zombie/wolf hits the exact destructible target it is chasing (`obs == chaseTarget`, e.g. deployed tent `t391`), keeping it facing and attacking the tent on the `0.70s` melee cadence.
- **Save/Load Active `Wait` Timers & Inventory UI (`Engine.java`):** Upgraded save format (`0x4D445A34`) to serialize/restore active `Engine.waits` (event ID, due time, next action, SOL UIDs, local scope) so mid-action saves (bandaging, eating, repairing, reloading) resume and apply their effect on reload instead of losing consumed items, and refreshed `items_update` + `Recheck_inventory_cards` + `updatePins()` on `LoadState` to prevent misaligned inventory slots.
- **Save/Load Mid-Action Softlock (`Engine.java`, `Lib.java`):** Cleared transient `Wait()`-guarded action locks (`t172.vars[21]`, `Reloading_mag`, `inventory_reloader`) in `loadStateBytes()` after `waits.clear()` so saving during timed actions (cleaning, bandaging, eating, reloading) never permanently locks inventory/use actions on reload, and cleared `prevPairs`/`curPairs`/`registeredCollisions`/`zedSteer` in `Lib.resetState()`.

---

## [1.2.12] - 2026-12-17

### Fixed
- **Ground Sub-Menu Item Loss (`Engine.java`):** Replaced ad-hoc return checks in `handleGroundSubMenuTap()` with the exact Construct 2 3-way `Values.cmp` check (`> 0`, `<= 0`, `== "zero"`) so non-numeric refusal strings from `item_activate` (e.g. `"lol"` when cleaning a 100%-condition weapon or attaching an incompatible/duplicate mod) leave ground `pickpile` items intact instead of destroying them.

### Changed
- **Pre-Release Version Badge (`Engine.java`):** Suffixed `PORT_VERSION` with `-test` on pre-release builds (`Port v1.2.12-test` on the Main Menu) and stripped it for official `main` releases (`Port v1.2.12`).

---

## [1.2.11] - 2026-12-13

### Added
- **Construct 2 WebGL / OpenGL ES Shaders (`GameData.java`, `Engine.java`, `Lib.java`, `Gfx.java`, `LayoutRenderer.java`, `LibGdxGfx.java`):**
  - Parsed type effects (`t[12]`), family effect propagation (`FAM_t927` `Tint`, `FAM_t913/916/923/924` `AdjustHSL`/`Color`, `FAM_t940/943` `Outline`), per-instance effect params (`wm[12]`), and layout effects (`lm[8]`: `Grayscale`, `Hit_effect`) with deep-cloning in `Inst.copy()`/`Layout.copy()`.
  - Wired `SetEffectParam`, `SetEffectEnabled`, `SetLayoutEffectParam`, and `SetLayoutEffectEnabled` (scaling percent-based parameters `/ 100.0` for `Grayscale`, `AdjustHSL`, `SetColor`, and `Tint` while keeping raw RGB `0..255` and pixel width on `Outline`).
  - Added GLES 2.0 `effectShader` (`AdjustHSL`, `SetColor`, and 8-tap `Outline` clamped to `u_uvRect` so atlas neighbors never bleed) and `grayShader` full-frame `postFbo` post-processing for low-blood `Grayscale` + `Hit_effect` (skipped when `intensity <= 0.005` for zero FBO overhead when healthy, while keeping `night` `layerFbo` compositing intact).
  - Routed `FAM_t927` `Tint` (`0.5, 0.5, 0.5`) through `SpriteBatch.setColor` (zero shader switch) and `Overlay` on normal-blend glows (`t401`/`t541`) through additive glow without affecting `BLEND_DEST_OUT` night cutouts (`t252`/`t254`/`t657`/`t822`).

### Fixed
- **Reload Messages & Sporter 22 HUD Reload (`Engine.java`, `Lib.java`):** Guarded `Check_ammo_inventory` against full-magazine weapons (logging `Weapon fully loaded.` once and skipping inventory search so `No more ammo.` never fires on full guns or missing secondary arrow types `51`/`52`), added `arrContains()`/`inventoryHasItem()` pre-checks for Bow/Crossbow dual-arrow fallback, and wired Sporter 22 (`v1 == 15`) to `t515` HUD reload.
- **Crossbow 10-Shot Rapid-Fire Burst (`Engine.java`):** Enforced `[0, 1]` clip clamping on `t109`/`t110` (`syncWeaponInvariants()`) and deduplicated ancestor `solTypes` in `Engine.fire()` so a stack of 10 arrows can never leave `v3 == 10` and trigger per-tick `IsTouchingObject(t498)` bursts.
- **Zombie/Wolf Damage to Deployed Tents & Barricades (`Lib.java`, `Engine.java`):** Registered solid-impact `OnCollision` pulses (`0.70s` melee cadence) in `Lib.bulletTick()` when zombies/wolves (`t247`, `t270`, `t393`, `t848`, `t468`) hit `t391` tents or `t560` barricades (`t336` fr25), destroying `t337` warmzones with `t391` and cleaning up broken barricade colliders.

---

## [1.2.10] - 2026-12-11

### Performance
- **Dynamic Runtime Sprite & Text Atlases (`LibGdxGfx.java`, `LayoutRenderer.java`):** Packed sprites `<= 384x384` (including `SpriteFont2`, `NinePatch`, `Particles`, and `#hue` sheets) into shared `1024x1024` `Nearest` `ShelfAtlas` pages (`Texture.draw` / `glTexSubImage2D`, `2px` padding, 1px border extrusion, up to 6 pages, zero retained CPU page `Pixmap`s) and rasterized text into a shared `1024x1024` `Linear` text atlas (up to 2 pages), pausing `SpriteBatch` on first-load uploads to collapse draw-call flushes (`Batches`) and cut GPU overhead; converted non-`RGBA8888` (`RGB888`) `Pixmap`s via `Pixmap.Blending.None` before atlas upload so indexed PNGs without a `tRNS` chunk (`gui_*_bar`, `fade_sprite` `t333`, `SV-98` icon) render cleanly on OpenGL ES instead of turning transparent; cached `in.afr` in `LayoutRenderer.drawInst()` to skip per-sprite animation map lookups.
- **Event-Sheet VM, Spatial Solid Grid & Frame Pacing (`Engine.java`, `Lib.java`, `EventModel.java`, `GameData.java`):** Removed unconditional per-tick `markSolidGridDirty()` in `Lib.updateBehaviors()` (now triggered only when a solid is created/destroyed/moved/toggled); replaced the periodic `0.5s` visible tree/bush overlap sweep in `syncObstacleDepth()` with one-shot `sweptTrees`/`sweptBushes` sets cleared on layout/state load to stop periodic half-second frame-time spikes; indexed group states via `boolean[] groupActive`, pre-filtered `Sheet.runnableTop`, lazily pushed SOL snapshots after leading pure System conditions pass, added `OnTimer` fast-out and sqrt-free AABB broadphase in `Lib.overlaps()`, O(1) `Type` flags, and cached layout layer refs.

### Fixed
- **Main Menu Logo, Unlocks Clearance & Fullscreen Covers (`Engine.java`):** Pinned `t404` `MINI DAYZ` logo inside the top sky header (`~41dp`) while centering active `t623` menu buttons (with paired `t408` labels and `t745`/`t851` unlock badges) inside `[82 .. viewH - 48]` above the copyright footer; pushed Unlock Characters portrait frames (`t734`) below Close `X` (`t656`) and anchored description text (`t677`, `10dp` below frame bottoms) and the `Select`/`Current` button (`t623`) cleanly below it; resized fullscreen `t333` black/fade covers across `Deadscreen`, `fade`, `menu_elements`, and `update_elements` in `syncNightOverlayBounds()`.
- **Perks & Stats Overlay Feel (`Engine.java`):** Added `syncPerksMenuFeel()` for the in-game Perks & Stats panel (`perkmenu_on` / `Perkmenu_tab`), matching Backpack/Map/Pause overlays with a darkened `t333` backdrop (`0.45` alpha behind `t625`/`t654` on `GUI_elements`), `0.18s` cubic ease-out rise/fade (preserving unlearned `t544` perk icon opacity), subtle tab-switch transition, and `pad_page` audio cues.
- **3-Tier NPC/Obstacle Depth & Crafted Fence Collision (`Engine.java`, `Lib.java`):** Sorted utility poles (`t432`), trees, cars/obstacles (`bot - Math.min(18.0, ah * 0.38)`), `t560` barricades/fences (adding `Obstacle_enviroment` and `Buildings_base_top` to `isSortableObstacleLayer()`), and outdoor `FAM_t928` roofs/`t340` doors across three tiers (`Buildings_base_top` L20 < `Survivors`/`Zeds` L22/L29 < `Buildings_bg` L31 < `player` L32 < `Buildings` L41) against player feet (`t184`) and nearby NPCs (`collectNearbyNpcs()`/`hasNpcBehind()`); expanded `t336` frame 25 `worldPoly()` to full `t560` horizontal/vertical bounds.
- **Clothing Heat vs Condition Sync (`Engine.java`):** Added `syncClothingHeat()` to recompute `FAM_t909` heat (`v8 = (v9 / 100) * v6`) and sync player torso/pants/hat heat stats (`t172.vars[27/28/29]`) whenever item condition changes.
- **Dawn/Dusk AI Vision Hot-Path Consistency (`Engine.java`, `Lib.java`):** Applied the `isAiVisionDayMode` (`t231` `< 50%` opacity) stealth override inside `Engine.runCnd()`'s `CompareVar` (`c.hot == 1`) fast path as well as `Lib.cnd()`.

---

## [1.2.9] - 2026-12-11

### Toolchain & Packaging
- **SDK & Build (`build.gradle`, `android/build.gradle`, `gradle.properties`, `build-apk.yml`):** `compileSdk`/`targetSdk` `34 -> 36` (`minSdk 21`), LibGDX `1.12.1 -> 1.14.0`, AGP `8.2.2 -> 8.9.1`, CI Gradle `8.5 -> 8.11.1`, `android.useAndroidX=true` (required by LibGDX 1.14.0 / `androidx.core:1.15.0`).
- **16KB Native Alignment (`android/build.gradle`, `build-apk.yml`):** Set `jniLibs.useLegacyPackaging = false` for Android 15/16 16KB devices, delete stale `.so` files in `copyAndroidNatives`, auto-accept SDK 36 licenses, and verify 64-bit `.so` `LOAD` alignment via `readelf -l` in CI.

### Android 7–16 Runtime
- **Display & Fullscreen (`AndroidLauncher.java`):** `WindowInsetsController` edge-to-edge immersive mode (API 30–36) + `IMMERSIVE_STICKY` fallback (API 21–29), re-applied in `onWindowFocusChanged`; Display Cutout `SHORT_EDGES` (API 28–29) / `ALWAYS` (API 30+) to eliminate black notch/punch-hole bars, isolated with `@TargetApi`.
- **Predictive Back (`AndroidLauncher.java`, `AndroidManifest.xml`, `MiniDayZGame.java`):** Enabled `enableOnBackInvokedCallback="true"` and routed API 33+ `OnBackInvokedCallback` to debounced `handleSystemBack()` (`120ms`) -> `Engine.backButton()`, preventing unexpected app exits and double-triggered back presses.
- **Multi-Window & Manifest (`AndroidManifest.xml`, `MiniDayZGame.java`):** Added `resizeableActivity="true"`, `glEsVersion="0x00020000"`, `density|uiMode|layoutDirection|fontScale|touchscreen` to `configChanges`, and zero-size guards in `resize()`/`render()` to prevent Activity restarts and `0x0` crashes on foldables/split-screen.
- **AudioFocus (`AndroidAudio.java`):** Added `@TargetApi(26)` `AudioFocusRequest` (API 26+) and legacy `requestAudioFocus` (API 21–25) to mute/duck during calls or notifications, set `USAGE_GAME` on `MediaPlayer`, and pause/resume `SoundPool` on backgrounding.
- **Save Writes (`AndroidLauncher.java`):** Per-slot `.tmp` files with `try/finally` close and delete-then-rename / direct-write fallback in `stateStore.put()` to prevent silent overwrite failures on older OEM filesystems.
- **Frame Pacing, GPU Bandwidth, Zero-GC VM & Pixel-Art Stability (`AndroidLauncher.java`, `MiniDayZGame.java`, `LibGdxGfx.java`, `LayoutRenderer.java`, `Engine.java`, `Lib.java`):** Disabled unused 2D depth/stencil buffers (`depth = 0`, `stencil = 0`); switched to VSync-paced 1:1 `tickSignal` handshake + unfair lock to eliminate 66.7Hz/60Hz judder; coalesced consecutive same-camera non-FBO layers in `LayoutRenderer` to cut GPU draw batches; replaced per-block `Snap` objects, empty `SOL`/`Object[]` lists, `sortVisibleLayerObstacles` boxing, `pickCnd` candidate copies, and `LibGdxGfx` `ArrayDeque` layer frames with zero-GC stacks/buffers to eliminate rapid GC RAM sawtoothing; snapped fractional densities (`1.75x`/`1.875x`/`2.625x`) to exact integer pixel scaling (`2x`/`3x`/`4x`) + physical-pixel camera snapping to stop grass shimmer.
- **Show FPS Setting & Performance HUD (`Engine.java`, `Lib.java`, `MiniDayZGame.java`, `LibGdxGfx.java`):** Added persistent `Show FPS: ON/OFF` toggle (`port_show_fps`, `BTN_SHOW_FPS = 9901`) in Main Menu Options and In-Game Pause Options (using unused `t431` `ImagePoint 4`), rendering a compact top overlay (`FPS`, `Draw ms`, `Tick ms`, `Batches`, `Obj`, `RAM`, pixel scale, `FBO`) refreshed every `500ms`.

---

## [1.2.8] - 2026-12-09

### Added
- **Night Lighting FBO & Blend Modes (`GameData.java`, `Lib.java`, `Gfx.java`, `LayoutRenderer.java`, `LibGdxGfx.java`):** Parsed instance `blendMode` (`wm[10]`) and layer `forceOwnTexture` (`ym[9]`); implemented `SetLayerForceOwnTexture` and `SetEffect`; added RGBA8888 off-screen `FrameBuffer` (`beginLayerTexture`/`endLayerTexture`) with premultiplied `glBlendFuncSeparate` accumulation and `GL_ONE, GL_ONE_MINUS_SRC_ALPHA` screen compositing across all 10 Construct 2 blend modes.
- **Light Cutouts (`LayoutRenderer.java`, `LibGdxGfx.java`):** Restored halo-free `Destination-Out` (`bm=8`) light cutouts through `night` (`t231`) for flashlights/headlamps/campfires/flares/player glow (`t252`), muzzle/explosion flashes (`t254`), military light towers (`t657`), and UAZ/Volga headlights (`t822`), with auto-FBO activation whenever cutout lights are on-screen (including loaded night saves).
- **Ultra-Wide Night & NVG Coverage (`Engine.java`):** Added `syncNightOverlayBounds()` to cover full ultra-wide viewports for active `t231` (night) and `t701` (NVG) overlays (removing bright edge strips) and lock `t231` at index 0 of layer `night` so lights always carve it.

### Fixed
- **Night AI Vision & Dawn/Dusk Threshold (`Engine.java`, `Lib.java`):** Added Construct 2 `sol.else_instances` fallback for `System` conditions and empty-union actions in OR-blocks (`runBlock`) so night zombie checks (`t915 IsOverlapping t929 OR distance <= 175`) no longer read `(0, 0)` when unlit; enemies now spot players within `175px` in the dark, full LOS when lit (`t929`), and full daytime vision whenever `t231` opacity `< 50%` (early dusk/dawn, keeping the `00:00`–`06:00` schedule).
- **Map Pad Audio Lag (`Engine.java`, `Lib.java`, `AndroidAudio.java`):** Eliminated ~200–300ms delay on `t622` by collapsing the two `0.1s` open waits to 1-tick yields, playing `pad_open` synchronously on `padReady` (open) and `0ms` on `padClosing` (close), and preloading `pad_open`, `pad_page`, `geardrop1`, `geardrop2` in `SoundPool`.

---

## [1.2.7] - 2026-12-08

### Added
- **Construct 2 Particle System (`GameData.java`, `Lib.java`, `LayoutRenderer.java`, `Engine.java`):** Implemented `cr.plugins_.Particles` (`ParticleSystem` with zero-GC primitive arrays, continuous/one-shot modes, cone/speed/size/grow/gravity/accel/randomizer physics, fade/timeout/stopped destroy modes, bbox culling, and all conditions/actions/expressions). Restores grenade sparks (`t262`), muzzle dust (`t519`), airdrop smoke (`t798`), car tire dirt (`t807`), engine smoke (`t816`), and Molotov flames (`t901`/`t903`).

### Fixed
- **Inverted Car Drift-Recovery (`Lib.java`):** Fixed `angleClockwise(a1, a2)` in `carTick()` to Construct 2's `cos(a1)*sin(a2) - sin(a1)*cos(a2) <= 0`, stopping 90° sideways steering kicks.
- **Car Collisions & Bounce (`Lib.java`):** Added `<= 4px` sub-steps, pre-move rotation checks, 16-direction `estimateSolidNormal()`, and outward normal reflection for forward/reverse hits, fixing reverse-into-wall traps and corner wedging.
- **Car Obstacle Smashing & Crash Events (`Lib.java`):** Added `registerCollision()` checked by `Sprite.cnds.OnCollision` so cars smash park fences (`t310`), dumpsters (`t305`), benches (`t306`), and barricades (`t560`) instead of bouncing off them, and trigger high-speed crash SFX/damage on walls/trees.
- **Dynamic Vehicle Solids (`Lib.java`):** Excluded `t806` (UAZ) and `t812` (Volga) from the static solid grid and evaluated live rotated polygons in `solidHitInst()`/`isPointInSolid()`, removing ghost spawn blockers with zero grid rebuilds.
- **Car Controls, HUD, Smoke & Body Motion (`Engine.java`, `GameData.java`, `Lib.java`):** Added `syncVehicleState()`/`syncVehicleVisuals()` to hide the joystick in-car, pair gas (`t802`) and reverse (`t803`) pedals (`12px` gap) and steering (`t800`/`t801`) inside margins, sync Fuel (`t462`), HP (`t463`), and warning icons (`t25`/`t26`) every tick, anchor upward `t816` smoke to the live rotated `"smoke"` hood point, add sub-30° tilt/lean/rumble/bounce on `t805`/`t813`, push exiting players onto solid-free door ground, and exclude drivable cars from tree sweeps.

---

## [1.2.6] - 2026-12-08

### Changed
- **App Launcher Label (`android/AndroidManifest.xml`):** Set `android:label="Mini DayZ"` for a clean app-drawer name while keeping release APK filenames versioned.

### Removed
- **External Network, Telemetry, OAuth & Social Links (`android/assets/data.js`, `OfflinePolicy.java`):**
  - Stripped all 35 external network/browser actions from `data.js`: Treasure Data POSTs & `X-TD-Write-Key` (`Game_events`, `Menu_Events`, `Everywere`), DeltaDNA POSTs (`Game_events`), Bohemia Account OAuth token/user calls & embedded `client_id`/`client_secret` (`Login_events`), and Bohemia Store/Account redirects (`Login_events`).
  - Removed the 3 social/promo handlers (`v0=157` VK, `158` Facebook, `159` Arma Mobile Ops) from `Menu_Events`.
  - Removed host lists from `OfflinePolicy.java` comments while keeping runtime guards, all 72 local `AJAX.RequestFile` localization loads, and all 4 `Browser.Close` exits.

---

## [1.2.5] - 2026-12-07

### Added
- **Overlay Transitions & Audio (`Engine.java`, `Lib.java`):** Added `geardrop1`/`geardrop2` for backpack (`t490`/`t22`), `-3.1 dB` (30% softer) `pad_open`, `pad_page` for Pause/Settings (`t279`/`t431`), and unified `0 -> 45%` backdrop dim + cubic ease-out rise/fade (using `rawDt` while paused; disabled `t603` `Fade`; synced Map Pad directly to `Draw_pad`/`Pad_load_page`/`Clear_pad`; locked minimap red-X `t624` to `t513` so it never flashes alone after close or pops in late on open).

### Fixed
- **Berry Bush Layering & Harvest (`Engine.java`):** Removed `t287` from `DEPTH_OBSTACLE_TYPES` and locked both fruiting (`fr1`) and empty (`fr0`) bushes to `items_on_ground` below the player so characters walk over bushes instead of underneath and berry harvesting works, while relocating bushes clear of tree canopies.
- **Joystick Car Trunk Loot & Animation (`Engine.java`):** Preserved explicitly narrowed SOLs (`!t.solAll`) on `deathRow` until top-level `clearDeathRow()` so `t232.Destroy()` no longer blocks `IF t920.IsOverlapping(t232)` trunk `SetAnimFrame(1)` and `Spawn_drop`.
- **Ammo `"Mismatch"` Corruption (`Values.java`, `Engine.java`):** Changed `Values.cmp` `<, <=, >, >=` between `String` and `Number` to JS/C2 `ToNumber` (`NaN -> false`) so `"Mismatch" > 0` no longer overwrites ammo stacks; guarded `"Mismatch"` in `handleGroundSubMenuTap`.
- **Unlocks & Achievements Fades (`Engine.java`):** Hid `menu_elements` only once `isMenuOverlayVisible()` is true and added `0.18s` alpha fades on `achieves` for Characters, Weapons, and Achievements.
- **Persistent Version Badge (`Engine.java`):** Moved `t751` onto layer `test` so it stays visible across Main Menu sub-menus and shifted `t354` below it to prevent overlap.
- **Tree/Car Separation, Forest Colliders & 2.5D Depth (`Engine.java`, `Lib.java`):** Expanded `CAR_WRECK_TYPES` to all 35 vehicles/wrecks/crashes, checked full tree canopy+trunk bbox (`treeVisualOverlapsCar`), rebuilt `t201` forest cluster solids (`t339` fr17/21/22/23) to seal walk-through trunk gaps, added contour-matched `treeBlockBaseY()` so clusters don't draw over the player from below, and added ground-base Y sorting (`sortVisibleLayerObstacles`) on `Buildings`/`Buildings_bg`.
- **Zombie Spawning, Flanking & Ghost Cleanup (`Engine.java`, `Lib.java`):** Kept zombie/mound (`t717`) spawns outdoor while allowing alley/doorway pursuit, added 160px dual-tangent flanking (`pickFlankAngle`) so zombies route around obstacle ends instead of running into walls, and reaped orphaned `FAM_t941` skins (e.g. frozen untargetable `t885` left when `t713` dies on spawn).
- **Vertical Fence Top-Corner Blocker (`Lib.java`):** Aligned topmost `t336` fr13 (`t310`: `y - 4`) and `t339` fr7 (`t249`: `y - 17`) colliders flush with top horizontal fences to remove invisible upward corner overhang while keeping stacked interior seams sealed.
- **Nearest-Object Interaction (`Engine.java`, `Lib.java`):** Added `syncNearestInteraction()` to rank all 8 interactable categories by Euclidean distance every tick (stopping farther trees/items from overriding closer cars/trunks/pumps/bushes in `loot_checker2`) + 6px LOS target trim & overlap fallback.
- **Campfire Default Flames (`GameData.java`, `Lib.java`):** Used `LinkedHashMap` + `firstAnimName` so `"Default"` falls back to the first declared animation (`"on"` on `t253`) instead of `HashMap` order (`"off"`), restoring survivor/quest campfire flames.
- **Obstacle-Sliding Zombie Pursuit (`Lib.java`):** Replaced pinball bounce on chasing `attack` bullets with target-aware sliding without flipping `in.angle` out of `MainLook`'s 180° cone, eliminating erratic veer-offs and abrupt mid-chase stops.

---

## [1.2.4] - 2026-12-06

### Added
- **HUD `SpriteFont2` (`GameData.java`, `LayoutRenderer.java`, `LibGdxGfx.java`, `Lib.java`):** Implemented `P_SPRITEFONT = 13` glyph rendering for temperature (`t746` / `gui_heat_text.png`) and radiation (`t877` / `gui_radiation_text.png`) with `AdjustHSL` hue shift (`#hue50`: warm orange `+`, icy blue `-`).
- **Z-Order Placement (`Lib.java`):** Implemented `Sprite.acts.ZMoveToObject` so Achievement cards (`t272`) layer behind medals (`t922`).

### Fixed
- **Achievements Click-Through & Stuck Menu (`Engine.java`):** Reset menu overlay globals on `startLayout("Menu")`, hid/cleaned `menu_elements` under overlays (stopping lock taps from starting a new game), guarded delayed `menu_draw_main` timers & rapid Close `X` (`t656`) taps, and auto-healed stale `menu_achieves_open` (stopping menus from vanishing on re-open).
- **Achievements Text Overlap (`TextLayout.java`, `Engine.java`):** Counted real wrapped lines against `in.w` in `TextHeight` estimation so `t355`/`t362` stop overlapping `t354`.
- **Achievement Titles Showing `"(2)"` (`Engine.java`):** Made `X_COND` treat non-empty strings as truthy (JS/C2 semantics), restoring localized Achievement titles.
- **`LocalStorage.CheckItemExists` (`Lib.java`):** Populated `pendingItem` (`ItemValue`) with the checked key's stored value, stopping stale `Survive_time` from corrupting `Player_skin_type` and `achieves`.

### Changed
- **Default Unlocks (`Engine.java`, `Lib.java`):** Unlocked all 15 characters (`char_4..15`) and 5 firearms (`MAC-10`, `Saiga-12`, `AUG`, `SV-98`, `VSS`) by default (`ensureAllUnlocksAndValidSkin` / `usePersist`) so all characters are playable and guns spawn naturally in world loot.
- **Deferred Special Game Modes (`Engine.java`):** Disabled/dimmed Special Game Modes (`t623 v0==1001`) until core Survival is finalized.

---

## [1.2.3] - 2026-12-06

### Fixed
- **Local Map Flicker (`Engine.java`):** Hid `t513` (`minimap_dragger`) dark box bleeding behind `LOCAL MAP`, synced pad elements (`t607`, `t430`, `t606`, `t428`, `t512`) to `t603` fade opacity, and ran end-of-tick `updatePins()` to snap minimap tiles on frame 0.
- **Unlocks `Current` Button (`Engine.java`):** Kept `t623`/`t408` disabled (`45%` opacity) and non-clickable for the equipped character so it never re-enables after switching characters.
- **Unlocks & Achievements Layout (`Engine.java`, `Lib.java`):** Kept `achieves` layer scale `1.0` (no shrink-flicker), inset Close `X` (`t656`) `12px` inside margins, aligned `t408` to `t623` `ImagePoint 1` to center button text, centered Weapon cards (`t850`/`t677`), and aligned character carousel (`t825`/`t595`) on creation to stop layout jumps.
- **Instant Pause Dismiss (`Engine.java`):** Hid pause panel chrome (`t654`, `t408`, `t633`, `t623`) on frame 0 in `clear_pause_menu` (no `0.1s` empty-panel flash on Resume) while keeping `Wait(0.1)` tap absorption.
- **"Go to menu" Transition (`Engine.java`, `Lib.java`):** Blocked `gui_scale = 1` HUD blow-up during `saveandexit` and ran `lib.updatePins()` right after `OnSaveComplete` so `t655` city horizon doesn't flash at the bottom.
- **Copyright Footer (`Engine.java`):** Moved footer to layer `test`, vertically centered at `br[1] - 36`, persistent across all Main Menu sub-menus.

---

## [1.2.2] - 2026-12-06

### Added
- **Direct Ground-Ammo Loading (`Engine.java`):** Dragging ground ammo (`pickpile`) onto equipped pistol (`load_pistol`) or primary firearm (`Use`/`Load`) loads directly without inventory pickup first, plays reload/eject SFX, and updates/destroys the ground stack.
- **Obstacle Depth Sorting (`Engine.java`):** Extended `syncObstacleDepth()` (`Buildings` vs `Buildings_bg`) to benches (`t306`), dumpsters (`t305`), concrete blocks (`t309`), sandbags (`t860`), barricades (`t560`), Hesco (`t887`/`t888`), fences (`t310`/`t248`/`t249`), tents (`t390`/`t691`), campfires (`t253`), waterpumps (`t435`), berry bushes (`t287`), and vehicles so obstacles render in front when north of the player and behind when south.

### Fixed
- **Vertical Fence Mid-Seam Gaps (`Lib.java`):** Extended `t336` fr13 (`y-24..y+30`, 54px/49px spacing) and `t339` fr7 (`y-26..y+50`, 76px/68px spacing) in `worldPoly()` to stop players walking through visible fence seams.

---

## [1.2.1] - 2026-12-06

### Added
- **CI Cleanup (`.github/workflows/build-apk.yml`):** Auto-deletes completed previous workflow runs/artifacts after each successful build (keeps all Releases and Tags).

### Fixed
- **Wolves Seeing Through Walls (`Lib.java`):** Gated wolf (`t468`) and dog (`t894`) `Turret` target acquisition/retention via `LOS` raycasting against `FAM_t927` and `t339`, stopping wolves from tracking or barking at players indoors.
- **Outdoor NPC Spawning Inside Buildings (`Engine.java`):** Added expanding-ring `findSafeNpcSpawn()` (`>= 28px` outside buildings, clear of solids) on `Map` so NPCs, zombies, and wolves never spawn inside houses or walls.
- **Tree/Vehicle Overlap & Depth Popping (`Engine.java`):** Added two-way prop separation (`relocateTreeToFreeSpot()` moving paired `t336` colliders) to clear overlapping trees/cars, and widened `syncObstacleDepth()` to `520x340px` to stop edge depth popping.

---

## [1.2.0] - 2026-12-05

### Added
- **Full Audio Playback (`Lib.java`):** Wired `P_AUDIO` filenames in `Audio.acts.Play` & `PlayAtObject`, restoring 41 previously silent sounds (`ambient.ogg`, `guitar.ogg`, `bunker_door.ogg`, `car_door_open`, `car_engine_stop_uaz`/`volga`, `radio_noise.ogg`, refuel/repair, chest/door, `tutor_death.ogg`).
- **3D Attenuation & Stereo Panning (`AudioOut.java`, `AndroidAudio.java`, `LibGdxAudio.java`, `Lib.java`, `GameData.java`):** Parsed `data.js` audio props (`listenerZ=600`, `refDistance=600`, `maxDistance=10000`, `rolloffFactor=10`, inverse model) + left/right panning with 18% crossfeed.
- **`MediaPlayer` Rate & Completion (`AndroidAudio.java`):** Added API 23+ `PlaybackParams` rate, `OnCompletionListener` -> `Audio.cnds.OnEnded`, and `SoundPool` streams `24 -> 32`.

### Fixed
- **`Audio.acts.SetMuted` Polarity (`Lib.java`):** Fixed inverted mute/unmute so toggling Sound ON no longer mutes `day_loop`/`night_loop`, and restored positional volume + pan on unmute.
- **`PlayByName` Looping & `SetSilent` (`Lib.java`):** Stopped folder selection from forcing loops when `looping=0`, added `SetSilent(2)` toggle, and supported `""` tag targeting `lastSound`.
- **`AndroidAudio` Safety:** Closed `MediaMetadataRetriever` in `finally` (no FD leaks), handled `SoundPool.play() == 0`, and respected pause during async loads.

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
- Responsiveness tuning: `loot_checker2` polling `0.5s -> 0.1s`, immediate pickup radius `17px -> 32px`, `Zeds_common` re-engage `1.0s -> 0.25s` (kept `1.0s` melee hit cadence).

### Fixed
- **Zombie Lead Aiming (`Lib.java`):** Replaced approximate lead in `turretTick()` with C2's exact quadratic intercept solver so zombies stop over-leading upward and running past the player.
- **Vertical Fence Tunneling (`Lib.java`):** Added `2px` `EightDir` sub-steps and widened `t336` fr13 hitbox `3px -> 8px` (`x-4..x+4`) to block walking through thin vertical fences.
- **Wall-Adjacent Loot Pickup (`Lib.java`):** Trimmed final `8px` of `t184.interactor` LOS ray toward `FAM_t918` in `hasClearRay()`, fixing pickup of items resting against indoor walls.

---

## [1.1.3] - 2026-12-04

### Fixed
- **Fallback Sprite Animations (`GameData.java`, `Lib.java`):** Normalized missing layout animation names (e.g. `"Default"` on `t253`) to first defined animation (matching C2 `onCreate`), restoring 4-frame 15 FPS campfires, blood splashes (`t521`), dust (`t584`), and corpse animations (`t470`/`t473`/`t588`/`t610`/`t893`).

---

## [1.1.2] - 2026-12-04

### Fixed
- **Container `OnCreated` Ordering (`Engine.java`):** Allocated/linked all `partners` and narrowed SOL (with parent families) before firing `OnCreated`, fixing detached skins/HP bars/circling eyes on container NPCs and animals.
- **3-Pass Pin Solver (`Lib.java`):** Expanded `updatePins()` to 3 passes so multi-level chains (`eyes -> skin -> hp_bg -> hp_bar`) stay locked regardless of type order.
- **NPC Skin & HP Bar Sync (`Engine.java`):** Locked `t601`/`t602` & `t524`/`t523`, clamped width `>= 0` (preventing inverted bars on overkill), and reaped orphans in `syncNpcAndTargeter()`.
- **Template Isolation:** Excluded off-screen Map templates (`y < -400`) from `Bullet`/`Turret`/`LOS`/`PlayerAim`.

---

## [1.1.1] - 2026-12-04

### Fixed
- **Ghost Zombies & Stuck Targeter (`Engine.java`):** Destroying `FAM_t941` skins destroys linked `eyes` (`t247`/`t714`/`t270`/`t393`/`t713`), reaps orphans, and immediately re-targets `t500(gui_target)` on kill.
- **Combat Hitboxes (`Lib.java`):** Tightened enemy combat polygons from `30x30` to true silhouettes (`16x22`, `18x22`, `24x28`); applied `16x22` to `t172` for enemy combat only (kept `30x30` for loot/doors).
- **Enemy Melee Reach (`Lib.java`):** Capped enemy `t195` speed (`45px/s`) and travel (`10px`) in `bulletTick()` so bandits only hit at genuine close range.

---

## [1.1.0] - 2026-12-04

### Added
- **Real `LOS` Raycasting (`Lib.java`):** Implemented `AddObstacle`, `ClearObstacles`, `SetRange`, `SetCone`, `SetObstacles` with polygon-edge & tilemap raycasting in `HasLOSToObject` against `FAM_t927`, `t339`, `t202`, `t781` (blocks sight/shots through walls while keeping open doorways clear).
- **`Turret` (`K_TURRET`):** Implemented `AddTarget`, `ClearTargets`, `SetEnabled`, `SetRange`, `SetPredictiveAim`, `SetProjectileSpeed`, `SetRateOfFire`, `SetRotate`, `SetRotateSpeed`, `SetTargetMode`, `HasTarget`, `OnTargetAcquired`, `TargetUID`.
- **`Bullet` Solid Physics:** Implemented sub-stepped `bounceOffSolids`, X/Y reflection, corner slide, 8-dir normal probe, `Bullet.acts.Bounce(obj)`, and `angleOfMotion` sync.
- **Spatial Hash Grid:** `160px`-cell lazy spatial grid accelerating `solidHit()`, `Bullet` bounce, and `LOS`.
- **Save/Load v3 (`0x4D445A33`):** Persists `LOS` obstacles and `Turret` target lists (backward-compatible with `v1`/`v2`).

---

## [1.0.7] - 2026-12-04

### Fixed
- **Broken Roads (`LayoutRenderer.java`, `Engine.java`):** Clipped `P_TILEMAP` draws to `(in.w, in.h)` and normalized Island 1 chunk template (`t475`) to `17x17` (`1020x1020`) so grass no longer overwrites neighboring road chunks.
- **Utility Poles (`Engine.java`, `Lib.java`):** Set `t432` depth threshold to `pb.y > baseY` and widened `t336` fr23 collider to `±7px` (`y-11..y+2`).

---

## [1.0.6] - 2026-12-04

### Fixed
- **Car Trunk Highlight (`Lib.java`):** Fixed `SetMirrored` polarity (`0 = Mirrored`, `1 = Not mirrored`) so `t232` outline aligns on `t204`/`t203` trunks instead of the ground.
- **Stuck Empty Sub-Menus (`Engine.java`, `Lib.java`):** Blocked ghost taps after `Tear`, closed sub-menus on drag start, and cleaned empty `t642` panels (`hideEmptyOrStaleSubMenu`).
- **Fence Corners (`Lib.java`):** Trimmed 20px top-rail air on `t336` fr13 and closed 4px corner pocket on `t339` fr7.

---

## [1.0.5] - 2026-12-04

### Changed
- **Coastal Buffer (`generate_array_locations`):** Kept shoreline `col 0` and `col 15` wilderness so towns/hospitals generate ~1020px inland from the beach.
- **CI Actions:** Upgraded to `checkout@v5`, `setup-java@v5`, `setup-gradle@v5`, `upload-artifact@v6` (Node 24 ready).

### Fixed
- **Touch Blocking (`Engine.java`):** Excluded `t663`, `t333`, text logs, and stat icons from `uiHit()` + stale `stickTouch` recovery, fixing joystick locks during rain/fades.
- **Tap Movement (`Lib.java`):** Returned world/layout coordinates for no-layer `Touch.X`/`Touch.Y`, fixing inverted/offset tap-to-walk direction.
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
- `SUB_MENU_EXTRA = 1.30` (+30%) mobile readability scaling for item sub-menus (`t283`/`t642`) and labels (`t284`/`t643`/`t783`/`t784`).

### Fixed
- **Phantom Roads on Island 1:** Fixed `tilemapTileKinds` so `t475` picks uniform grass (`Polygon/Layer 0`) over `Polygon/bg` with baked-in road tiles.
- **Ghost Player Run Anim:** Fixed `SetAnim`/`StartAnim` `from` semantics, `AngleWithin` epsilon, and added `syncIdlePlayerAnims()` to keep skin, hands, and clothes synced on stop.

---

## [1.0.2] - 2026-12-03

### Fixed
- **Solid Sticking (`Lib.java`):** Added 8-dir `pushOutSolidNearest()` and binary-search sliding in `EightDir`/`Car` so rotating `t184` next to walls/cars never wedges the player.
- **Inventory Drag & Drop:** Fixed inverted pickers (`!IsOverlapping`, `!HasLOSToObject`, `!PickDistance`) across 65 events and restored own-before-family trigger dispatch.
- **Item Durability & Ammo:** Fixed `Function.cnds.CompareParam` bounds so `Spawn_drop` keeps random condition (`25%..100%`) and mag counts.

---

## [1.0.1] - 2026-12-03

### Fixed
- **Clothing & Door Sizing (`Lib.java`):** Scaled sprite dimensions and refreshed hotspots (`hx`/`hy`) in `applyFrameChange()`, fixing misaligned worn clothes and oversized door blockers (`t339` fr15).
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
