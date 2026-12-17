# TRACE-003 — Save/Load mid-`Wait()` loses consumed item's effect (bleeding never stops)

- Persona: Newcomer / Hurried
- Starting state: `Map` layout, player `t172` is bleeding (`pc.vars[22] == 1.0`), 1 Rag (`id=26`) used via `item_activate(26, 1)`.
- Source revision: `5e40d6b`

| Step | Tick/time | Player intent | Input event | Code executed | State before → after | Invariant check | Suspicion |
|---|---|---|---|---|---|---|---|
| 1 | t=0 | Use Rag to stop bleeding | `item_activate(26, 1)` | `Game_events` `item_activate(26)` | `ReturnValue = 0` (rag consumed), `pc.vars[21] = 1.0`, `waits.add(Wait(5.0s))` | OK | Bleeding still `1.0` until `Wait(5.0s)` finishes |
| 2 | t=1 | Save & reload mid-bandage | `saveStateBytes()` → `loadStateBytes()` | `Engine.java:410` (`waits.clear()`), `Engine.java:445` (`pc.vars[21] = 0.0`) | `waits` is empty; `pc.vars[21] = 0.0`, `pc.vars[22] = 1.0` | **VIOLATES `INV-03`** | Rag was consumed, but `Wait(5.0s)` post-actions were lost |
| 3 | t=361 (+6s) | Wait for bandage to finish | — | `resumeWaits()` | `pc.vars[22]` remains `1.0` (still bleeding) | **VIOLATES `INV-01`, `INV-03`** | Consumed item effect lost |

## Summary
`Engine.saveStateBytes()` did not serialize `waits`, and `loadStateBytes()` cleared `waits`. Saving mid-action (bandaging, eating, repairing, reloading) and reloading lost the pending post-`Wait` effect while keeping the item consumed. Additionally, `pendingLoad` did not refresh `items_update` / `Recheck_inventory_cards` on `OnLoadComplete`, leaving inventory slots misaligned until an item was moved.

## Candidates
| ID | Description | Violated invariant | Anti-hallucination check passed (y/n) |
|---|---|---|---|
| CAND-003 | `saveStateBytes`/`loadStateBytes` drops active `waits` and `pendingLoad` skips inventory UI refresh | `INV-01`, `INV-03` | y |

## Dismissed
None.
