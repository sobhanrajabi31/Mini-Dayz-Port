# TRACE-004 — Zombie chasing deployed Tent (`t391`) flanks away on contact instead of attacking

- Persona: Breaker / Newcomer
- Starting state: `Map` layout, deployed Tent `t391` (`HP = 100.0`) at `(tx, ty)`, `t247` zombie eye + `FAM_t941` skin at `(tx - 42, ty)` with `Turret` targeting `t391`.
- Source revision: `c65d494`

| Step | Tick/time | Intent | Event | Code executed | State before → after | Invariant check | Suspicion |
|---|---|---|---|---|---|---|---|
| 1 | t=0..20 | Zombie approaches tent | `bulletTick` | `Lib.java:1483-1511` | `eye` moves right toward `t391` | OK | — |
| 2 | t=21 | Zombie contacts tent solid collider | `solidHit(in)` | `Lib.java:1512-1536` (`tryRegisterObstacleHit` → `pickFlankAngle` → `zedSteer.put(uid, {flank, time + 1.25})`) | `t391` takes 1 hit (`HP 100 → 98`), `eye` turns sideways and walks away for `1.25s` | Degraded AI | Zombie orbits/leaves tent instead of staying to attack |

## Summary
In `Lib.bulletTick()` (`Lib.java:1512-1536`), when a zombie chasing a destructible target (`obs == chaseTarget`, such as a deployed tent `t391`) hits the tent's solid collider, it registers 1 hit and then immediately triggers `pickFlankAngle()` + a `1.25s` `zedSteer` flank lock, causing the zombie to walk sideways away from the tent instead of staying on it to attack every `0.70s`.

## Candidates
| ID | Description | Violated invariant | Anti-hallucination check passed (y/n) |
|---|---|---|---|
| CAND-004 | `bulletTick` flanks away from `obs == chaseTarget` instead of holding position to attack | Gameplay AI / Combat | y |
