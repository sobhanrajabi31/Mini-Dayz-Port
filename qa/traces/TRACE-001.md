# TRACE-001 — Ground "Use" on unusable item (`item_activate` returns `"lol"`)

- Persona: Breaker / Newcomer
- Starting state: `Map` layout, player `t172` has a primary firearm (`t45`, condition `100%`) equipped (`pc.vars[2] = gun.uid`), Weapon Cleaning Kit (`FAM_t912`, `vars[off + 2] == 36`, `vars[off + 1] == 1.0`) on ground at player's feet, inventory open with `pickpile` `t6` slot and `Firearm` `t1` slot visible.
- Source revision: `e1d859a`

| Step | Tick/time | Player intent | Input event | Code executed | State before → after | Invariant check | Suspicion |
|---|---|---|---|---|---|---|---|
| 1 | t=0 | Drag ground Weapon Cleaning Kit onto equipped `Firearm` slot | `touchDown` on `t6` → `touchMove` → `touchUp` on `t1` | `Game_events /269/8/8/1/9` (`Call_sub_menu(t6.uid, -1, "Use", ...)`) | `t283` (`"Use"`) spawned on `GUI_elements` | OK | — |
| 2 | t=2 | Tap `"Use"` sub-menu button | `touchDown(0, sx, sy)` on `t283` | `Engine.java:284-291` (`touchDown` → `handleGroundSubMenuTap`) | `gItem.dead == false`, `gItem.vars[vIdx] == 1.0`, `gun.cond == 100.0` | OK | — |
| 3 | t=2 | Resolve `"Use"` action | — | `Engine.java:2582-2598` (`callFunction("item_activate", 36.0, 1.0)`) | `Game_events` `item_activate(36)` sees `cond == 100` (Else branch) → `SetReturnValue("lol")` | OK | `ret = "lol"` |
| 4 | t=2 | Update ground item from `ret` | — | `Engine.java:2605-2613` (`if ("Mismatch"...) else if ("zero"...) else if (Values.num(ret) > 0) ... else destroy(gItem)`) | `Values.num("lol") == 0.0` (`Values.java:10`) → enters `else` → `destroy(gItem)` (`gItem.dead = true`) | **VIOLATES `INV-01`** | Ground Weapon Cleaning Kit destroyed without repairing anything |

## Summary
When a player drags a ground Weapon Cleaning Kit (`id=36`) onto an equipped 100%-condition primary firearm (`t1`) and taps `"Use"` (`t283`), `item_activate(36)` returns `"lol"`. `Engine.handleGroundSubMenuTap` (`Engine.java:2605-2613`) falls through to `else { destroy(gItem); }` because `Values.num("lol")` is `0.0`. In the original Construct 2 event sheet (`Game_events /265/6/0/*`), `"lol"` fails both `ReturnValue > 0` and `ReturnValue <= 0` (JS `NaN` relational semantics) and `!= "zero"`, leaving the item untouched.

## Candidates
| ID | Description | Violated invariant | Anti-hallucination check passed (y/n) |
|---|---|---|---|
| CAND-001 | `handleGroundSubMenuTap` destroys ground items when `item_activate` returns `"lol"` | `INV-01` (Item Conservation) | y |

## Dismissed
None.
