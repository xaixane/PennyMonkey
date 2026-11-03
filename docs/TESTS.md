# Tester acceptance criteria — Gamification Wave A

## [G1] Gamification IndexedDB data layer

**Goal:** persistent, idempotent storage for gamification state, additive to the existing
`spendly` IndexedDB, following `src/db.js`'s existing promise-wrapper + debounced-write
pattern. Does not touch `expenses`/`categories` stores or their schema.

**Automated check:** `npx vitest run test/gamification-store.test.js` — expect exit 0.
Must cover:
1. IndexedDB version bump adds the new object stores (`user_goals`, `missions`,
   `achievements`, `user_achievements`, `gamification_events`, `streaks`,
   `gamification_settings`) without touching existing `expenses`/`categories` data
   (upgrade test: seed v1 db with expenses, open at new version, assert expenses intact).
2. `gamification_events` writes are idempotent by a caller-supplied unique event id —
   writing the same id twice does not create two rows (this is the dedupe primitive G3/G4/G5/G6
   build XP/streak/badge idempotency on top of).
3. CRUD round-trip for each new store (put/getAll/remove) matches `db.js`'s existing API
   shape so other gamification modules can import it the same way they import `db.js`.
4. A fresh/empty gamification DB (no prior data) doesn't throw — returns empty arrays.

**Security check:** N/A — no external input, no auth, pure local storage.

**Status:** ☐ not started · ☑ in worker · ☐ in test · ☐ failed · ☐ merged

---

## [G2] Financial analytics engine

**Goal:** pure, deterministic calculation functions over existing `store.js` state — savings
rate, recorded surplus, comparable-period month comparisons, budget adherence. Read-only:
imports from `store.js`/`format.js`, writes nothing, no new IndexedDB store.

**Automated check:** `npx vitest run test/gamification-analytics.test.js` — expect exit 0.
Must cover (spec §13 "financial calculations" list):
1. Savings rate with positive, zero, and negative recorded surplus.
2. Irregular/missing income month (no credit transactions) — returns a defined "not enough
   data" shape, not NaN/Infinity/throw.
3. Partial-month vs full-month comparison — comparing a month in progress against a
   completed prior month must be flagged/adjusted, not silently misleading (spec §13: "Do
   not compare a partial month with a complete month without clearly adjusting").
4. Budget adherence: given a category with `budget` set, correctly reports over/under/no-budget.
5. Essential vs discretionary category split — function accepts an optional
   essential-category-id set; without one, degrades gracefully (no essential/discretionary
   distinction configured yet in this codebase, so must not throw).
6. Distinguishes "recorded surplus" (income − expenses this month) from any claim of
   "verified savings" — the returned shape must not use the word "savings" for a number
   that's really just recorded surplus (spec §8 data-quality requirement).

**Security check:** N/A — no external input, no auth, pure calculation over local state.

**Status:** ☐ not started · ☑ in worker · ☐ in test · ☐ failed · ☐ merged

---

## [G3] XP + levels ledger

**Goal:** idempotent XP ledger and level calculation, built on G1's `gamification_events`
store (merged `f5ad478`). No duplicate XP from the same event (import, recalc, re-render).

**Automated check:** `npx vitest run test/gamification-xp.test.js` — expect exit 0.
Must cover:
1. Awarding XP for a given event id writes exactly one `gamification_events` row via
   `src/gamification/store.js`'s `put` (keyPath 'id' dedupes by construction) — awarding
   the same event id twice does not double the user's total XP.
2. Level is derived from total XP via a configurable threshold table (not hardcoded
   per-level ifs) matching spec §7's ranges (1-3 Money Rookie, 4-6 Habit Builder, 7-10
   Budget Strategist, 11-15 Savings Specialist, 16-20 Financial Architect, 21+ PennyMonkey
   Elite) — test at least one boundary (e.g. XP that crosses from level 3 into level 4).
3. XP values for actions are named constants (not magic numbers scattered at call sites),
   matching the illustrative schedule in spec §7 (configurable, not empirically fixed).
4. No XP-per-transaction and no XP-per-rupee-spent entry points exist (spec §7 hard rule)
   — the module's public API should only expose discrete reviewable actions (e.g.
   `awardXp(eventId, action)`), not a free-form amount tied to a money value.

**Security check:** N/A — local-only, no external input.

**Status:** ☐ not started · ☑ in worker · ☐ in test · ☐ failed · ☐ merged

---

## [G4] Streaks

**Goal:** three streak types (tracking, review, savings-habit) per spec §4, backed by G1's
`streaks` store, using the user's local calendar day (not UTC).

**Automated check:** `npx vitest run test/gamification-streaks.test.js` — expect exit 0.
Must cover:
1. Consecutive local-calendar-day credit extends the current streak; a gap of >1 local day
   ends it (current resets) without deleting `best`/historical fields.
2. A confirmed no-spend day counts toward the tracking streak; simply opening the app does
   not (spec §4 hard rule — "opening the app alone does not count").
3. Recording the same day's credit twice (duplicate transaction, edit, or import) does not
   advance the streak twice for that day — idempotent by local calendar date, not by event
   count.
4. A UTC-boundary case: a transaction timestamped near midnight must land on the correct
   *local* day for streak purposes, not flip across UTC midnight (use a non-UTC offset in
   the test to catch this).

**Security check:** N/A — local-only, no external input.

**Status:** ☐ not started · ☑ in worker · ☐ in test · ☐ failed · ☐ merged
