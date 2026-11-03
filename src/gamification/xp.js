// XP ledger and level derivation (spec §7, System D).
//
// XP is earned only through the discrete, reviewable actions in XP_SCHEDULE. There is
// deliberately no entry point that takes an amount: XP is never awarded per transaction
// or per rupee spent. Each award is one row in `gamification_events`, keyed by the
// caller-supplied event id, so replaying the same event (re-render, import, recalc)
// replaces that row instead of adding a second reward. Totals are computed by summing
// the distinct rows, never by incrementing a counter, which keeps them idempotent too.
import { getAll, put } from './store.js';

const EVENTS_STORE = 'gamification_events';

// Illustrative schedule from spec §7. These are design parameters, not empirical
// weights: tune them here, never inline at a call site.
export const XP_SCHEDULE = Object.freeze({
  dailyReview: 10,
  weeklyReview: 30,
  createBudget: 25,
  savingsMission: 100,
  budgetAdherence: 50,
  monthlyReview: 75,
  savingsMilestone: 100,
});

// XP required to advance one level. Every level costs the same amount, so level N
// starts at (N - 1) * XP_PER_LEVEL. MAX_LEVEL mirrors the spec's open-ended final tier.
export const XP_PER_LEVEL = 100;
export const MAX_LEVEL = 21;

// Identity tiers from spec §7, expressed as data. `maxLevel: null` means unbounded.
// Lookup walks this table; adding or re-banding a tier never needs new branching code.
export const LEVEL_TIERS = Object.freeze([
  Object.freeze({ name: 'Money Rookie', minLevel: 1, maxLevel: 3 }),
  Object.freeze({ name: 'Habit Builder', minLevel: 4, maxLevel: 6 }),
  Object.freeze({ name: 'Budget Strategist', minLevel: 7, maxLevel: 10 }),
  Object.freeze({ name: 'Savings Specialist', minLevel: 11, maxLevel: 15 }),
  Object.freeze({ name: 'Financial Architect', minLevel: 16, maxLevel: 20 }),
  Object.freeze({ name: 'PennyMonkey Elite', minLevel: 21, maxLevel: null }),
]);

function assertEventId(eventId) {
  if (typeof eventId !== 'string' || eventId.trim() === '') {
    throw new TypeError('awardXp needs a non-empty string event id');
  }
}

function assertAction(action) {
  if (typeof action !== 'string' || !Object.prototype.hasOwnProperty.call(XP_SCHEDULE, action)) {
    throw new Error(`unknown XP action: ${String(action)}`);
  }
}

function assertXp(xp) {
  if (typeof xp !== 'number' || !Number.isFinite(xp) || xp < 0) {
    throw new TypeError(`XP total must be a non-negative finite number, got ${String(xp)}`);
  }
}

// Record one reward for a discrete action. Re-awarding the same event id overwrites the
// existing row (store.js keyPath 'id'), so a repeated call cannot double-count.
export async function awardXp(eventId, action) {
  assertEventId(eventId);
  assertAction(action);
  const row = { id: eventId, action, xp: XP_SCHEDULE[action] };
  await put(EVENTS_STORE, row);
  return row;
}

// Sum the distinct ledger rows. Always derived, never cached, so idempotency lives in
// one place: the rows themselves.
export async function totalXp() {
  const rows = await getAll(EVENTS_STORE);
  return rows.reduce((sum, row) => {
    if (typeof row?.xp !== 'number' || !Number.isFinite(row.xp)) {
      throw new TypeError(`XP event ${String(row?.id)} has no numeric xp`);
    }
    return sum + row.xp;
  }, 0);
}

export function levelForXp(xp) {
  assertXp(xp);
  return Math.min(MAX_LEVEL, Math.floor(xp / XP_PER_LEVEL) + 1);
}

export function levelInfo(xp) {
  assertXp(xp);
  const level = levelForXp(xp);
  const tier = LEVEL_TIERS.find(
    ({ minLevel, maxLevel }) => level >= minLevel && (maxLevel === null || level <= maxLevel),
  );
  if (!tier) throw new Error(`no level tier covers level ${level}`);
  const nextLevelXp = level < MAX_LEVEL ? level * XP_PER_LEVEL : null;
  return {
    xp,
    level,
    name: tier.name,
    nextLevelXp,
    xpToNextLevel: nextLevelXp === null ? 0 : nextLevelXp - xp,
  };
}
