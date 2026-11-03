# Parallelization Tree — Gamification Layer

Source: PennyMonkey Gamification Theory & Product Implementation Specification (pasted 2026-11-03).
Phase ordering per spec §15: financial foundation before decorative mechanics.

| Task | Prereqs | Wave | Files (disjoint) |
|---|---|---|---|
| G1 gamification data layer | none | A | `src/gamification/store.js` (new), `src/db.js` (additive store names only) |
| G2 financial analytics | none | A | `src/gamification/analytics.js` (new, pure functions over existing `store.js` state) |
| G3 XP + levels ledger | G1 | B | `src/gamification/xp.js` (new) |
| G4 streaks | G1 | B | `src/gamification/streaks.js` (new) |
| G5 achievements/badges | G1, G3, G4 | C | `src/gamification/achievements.js` (new) |
| G6 money missions | G1, G2 | C | `src/gamification/missions.js` (new) |
| G7 financial momentum score | G2 | C | `src/gamification/momentum.js` (new) |
| G8 UI: Home momentum card | G7, G6, G4 | D | `src/components/Shell.js`, new `src/components/MomentumCard.js` |
| G9 UI: Profile achievements/XP/streaks | G3, G4, G5 | D | `src/components/Settings.js` (profile section), new `src/components/Achievements.js` |
| G10 UI: Stats comparisons + missions | G2, G6 | D | `src/components/Analytics.js` |

Wave A: 2 parallel workers (G1, G2) — both pure-additive, no shared files. Matches the §9
concurrency guardrail (2-3 max).

Excluded this wave (sequenced later per spec §18 priority order, not blocked): Monthly
Financial Challenge overarching tier, optional streak-recovery mechanic, social/leaderboard
features.
