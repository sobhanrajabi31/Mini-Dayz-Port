# Permission Ledger

Record only explicit user permissions, quoted or faithfully summarized.

## Current permission set
| Permission | Granted | Scope / limits |
|---|---|---|
| (a) Write test/harness files in test source dirs | YES | `qa/` and `core/src/test/java/qa/` |
| (b) Add test dependencies to build files | NO | Not needed; core is pure Java |
| (c) Add minimal testability seams to production code | NO | Not authorized |
| (d) Fix confirmed bugs | YES | Only after V1/V2 reproducer fails |

- Bug-gate mode: `stop-each`
- Commit / push / delete / upgrade toolchain: **NOT authorized**

## Log
| Date/session | Exact user words | Granted | Scope/limits | Not granted / needs approval |
|---|---|---|---|---|
| 2026-12-17 | `(a) نوشتن مستندات qa/ و تست‌های Headless برای اثبات باگ (Recommended), (d) رفع خودکار باگ‌های تاییدشده پس از اثبات با تست` / `stop-each (Recommended)` / `کل سیستم‌های گیم‌پلی با اولویت ریسک` | (a), (d), `stop-each` | `qa/` + `core/src/test/java/qa/` + bug fixes after V1+ proof | (b), (c), commit, push, delete, toolchain upgrades |
