# QA Plan

- Game / build: Mini DAYZ Port (`stage/v1.2.11-webgl-shaders` @ `e1d859a`)
- Scope in / out: In = all core gameplay systems (Inventory/Ground Items, Combat/Weapons, Zombies/NPCs, Building/Tents/Campfires, Vehicles, Save/Load). Out = pure visual/shader aesthetics, audio feel.
- Bug-gate mode: `stop-each`

## Risk model
| System | Impact | Likelihood | Uncertainty | Priority | Personas | Traces | Level reached | Status |
|---|---:|---:|---:|---:|---|---|---|---|
| Inventory / Ground Items | 5 | 4 | 2 | 1 | Breaker, Newcomer | `TRACE-001` | V2 | in progress |
| Save / Load | 5 | 3 | 4 | 2 | Long-session | `TRACE-002` | V2 | done |
| Combat / Weapons | 4 | 3 | 3 | 3 | Hurried, Breaker | — | — | not started |
| Zombies / NPCs | 4 | 3 | 3 | 4 | Breaker, Exploiter | — | — | not started |
| Building / Tents / Campfires | 3 | 3 | 3 | 5 | Breaker | — | — | not started |
| Vehicles | 4 | 2 | 3 | 6 | Breaker | — | — | not started |

## Candidates
| ID | Trace | Invariant | Level | Test / scenario | Status |
|---|---|---|---|---|---|
| CAND-001 | `TRACE-001` | `INV-01` (Item Conservation) | V2 | `core/src/test/java/qa/Bug001GroundUseDestroysItemTest.java` | `BUG-001` (V2 verified fix) |
| CAND-002 | `TRACE-002` | `INV-03`, `INV-06` (Save/Load & No Softlock) | V2 | `core/src/test/java/qa/Bug002SaveLoadActionSoftlockTest.java` | `BUG-002` (V2 verified fix) |
| CAND-003 | `TRACE-003` | `INV-01`, `INV-03` (Wait Preservation) | V2 | `core/src/test/java/qa/Bug003SaveLoadMidBandageTest.java` | `BUG-003` (V2 verified fix) |
| CAND-004 | `TRACE-004` | AI / Combat Focus | V1 | `core/src/test/java/qa/Bug004ZombieTentFlankTest.java` | `BUG-004` (verified fix) |

## Exit criteria
- Core systems traced: 1 / 6 (`stop-each` pauses on first confirmed bug)
- High-risk systems executed (V1/V2): Inventory / Ground Items
- Decisions pending: 0
- Blocked / out of scope: Visual/audio feel (V3)
