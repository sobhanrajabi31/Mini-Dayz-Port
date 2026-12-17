# Invariants

| ID | Statement | Oracle level | Where checked |
|---|---|---|---|
| INV-01 | **Item Conservation:** Items/charges are never destroyed when an action refuses/fails (e.g. `"lol"`, `"Mismatch"`). | Level 3/4 (`Game_events /265/6/0/*` + Conservation) | `Bug001GroundUseDestroysItemTest` |
| INV-02 | **Stat/Ammo Bounds:** Health, hunger, thirst, ammo/clip stay within `[0, max]`. | Level 4 | Headless scenarios |
| INV-03 | **Save/Load Round-Trip:** Save → Load preserves gameplay state without stale/corrupt references. | Level 4 | Save/load tests |
| INV-04 | **Referential Integrity:** No live reference to a dead/destroyed entity. | Level 4 | `syncNpcAndTargeter`, headless checks |
| INV-05 | **No-NaN:** Positions and stats remain finite numbers. | Level 4 | Headless checks |
| INV-06 | **No Softlock:** Menus, vehicle exit, and death/respawn transitions always have a valid exit. | Level 4 | Headless checks |
