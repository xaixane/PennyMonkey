// Pure, read-only financial analytics over the store's live state.
//
// Nothing here writes to the store, opens IndexedDB or keeps a second copy of transaction
// data: every figure is derived on demand from `state.expenses` and `state.categories`.
// Totals are computed from the raw transaction list rather than the dashboard's filtered
// `monthExpenses` / `monthSummary` so a transient view filter can never skew analytics.
//
// Money is in minor units (paise), exactly as stored. Month objects are { y, m } with a
// zero-based month, matching utils/format.js.

import { state } from '../store.js';
import { currentMonth, shiftMonth, inMonth } from '../utils/format.js';

export const STATUS = Object.freeze({
  OK: 'ok',
  INSUFFICIENT_DATA: 'insufficient-data',
  COMPARABLE: 'comparable',
  ADJUSTED: 'adjusted',
  NOT_COMPARABLE: 'not-comparable',
  AVAILABLE: 'available',
  UNAVAILABLE: 'unavailable',
  NO_BUDGET: 'no-budget',
  UNDER: 'under',
  OVER: 'over',
  ON_BUDGET: 'on-budget',
});

export const REASON = Object.freeze({
  NO_INCOME: 'no-income',
  NON_POSITIVE_INCOME: 'non-positive-income',
  MONTH_IN_PROGRESS: 'month-in-progress',
  MONTH_NOT_STARTED: 'month-not-started',
});

export const PERIOD = Object.freeze({
  COMPLETE: 'complete',
  PARTIAL: 'partial',
  UPCOMING: 'upcoming',
});

const ADJUSTMENT_BASIS = 'elapsed-days';
const DEBIT = 'debit';
const MONTHS_PER_YEAR = 12;
const LAST_MONTH = MONTHS_PER_YEAR - 1;

const monthIndex = ({ y, m }) => y * MONTHS_PER_YEAR + m;
const daysInMonth = ({ y, m }) => new Date(y, m + 1, 0).getDate();

function assertMonth(month) {
  const valid = month
    && Number.isInteger(month.y)
    && Number.isInteger(month.m)
    && month.m >= 0
    && month.m <= LAST_MONTH;
  if (!valid) {
    throw new TypeError(`month must be { y, m } with 0 <= m <= ${LAST_MONTH}, got ${JSON.stringify(month)}`);
  }
}

// Income is every credit; anything that is not a debit counts as income, matching
// store.monthSummary so the two can never disagree about the same month.
function monthTotals(month) {
  let income = 0;
  let expenses = 0;
  for (const e of state.expenses) {
    if (!inMonth(e.date, month)) continue;
    if (e.type === DEBIT) expenses += e.amount;
    else income += e.amount;
  }
  return { income, expenses, recordedSurplus: income - expenses };
}

// How much of `month` has actually happened, so a comparison can be adjusted instead of
// silently pitting a part-month against a whole one.
function periodProgress(month) {
  const total = daysInMonth(month);
  const offset = monthIndex(month) - monthIndex(currentMonth());
  if (offset < 0) {
    return { period: PERIOD.COMPLETE, elapsedDays: total, daysInMonth: total, fraction: 1 };
  }
  if (offset > 0) {
    return { period: PERIOD.UPCOMING, elapsedDays: 0, daysInMonth: total, fraction: 0 };
  }
  const elapsedDays = Math.min(new Date().getDate(), total);
  return { period: PERIOD.PARTIAL, elapsedDays, daysInMonth: total, fraction: elapsedDays / total };
}

const deltaOf = (a, b) => ({
  income: a.income - b.income,
  expenses: a.expenses - b.expenses,
  recordedSurplus: a.recordedSurplus - b.recordedSurplus,
});

const scaleTotals = (totals, factor) => ({
  income: totals.income * factor,
  expenses: totals.expenses * factor,
  recordedSurplus: totals.recordedSurplus * factor,
});

function describeMonth(month) {
  const progress = periodProgress(month);
  return {
    month: { ...month },
    period: progress.period,
    elapsedDays: progress.elapsedDays,
    daysInMonth: progress.daysInMonth,
    fraction: progress.fraction,
    totals: monthTotals(month),
  };
}

function partialFlag(side) {
  return {
    month: side.month,
    period: side.period,
    elapsedDays: side.elapsedDays,
    daysInMonth: side.daysInMonth,
    reason: side.period === PERIOD.PARTIAL ? REASON.MONTH_IN_PROGRESS : REASON.MONTH_NOT_STARTED,
  };
}

/**
 * Income minus expenses as a fraction of income for `month`.
 *
 * A month with no income has no meaningful rate, so it returns a tagged
 * `insufficient-data` result with `rate: null` — never NaN or Infinity.
 */
export function savingsRate(month = state.month) {
  assertMonth(month);
  const totals = monthTotals(month);
  if (totals.income <= 0) {
    return {
      status: STATUS.INSUFFICIENT_DATA,
      reason: totals.income === 0 ? REASON.NO_INCOME : REASON.NON_POSITIVE_INCOME,
      month: { ...month },
      income: totals.income,
      expenses: totals.expenses,
      recordedSurplus: totals.recordedSurplus,
      rate: null,
    };
  }
  return {
    status: STATUS.OK,
    month: { ...month },
    income: totals.income,
    expenses: totals.expenses,
    recordedSurplus: totals.recordedSurplus,
    rate: totals.recordedSurplus / totals.income,
  };
}

/**
 * Compare two months without pretending a month still in progress is a finished one.
 *
 * `delta` is always the raw difference as recorded. When either month is partial the
 * result is tagged `adjusted` and `adjustment` rescales both sides to the same elapsed
 * fraction (the shorter one), so the like-for-like delta is `adjustment.delta`. A month
 * that has not started cannot be compared at all and is tagged `not-comparable`.
 */
export function comparablePeriod(monthA, monthB) {
  assertMonth(monthA);
  const other = monthB === undefined ? shiftMonth(monthA, -1) : monthB;
  assertMonth(other);
  const a = describeMonth(monthA);
  const b = describeMonth(other);
  const bothComplete = a.period === PERIOD.COMPLETE && b.period === PERIOD.COMPLETE;
  const anyUpcoming = a.period === PERIOD.UPCOMING || b.period === PERIOD.UPCOMING;

  const result = {
    status: bothComplete
      ? STATUS.COMPARABLE
      : anyUpcoming
        ? STATUS.NOT_COMPARABLE
        : STATUS.ADJUSTED,
    a,
    b,
    delta: deltaOf(a.totals, b.totals),
    adjustment: null,
    partial: [a, b].filter((side) => side.period !== PERIOD.COMPLETE).map(partialFlag),
  };

  if (result.status === STATUS.ADJUSTED) {
    const commonFraction = Math.min(a.fraction, b.fraction);
    const aAdjusted = scaleTotals(a.totals, commonFraction / a.fraction);
    const bAdjusted = scaleTotals(b.totals, commonFraction / b.fraction);
    result.adjustment = {
      basis: ADJUSTMENT_BASIS,
      commonFraction,
      a: aAdjusted,
      b: bAdjusted,
      delta: deltaOf(aAdjusted, bAdjusted),
    };
  }

  return result;
}

const hasBudget = (value) => typeof value === 'number' && Number.isFinite(value) && value >= 0;

// Debit spend per category id for `month`, plus the total so no money silently disappears.
function categorySpending(month) {
  const byCategory = new Map();
  let total = 0;
  for (const e of state.expenses) {
    if (e.type !== DEBIT || !inMonth(e.date, month)) continue;
    total += e.amount;
    if (e.categoryId == null) continue;
    byCategory.set(e.categoryId, (byCategory.get(e.categoryId) ?? 0) + e.amount);
  }
  return { byCategory, total };
}

/**
 * Per-category budget status for `month`.
 *
 * Every category gets a row: one with no budget is reported as `no-budget` rather than
 * skipped, so the caller can show it as an explicit gap. Rows with a budget carry
 * `spent`, `budget`, `overBy` and `underBy` (one of the two is always zero).
 */
export function budgetAdherence(month = state.month) {
  assertMonth(month);
  const { byCategory, total } = categorySpending(month);

  const rows = state.categories.map((category) => {
    const spent = byCategory.get(category.id) ?? 0;
    if (!hasBudget(category.budget)) {
      return {
        categoryId: category.id,
        name: category.name,
        status: STATUS.NO_BUDGET,
        spent,
        budget: null,
        overBy: 0,
        underBy: 0,
      };
    }
    const overBy = Math.max(0, spent - category.budget);
    const underBy = Math.max(0, category.budget - spent);
    return {
      categoryId: category.id,
      name: category.name,
      status: overBy > 0 ? STATUS.OVER : underBy > 0 ? STATUS.UNDER : STATUS.ON_BUDGET,
      spent,
      budget: category.budget,
      overBy,
      underBy,
    };
  });

  const budgeted = rows.filter((row) => row.budget !== null);
  const accountedSpent = rows.reduce((sum, row) => sum + row.spent, 0);
  return {
    month: { ...month },
    rows,
    totals: {
      spent: total,
      budgetedSpent: budgeted.reduce((sum, row) => sum + row.spent, 0),
      budget: budgeted.reduce((sum, row) => sum + row.budget, 0),
      overBy: budgeted.reduce((sum, row) => sum + row.overBy, 0),
      underBy: budgeted.reduce((sum, row) => sum + row.underBy, 0),
      overCount: rows.filter((row) => row.status === STATUS.OVER).length,
      underCount: rows.filter((row) => row.status === STATUS.UNDER).length,
      noBudgetCount: rows.filter((row) => row.status === STATUS.NO_BUDGET).length,
      unaccountedSpent: total - accountedSpent,
    },
  };
}

// Accept a Set, any iterable of ids, or nothing at all; anything unusable degrades to null.
function asIdSet(ids) {
  if (ids == null) return null;
  if (typeof ids.has === 'function' && typeof ids[Symbol.iterator] === 'function') return ids;
  if (typeof ids[Symbol.iterator] === 'function') return new Set(ids);
  return null;
}

function essentialSplit(month, essentialIds) {
  const split = {
    essential: { spent: 0, categoryIds: [] },
    discretionary: { spent: 0 },
    uncategorised: { spent: 0 },
  };
  for (const category of state.categories) {
    if (essentialIds.has(category.id)) split.essential.categoryIds.push(category.id);
  }
  for (const e of state.expenses) {
    if (e.type !== DEBIT || !inMonth(e.date, month)) continue;
    if (e.categoryId == null) split.uncategorised.spent += e.amount;
    else if (essentialIds.has(e.categoryId)) split.essential.spent += e.amount;
    else split.discretionary.spent += e.amount;
  }
  return split;
}

/**
 * Income minus expenses actually recorded for `month`.
 *
 * Named `recordedSurplus` on purpose: this app sees what was entered, not the bank
 * balance, so it can never claim a "verified" figure. Pass an optional set of essential
 * category ids for an essential/discretionary split; without one the split is reported
 * as unavailable rather than guessed, and nothing throws.
 */
export function recordedSurplus(month = state.month, essentialCategoryIds = null) {
  assertMonth(month);
  const totals = monthTotals(month);
  const essentialIds = asIdSet(essentialCategoryIds);
  const split = essentialIds ? essentialSplit(month, essentialIds) : null;
  return {
    month: { ...month },
    income: totals.income,
    expenses: totals.expenses,
    recordedSurplus: totals.recordedSurplus,
    splitStatus: split ? STATUS.AVAILABLE : STATUS.UNAVAILABLE,
    split,
  };
}
