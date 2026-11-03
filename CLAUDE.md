# CLAUDE.md — PennyMonkey

Orientation for picking up this repo. Read this first.

## What PennyMonkey is

A local-first, offline-capable personal expense tracker PWA. Vanilla JavaScript + Vite,
no application framework. IndexedDB for storage, Chart.js for charts, Lucide for icons,
a service worker for offline support. No server — user data stays in the browser.

Existing functionality: income/expense entry, dashboard, stats, budgets, wallet/transactions,
filters, profile/settings, themes, JSON backup/import, demo data. Tests: Vitest + jsdom +
fake-indexeddb.

## Current work: gamification layer

The product spec is `docs/GAMIFICATION-SPEC.md` (pasted 2026-11-03) — read it before
touching anything gamification-related. Core principle: **gamify financial progress, not
app usage.** Reward real financial behavior (reviews, budgets, savings milestones), never
transaction volume, app opens, or raw income/wealth.

Six systems: streaks, achievement badges, Money Missions, XP/levels, Financial Momentum
score, financial insights. Build order per spec §15: financial foundation (analytics,
data persistence) before decorative mechanics (badges, XP, animations).

**Non-negotiable product rules** (full list in spec §12):
- Existing `src/store.js` / `src/db.js` remain the sole source of truth for transactions
  and budgets. Gamification reads through them; never duplicates transaction records.
- A gamification failure must never block a financial operation (add/edit/delete/view).
- Reward evaluation is idempotent — imports, recalculation, and duplicate events must
  never award XP/badges/streak credit twice.
- Missed streaks never erase historical progress or past achievements.
- Never claim money was moved, saved, or verified — this app can only report *recorded*
  data. Use "recorded surplus," never "savings," unless a feature is explicitly tracking
  a user-declared goal balance.
- No social leaderboards, no loot-box/random rewards, no notification spam, no shaming
  language for essential spending.

## Tracking progress

`docs/ORCHESTRATION-STATUS.md` is the status table (one row per task, updated by god on
every merge). `docs/PARALLELIZATION-TREE.md` is the task breakdown and wave sequencing.
`docs/TESTS.md` holds tester acceptance criteria per task, written before any worker is
dispatched. Read these back before re-planning from scratch.

## Orchestration workflow

Pipeline per task: OpenCode coder (codes only) → Claude tester (read-only, JSON PASS/FAIL
verdict against `docs/TESTS.md`) → Claude reviewer (read-only, APPROVE / REQUEST CHANGES /
ESCALATE) → god pre-merge commit audit → squash-merge + worktree/branch cleanup. Never
skip the tester. Max 2-3 concurrent worker+tester pairs.

**Model policy (updated 2026-11-03, human directive — opencode DeepSeek retired, it hit
its usage limits):** god/orchestrator = Opus only. Coders = **Claude Sonnet 5**
(`claude-sonnet-5`) — no `command`/`provider` override needed, Claude is the harness
default. The opencode/DeepSeek recipe below is kept for reference only; do not use it
unless told to switch back.

**Coder spawn-request shape:**
```json
{
  "name": "<id>-coder",
  "cwd": "<worktree path, outside the project folder>",
  "isolate": false,
  "model": "claude-sonnet-5",
  "tokenCap": 400000,
  "objective": "..."
}
```
Scope the objective tightly regardless of model: name exact files to read, say "do not
grep or explore the rest of the repo." god's own Claude testers/reviewers for Wave A-C
blew their token cap on every single bounded read-only check (2 testers + 2 reviewers,
4 for 4) despite tight scoping — unresolved cause, flagged to the human. Watch for the
same pattern on Sonnet 5 coders; if a worker runs away, gate the check inline yourself
rather than respawning repeatedly.

<details>
<summary>Retired: opencode DeepSeek coder recipe (kept for reference)</summary>

Coders were opencode DeepSeek (`opencode/deepseek-v4.1-flash-free`) via the
`opencode-tui` wrapper. Spawn shape required `"command":
"/home/xaixane/HarnessAgents/hive/bin/opencode-tui"` and `"provider": "opencode"` — the
harness silently defaults to the `claude` binary without `command`, and the worker dies
with zero activity. Needed a model-only `opencode.json` written into the worktree root
before dispatch:
`{"$schema":"https://opencode.ai/config.json","model":"opencode/deepseek-v4.1-flash-free"}`.
The TUI repaints without emitting stdout lines, so the harness's idle-reaper could kill a
silently-working worker — required raising
`~/.config/munder-difflin/config.json`'s `workerIdleTimeoutMinutes` to 180 (not the 20
default).

</details>

**Tester/reviewer spawn-request shape:** `{"name", "cwd", "isolate": false, "model":
"claude-sonnet-5"}` — no `command`/`provider` (Claude is the harness default).

## Git standards

- Conventional Commits: `<type>(<scope>): <subject>`, imperative mood, ≤50 char subject,
  lowercase after colon, no trailing period. Types: feat|fix|refactor|test|docs|chore.
- **Never** put an AI tool name (Claude, GPT, opencode, …) or a `Co-Authored-By:` trailer
  in any commit message.
- Git identity per worktree: `xaixane <saiganeshblaze07@gmail.com>`.
- Branch naming: `<type>/<id-lowercase>-<slug>` (e.g. `feat/g1-gamification-store`).
- Worktrees live outside the project folder (`~/PennyMonkey-worktrees/<ID>/`), branched
  from `main`'s current tip, one per task, cleaned up (worktree removed, branch deleted)
  immediately after merge.

## Token/context efficiency

Scope every worker brief to exact files to read — name them inline, say "do not grep or
read the rest of the repo." A worker that explores the whole tree for a small task is the
most common cause of runaway cost. Bound `tokenCap` to what the task actually needs
(~400K for a scoped module-level task, not multi-million).
