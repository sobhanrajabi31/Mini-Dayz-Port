# QA Campaign Index

- Game / source revision: Mini DAYZ Port (`stage/v1.2.11-webgl-shaders` @ `e1d859a`)
- Status: stopped-awaiting-user
- Bug-gate mode: `stop-each`
- Permissions: see `qa/session-state/permission-ledger.md` (`(a)=YES`, `(b)=NO`, `(c)=NO`, `(d)=YES`)
- Systems and level reached: Inventory / Ground Items (`V2`), Save / Load (`V2`)
- Traces written: `qa/traces/TRACE-001.md`, `qa/traces/TRACE-002.md`
- Confirmed bugs (one report each): `qa/bugs/BUG-001.md` (V2 verified fix), `qa/bugs/BUG-002.md` (V2 verified fix)
- Suspected / likely (unverified): none
- Open leads (not investigated): `LEAD-003`, `LEAD-004`
- Decisions pending: none
- Fixes verified: `BUG-001` (`Engine.java:2605-2611`), `BUG-002` (`Engine.java:445-448`, `Lib.java:249`)
- Test commands: `java "-Dminidayz.seed=42" -cp "C:\Users\Sobhan Rajabi\.gemini\antigravity\brain\c4497cfa-9ae4-4135-b947-ed560b7fcbbc\scratch\classes" qa.Bug002SaveLoadActionSoftlockTest`
- Next proposed action (not executed): Commit `BUG-002` fix or continue QA on `LEAD-003` (`syncClothingHeat`)
- User instruction required to resume: yes (`stop-each` gate triggered)
