# Game Model — Mini DAYZ Port (`v1.2.11` / `e1d859a`)

- Source revision / dirty state: `stage/v1.2.11-webgl-shaders` @ `e1d859a`, working tree clean.
- Build system / modules / language / engine: Gradle (`:core`, `:android`), Java 8 (`sourceCompatibility = 1.8`), LibGDX 1.14.0 + Construct 2 event-sheet interpreter.
- Existing tests baseline: No Gradle test suite; pure-Java core compiles via `javac --release 8`, scratch smoke tests `PerfSmokeTest` (`exit 0`) and `VerifyStage11Shaders` (`exit 0`).

## Entry point and loop
- `MiniDayZGame.java:181-205` (`gameLoop`): clamps `dt = Math.min((now - last) / 1e9, 0.05)` and calls `engine.tick(dt)` on the dedicated game thread.
- `Engine.java:3387-3445` (`tick(double dtSeconds)`): drives one simulation tick.

## Update order per tick (`Engine.java:3387-3445`)
| Order | System / step | File:line | Notes |
|---|---|---|---|
| 1 | `lib.updateBehaviors(dt)` | `Engine.java:3391` | Behaviors, timers (`timerTick`), particles |
| 2 | `updateCamera()` | `Engine.java:3392` | Camera scroll |
| 3 | `queued` triggers + `resumeWaits()` | `Engine.java:3394-3396` | Deferred triggers and `System:Wait` |
| 4 | Active event sheets (`runBlock` + `clearDeathRow`) | `Engine.java:3398-3405` | Runs C2 event sheets in order |
| 5 | `lib.endTick()` | `Engine.java:3407` | Collision pairs + `timerTick2()` |
| 6 | Port sync hooks | `Engine.java:3408-3422` | `syncIdlePlayerAnims`, `syncPlayerRig`, `syncClothingHeat`, `syncWeaponInvariants`, `syncVehicleState`, `syncNpcAndTargeter`, `syncObstacleDepth`, `hideEmptyOrStaleSubMenu`, `syncMenuUi`, `syncMapPadUi`, `syncNearestInteraction`, `syncInventoryFeel`, `syncPauseMenuFeel`, `syncPerksMenuFeel`, `updateStick` |
| 7 | `lib.updatePins()` | `Engine.java:3423` | Snap pinned children |
| 8 | `syncVehicleVisuals()` + `syncNightOverlayBounds()` | `Engine.java:3424-3425` | Visuals & night shader bounds |
| 9 | `pendingLayout` / `pendingSave` / `pendingLoad` | `Engine.java:3426-3444` | End-of-tick layout switch and save/load |

## Input flow
- `Engine.touchDown(int id, double sx, double sy)` (`Engine.java:234-312`) → floating stick / `lib.dragDown` / `handleGroundSubMenuTap` (`Engine.java:288`) / `Touch.cnds.OnTouchObject`.
- `Engine.touchMove` (`Engine.java:313-317`), `Engine.touchUp` (`Engine.java:318-345`).

## Time & Randomness
- `rawDt` clamped to `[0, 0.05]`; `dt = dtSeconds * timeScale` (`Engine.java:3388-3389`).
- `Lib.rng`: `new Random(Long.parseLong(System.getProperty("minidayz.seed")))` when `-Dminidayz.seed` is set (`Lib.java:13`).

## Persistence
- `Engine.saveStateBytes` / `loadStateBytes` (`Engine.java:381-453`), `Lib.saveExtra` / `loadExtra` / `saveBehLists` / `loadBehLists` (`Lib.java:70-99, 226-249`).

## Hotspot leads
| ID | Smell | File:line | Trace question |
|---|---|---|---|
| LEAD-001 | Duplicate return-value handling for `item_activate` / `Charge_pistol` | `Engine.java:2605-2613` | What happens when player taps `"Use"` on a ground `pickpile` item (e.g. Bandage when not bleeding) and `item_activate` returns `"lol"`? |
| LEAD-002 | `loadStateBytes` / `resetState()` omits `zedSteer`, `registeredCollisions`, and `effects` | `Engine.java:411`, `Lib.java:249` | Does loading a save mid-chase or with active effects leave stale steering/collision state? |
| LEAD-003 | `syncClothingHeat` skips `uid <= 0` slots | `Engine.java:2333-2349` | Can unequipping/ruining clothing leave stale heat bonus in `t172.vars[27..29]`? |
| LEAD-004 | `dt = dtSeconds * timeScale` uses unclamped `dtSeconds` | `Engine.java:3388-3389` | Latent if any caller passes large `dtSeconds` (guarded by `MiniDayZGame.java:198`). |
