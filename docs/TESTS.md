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

---

## [G5] Achievement badges

**Goal:** deterministic, idempotent badge unlocking across the 5 families in spec §5
(Consistency, Savings, Spending discipline, Financial intelligence, Mastery). Reads
G1/G3/G4's stores; writes unlocked badges to G1's `user_achievements` store.

**Automated check:** `npx vitest run test/gamification-achievements.test.js` — expect exit 0.
Must cover:
1. Each badge definition is data (id, name, description, family, unlock condition as a
   pure predicate function, no hardcoded per-badge if/else chain) — a table, not branching.
2. Unlocking a badge writes exactly one `user_achievements` row with an unlock timestamp;
   re-evaluating the same condition after it's already unlocked does not create a second
   row or re-timestamp it (idempotent — check by badge id, not by re-running the evaluator
   repeatedly and hoping it's a no-op).
3. At least one badge per family is actually testable end-to-end against real data (seed
   expenses/XP/streaks, run the evaluator, assert the specific badge unlocks) — not just a
   schema test.
4. A locked badge's state is queryable (so the UI can show it as a discoverable goal, not
   absent) — `allBadges()` or equivalent returns every badge with unlocked:boolean +
   unlockedAt, never silently omitting locked ones.

**Security check:** N/A — local-only.

**Status:** ☐ not started · ☑ in worker · ☐ in test · ☐ failed · ☐ merged

---

## [G6] Money Missions

**Goal:** mission lifecycle (available/active/completed/paused/expired/abandoned) per
spec §6, personalized targets, partial-period-aware progress. Reads G1 (missions store),
G2 (analytics for baselines/comparisons).

**Automated check:** `npx vitest run test/gamification-missions.test.js` — expect exit 0.
Must cover:
1. A mission has title, category, measurable target, start/end date, baseline (where
   comparison is needed), progress calculation, completion condition, status. Status
   transitions (start -> active, complete, pause, resume, expire, abandon) are explicit
   functions, not ad-hoc field writes.
2. Progress calculation for at least one spending-reduction mission uses G2's
   `comparablePeriod` (not a naive raw diff) so a partial-period baseline doesn't silently
   mislead — spec hard rule: "a spending reduction is not automatically a saving."
3. Completing a mission is idempotent: completing twice (re-render, race) does not award a
   duplicate completion reward (ties into G3's XP ledger via a stable event id derived
   from the mission id, not a fresh random one each call).
4. Pausing/abandoning a mission never deletes it or its history — status changes, data
   persists (spec: "let users edit, pause, or abandon a mission without punishment").

**Security check:** N/A — local-only.

**Status:** ☐ not started · ☑ in worker · ☐ in test · ☐ failed · ☐ merged

---

## [G7] Financial Momentum score

**Goal:** the 4-dimension weighted score from spec §8 (Savings momentum 35%, Spending
discipline 30%, Financial consistency 20%, Financial awareness 15%), weights configurable,
components shown individually — never a single opaque number. Reads G2 (analytics), G4
(streaks for the consistency dimension).

**Automated check:** `npx vitest run test/gamification-momentum.test.js` — expect exit 0.
Must cover:
1. `momentumScore(month)` returns the 4 named components individually (not just a total) —
   savingsMomentum, spendingDiscipline, consistency, awareness — plus the weighted total.
2. Weights are a named, exported, overridable constant/table (spec: "must be
   configurable"), not inlined multipliers at the call site.
3. Insufficient data (e.g. no income this month) degrades to an explicit
   "not enough data" status per component rather than a misleading number (spec §8 data
   quality rule — ties to G2's `savingsRate` insufficient-data tag).
4. High income alone does not raise the score — a test with high income but no
   savings/budget/review activity does NOT score high on savingsMomentum (spec §8 hard
   rule: "do not reward high income by itself").

**Security check:** N/A — local-only.

**Status:** ☐ not started · ☑ in worker · ☐ in test · ☐ failed · ☐ merged

---

## [G8] UI: Home momentum card

**Goal:** per spec §11, the Home pane gains a compact momentum/streak/mission/insight
summary — the user's financial position stays the focal point, not a wall of badges/XP.

**Automated check:** `npx vitest run test/gamification-momentum-card.test.js` — expect
exit 0. Must cover:
1. Renders without throwing when there is no gamification data yet (fresh install —
   insufficient-data states from momentum.js/streaks.js/missions.js must degrade to a
   clear, non-crashing empty/placeholder state).
2. Shows the momentum total when `status` is 'ok' or 'partial', and an honest
   "not enough data" message when `status` is 'insufficient-data' — never a fabricated
   number.
3. Shows at most ONE active mission (if any), not a list of every mission ever created.
4. Does not render badge/XP decoration inline on Home (spec: avoid filling the home
   screen with badges, XP, decorative metrics — that belongs on Profile/G9).

**Security check:** N/A — local-only, renders from already-validated store data.

**Status:** ☐ not started · ☑ in worker · ☐ in test · ☐ failed · ☐ merged

---

## [G9] UI: Profile achievements, XP, streaks

**Goal:** per spec §11, the Profile tab gains current level/XP progress, badge
collection (locked badges visible as discoverable goals, not hidden), current/best
streaks, following the existing Settings.js/mountProfile structure and visual style
(themes, neon-lime accent).

**Automated check:** `npx vitest run test/gamification-profile.test.js` — expect exit 0.
Must cover:
1. Renders level + XP progress toward next level (from xp.js's levelInfo), including
   the max-level case (no "next level" to show).
2. Renders every badge from achievements.js's allBadges() — locked ones visibly present
   (not omitted), each showing name/description/family at minimum.
3. Renders all three streak types (current + best) from streaks.js's getAllStreaks(),
   including the zero-streak case (never started) without throwing or showing "NaN".
4. Respects `prefers-reduced-motion` for any animation/celebration element added (spec
   accessibility requirement) — at minimum, confirm no animation is unconditionally
   applied without a reduced-motion guard in the CSS/JS added.

**Security check:** N/A — local-only.

**Status:** ☐ not started · ☑ in worker · ☐ in test · ☐ failed · ☐ merged

---

## [G10] UI: Stats comparisons + mission performance

**Goal:** per spec §11, the Stats pane gains month-over-month comparison (via G2's
comparablePeriod), savings rate / recorded surplus display, and mission performance —
with clear comparison-period labels (never comparing a partial month to a complete one
without saying so).

**Automated check:** `npx vitest run test/gamification-stats.test.js` — expect exit 0.
Must cover:
1. Renders a month-over-month comparison using analytics.js's comparablePeriod, and
   visibly labels when the comparison is "adjusted" (partial month) vs "comparable"
   (both complete) — never silent.
2. Renders savingsRate/recordedSurplus for the current month, using recordedSurplus's
   own language (never claims "savings" where the module says "recorded surplus").
3. Renders mission performance (active + recently completed missions from missions.js)
   without throwing when there are zero missions.
4. Does not duplicate the existing donut/trend/budget tiles' functionality — this is an
   additional tile, not a rewrite of Analytics.js's existing charts.

**Security check:** N/A — local-only.

**Status:** ☐ not started · ☐ in worker · ☐ in test · ☐ failed · ☐ merged
