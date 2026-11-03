import { describe, it, expect, beforeAll, beforeEach } from 'vitest';
import { clear, getAll } from '../src/gamification/store.js';
import { state, init, addExpense, setBudget } from '../src/store.js';
import { currentMonth, shiftMonth } from '../src/utils/format.js';
import { awardXp } from '../src/gamification/xp.js';
import {
  BADGE_DEFINITIONS,
  BADGE_FAMILIES,
  USER_ACHIEVEMENTS_STORE,
  unlockBadge,
  evaluateBadges,
  allBadges,
} from '../src/gamification/achievements.js';

const NOW = currentMonth();
const LAST_MONTH = shiftMonth(NOW, -1);
const XP_EVENTS_STORE = 'gamification_events';
const STREAK_STORE = 'streaks';
const INCOME = 100000;
const UNDER_BUDGET_SPEND = 50000;
const CATEGORY_BUDGET = 80000;

const at = (month, day = 1) => new Date(month.y, month.m, day, 12).getTime();

let food;

const debit = (amount, categoryId, month, day) => addExpense({
  amount, type: 'debit', categoryId, note: 'test', date: at(month, day),
});
const credit = (amount, month, day) => addExpense({
  amount, type: 'credit', categoryId: null, note: 'income', date: at(month, day),
});

beforeAll(async () => {
  await init();
  food = state.categories.find((category) => category.name === 'Food');
});

beforeEach(async () => {
  await clear(USER_ACHIEVEMENTS_STORE);
  await clear(XP_EVENTS_STORE);
  await clear(STREAK_STORE);
  state.expenses = [];
  state.filter.type = 'all';
  state.filter.cats = null;
  for (const category of state.categories) category.budget = null;
});

// [G5] 1 — definitions are a data table, one pure predicate per badge, no if/else chain.
describe('[G5] badge definitions are data', () => {
  const context = {
    xp: 0,
    level: 1,
    expenseCount: 0,
    reviewCount: 0,
    monthlyReviewCount: 0,
    hasBudget: false,
    lastMonthOverCount: 0,
    savingsRate: null,
  };

  it('lists every spec §5 badge with id, name, description, family and a pure check', () => {
    expect(BADGE_DEFINITIONS).toHaveLength(20);
    expect(Object.isFrozen(BADGE_DEFINITIONS)).toBe(true);

    const ids = new Set();
    const families = new Set();
    for (const badge of BADGE_DEFINITIONS) {
      expect(Object.isFrozen(badge)).toBe(true);
      expect(typeof badge.id).toBe('string');
      expect(badge.id.length).toBeGreaterThan(0);
      expect(typeof badge.name).toBe('string');
      expect(typeof badge.description).toBe('string');
      expect(typeof badge.check).toBe('function');
      expect(typeof badge.check(context)).toBe('boolean');
      ids.add(badge.id);
      families.add(badge.family);
    }

    expect(ids.size).toBe(BADGE_DEFINITIONS.length);
    expect(families.size).toBe(5);
    expect([...families].sort()).toEqual(Object.values(BADGE_FAMILIES).sort());
  });
});

// [G5] 2 — one row per badge id, no duplicate and no re-timestamp.
describe('[G5] unlocking is idempotent by badge id', () => {
  it('writes exactly one row and returns the original timestamp on repeat', async () => {
    debit(1200, food.id, NOW);

    const first = await unlockBadge('first-entry', { now: 1000 });
    const second = await unlockBadge('first-entry', { now: 2000 });

    expect(first.created).toBe(true);
    expect(first.unlockedAt).toBe(1000);
    expect(second).toEqual({ created: false, id: 'first-entry', unlockedAt: 1000 });

    const rows = await getAll(USER_ACHIEVEMENTS_STORE);
    expect(rows).toHaveLength(1);
    expect(rows[0]).toMatchObject({ id: 'first-entry', unlockedAt: 1000 });
  });

  it('does not re-timestamp when the same condition is re-evaluated', async () => {
    debit(1200, food.id, NOW);
    await unlockBadge('first-entry', { now: 1000 });

    const newlyUnlocked = await evaluateBadges({ now: 9000 });
    const row = (await allBadges()).find((badge) => badge.id === 'first-entry');
    const rows = await getAll(USER_ACHIEVEMENTS_STORE);

    expect(newlyUnlocked.map((badge) => badge.id)).not.toContain('first-entry');
    expect(row).toMatchObject({ unlocked: true, unlockedAt: 1000 });
    expect(rows).toHaveLength(1);
  });
});

// [G5] 3 — one end-to-end unlock per family, seeded from real store data.
describe('[G5] real data unlocks a badge in every family', () => {
  it('Consistency: First Entry unlocks after a recorded expense', async () => {
    debit(1200, food.id, NOW);

    const newlyUnlocked = await evaluateBadges({ now: 1000 });

    expect(newlyUnlocked.map((badge) => badge.id)).toContain('first-entry');
    expect((await allBadges()).find((badge) => badge.id === 'first-entry')).toMatchObject({
      family: BADGE_FAMILIES.CONSISTENCY,
      unlocked: true,
      unlockedAt: 1000,
    });
  });

  it('Consistency: Habit Builder unlocks after seven review XP events', async () => {
    for (let i = 0; i < 7; i += 1) await awardXp(`daily-review-${i}`, 'dailyReview');

    const newlyUnlocked = await evaluateBadges({ now: 1000 });
    const ids = newlyUnlocked.map((badge) => badge.id);

    expect(ids).toContain('habit-builder');
    expect(ids).not.toContain('iron-discipline');
  });

  it('Savings: First Reserve unlocks when recorded income exceeds spending', async () => {
    credit(INCOME, NOW);
    debit(UNDER_BUDGET_SPEND, food.id, NOW);

    const newlyUnlocked = await evaluateBadges({ now: 1000 });
    const badge = newlyUnlocked.find((entry) => entry.id === 'first-reserve');

    expect(badge).toBeDefined();
    expect(badge.family).toBe(BADGE_FAMILIES.SAVINGS);
    expect(badge.reason).toContain('50%');
  });

  it('Spending discipline: Budget Guardian unlocks after a completed month inside budget', async () => {
    setBudget(food.id, CATEGORY_BUDGET);
    debit(UNDER_BUDGET_SPEND, food.id, LAST_MONTH);

    const newlyUnlocked = await evaluateBadges({ now: 1000 });

    expect(newlyUnlocked.map((entry) => entry.id)).toContain('budget-guardian');
  });

  it('Financial intelligence: Budget Architect unlocks once a category has a budget', async () => {
    setBudget(food.id, CATEGORY_BUDGET);

    const newlyUnlocked = await evaluateBadges({ now: 1000 });
    const ids = newlyUnlocked.map((entry) => entry.id);

    expect(ids).toContain('budget-architect');
    expect(ids).not.toContain('first-insight');
  });

  it('Mastery: Financial Apprentice unlocks at level 2', async () => {
    await awardXp('weekly-review-1', 'weeklyReview');
    await awardXp('weekly-review-2', 'weeklyReview');
    await awardXp('weekly-review-3', 'weeklyReview');
    await awardXp('weekly-review-4', 'weeklyReview');

    const newlyUnlocked = await evaluateBadges({ now: 1000 });
    const badge = newlyUnlocked.find((entry) => entry.id === 'financial-apprentice');

    expect(badge).toBeDefined();
    expect(badge.family).toBe(BADGE_FAMILIES.MASTERY);
    expect(badge.reason).toBe('Reached level 2.');
  });
});

// [G5] 4 — locked badges stay queryable as goals, never omitted.
describe('[G5] locked badges remain visible', () => {
  it('returns every badge with unlocked:boolean and unlockedAt', async () => {
    const badges = await allBadges();

    expect(badges).toHaveLength(BADGE_DEFINITIONS.length);
    expect(badges.every((badge) => typeof badge.unlocked === 'boolean')).toBe(true);
    expect(badges.every((badge) => 'unlockedAt' in badge)).toBe(true);

    const wealthBuilder = badges.find((badge) => badge.id === 'wealth-builder');
    expect(wealthBuilder).toMatchObject({
      unlocked: false,
      unlockedAt: null,
      pending: 'savings goals',
    });
  });

  it('flips a badge from locked to unlocked without hiding the rest', async () => {
    debit(1200, food.id, NOW);
    await evaluateBadges({ now: 1000 });

    const badges = await allBadges();
    const firstEntry = badges.find((badge) => badge.id === 'first-entry');
    const lockedCount = badges.filter((badge) => !badge.unlocked).length;

    expect(firstEntry).toMatchObject({ unlocked: true, unlockedAt: 1000 });
    expect(badges).toHaveLength(BADGE_DEFINITIONS.length);
    expect(lockedCount).toBe(BADGE_DEFINITIONS.length - 1);
  });
});
