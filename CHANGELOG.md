# Changelog

Notable changes to **Mini DAYZ — Native Android Java Port (LibGDX)**.
Versioning: `1.x.y` = native Java/LibGDX port & vanilla parity; `2.0.0+` = new features & content.

---

## [1.2.13] - 2026-12-30

### Highlights
- **Zombies & Tents:** Zombies drawn to a deployed tent now stop beside it and attack it instead of bouncing away or moving in robotic lockstep.
- **Safer Saves:** Saving in the middle of bandaging, eating, repairing, or reloading now resumes the action properly after loading instead of wasting items or locking your controls.
- **Inventory & Controls:** Reloading your inventory layout after a save keeps item slots lined up, and switching apps no longer leaves the attack button stuck.

### Technical Changes
- **Zombie Tent `b_warn` Attack & Staggered Movement (`Lib.java`, `Engine.java`):** Stopped `bulletTick()` (`chaseTarget == null` branch) from bouncing `b_warn` zombies off destructible obstacles (`t391` tent / `t560` barricade), keeping them facing and damaging the tent every `0.70s`; staggered tent `noice(..., 1000)` `warn_zed` calls (`0–1.8s` random delay for zombies >`48px` away) to break synchronized lockstep; deduplicated `Engine.touches` by pointer ID, cleared touches on `pageVisibility(false)`, and fixed Crossbow reload ID (`15` -> `14`).
- **Zombie Tent-Attack Focus (`Lib.java`):** Stopped `bulletTick()` from triggering a `1.25s` sideways flank when a zombie/wolf hits the exact destructible target it is chasing (`obs == chaseTarget`, e.g. deployed tent `t391`), keeping it facing and attacking the tent on the `0.70s` melee cadence.
- **Save/Load Active `Wait` Timers & Inventory UI (`Engine.java`):** Upgraded save format (`0x4D445A34`) to serialize/restore active `Engine.waits` (event ID, due time, next action, SOL UIDs, local scope) so mid-action saves resume and apply their effect on reload instead of losing consumed items; refreshed `items_update` + `Recheck_inventory_cards` + `updatePins()` on `LoadState` to prevent misaligned inventory slots.
- **Save/Load Mid-Action Softlock (`Engine.java`, `Lib.java`):** Cleared transient `Wait()`-guarded action locks (`t172.vars[21]`, `Reloading_mag`, `inventory_reloader`) in `loadStateBytes()` after `waits.clear()` so saving during timed actions never permanently locks inventory/use actions on reload; cleared `prevPairs`/`curPairs`/`registeredCollisions`/`zedSteer` in `Lib.resetState()`.
- **Two-Audience Release Docs (`scripts/render_release_notes.py`, `.github/workflows/build-apk.yml`, `.github/workflows/sync-release-notes.yml`, `README.md`, `README.fa.md`):** Split `CHANGELOG.md` into player-facing `### Highlights` and developer `### Technical Changes`, wired `render_release_notes.py` into CI release/sync workflows, and rebuilt READMEs and official git tags.

---

## [1.2.12] - 2026-12-17

### Highlights
- **Ground Item Safety:** Trying to clean a full-condition weapon or attach an incompatible mod on the ground no longer deletes the item stack.
- **Test Build Badge:** Test pre-releases now show `-test` next to the version number on the main menu so they are easy to tell apart from official releases.

### Technical Changes
- **Ground Sub-Menu Item Loss (`Engine.java`):** Replaced ad-hoc return checks in `handleGroundSubMenuTap()` with the exact Construct 2 3-way `Values.cmp` check (`> 0`, `<= 0`, `== "zero"`) so non-numeric refusal strings from `item_activate` (e.g. `"lol"` on a 100%-condition weapon or incompatible/duplicate mod) leave ground `pickpile` items intact.
- **Pre-Release Version Badge (`Engine.java`):** Suffixed `PORT_VERSION` with `-test` on pre-release builds (`Port v1.2.12-test` on Main Menu) and stripped it for official `main` releases (`Port v1.2.12`).

---

## [1.2.11] - 2026-12-13

### Highlights
- **Visual Effects & Hit Feedback:** Restored classic visual effects including low-blood grayscale, hit flashes, outlines, and warm/glow highlights.
- **Accurate Reload Alerts:** Pressing reload on a full gun now shows only the full-weapon message instead of also claiming you are out of ammo.
- **Crossbow & Tent Fixes:** Fixed a rare crossbow rapid-fire burst glitch and made zombies and wolves properly damage deployed tents and barricades.

### Technical Changes
- **Construct 2 WebGL / OpenGL ES Shaders (`GameData.java`, `Engine.java`, `Lib.java`, `Gfx.java`, `LayoutRenderer.java`, `LibGdxGfx.java`):** Parsed type effects (`t[12]`), family propagation (`FAM_t927` `Tint`, `FAM_t913/916/923/924` `AdjustHSL`/`Color`, `FAM_t940/943` `Outline`), per-instance effect params (`wm[12]`), and layout effects (`lm[8]`: `Grayscale`, `Hit_effect`) with deep-cloning in `Inst.copy()`/`Layout.copy()`. Wired `SetEffectParam`, `SetEffectEnabled`, `SetLayoutEffectParam`, and `SetLayoutEffectEnabled` (`/ 100.0` for percent params, raw RGB `0..255` and pixel width on `Outline`). Added GLES 2.0 `effectShader` (`AdjustHSL`, `SetColor`, 8-tap `Outline` clamped to `u_uvRect`) and `grayShader` full-frame `postFbo` post-processing (skipped when `intensity <= 0.005`). Routed `FAM_t927` `Tint` through `SpriteBatch.setColor` and `Overlay` glows (`t401`/`t541`) through additive glow without touching `BLEND_DEST_OUT` night cutouts (`t252`/`t254`/`t657`/`t822`).
- **Reload Messages & Sporter 22 HUD Reload (`Engine.java`, `Lib.java`):** Guarded `Check_ammo_inventory` against full-magazine weapons (logging `Weapon fully loaded.` once and skipping inventory search), added `arrContains()`/`inventoryHasItem()` pre-checks for Bow/Crossbow dual-arrow fallback, and wired Sporter 22 (`v1 == 15`) to `t515` HUD reload.
- **Crossbow 10-Shot Rapid-Fire Burst (`Engine.java`):** Enforced `[0, 1]` clip clamping on `t109`/`t110` (`syncWeaponInvariants()`) and deduplicated ancestor `solTypes` in `Engine.fire()` so a stack of 10 arrows cannot leave `v3 == 10` and trigger per-tick `IsTouchingObject(t498)` bursts.
- **Zombie/Wolf Damage to Deployed Tents & Barricades (`Lib.java`, `Engine.java`):** Registered solid-impact `OnCollision` pulses (`0.70s` cadence) in `Lib.bulletTick()` when zombies/wolves (`t247`, `t270`, `t393`, `t848`, `t468`) hit `t391` tents or `t560` barricades (`t336` fr25), destroying `t337` warmzones with `t391` and cleaning up broken barricade colliders.

---

## [1.2.10] - 2026-12-11

### Highlights
- **Faster Graphics & Smoother Gameplay:** Grouped game sprites and text into shared textures and cut unnecessary per-frame work, reducing stutters and draw overhead.
- **Cleaner Menus & Overlays:** Fixed the main menu logo, unlock character/weapon cards, fullscreen fade covers, and added smooth transitions to the in-game Perks & Stats panel.
- **Better Depth & Gear Stats:** Improved character-behind-object layering for NPCs, fences, and buildings, and kept clothing warmth accurately synced with item condition.

### Technical Changes
- **Dynamic Runtime Sprite & Text Atlases (`LibGdxGfx.java`, `LayoutRenderer.java`):** Packed sprites `<= 384x384` (including `SpriteFont2`, `NinePatch`, `Particles`, `#hue` sheets) into shared `1024x1024` `Nearest` `ShelfAtlas` pages (`glTexSubImage2D`, `2px` padding, 1px extrusion, up to 6 pages, no retained CPU page `Pixmap`s) and rasterized text into a `1024x1024` `Linear` text atlas (up to 2 pages). Converted non-`RGBA8888` (`RGB888`) `Pixmap`s via `Pixmap.Blending.None` before upload so indexed PNGs without `tRNS` (`gui_*_bar`, `fade_sprite` `t333`, `SV-98` icon) render properly on GLES. Cached `in.afr` in `LayoutRenderer.drawInst()`.
- **Event-Sheet VM, Spatial Solid Grid & Frame Pacing (`Engine.java`, `Lib.java`, `EventModel.java`, `GameData.java`):** Removed unconditional per-tick `markSolidGridDirty()` in `Lib.updateBehaviors()`; replaced periodic `0.5s` tree/bush sweep in `syncObstacleDepth()` with one-shot `sweptTrees`/`sweptBushes` sets cleared on layout/state load; indexed group states via `boolean[] groupActive`, pre-filtered `Sheet.runnableTop`, lazily pushed SOL snapshots after leading pure System checks, added `OnTimer` fast-out and sqrt-free AABB broadphase in `Lib.overlaps()`, O(1) `Type` flags, and cached layer refs.
- **Main Menu, Unlocks & Fullscreen Covers (`Engine.java`):** Pinned `t404` `MINI DAYZ` logo inside top sky header (`~41dp`), centered active `t623` menu buttons (`t408`/`t745`/`t851`) inside `[82 .. viewH - 48]`, positioned Unlock Characters portraits (`t734`) below Close `X` (`t656`) with `t677` description `10dp` below frames and `Select`/`Current` below it, and resized `t333` covers across `Deadscreen`, `fade`, `menu_elements`, and `update_elements` in `syncNightOverlayBounds()`.
- **Perks & Stats Overlay Feel (`Engine.java`):** Added `syncPerksMenuFeel()` (`perkmenu_on`/`Perkmenu_tab`) with `t333` backdrop (`0.45` alpha behind `t625`/`t654`), `0.18s` cubic ease-out rise/fade (keeping unlearned `t544` opacity), tab-switch transition, and `pad_page` SFX.
- **3-Tier NPC/Obstacle Depth & Crafted Fence Collision (`Engine.java`, `Lib.java`):** Sorted utility poles (`t432`), trees, cars/obstacles (`bot - Math.min(18.0, ah * 0.38)`), `t560` barricades/fences (`Obstacle_enviroment`, `Buildings_base_top`), and outdoor `FAM_t928` roofs/`t340` doors across 3 tiers (`Buildings_base_top` L20 < `Survivors`/`Zeds` L22/L29 < `Buildings_bg` L31 < `player` L32 < `Buildings` L41) against player feet (`t184`) and nearby NPCs; expanded `t336` fr25 `worldPoly()` to full `t560` bounds.
- **Clothing Heat vs Condition Sync (`Engine.java`):** Added `syncClothingHeat()` to recompute `FAM_t909` heat (`v8 = (v9 / 100) * v6`) and sync `t172.vars[27/28/29]` on condition change.
- **Dawn/Dusk AI Vision Fast-Path (`Engine.java`, `Lib.java`):** Applied `isAiVisionDayMode` (`t231` `< 50%` opacity) inside `Engine.runCnd()`'s `CompareVar` (`c.hot == 1`) fast path as well as `Lib.cnd()`.

---

## [1.2.9] - 2026-12-11

### Highlights
- **Android 7–16 Support:** Updated the app for the latest Android versions, including full-screen notch/cutout support, modern back gestures, split-screen safety, and 16KB device compatibility.
- **Smoother Frame Pacing & Less Shimmer:** Locked pixel scaling to sharp integer values and reduced memory churn so grass looks steady and gameplay feels more responsive.
- **Better Audio & Saves:** Properly ducks/pauses audio during calls and notifications and writes save files more safely on older phones.
- **Show FPS Option:** Added a toggle in Settings to display live FPS, frame time, and memory usage in the corner.

### Technical Changes
- **SDK & Build (`build.gradle`, `android/build.gradle`, `gradle.properties`, `build-apk.yml`):** `compileSdk`/`targetSdk` `34 -> 36` (`minSdk 21`), LibGDX `1.12.1 -> 1.14.0`, AGP `8.2.2 -> 8.9.1`, CI Gradle `8.5 -> 8.11.1`, `android.useAndroidX=true` (required by LibGDX 1.14.0 / `androidx.core:1.15.0`).
- **16KB Native Alignment (`android/build.gradle`, `build-apk.yml`):** Set `jniLibs.useLegacyPackaging = false`, delete stale `.so` files in `copyAndroidNatives`, auto-accept SDK 36 licenses, and verify 64-bit `.so` `LOAD` alignment via `readelf -l` in CI.
- **Display & Fullscreen (`AndroidLauncher.java`):** `WindowInsetsController` edge-to-edge immersive mode (API 30–36) + `IMMERSIVE_STICKY` fallback (API 21–29), re-applied in `onWindowFocusChanged`; Display Cutout `SHORT_EDGES` (API 28–29) / `ALWAYS` (API 30+) isolated with `@TargetApi`.
- **Predictive Back (`AndroidLauncher.java`, `AndroidManifest.xml`, `MiniDayZGame.java`):** Enabled `enableOnBackInvokedCallback="true"` and routed API 33+ `OnBackInvokedCallback` to debounced `handleSystemBack()` (`120ms`) -> `Engine.backButton()`.
- **Multi-Window & Manifest (`AndroidManifest.xml`, `MiniDayZGame.java`):** Added `resizeableActivity="true"`, `glEsVersion="0x00020000"`, `density|uiMode|layoutDirection|fontScale|touchscreen` to `configChanges`, and zero-size guards in `resize()`/`render()`.
- **AudioFocus (`AndroidAudio.java`):** Added `@TargetApi(26)` `AudioFocusRequest` (API 26+) and legacy `requestAudioFocus` (API 21–25), `USAGE_GAME` on `MediaPlayer`, and `SoundPool` pause/resume on backgrounding.
- **Save Writes (`AndroidLauncher.java`):** Per-slot `.tmp` files with `try/finally` close and delete-then-rename / direct-write fallback in `stateStore.put()`.
- **Frame Pacing, Zero-GC VM & Pixel Stability (`AndroidLauncher.java`, `MiniDayZGame.java`, `LibGdxGfx.java`, `LayoutRenderer.java`, `Engine.java`, `Lib.java`):** Disabled unused depth/stencil buffers (`depth = 0`, `stencil = 0`); switched to VSync-paced 1:1 `tickSignal` handshake; coalesced same-camera non-FBO layers; replaced per-block `Snap`/empty `SOL`/`Object[]`/layer-frame allocations with zero-GC stacks/buffers; snapped fractional densities (`1.75x`/`1.875x`/`2.625x`) to integer scale (`2x`/`3x`/`4x`) with physical-pixel camera snapping.
- **Show FPS Toggle & Overlay (`Engine.java`, `Lib.java`, `MiniDayZGame.java`, `LibGdxGfx.java`):** Added persistent `port_show_fps` toggle (`BTN_SHOW_FPS = 9901`) in Main Menu Options and Pause Options (using `t431` `ImagePoint 4`), rendering a compact `500ms`-refreshed HUD (`FPS`, `Draw ms`, `Tick ms`, `Batches`, `Obj`, `RAM`, pixel scale, `FBO`).

---

## [1.2.8] - 2026-12-09

### Highlights
- **Real Night Lighting:** Flashlights, headlamps, campfires, flares, muzzle flashes, light towers, and car headlights now carve real light pools through the darkness.
- **Full-Screen Night & NVG:** Removed bright edge bars on ultra-wide phones when darkness or night vision is active.
- **Smarter Night Vision & Instant Map Sounds:** Enemies detect players accurately in the dark and at dusk/dawn, and the map/notebook open/close sound now plays with zero delay.

### Technical Changes
- **Night Lighting FBO & Blend Modes (`GameData.java`, `Lib.java`, `Gfx.java`, `LayoutRenderer.java`, `LibGdxGfx.java`):** Parsed instance `blendMode` (`wm[10]`) and layer `forceOwnTexture` (`ym[9]`); implemented `SetLayerForceOwnTexture` and `SetEffect`; added RGBA8888 off-screen `FrameBuffer` (`beginLayerTexture`/`endLayerTexture`) with premultiplied `glBlendFuncSeparate` and `GL_ONE, GL_ONE_MINUS_SRC_ALPHA` compositing across all 10 C2 blend modes.
- **Light Cutouts (`LayoutRenderer.java`, `LibGdxGfx.java`):** Restored `Destination-Out` (`bm=8`) light cutouts through `night` (`t231`) for `t252`, `t254`, `t657`, and `t822`, with auto-FBO activation whenever cutout lights are on-screen.
- **Ultra-Wide Night & NVG Coverage (`Engine.java`):** Added `syncNightOverlayBounds()` to cover ultra-wide viewports for `t231` and `t701` and lock `t231` at index 0 of layer `night`.
- **Night AI Vision & Dawn/Dusk Threshold (`Engine.java`, `Lib.java`):** Added C2 `sol.else_instances` fallback for `System` conditions and empty-union actions in OR-blocks (`runBlock`) so `t915 IsOverlapping t929 OR distance <= 175` no longer reads `(0, 0)` when unlit; enemies spot within `175px` in darkness, full LOS when lit (`t929`), and daytime vision when `t231` opacity `< 50%`.
- **Map Pad Audio Lag (`Engine.java`, `Lib.java`, `AndroidAudio.java`):** Collapsed two `0.1s` open waits on `t622` to 1-tick yields, played `pad_open` synchronously on `padReady` and `0ms` on `padClosing`, and preloaded `pad_open`, `pad_page`, `geardrop1`, `geardrop2` in `SoundPool`.

---

## [1.2.7] - 2026-12-08

### Highlights
- **Particle Effects Restored:** Grenade sparks, muzzle dust, airdrop smoke, car tire dirt, engine smoke, and Molotov flames now render properly.
- **Major Vehicle Overhaul:** Fixed inverted steering drift, wall/reverse bouncing, smashing through small fences/dumpsters/benches, live car HUD indicators, hood smoke, body tilt, and safe exiting.

### Technical Changes
- **Construct 2 Particle System (`GameData.java`, `Lib.java`, `LayoutRenderer.java`, `Engine.java`):** Implemented `cr.plugins_.Particles` (`ParticleSystem` with primitive arrays, continuous/one-shot modes, cone/speed/size/grow/gravity/accel/randomizer physics, destroy modes, bbox culling, and all conditions/actions/expressions), restoring `t262`, `t519`, `t798`, `t807`, `t816`, and `t901`/`t903`.
- **Inverted Car Drift-Recovery (`Lib.java`):** Fixed `angleClockwise(a1, a2)` in `carTick()` to `cos(a1)*sin(a2) - sin(a1)*cos(a2) <= 0`, stopping 90° sideways steering kicks.
- **Car Collisions & Bounce (`Lib.java`):** Added `<= 4px` sub-steps, pre-move rotation checks, 16-direction `estimateSolidNormal()`, and outward normal reflection for forward/reverse hits.
- **Car Obstacle Smashing & Crash Events (`Lib.java`):** Added `registerCollision()` checked by `Sprite.cnds.OnCollision` so cars smash `t310`/`t305`/`t306`/`t560` and trigger high-speed crash SFX/damage on walls/trees.
- **Dynamic Vehicle Solids (`Lib.java`):** Excluded `t806` (UAZ) and `t812` (Volga) from static solid grid and evaluated live rotated polygons in `solidHitInst()`/`isPointInSolid()`.
- **Car Controls, HUD, Smoke & Body Motion (`Engine.java`, `GameData.java`, `Lib.java`):** Added `syncVehicleState()`/`syncVehicleVisuals()` to hide the joystick in-car, pair gas (`t802`)/reverse (`t803`) (`12px` gap) and steering (`t800`/`t801`), sync Fuel (`t462`), HP (`t463`), warning icons (`t25`/`t26`), anchor upward `t816` smoke to `"smoke"` hood point, add tilt/lean/rumble on `t805`/`t813`, push exiting players onto solid-free ground, and exclude cars from tree sweeps.

---

## [1.2.6] - 2026-12-08

### Highlights
- **Cleaner App Name:** Renamed the Android launcher icon label to `Mini DayZ` while keeping versioned APK download filenames.
- **Fully Offline & Private:** Stripped all leftover analytics, login/OAuth, store redirect, and social/promo links from the original game data.

### Technical Changes
- **App Launcher Label (`android/AndroidManifest.xml`):** Set `android:label="Mini DayZ"`.
- **External Network, Telemetry, OAuth & Social Scrub (`android/assets/data.js`, `OfflinePolicy.java`):** Stripped all 35 external network/browser actions (Treasure Data POSTs & `X-TD-Write-Key`, DeltaDNA POSTs, Bohemia Account OAuth token/user calls & embedded `client_id`/`client_secret`, Bohemia Store/Account redirects), removed social/promo handlers (`v0=157` VK, `158` Facebook, `159` Arma Mobile Ops) from `Menu_Events`, and cleared host lists from `OfflinePolicy.java` comments while keeping runtime guards, all 72 local `AJAX.RequestFile` localization loads, and all 4 `Browser.Close` exits.

---

## [1.2.5] - 2026-12-07

### Highlights
- **Smoother Menus & Sounds:** Added dim backdrops, smooth slide/fade transitions, and crisp open/close sounds to the Backpack, Map/Notebook, and Pause overlays.
- **Fixed Berry Bushes & Car Trunks:** Players now walk over berry bushes properly and can harvest them, and opening car trunks shows loot and opens the lid reliably.
- **Smarter Zombies & Better Fences:** Zombies now route around obstacles instead of getting stuck, thin fence/forest gaps are sealed, and ammo stacks no longer corrupt on invalid drags.

### Technical Changes
- **Overlay Transitions & Audio (`Engine.java`, `Lib.java`):** Added `geardrop1`/`geardrop2` for backpack (`t490`/`t22`), `-3.1 dB` `pad_open`, `pad_page` for Pause/Settings (`t279`/`t431`), unified `0 -> 45%` backdrop dim + cubic ease-out rise/fade (using `rawDt` while paused; disabled `t603` `Fade`; synced Map Pad to `Draw_pad`/`Pad_load_page`/`Clear_pad`; locked minimap red-X `t624` to `t513`).
- **Berry Bush Layering & Harvest (`Engine.java`):** Removed `t287` from `DEPTH_OBSTACLE_TYPES` and locked `fr1`/`fr0` bushes to `items_on_ground` below the player while relocating bushes clear of tree canopies.
- **Joystick Car Trunk Loot & Animation (`Engine.java`):** Preserved explicitly narrowed SOLs (`!t.solAll`) on `deathRow` until top-level `clearDeathRow()` so `t232.Destroy()` no longer blocks `IF t920.IsOverlapping(t232)` trunk `SetAnimFrame(1)` and `Spawn_drop`.
- **Ammo `"Mismatch"` Corruption (`Values.java`, `Engine.java`):** Changed `Values.cmp` `<, <=, >, >=` between `String` and `Number` to JS/C2 `ToNumber` (`NaN -> false`) and guarded `"Mismatch"` in `handleGroundSubMenuTap`.
- **Unlocks & Achievements Fades (`Engine.java`):** Hid `menu_elements` only when `isMenuOverlayVisible()` is true and added `0.18s` alpha fades on `achieves`.
- **Persistent Version Badge (`Engine.java`):** Moved `t751` onto layer `test` and shifted `t354` below it.
- **Tree/Car Separation, Forest Colliders & 2.5D Depth (`Engine.java`, `Lib.java`):** Expanded `CAR_WRECK_TYPES` to all 35 vehicles/wrecks/crashes, checked full canopy+trunk bbox (`treeVisualOverlapsCar`), rebuilt `t201` forest cluster solids (`t339` fr17/21/22/23), added `treeBlockBaseY()`, and added `sortVisibleLayerObstacles()` on `Buildings`/`Buildings_bg`.
- **Zombie Spawning, Flanking & Ghost Cleanup (`Engine.java`, `Lib.java`):** Kept zombie/mound (`t717`) spawns outdoor, added 160px dual-tangent flanking (`pickFlankAngle`), and reaped orphaned `FAM_t941` skins (e.g. `t885`).
- **Vertical Fence Top-Corner Blocker (`Lib.java`):** Aligned topmost `t336` fr13 (`t310`: `y - 4`) and `t339` fr7 (`t249`: `y - 17`) flush with top horizontal fences.
- **Nearest-Object Interaction (`Engine.java`, `Lib.java`):** Added `syncNearestInteraction()` to rank all 8 interactables by Euclidean distance every tick + 6px LOS target trim & overlap fallback.
- **Campfire Default Flames (`GameData.java`, `Lib.java`):** Used `LinkedHashMap` + `firstAnimName` so `"Default"` falls back to first declared animation (`"on"` on `t253`).
- **Obstacle-Sliding Zombie Pursuit (`Lib.java`):** Replaced pinball bounce on chasing `attack` bullets with target-aware sliding without flipping `in.angle` out of `MainLook`'s 180° cone.

---

## [1.2.4] - 2026-12-06

### Highlights
- **HUD Temperature & Radiation Numbers:** Restored colored heat and radiation readouts on the top status bar.
- **All Characters & Weapons Unlocked:** Enabled all 15 survivor characters and 5 unlockable firearms by default.
- **Achievements & Menu Fixes:** Fixed overlapping text, click-through bugs, and garbled achievement titles.

### Technical Changes
- **HUD `SpriteFont2` (`GameData.java`, `LayoutRenderer.java`, `LibGdxGfx.java`, `Lib.java`):** Implemented `P_SPRITEFONT = 13` glyph rendering for temperature (`t746`) and radiation (`t877`) with `AdjustHSL` hue shift (`#hue50`).
- **Z-Order Placement (`Lib.java`):** Implemented `Sprite.acts.ZMoveToObject` so Achievement cards (`t272`) layer behind medals (`t922`).
- **Achievements Click-Through & Stuck Menu (`Engine.java`):** Reset menu overlay globals on `startLayout("Menu")`, hid `menu_elements` under overlays, guarded delayed `menu_draw_main` timers and rapid `t656` taps, and auto-healed stale `menu_achieves_open`.
- **Achievements Text Overlap (`TextLayout.java`, `Engine.java`):** Counted real wrapped lines against `in.w` in `TextHeight` so `t355`/`t362` stop overlapping `t354`.
- **Achievement Titles (`Engine.java`):** Made `X_COND` treat non-empty strings as truthy (JS/C2 semantics), restoring localized titles.
- **`LocalStorage.CheckItemExists` (`Lib.java`):** Populated `pendingItem` with the checked key's stored value so stale `Survive_time` stops corrupting `Player_skin_type`.
- **Default Unlocks (`Engine.java`, `Lib.java`):** Unlocked all 15 characters (`char_4..15`) and 5 firearms (`MAC-10`, `Saiga-12`, `AUG`, `SV-98`, `VSS`) by default via `ensureAllUnlocksAndValidSkin` / `usePersist`.
- **Deferred Special Game Modes (`Engine.java`):** Disabled/dimmed Special Game Modes (`t623 v0==1001`) until Survival is finalized.

---

## [1.2.3] - 2026-12-06

### Highlights
- **Cleaner Map & Menu Screens:** Removed dark box flicker on the local map, aligned Unlock cards and button labels, and made the Pause menu close instantly on Resume.
- **Smoother Exit to Menu:** Eliminated brief HUD/horizon flashes when returning from gameplay to the main menu.

### Technical Changes
- **Local Map Flicker (`Engine.java`):** Hid `t513` (`minimap_dragger`) dark box behind `LOCAL MAP`, synced pad elements (`t607`, `t430`, `t606`, `t428`, `t512`) to `t603` fade opacity, and ran end-of-tick `updatePins()`.
- **Unlocks `Current` Button (`Engine.java`):** Kept `t623`/`t408` disabled (`45%` opacity) for the equipped character.
- **Unlocks & Achievements Layout (`Engine.java`, `Lib.java`):** Kept `achieves` layer scale `1.0`, inset Close `X` (`t656`) `12px`, aligned `t408` to `t623` `ImagePoint 1`, centered Weapon cards (`t850`/`t677`), and aligned character carousel (`t825`/`t595`) on creation.
- **Instant Pause Dismiss (`Engine.java`):** Hid pause chrome (`t654`, `t408`, `t633`, `t623`) on frame 0 in `clear_pause_menu` while keeping `Wait(0.1)` tap absorption.
- **"Go to menu" Transition (`Engine.java`, `Lib.java`):** Blocked `gui_scale = 1` HUD blow-up during `saveandexit` and ran `lib.updatePins()` right after `OnSaveComplete`.
- **Copyright Footer (`Engine.java`):** Moved footer to layer `test`, vertically centered at `br[1] - 36`.

---

## [1.2.2] - 2026-12-06

### Highlights
- **Load Ammo Straight from the Ground:** Dragging ammo on the ground directly onto your gun now reloads it immediately without picking it up first.
- **Better Depth & Sealed Fences:** Improved player layering around benches, sandbags, fences, tents, and cars, and closed walk-through gaps in vertical fences.

### Technical Changes
- **Direct Ground-Ammo Loading (`Engine.java`):** Dragging ground ammo (`pickpile`) onto equipped pistol (`load_pistol`) or primary firearm (`Use`/`Load`) loads directly, plays reload/eject SFX, and updates/destroys the ground stack.
- **Obstacle Depth Sorting (`Engine.java`):** Extended `syncObstacleDepth()` (`Buildings` vs `Buildings_bg`) to benches (`t306`), dumpsters (`t305`), concrete blocks (`t309`), sandbags (`t860`), barricades (`t560`), Hesco (`t887`/`t888`), fences (`t310`/`t248`/`t249`), tents (`t390`/`t691`), campfires (`t253`), waterpumps (`t435`), berry bushes (`t287`), and vehicles.
- **Vertical Fence Mid-Seam Gaps (`Lib.java`):** Extended `t336` fr13 (`y-24..y+30`) and `t339` fr7 (`y-26..y+50`) in `worldPoly()`.

---

## [1.2.1] - 2026-12-06

### Highlights
- **Fairer Wolf AI:** Wolves and dogs no longer detect or bark at you through solid walls.
- **Better World Spawns:** Stopped enemies from spawning inside buildings and separated overlapping trees and vehicles.

### Technical Changes
- **CI Cleanup (`.github/workflows/build-apk.yml`):** Auto-deletes completed previous workflow runs/artifacts after each successful build (keeps all Releases and Tags).
- **Wolves Seeing Through Walls (`Lib.java`):** Gated wolf (`t468`) and dog (`t894`) `Turret` target acquisition/retention via `LOS` raycasting against `FAM_t927` and `t339`.
- **Outdoor NPC Spawning (`Engine.java`):** Added expanding-ring `findSafeNpcSpawn()` (`>= 28px` outside buildings, clear of solids) on `Map`.
- **Tree/Vehicle Overlap & Depth Popping (`Engine.java`):** Added two-way prop separation (`relocateTreeToFreeSpot()` moving paired `t336` colliders) and widened `syncObstacleDepth()` to `520x340px`.

---

## [1.2.0] - 2026-12-05

### Highlights
- **Full Game Audio Restored:** Brought back 41 previously silent sound effects including ambience, guitar, doors, cars, radio noise, and crafting/repair audio.
- **Directional 3D Sound:** Sounds now pan left/right and fade naturally with distance from your character.
- **Mute Toggle Fix:** Turning sound back on now properly restores day and night background ambience.

### Technical Changes
- **Full Audio Playback (`Lib.java`):** Wired `P_AUDIO` filenames in `Audio.acts.Play` & `PlayAtObject`, restoring 41 sounds (`ambient.ogg`, `guitar.ogg`, `bunker_door.ogg`, `car_door_open`, `car_engine_stop_uaz`/`volga`, `radio_noise.ogg`, refuel/repair, chest/door, `tutor_death.ogg`).
- **3D Attenuation & Stereo Panning (`AudioOut.java`, `AndroidAudio.java`, `LibGdxAudio.java`, `Lib.java`, `GameData.java`):** Parsed `data.js` audio props (`listenerZ=600`, `refDistance=600`, `maxDistance=10000`, `rolloffFactor=10`, inverse model) + panning with 18% crossfeed.
- **`MediaPlayer` Rate & Completion (`AndroidAudio.java`):** Added API 23+ `PlaybackParams` rate, `OnCompletionListener` -> `Audio.cnds.OnEnded`, and `SoundPool` streams `24 -> 32`.
- **`Audio.acts.SetMuted` Polarity (`Lib.java`):** Fixed inverted mute/unmute and restored positional volume + pan on unmute.
- **`PlayByName` Looping & `SetSilent` (`Lib.java`):** Stopped folder selection from forcing loops when `looping=0`, added `SetSilent(2)` toggle, and supported `""` tag targeting `lastSound`.
- **`AndroidAudio` Safety:** Closed `MediaMetadataRetriever` in `finally`, handled `SoundPool.play() == 0`, and respected pause during async loads.

---

## [1.1.5] - 2026-12-05

### Highlights
- **Versioning & Docs:** Switched to semantic version numbers (`Port v1.1.5`) and added project documentation and full changelog history.

### Technical Changes
- Added `README.md` and `CHANGELOG.md`.
- Semantic version badge `Port v1 -> Port v1.1.5` (`Engine.PORT_VERSION`, `android/build.gradle` `versionCode 24`, `AndroidManifest.xml`, CI APK names).

---

## [1.1.4] - 2026-12-04

### Highlights
- **Snappier Controls & Looting:** Faster item detection, larger pickup radius, and removed dead social buttons from the main menu.
- **Better Combat & Collision:** Fixed zombies overshooting when chasing, blocked walking through thin fences, and made wall-side loot easier to pick up.

### Technical Changes
- Top-left `Port v1` badge replacing `1.4.1` and bottom Main Menu credit footer (`Engine.syncMenuUi`).
- Removed `Facebook`/`VK`/`More games` buttons (`157`/`158`/`159`) from `menu_draw_main`.
- Tuning: `loot_checker2` polling `0.5s -> 0.1s`, pickup radius `17px -> 32px`, `Zeds_common` re-engage `1.0s -> 0.25s` (kept `1.0s` melee cadence).
- **Zombie Lead Aiming (`Lib.java`):** Replaced approximate lead in `turretTick()` with C2's exact quadratic intercept solver.
- **Vertical Fence Tunneling (`Lib.java`):** Added `2px` `EightDir` sub-steps and widened `t336` fr13 hitbox `3px -> 8px` (`x-4..x+4`).
- **Wall-Adjacent Loot Pickup (`Lib.java`):** Trimmed final `8px` of `t184.interactor` LOS ray toward `FAM_t918` in `hasClearRay()`.

---

## [1.1.3] - 2026-12-04

### Highlights
- **Animated Campfires & Effects:** Restored missing animations for campfires, blood splashes, dust puffs, and corpses.

### Technical Changes
- **Fallback Sprite Animations (`GameData.java`, `Lib.java`):** Normalized missing layout animation names (e.g. `"Default"` on `t253`) to first defined animation (matching C2 `onCreate`), restoring 4-frame 15 FPS campfires, `t521` blood, `t584` dust, and corpses (`t470`/`t473`/`t588`/`t610`/`t893`).

---

## [1.1.2] - 2026-12-04

### Highlights
- **Fixed Enemy & Animal Visuals:** Zombies, NPCs, and animals now keep their bodies, shadows, and health bars properly attached.

### Technical Changes
- **Container `OnCreated` Ordering (`Engine.java`):** Allocated/linked all `partners` and narrowed SOL (with parent families) before firing `OnCreated`.
- **3-Pass Pin Solver (`Lib.java`):** Expanded `updatePins()` to 3 passes so multi-level chains (`eyes -> skin -> hp_bg -> hp_bar`) stay locked.
- **NPC Skin & HP Bar Sync (`Engine.java`):** Locked `t601`/`t602` & `t524`/`t523`, clamped width `>= 0`, and reaped orphans in `syncNpcAndTargeter()`.
- **Template Isolation:** Excluded off-screen Map templates (`y < -400`) from `Bullet`/`Turret`/`LOS`/`PlayerAim`.

---

## [1.1.1] - 2026-12-04

### Highlights
- **Accurate Combat Hitboxes:** Removed invisible "ghost" zombies, fixed targeting stuck on defeated enemies, and tightened melee reach for fairer fights.

### Technical Changes
- **Ghost Zombies & Stuck Targeter (`Engine.java`):** Destroying `FAM_t941` skins destroys linked `eyes` (`t247`/`t714`/`t270`/`t393`/`t713`), reaps orphans, and immediately re-targets `t500(gui_target)` on kill.
- **Combat Hitboxes (`Lib.java`):** Tightened enemy combat polygons from `30x30` to true silhouettes (`16x22`, `18x22`, `24x28`); applied `16x22` to `t172` for enemy combat only (kept `30x30` for loot/doors).
- **Enemy Melee Reach (`Lib.java`):** Capped enemy `t195` speed (`45px/s`) and travel (`10px`) in `bulletTick()`.

---

## [1.1.0] - 2026-12-04

### Highlights
- **Real Line-of-Sight & Physics:** Enemies no longer see or shoot through solid walls, bullets bounce naturally off obstacles, and overall physics performance improved.

### Technical Changes
- **Real `LOS` Raycasting (`Lib.java`):** Implemented `AddObstacle`, `ClearObstacles`, `SetRange`, `SetCone`, `SetObstacles` with polygon-edge & tilemap raycasting in `HasLOSToObject` against `FAM_t927`, `t339`, `t202`, `t781`.
- **`Turret` (`K_TURRET`):** Implemented `AddTarget`, `ClearTargets`, `SetEnabled`, `SetRange`, `SetPredictiveAim`, `SetProjectileSpeed`, `SetRateOfFire`, `SetRotate`, `SetRotateSpeed`, `SetTargetMode`, `HasTarget`, `OnTargetAcquired`, `TargetUID`.
- **`Bullet` Solid Physics:** Implemented sub-stepped `bounceOffSolids`, X/Y reflection, corner slide, 8-dir normal probe, `Bullet.acts.Bounce(obj)`, and `angleOfMotion` sync.
- **Spatial Hash Grid:** `160px`-cell lazy spatial grid accelerating `solidHit()`, `Bullet` bounce, and `LOS`.
- **Save/Load v3 (`0x4D445A33`):** Persists `LOS` obstacles and `Turret` target lists (backward-compatible with `v1`/`v2`).

---

## [1.0.7] - 2026-12-04

### Highlights
- **Fixed Roads & Utility Poles:** Stopped grass chunks from cutting across roads on Island 1 and improved utility pole depth and collision.

### Technical Changes
- **Broken Roads (`LayoutRenderer.java`, `Engine.java`):** Clipped `P_TILEMAP` draws to `(in.w, in.h)` and normalized Island 1 chunk template (`t475`) to `17x17` (`1020x1020`).
- **Utility Poles (`Engine.java`, `Lib.java`):** Set `t432` depth threshold to `pb.y > baseY` and widened `t336` fr23 collider to `±7px` (`y-11..y+2`).

---

## [1.0.6] - 2026-12-04

### Highlights
- **Car Trunk & Fence Fixes:** Aligned car trunk highlights, prevented empty item popups from getting stuck on screen, and tightened fence corners.

### Technical Changes
- **Car Trunk Highlight (`Lib.java`):** Fixed `SetMirrored` polarity (`0 = Mirrored`, `1 = Not mirrored`) so `t232` outline aligns on `t204`/`t203` trunks.
- **Stuck Empty Sub-Menus (`Engine.java`, `Lib.java`):** Blocked ghost taps after `Tear`, closed sub-menus on drag start, and cleaned empty `t642` panels (`hideEmptyOrStaleSubMenu`).
- **Fence Corners (`Lib.java`):** Trimmed 20px top-rail air on `t336` fr13 and closed 4px corner pocket on `t339` fr7.

---

## [1.0.5] - 2026-12-04

### Highlights
- **Better Controls & Map Layout:** Fixed joystick lockups during rain or fade transitions, fixed tap-to-walk direction, improved tree collisions, and moved towns inland from the beach.

### Technical Changes
- **Coastal Buffer (`generate_array_locations`):** Kept shoreline `col 0` and `col 15` wilderness so towns/hospitals generate ~1020px inland.
- **CI Actions:** Upgraded to `checkout@v5`, `setup-java@v5`, `setup-gradle@v5`, `upload-artifact@v6` (Node 24 ready).
- **Touch Blocking (`Engine.java`):** Excluded `t663`, `t333`, text logs, and stat icons from `uiHit()` + stale `stickTouch` recovery.
- **Tap Movement (`Lib.java`):** Returned world/layout coordinates for no-layer `Touch.X`/`Touch.Y`.
- **Rain Streaks (`Lib.java`):** Synced `Bullet` angle on `SetAngle`; scaled/softened `t266` (`0.55x`).
- **Tree Depth & Collision (`Engine.java`, `Lib.java`):** Unified North/South depth sorting + `±8px` trunk solids across all 6 tree types (`t175`/`t198`/`t200`/`t569`/`t570`/`t574`).

---

## [1.0.4] - 2026-12-04

### Highlights
- **Character & Pole Fixes:** Fixed enemy spawns accidentally altering player gear/appearance and refined tree and pole collisions.

### Technical Changes
- **Family SOL on Creation (`Engine.java`):** Narrowed parent family SOLs to `[inst]` in `create1`/`prepare`, stopping bot spawns (`FAM_t943`) from overwriting player skin `t736`.
- **Player Rig (`Engine.java`):** Locked skin (`t184.v0`) and hands (`t184.v1`) to `t184` in `syncPlayerRig()`.
- **Pole/Tree Solids:** Refined narrow base colliders (`t336` fr10/23/27) and directional depth sorting.

---

## [1.0.3] - 2026-12-04

### Highlights
- **Easier Mobile Reading:** Enlarged item action menus and labels by 30%, fixed ghost roads on Island 1, and synced character idle animations.

### Technical Changes
- Runtime `Text.acts.SetFontSize`, `SetFontColor`, `SetFontFace` (`Lib.java`).
- `SUB_MENU_EXTRA = 1.30` (+30%) mobile readability scaling for item sub-menus (`t283`/`t642`) and labels (`t284`/`t643`/`t783`/`t784`).
- **Phantom Roads on Island 1:** Fixed `tilemapTileKinds` so `t475` picks uniform grass (`Polygon/Layer 0`) over `Polygon/bg` with baked-in road tiles.
- **Ghost Player Run Anim:** Fixed `SetAnim`/`StartAnim` `from` semantics, `AngleWithin` epsilon, and added `syncIdlePlayerAnims()`.

---

## [1.0.2] - 2026-12-03

### Highlights
- **Smoother Movement & Inventory:** Stopped getting stuck on walls and cars, fixed inventory drag-and-drop, and preserved random item durability and ammo counts.

### Technical Changes
- **Solid Sticking (`Lib.java`):** Added 8-dir `pushOutSolidNearest()` and binary-search sliding in `EightDir`/`Car`.
- **Inventory Drag & Drop:** Fixed inverted pickers (`!IsOverlapping`, `!HasLOSToObject`, `!PickDistance`) across 65 events and restored own-before-family trigger dispatch.
- **Item Durability & Ammo:** Fixed `Function.cnds.CompareParam` bounds so `Spawn_drop` keeps random condition (`25%..100%`) and mag counts.

---

## [1.0.1] - 2026-12-03

### Highlights
- **Worn Clothing & Minimap Fixes:** Fixed oversized door blockers and misaligned clothes, improved inventory swapping, and fixed minimap generation.

### Technical Changes
- **Clothing & Door Sizing (`Lib.java`):** Scaled sprite dimensions and refreshed hotspots (`hx`/`hy`) in `applyFrameChange()`, fixing misaligned worn clothes and oversized `t339` fr15 door blockers.
- **Solid Toggling:** Implemented `Sprite.acts.SetCollisions`, `solid.acts.SetEnabled`, and initial `collisionsEnabled`.
- **Inventory Swap & Minimap:** Added `FuncFrame` stacks, deferred `clearDeathRow()`, fixed `PickAll`, container sync in picks/loops, and `deathRow` reads for `generate_minimap`.

---

## [1.0.0] - 2026-12-01

### Highlights
- **First Native Android Release:** Rebuilt Mini DAYZ (v1.4.1) in Java + LibGDX without WebView, with full offline play, floating joystick controls, audio, saves, and signed Android APK builds.

### Technical Changes
- Initial **Java + LibGDX** Android port (`core/` + `android/`).
- Native C2 event-sheet VM (`Engine`, `EventModel`, `GameData`, `Lib`, `Values`) loading `data.js`/`refs.txt` without WebView.
- OpenGL ES renderer (`LayoutRenderer`, `LibGdxGfx`, `Tilemap`, `TextLayout`, `AndroidTextRasterizer`) for Sprites, Tilemaps, TiledBg, NinePatch, Text, parallax, and zoom.
- Behaviors: `EightDir`, `Car`, `Bullet`, `Pin`, `Fade`, `Timer`, `DragnDrop`, `ScrollTo`, `BoundToLayout`, `DestroyOutsideLayout`, `Flash`, `Rotate`, `Sin`, `Anchor`, `Solid`.
- Audio (`AndroidAudio`, `LibGdxAudio`), `OfflinePolicy`, floating joystick, GZIP binary saves, and GitHub Actions signed APK CI.
