# TRACE-002 — Save/Load mid-action `Wait` softlock (`t172.vars[21]` / `Reloading_mag`)

- Persona: Long-session survivor / Hurried
- Starting state: `Map` layout, player `t172` has `50%`-condition M4 (`t45`) equipped, 1-use Weapon Cleaning Kit (`id=36`) on ground at player's feet.
- Source revision: `5b9ad77`

| Step | Tick/time | Player intent | Input event | Code executed | State before → after | Invariant check | Suspicion |
|---|---|---|---|---|---|---|---|
| 1 | t=0 | Drag Weapon Cleaning Kit onto `Firearm` slot and tap `"Use"` | `touchDown`/`touchUp` on `t283` | `Engine.handleGroundSubMenuTap` → `item_activate(36, 1)` | `pc.vars[21]` (`0.0 → 1.0`), `waits.add(Wait(5.0s))` | OK | Action lock active |
| 2 | t=1 | Game auto-saves (`SaveState`) and later reloads (`LoadState`) | `saveStateBytes()` → `loadStateBytes()` | `Engine.java:410` (`waits.clear()`), `Engine.java:431` (`globals.putAll(g)`), `Game_events /258/14` (`OnLoadComplete`) | `waits` is now empty; `pc.vars[21]` remains `1.0` | **VIOLATES `INV-03`, `INV-06`** | `Wait(5.0s)` will never resume |
| 3 | t=361 (+6s) | Player tries to open inventory or use items | — | `Game_events /269/10/9` (`pc.v21 == 0` guard) | `pc.vars[21] == 1.0` forever | **SOFTLOCK (`INV-06`)** | Player permanently locked out of actions |

## Summary
`Engine.loadStateBytes()` (`Engine.java:410`) clears `waits` without resetting transient `System:Wait`-guarded action locks (`t172.vars[21]`, `Reloading_mag`, `inventory_reloader`), and `OnLoadComplete` (`Game_events /258/14`) does not clear them either. Saving while bandaging, eating, repairing, or reloading and then loading permanently softlocks the player's inventory/use actions.

## Candidates
| ID | Description | Violated invariant | Anti-hallucination check passed (y/n) |
|---|---|---|---|
| CAND-002 | `loadStateBytes()` leaves `t172.vars[21]` / `Reloading_mag` / `inventory_reloader` stuck at `1.0` after `waits.clear()` | `INV-03` (Save/Load Round-Trip), `INV-06` (No Softlock) | y |

## Dismissed
None.
