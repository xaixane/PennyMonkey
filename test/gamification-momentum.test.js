import { describe, it, expect, beforeAll, beforeEach } from 'vitest';
import { state, init, addExpense, setBudget } from '../src/store.js';
import { currentMonth, shiftMonth } from '../src/utils/format.js';
import { clear } from '../src/gamification/store.js';
import { STREAK_TYPES, STREAK_STORE, creditDay } from '../src/gamification/streaks.js';
import {
  momentumScore,
  MOMENTUM_WEIGHTS,
  MOMENTUM_COMPONENTS,
  MOMENTUM_STATUS,
} from '../src/gamification/momentum.js';

// A finished month and the finished month before it, whatever day the suite runs on.
const COMPLETE = shiftMonth(currentMonth(), -1);
const COMPLETE_PRIOR = shiftMonth(currentMonth(), -2);
const FUTURE = shiftMonth(currentMonth(), 1);

const COMPONENT_KEYS = [
  MOMENTUM_COMPONENTS.SAVINGS_MOMENTUM,
  MOMENTUM_COMPONENTS.SPENDING_DISCIPLINE,
  MOMENTUM_COMPONENTS.CONSISTENCY,
  MOMENTUM_COMPONENTS.AWARENESS,
];

const at = (month, day) => new Date(month.y, month.m, day, 12).getTime();

const keyFor = (month, day) => `${month.y}-${String(month.m + 1).padStart(2, '0')}-${String(day).padStart(2, '0')}`;

const daysInMonth = ({ y, m }) => new Date(y, m + 1, 0).getDate();

let food;

const debit = (amount, categoryId, month, day = 5) => addExpense({
  amount, type: 'debit', categoryId, note: 'test', date: at(month, day),
});
const credit = (amount, month, day = 1) => addExpense({
  amount, type: 'credit', categoryId: null, note: 'income', date: at(month, day),
});

function resetTransactionalState() {
  state.expenses = [];
  state.filter.type = 'all';
  state.filter.cats = null;
  for (const category of state.categories) category.budget = null;
}

// Seed the current month with a fixed savings rate; used to prove amounts do not matter.
function seedCurrentMonth(income, expenses) {
  resetTransactionalState();
  credit(income, COMPLETE);
  debit(expenses, food.id, COMPLETE);
}

beforeAll(async () => {
  await init();
  food = state.categories.find((category) => category.name === 'Food');
});

beforeEach(async () => {
  resetTransactionalState();
  await clear(STREAK_STORE);
});

// [G7] 1 — every dimension is returned individually, plus one weighted total.
describe('[G7] four named components and a weighted total', () => {
  it('returns savingsMomentum, spendingDiscipline, consistency and awareness separately', async () => {
    credit(100000, COMPLETE);
    debit(60000, food.id, COMPLETE);
    setBudget(food.id, 70000);
    await creditDay(STREAK_TYPES.REVIEW, keyFor(COMPLETE, 2));
    await creditDay(STREAK_TYPES.REVIEW, keyFor(COMPLETE, 3));
    await creditDay(STREAK_TYPES.TRACKING, keyFor(COMPLETE, 4));

    const result = await momentumScore(COMPLETE);

    expect(Object.keys(result.components).sort()).toEqual([...COMPONENT_KEYS].sort());
    for (const key of COMPONENT_KEYS) {
      const component = result.components[key];
      expect(component.key).toBe(key);
      expect(component.status).toBe(MOMENTUM_STATUS.OK);
      expect(typeof component.score).toBe('number');
      expect(component.score).toBeGreaterThanOrEqual(0);
      expect(component.score).toBeLessThanOrEqual(100);
      // Also mirrored at the top level so callers cannot miss a dimension.
      expect(result[key]).toBe(component);
    }

    expect(result.status).toBe(MOMENTUM_STATUS.OK);
    expect(result.total).toBeGreaterThanOrEqual(0);
    expect(result.total).toBeLessThanOrEqual(100);

    const manualTotal = COMPONENT_KEYS.reduce(
      (sum, key) => sum + result.components[key].score * MOMENTUM_WEIGHTS[key],
      0,
    );
    expect(result.total).toBeCloseTo(manualTotal, 1);
    expect(result.basis).toBe('recorded-data');
  });
});

// [G7] 2 — weights are a named exported table and an override never lives at the call site.
describe('[G7] configurable weights', () => {
  it('exports the spec defaults as a frozen named table', () => {
    expect(MOMENTUM_WEIGHTS).toEqual({
      savingsMomentum: 0.35,
      spendingDiscipline: 0.30,
      consistency: 0.20,
      awareness: 0.15,
    });
    expect(Object.isFrozen(MOMENTUM_WEIGHTS)).toBe(true);
  });

  it('accepts a partial override and uses it in the total', async () => {
    credit(100000, COMPLETE);
    debit(60000, food.id, COMPLETE);
    setBudget(food.id, 70000);

    const result = await momentumScore(COMPLETE, {
      savingsMomentum: 1,
      spendingDiscipline: 0,
      consistency: 0,
      awareness: 0,
    });

    expect(result.weights).toEqual({
      savingsMomentum: 1,
      spendingDiscipline: 0,
      consistency: 0,
      awareness: 0,
    });
    expect(result.total).toBe(result.savingsMomentum.score);
  });

  it('merges a partial override over the defaults', async () => {
    credit(100000, COMPLETE);
    debit(60000, food.id, COMPLETE);
    setBudget(food.id, 70000);

    const result = await momentumScore(COMPLETE, { savingsMomentum: 0 });

    expect(result.weights.savingsMomentum).toBe(0);
    expect(result.weights.spendingDiscipline).toBe(MOMENTUM_WEIGHTS.spendingDiscipline);
    expect(result.weights.consistency).toBe(MOMENTUM_WEIGHTS.consistency);
    expect(result.weights.awareness).toBe(MOMENTUM_WEIGHTS.awareness);
  });

  it('rejects unknown, negative or non-numeric weights instead of silently ignoring them', async () => {
    await expect(momentumScore(COMPLETE, { notAComponent: 1 })).rejects.toThrow(TypeError);
    await expect(momentumScore(COMPLETE, { savingsMomentum: -1 })).rejects.toThrow(TypeError);
    await expect(momentumScore(COMPLETE, { savingsMomentum: 'high' })).rejects.toThrow(TypeError);
    await expect(momentumScore(COMPLETE, { savingsMomentum: 0, spendingDiscipline: 0, consistency: 0, awareness: 0 }))
      .rejects.toThrow(TypeError);
  });
});

// [G7] 3 — missing data degrades to an explicit status per component, never a guess.
describe('[G7] insufficient data is explicit', () => {
  it('marks savings momentum and spending discipline insufficient when income and budgets are missing', async () => {
    debit(25000, food.id, COMPLETE);

    const result = await momentumScore(COMPLETE);

    expect(result.savingsMomentum.status).toBe(MOMENTUM_STATUS.INSUFFICIENT_DATA);
    expect(result.savingsMomentum.reason).toBe('no-income');
    expect(result.savingsMomentum.score).toBeNull();

    expect(result.spendingDiscipline.status).toBe(MOMENTUM_STATUS.INSUFFICIENT_DATA);
    expect(result.spendingDiscipline.reason).toBe('no-budget');
    expect(result.spendingDiscipline.score).toBeNull();

    // Only the two small dimensions could be computed, so no misleading total.
    expect(result.coverage).toBeLessThan(0.5);
    expect(result.total).toBeNull();
    expect(result.status).toBe(MOMENTUM_STATUS.INSUFFICIENT_DATA);
  });

  it('marks savings momentum insufficient when income exists but no spending was recorded', async () => {
    credit(500000, COMPLETE);

    const result = await momentumScore(COMPLETE);

    expect(result.savingsMomentum.status).toBe(MOMENTUM_STATUS.INSUFFICIENT_DATA);
    expect(result.savingsMomentum.reason).toBe('no-recorded-spending');
    expect(result.savingsMomentum.score).toBeNull();
  });

  it('marks consistency insufficient for a month that has not started', async () => {
    const result = await momentumScore(FUTURE);

    expect(result.consistency.status).toBe(MOMENTUM_STATUS.INSUFFICIENT_DATA);
    expect(result.consistency.reason).toBe('month-not-started');
    expect(result.consistency.score).toBeNull();
  });

  it('reports a partial status when one component is missing but coverage is sufficient', async () => {
    debit(25000, food.id, COMPLETE);
    setBudget(food.id, 50000);

    const result = await momentumScore(COMPLETE);

    expect(result.savingsMomentum.status).toBe(MOMENTUM_STATUS.INSUFFICIENT_DATA);
    expect(result.spendingDiscipline.status).toBe(MOMENTUM_STATUS.OK);
    expect(result.coverage).toBeCloseTo(0.65);
    expect(result.total).not.toBeNull();
    expect(result.status).toBe(MOMENTUM_STATUS.PARTIAL);
  });

  it('publishes a weighted total when every component is computable', async () => {
    credit(100000, COMPLETE);
    debit(60000, food.id, COMPLETE);
    setBudget(food.id, 70000);
    // savings (0.35) + spending (0.30) computed; consistency/awareness also computed.
    const result = await momentumScore(COMPLETE);
    expect(result.status).toBe(MOMENTUM_STATUS.OK);

    const onlySavings = await momentumScore(COMPLETE, {
      savingsMomentum: 1,
      spendingDiscipline: 0,
      consistency: 0,
      awareness: 0,
    });
    expect(onlySavings.status).toBe(MOMENTUM_STATUS.OK);
    expect(onlySavings.total).not.toBeNull();
  });
});

// [G7] 4 — the spec hard rule: high income alone must not score high.
describe('[G7] high income alone does not earn savings momentum', () => {
  it('does not score a high-income month with no recorded spending', async () => {
    credit(50000000, COMPLETE);

    const result = await momentumScore(COMPLETE);

    expect(result.savingsMomentum.status).toBe(MOMENTUM_STATUS.INSUFFICIENT_DATA);
    expect(result.savingsMomentum.score).toBeNull();
    expect(result.total).toBeNull();
    expect(result.status).toBe(MOMENTUM_STATUS.INSUFFICIENT_DATA);
  });

  it('scores the savings rate, not the income amount, when spending is recorded', async () => {
    seedCurrentMonth(100000, 60000);
    const modest = (await momentumScore(COMPLETE)).savingsMomentum.score;

    seedCurrentMonth(10000000, 6000000);
    const wealthy = (await momentumScore(COMPLETE)).savingsMomentum.score;

    expect(modest).not.toBeNull();
    expect(wealthy).toBe(modest);
  });

  it('rewards a higher savings rate over the user own prior month', async () => {
    credit(100000, COMPLETE_PRIOR);
    debit(80000, food.id, COMPLETE_PRIOR);
    credit(100000, COMPLETE);
    debit(60000, food.id, COMPLETE);

    const improving = (await momentumScore(COMPLETE)).savingsMomentum;

    seedCurrentMonth(100000, 90000);
    credit(100000, COMPLETE_PRIOR);
    debit(80000, food.id, COMPLETE_PRIOR);
    const declining = (await momentumScore(COMPLETE)).savingsMomentum;

    expect(improving.detail.baselineRate).toBeCloseTo(0.2);
    expect(improving.detail.current.rate).toBeCloseTo(0.4);
    expect(improving.score).toBeGreaterThan(50);
    expect(declining.score).toBeLessThan(improving.score);
  });
});

describe('[G7] spending discipline and consistency details', () => {
  it('turns recorded overspend into a proportional discipline score', async () => {
    credit(100000, COMPLETE);
    debit(120000, food.id, COMPLETE);
    setBudget(food.id, 100000);

    const result = await momentumScore(COMPLETE);

    expect(result.spendingDiscipline.status).toBe(MOMENTUM_STATUS.OK);
    expect(result.spendingDiscipline.score).toBeCloseTo(80, 1);
    expect(result.spendingDiscipline.detail.overBy).toBe(20000);
  });

  it('does not treat spending within budget as a failure', async () => {
    credit(100000, COMPLETE);
    debit(80000, food.id, COMPLETE);
    setBudget(food.id, 100000);

    const result = await momentumScore(COMPLETE);

    expect(result.spendingDiscipline.score).toBe(100);
    expect(result.spendingDiscipline.detail.underBy).toBe(20000);
  });

  it('scores consistency from credited review and tracking days in the month', async () => {
    await creditDay(STREAK_TYPES.REVIEW, keyFor(COMPLETE, 1));
    await creditDay(STREAK_TYPES.TRACKING, keyFor(COMPLETE, 2));
    await creditDay(STREAK_TYPES.REVIEW, keyFor(COMPLETE, 3));

    const result = await momentumScore(COMPLETE);
    const expected = (3 / daysInMonth(COMPLETE)) * 100;

    expect(result.consistency.status).toBe(MOMENTUM_STATUS.OK);
    expect(result.consistency.score).toBeCloseTo(expected, 1);
    expect(result.consistency.detail.activeDays).toBe(3);
    expect(result.consistency.detail.elapsedDays).toBe(daysInMonth(COMPLETE));
  });

  it('scores awareness from whether any budget is configured', async () => {
    const withoutBudget = await momentumScore(COMPLETE);
    expect(withoutBudget.awareness.status).toBe(MOMENTUM_STATUS.OK);
    expect(withoutBudget.awareness.score).toBe(0);

    setBudget(food.id, 50000);
    const withBudget = await momentumScore(COMPLETE);
    expect(withBudget.awareness.score).toBe(100);
    expect(withBudget.awareness.detail.budgetedCategories).toBe(1);
  });
});
