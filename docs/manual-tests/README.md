# Manual tests — WarehouseSystem

Manual end-to-end test cases and runs, as Markdown. The rules for *what* gets
a manual case and *how* it is built live in `docs/test-strategy.md` (sections
"Manueel" and "Structuur van manuele cases"); this file is the template and
the how-to.

## Before a run

1. Start the app once, so the tables exist in `warehouse.db`.
2. Open `warehouse.db` in DBeaver and run
   `src/test/resources/manual-test-data.sql` as a script (Alt+X). Safe to
   re-run.
3. Copy the run template below into `runs/YYYY-MM-<name>.md` (or add rows to
   the current run of the iteration).

## Folders

```
01-master-data/        products/, suppliers/, customers/, bins/
02-orders/             purchase-orders/, sales-orders/
03-fulfillment-stock/
04-alerts-reporting/
90-cross-cutting/      input-validation/, cli-navigation/, persistence/
runs/
```

Create a folder only when a case goes into it.

## Case file

Name: `TC-NNN-kan-XX-<short-slug>.md` — numbering runs across all folders.

```markdown
# TC-NNN [KAN-XX] <behaviour in plain English>

| Story | AC | Type | Priority |
|---|---|---|---|
| KAN-XX | AC1 | Acceptance | Critical |

## Precondition (Given)
Covers KAN-XX AC1. <What the seed must provide and why the case is
repeatable without cleanup.>

## Steps (When → expected)
1. `SELECT COALESCE(MAX(productId), 0) + 1 FROM products;` → note `<newId>`
2. Main menu: choose `N` (<menu label>) → prompt `...`
3. Enter `...` → `✔ ...` (message copied literally from the code)
4. App returns to the main menu.

## Check (Then)
```sql
SELECT ... FROM ... WHERE ... ;
```
→ <expected rows / values>

## State table
| Step | <col> | <col> | Total |
|---|---|---|---|
| start | | | |
| 3 | | | |
```

Type: Acceptance · Usability · Regression.
Priority: Critical (happy path core flow) · Medium (error path) · Low
(cosmetic).

## Run file

```markdown
# Run — Iteration N – Acceptance

Build: <commit sha> · Tester: <name> · DB: warehouse.db + seed

| TC | Title | Result | Date | Note | Bug |
|---|---|---|---|---|---|
| TC-001 | [KAN-XX] ... | Passed | 2026-12-07 | | |
```

Result: Passed · Failed · Blocked · Skipped. A Failed result always gets a
bug (KAN key) in the last column.
