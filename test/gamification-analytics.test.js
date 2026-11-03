import { describe, it, expect, beforeAll, beforeEach } from 'vitest';
import { state, init, addExpense, setBudget } from '../src/store.js';
import { currentMonth, shiftMonth } from '../src/utils/format.js';
import {
  savingsRate, comparablePeriod, budgetAdherence, recordedSurplus, STATUS, REASON, PERIOD,
} from '../src/gamification/analytics.js';

// Two months that are always finished, whatever day the suite runs on.
const COMPLETE = shiftMonth(currentMonth(), -1);
const COMPLETE_PRIOR = shiftMonth(currentMonth(), -2);

const at = (month, day) => new Date(month.y, month.m, day, 12).getTime();

let food;
let transport;
let shopping;

const debit = (amount, categoryId, month, day = 5) => addExpense({
  amount, type: 'debit', categoryId, note: 'test', date: at(month, day),
});
const credit = (amount, month, day = 1) => addExpense({
  amount, type: 'credit', categoryId: null, note: 'income', date: at(month, day),
});

beforeAll(async () => {
  await init();
  food = state.categories.find((c) => c.name === 'Food');
  transport = state.categories.find((c) => c.name === 'Transport');
  shopping = state.categories.find((c) => c.name === 'Shopping');
});

beforeEach(() => {
  state.expenses = [];
  state.filter.type = 'all';
  state.filter.cats = null;
  for (const category of state.categories) category.budget = null;
});

// [G2] 1 — savings rate with positive, zero and negative recorded surplus.
describe('savingsRate: positive, zero and negative surplus', () => {
  it('reports a positive rate when income exceeds expenses', () => {
    credit(100000, COMPLETE);
    debit(60000, food.id, COMPLETE);

    const result = savingsRate(COMPLETE);

    expect(result.status).toBe(STATUS.OK);
    expect(result.income).toBe(100000);
    expect(result.expenses).toBe(60000);
    expect(result.recordedSurplus).toBe(40000);
    expect(result.rate).toBeCloseTo(0.4);
  });

  it('reports a zero rate when income and expenses match', () => {
    credit(50000, COMPLETE);
    debit(50000, food.id, COMPLETE);

    const result = savingsRate(COMPLETE);

    expect(result.status).toBe(STATUS.OK);
    expect(result.recordedSurplus).toBe(0);
    expect(result.rate).toBe(0);
  });

  it('reports a negative rate when expenses exceed income', () => {
    credit(50000, COMPLETE);
    debit(80000, food.id, COMPLETE);

    const result = savingsRate(COMPLETE);

    expect(result.status).toBe(STATUS.OK);
    expect(result.recordedSurplus).toBe(-30000);
    expect(result.rate).toBeCloseTo(-0.6);
  });
});

// [G2] 2 — irregular or missing income returns a defined shape, never NaN/Infinity/throw.
describe('savingsRate: irregular or missing income', () => {
  it('returns insufficient-data when a month has expenses but no income', () => {
    debit(25000, food.id, COMPLETE);

    const result = savingsRate(COMPLETE);

    expect(result.status).toBe(STATUS.INSUFFICIENT_DATA);
    expect(result.reason).toBe(REASON.NO_INCOME);
    expect(result.rate).toBeNull();
    expect(Number.isNaN(result.rate)).toBe(false);
    expect(Number.isFinite(result.rate)).toBe(false);
    expect(result.recordedSurplus).toBe(-25000);
  });

  it('returns insufficient-data for a month with no transactions at all', () => {
    expect(() => savingsRate(COMPLETE)).not.toThrow();

    const result = savingsRate(COMPLETE);

    expect(result.status).toBe(STATUS.INSUFFICIENT_DATA);
    expect(result.rate).toBeNull();
    expect(result.income).toBe(0);
    expect(result.expenses).toBe(0);
  });
});

// [G2] 3 — a partial month is flagged and adjusted, never silently compared to a full one.
describe('comparablePeriod: partial versus complete months', () => {
  it('marks two finished months as comparable with no adjustment', () => {
    credit(100000, COMPLETE);
    debit(50000, food.id, COMPLETE);
    credit(80000, COMPLETE_PRIOR);
    debit(40000, food.id, COMPLETE_PRIOR);

    const result = comparablePeriod(COMPLETE, COMPLETE_PRIOR);

    expect(result.status).toBe(STATUS.COMPARABLE);
    expect(result.a.period).toBe(PERIOD.COMPLETE);
    expect(result.b.period).toBe(PERIOD.COMPLETE);
    expect(result.partial).toHaveLength(0);
    expect(result.adjustment).toBeNull();
    expect(result.delta.recordedSurplus).toBe(10000); // 50000 - 40000
  });

  it('flags a month in progress and rescales both sides to the same elapsed fraction', () => {
    const inProgress = currentMonth();
    credit(30000, inProgress);
    debit(15000, food.id, inProgress);
    credit(90000, COMPLETE);
    debit(60000, food.id, COMPLETE);

    const result = comparablePeriod(inProgress, COMPLETE);

    expect(result.status).toBe(STATUS.ADJUSTED);
    expect(result.a.period).toBe(PERIOD.PARTIAL);
    expect(result.b.period).toBe(PERIOD.COMPLETE);
    expect(result.partial).toHaveLength(1);
    expect(result.partial[0].reason).toBe(REASON.MONTH_IN_PROGRESS);
    expect(result.adjustment).not.toBeNull();
    expect(result.adjustment.basis).toBe('elapsed-days');
    expect(result.adjustment.commonFraction).toBeCloseTo(result.a.fraction);
    // The finished month is scaled down to the same number of elapsed days.
    expect(result.adjustment.b.income).toBeCloseTo(90000 * result.a.fraction);
    expect(result.adjustment.b.expenses).toBeCloseTo(60000 * result.a.fraction);
    // Raw figures are still available untouched.
    expect(result.delta.recordedSurplus).toBe(15000 - 30000);
  });

  it('refuses to compare a month that has not started yet', () => {
    const future = shiftMonth(currentMonth(), 1);

    const result = comparablePeriod(future, COMPLETE);

    expect(result.status).toBe(STATUS.NOT_COMPARABLE);
    expect(result.a.period).toBe(PERIOD.UPCOMING);
    expect(result.adjustment).toBeNull();
    expect(result.partial[0].reason).toBe(REASON.MONTH_NOT_STARTED);
  });
});

// [G2] 4 — over, under and no-budget categories are all reported.
describe('budgetAdherence: per-category status', () => {
  it('reports over, under and no-budget rows with spent, budget and the delta', () => {
    setBudget(food.id, 100000);
    setBudget(transport.id, 100000);
    debit(120000, food.id, COMPLETE);
    debit(40000, transport.id, COMPLETE);
    debit(5000, shopping.id, COMPLETE);

    const result = budgetAdherence(COMPLETE);
    const foodRow = result.rows.find((row) => row.categoryId === food.id);
    const transportRow = result.rows.find((row) => row.categoryId === transport.id);
    const shoppingRow = result.rows.find((row) => row.categoryId === shopping.id);

    expect(foodRow.status).toBe(STATUS.OVER);
    expect(foodRow.spent).toBe(120000);
    expect(foodRow.budget).toBe(100000);
    expect(foodRow.overBy).toBe(20000);
    expect(foodRow.underBy).toBe(0);

    expect(transportRow.status).toBe(STATUS.UNDER);
    expect(transportRow.spent).toBe(40000);
    expect(transportRow.overBy).toBe(0);
    expect(transportRow.underBy).toBe(60000);

    expect(shoppingRow.status).toBe(STATUS.NO_BUDGET);
    expect(shoppingRow.spent).toBe(5000);
    expect(shoppingRow.budget).toBeNull();

    expect(result.totals.spent).toBe(165000);
    expect(result.totals.budget).toBe(200000);
    expect(result.totals.overCount).toBe(1);
    expect(result.totals.underCount).toBe(1);
    expect(result.totals.noBudgetCount).toBe(state.categories.length - 2);
  });

  it('reports every category even when none has a budget or any spending', () => {
    const result = budgetAdherence(COMPLETE);

    expect(result.rows).toHaveLength(state.categories.length);
    expect(result.rows.every((row) => row.status === STATUS.NO_BUDGET)).toBe(true);
    expect(result.totals.spent).toBe(0);
    expect(result.totals.noBudgetCount).toBe(state.categories.length);
  });

  it('treats spending exactly at budget as on-budget', () => {
    setBudget(food.id, 75000);
    debit(75000, food.id, COMPLETE);

    const foodRow = budgetAdherence(COMPLETE).rows.find((row) => row.categoryId === food.id);

    expect(foodRow.status).toBe(STATUS.ON_BUDGET);
    expect(foodRow.overBy).toBe(0);
    expect(foodRow.underBy).toBe(0);
  });
});

// [G2] 5 — essential/discretionary split is optional and never throws without one.
describe('recordedSurplus: essential versus discretionary split', () => {
  it('degrades gracefully with no essential-category set', () => {
    credit(100000, COMPLETE);
    debit(20000, food.id, COMPLETE);

    const result = recordedSurplus(COMPLETE);

    expect(result.splitStatus).toBe(STATUS.UNAVAILABLE);
    expect(result.split).toBeNull();
    expect(() => recordedSurplus(COMPLETE, null)).not.toThrow();
    expect(() => recordedSurplus(COMPLETE, undefined)).not.toThrow();
  });

  it('splits spending when given a set of essential category ids', () => {
    credit(100000, COMPLETE);
    debit(20000, food.id, COMPLETE);
    debit(30000, transport.id, COMPLETE);
    debit(10000, shopping.id, COMPLETE);

    const result = recordedSurplus(COMPLETE, new Set([food.id, transport.id]));

    expect(result.splitStatus).toBe(STATUS.AVAILABLE);
    expect(result.split.essential.spent).toBe(50000);
    expect(result.split.essential.categoryIds).toEqual(
      expect.arrayContaining([food.id, transport.id]),
    );
    expect(result.split.discretionary.spent).toBe(10000);
    expect(result.split.uncategorised.spent).toBe(0);
    expect(
      result.split.essential.spent + result.split.discretionary.spent + result.split.uncategorised.spent,
    ).toBe(result.expenses);
  });

  it('counts expenses with no category as uncategorised rather than losing them', () => {
    credit(100000, COMPLETE);
    debit(20000, food.id, COMPLETE);
    debit(15000, null, COMPLETE);

    const result = recordedSurplus(COMPLETE, new Set([food.id]));

    expect(result.split.essential.spent).toBe(20000);
    expect(result.split.uncategorised.spent).toBe(15000);
    expect(result.split.discretionary.spent).toBe(0);
  });
});

// [G2] 6 — the figure is recorded surplus, never a claim of verified savings.
describe('recordedSurplus: naming and read-only behaviour', () => {
  it('names the total recordedSurplus and never claims verified savings', () => {
    credit(100000, COMPLETE);
    debit(70000, food.id, COMPLETE);

    const result = recordedSurplus(COMPLETE);

    expect(result.recordedSurplus).toBe(30000);
    expect(result.recordedSurplus).toBe(result.income - result.expenses);
    expect(result).not.toHaveProperty('savings');
    expect(result).not.toHaveProperty('verifiedSavings');
    expect(JSON.stringify(result)).not.toMatch(/savings/i);
  });

  it('is not skewed by the dashboard view filter', () => {
    credit(100000, COMPLETE);
    debit(50000, food.id, COMPLETE);
    state.filter.type = 'credit';

    const result = savingsRate(COMPLETE);

    expect(result.income).toBe(100000);
    expect(result.expenses).toBe(50000);
  });

  it('never mutates the store it reads', () => {
    credit(100000, COMPLETE);
    debit(50000, food.id, COMPLETE);
    const before = JSON.stringify(state.expenses);

    savingsRate(COMPLETE);
    comparablePeriod(COMPLETE, COMPLETE_PRIOR);
    budgetAdherence(COMPLETE);
    recordedSurplus(COMPLETE);

    expect(JSON.stringify(state.expenses)).toBe(before);
  });
});
