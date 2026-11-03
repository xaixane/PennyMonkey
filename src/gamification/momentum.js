// Financial Momentum score (gamification spec §8).
//
// Four independent dimensions, never one opaque number:
//   savingsMomentum     35% — savings rate versus the user's own prior month
//   spendingDiscipline  30% — recorded spend versus configured budgets
//   consistency         20% — review/tracking days versus days elapsed
//   awareness           15% — whether the user has configured any budget
//
// Everything is derived from recorded local data. A dimension that cannot be
// computed reports an explicit `insufficient-data` status instead of a guess,
// and the weighted total is withheld entirely when too little weight is available.

import { state } from '../store.js';
import { currentMonth, shiftMonth } from '../utils/format.js';
import { savingsRate, budgetAdherence, STATUS as ANALYTICS_STATUS } from './analytics.js';
import { getAllStreaks, STREAK_TYPES } from './streaks.js';

export const MOMENTUM_COMPONENTS = Object.freeze({
  SAVINGS_MOMENTUM: 'savingsMomentum',
  SPENDING_DISCIPLINE: 'spendingDiscipline',
  CONSISTENCY: 'consistency',
  AWARENESS: 'awareness',
});

// The spec calls these "illustrative and must be configurable"; keep them a named,
// exported table so a caller can pass an override instead of editing multipliers.
export const MOMENTUM_WEIGHTS = Object.freeze({
  savingsMomentum: 0.35,
  spendingDiscipline: 0.30,
  consistency: 0.20,
  awareness: 0.15,
});

export const MOMENTUM_STATUS = Object.freeze({
  OK: 'ok',
  PARTIAL: 'partial',
  INSUFFICIENT_DATA: ANALYTICS_STATUS.INSUFFICIENT_DATA,
});

const LABELS = Object.freeze({
  savingsMomentum: 'Savings momentum',
  spendingDiscipline: 'Spending discipline',
  consistency: 'Financial consistency',
  awareness: 'Financial awareness',
});

const REASON = Object.freeze({
  NO_RECORDED_SPENDING: 'no-recorded-spending',
  NO_BUDGET: 'no-budget',
  NO_CATEGORIES: 'no-categories',
  MONTH_NOT_STARTED: 'month-not-started',
});

const BASIS = Object.freeze({
  PRIOR_MONTH: 'prior-month',
  ABSOLUTE: 'absolute',
  BUDGET_CONFIGURED: 'budget-configured',
  STREAK_HISTORY: 'streak-history',
  CURRENT_STREAK: 'current-streak',
  RECORDED_DATA: 'recorded-data',
});

const SCORE = Object.freeze({
  MIN: 0,
  MAX: 100,
  MIDPOINT: 50,
  PRECISION: 10,
});

// A rate swing of this size (fraction of income) moves the savings score the full
// +/-50 around the midpoint. Momentum measures change, so a steady saver sits at 50.
const SAVINGS_IMPROVEMENT_FULL_SCALE = 0.5;

// Below this share of the total weight the dimensions that could be computed do not
// represent the score well enough to publish a total at all.
const MIN_TOTAL_COVERAGE = 0.5;

const MONTHS_PER_YEAR = 12;
const LAST_MONTH = MONTHS_PER_YEAR - 1;
const LOCAL_DATE_KEY = /^(\d{4})-(\d{2})-(\d{2})$/;

const clamp = (value) => Math.min(SCORE.MAX, Math.max(SCORE.MIN, value));
const round = (value) => Math.round(value * SCORE.PRECISION) / SCORE.PRECISION;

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

const monthIndex = ({ y, m }) => y * MONTHS_PER_YEAR + m;
const daysInMonth = ({ y, m }) => new Date(y, m + 1, 0).getDate();

// Days of `month` that have actually happened: whole month in the past, today's day
// in the current month, none for a future month.
function elapsedDaysIn(month) {
  const offset = monthIndex(month) - monthIndex(currentMonth());
  if (offset > 0) return 0;
  if (offset < 0) return daysInMonth(month);
  return Math.min(new Date().getDate(), daysInMonth(month));
}

// A caller-supplied override is merged over the defaults; unknown keys and
// non-numeric/negative weights are rejected so a typo can never silently drop a
// dimension or invert its contribution.
function resolveWeights(override) {
  if (override == null) return { ...MOMENTUM_WEIGHTS };
  if (typeof override !== 'object' || Array.isArray(override)) {
    throw new TypeError('momentum weights must be an object of component weights');
  }
  const resolved = { ...MOMENTUM_WEIGHTS };
  for (const [key, value] of Object.entries(override)) {
    if (!Object.hasOwn(MOMENTUM_WEIGHTS, key)) {
      throw new TypeError(`unknown momentum component weight: ${key}`);
    }
    if (typeof value !== 'number' || !Number.isFinite(value) || value < 0) {
      throw new TypeError(`momentum weight for ${key} must be a finite non-negative number`);
    }
    resolved[key] = value;
  }
  const totalWeight = Object.values(resolved).reduce((sum, value) => sum + value, 0);
  if (totalWeight <= 0) throw new TypeError('momentum weights must sum to more than zero');
  return resolved;
}

function insufficient(key, weight, reason, detail) {
  return {
    key,
    label: LABELS[key],
    weight,
    status: MOMENTUM_STATUS.INSUFFICIENT_DATA,
    score: null,
    reason,
    detail,
  };
}

function scored(key, weight, rawScore, detail) {
  return {
    key,
    label: LABELS[key],
    weight,
    status: MOMENTUM_STATUS.OK,
    score: round(clamp(rawScore)),
    detail,
  };
}

// Savings momentum compares the month's savings rate with the user's own prior
// month, never with income. A month whose expenses were not recorded at all is
// treated as insufficient data: an unspent-looking month cannot be distinguished
// from one where spending simply was not entered, so high income alone earns nothing.
function savingsComponent(month, weight) {
  const key = MOMENTUM_COMPONENTS.SAVINGS_MOMENTUM;
  const current = savingsRate(month);
  const currentDetail = {
    rate: current.rate,
    income: current.income,
    expenses: current.expenses,
    recordedSurplus: current.recordedSurplus,
  };

  if (current.status !== ANALYTICS_STATUS.OK) {
    return insufficient(key, weight, current.reason, { current: currentDetail });
  }
  if (current.expenses <= 0) {
    return insufficient(key, weight, REASON.NO_RECORDED_SPENDING, { current: currentDetail });
  }

  const baselineMonth = shiftMonth(month, -1);
  const prior = savingsRate(baselineMonth);
  const baselineRate = prior.status === ANALYTICS_STATUS.OK ? prior.rate : null;
  const referenceRate = baselineRate ?? 0;
  const improvement = current.rate - referenceRate;
  const score = SCORE.MIDPOINT
    + (improvement / SAVINGS_IMPROVEMENT_FULL_SCALE) * SCORE.MIDPOINT;

  return scored(key, weight, score, {
    current: currentDetail,
    baselineMonth,
    baselineRate,
    referenceRate,
    improvement,
    basis: baselineRate === null ? BASIS.ABSOLUTE : BASIS.PRIOR_MONTH,
  });
}

// Spending discipline is the share of budgeted money not overspent. Being under
// budget is never a failure; only recorded overspend reduces the score.
function spendingComponent(month, weight) {
  const key = MOMENTUM_COMPONENTS.SPENDING_DISCIPLINE;
  const adherence = budgetAdherence(month);
  const totals = adherence.totals;

  if (!(totals.budget > 0)) {
    return insufficient(key, weight, REASON.NO_BUDGET, {
      spent: totals.spent,
      budget: totals.budget,
      noBudgetCount: totals.noBudgetCount,
    });
  }

  const overRatio = totals.overBy / totals.budget;
  return scored(key, weight, SCORE.MAX - overRatio * SCORE.MAX, {
    spent: totals.budgetedSpent,
    budget: totals.budget,
    overBy: totals.overBy,
    underBy: totals.underBy,
    overCount: totals.overCount,
    noBudgetCount: totals.noBudgetCount,
    unaccountedSpent: totals.unaccountedSpent,
  });
}

// Credited local days for one streak that fall inside `month`.
function creditedDaysInMonth(streak, month) {
  const days = new Set();
  const history = Array.isArray(streak?.history) ? streak.history : [];
  for (const entry of history) {
    const dateKey = entry?.localDate;
    const match = typeof dateKey === 'string' ? LOCAL_DATE_KEY.exec(dateKey) : null;
    if (!match) continue;
    if (Number(match[1]) !== month.y || Number(match[2]) !== month.m + 1) continue;
    days.add(dateKey);
  }
  return days;
}

// Consistency is meaningful activity spread over the days that have elapsed, not
// app opens. Review credits are the planning signal the spec asks for; tracking
// credits count too because a recorded transaction is the honest daily habit.
async function consistencyComponent(month, weight) {
  const key = MOMENTUM_COMPONENTS.CONSISTENCY;
  const elapsedDays = elapsedDaysIn(month);
  const streaks = await getAllStreaks();

  const reviewDays = creditedDaysInMonth(streaks[STREAK_TYPES.REVIEW], month);
  const trackingDays = creditedDaysInMonth(streaks[STREAK_TYPES.TRACKING], month);
  const activeDays = new Set([...reviewDays, ...trackingDays]);

  if (elapsedDays === 0) {
    return insufficient(key, weight, REASON.MONTH_NOT_STARTED, {
      activeDays: activeDays.size,
      elapsedDays,
    });
  }

  // Rows written before history existed may still carry a live count; fall back to
  // it only when neither streak has any dated history at all.
  const hasHistory = reviewDays.size > 0 || trackingDays.size > 0
    || (streaks[STREAK_TYPES.REVIEW]?.history?.length ?? 0) > 0
    || (streaks[STREAK_TYPES.TRACKING]?.history?.length ?? 0) > 0;
  const countedDays = hasHistory
    ? activeDays.size
    : Math.max(streaks[STREAK_TYPES.REVIEW].current, streaks[STREAK_TYPES.TRACKING].current);

  return scored(key, weight, (countedDays / elapsedDays) * SCORE.MAX, {
    activeDays: countedDays,
    elapsedDays,
    reviewDays: reviewDays.size,
    trackingDays: trackingDays.size,
    basis: hasHistory ? BASIS.STREAK_HISTORY : BASIS.CURRENT_STREAK,
  });
}

// The simplest honest awareness signal available before an insights/review system
// exists: has the user configured at least one budget? Zero budgets means zero.
function awarenessComponent(weight) {
  const key = MOMENTUM_COMPONENTS.AWARENESS;
  const categories = state.categories;
  if (categories.length === 0) {
    return insufficient(key, weight, REASON.NO_CATEGORIES, { totalCategories: 0 });
  }
  const budgetedCategories = categories.filter(
    (category) => typeof category.budget === 'number'
      && Number.isFinite(category.budget)
      && category.budget > 0,
  ).length;
  return scored(key, weight, budgetedCategories > 0 ? SCORE.MAX : SCORE.MIN, {
    totalCategories: categories.length,
    budgetedCategories,
    basis: BASIS.BUDGET_CONFIGURED,
  });
}

/**
 * Compute the Financial Momentum score for `month`.
 *
 * Returns every component individually (`components.savingsMomentum`, etc., also
 * mirrored at the top level) plus a weighted `total`. A component that cannot be
 * computed keeps `status: 'insufficient-data'` and `score: null`. The total is
 * `null` when less than half of the effective weight could be computed.
 *
 * `weights` is an optional partial override merged over MOMENTUM_WEIGHTS.
 */
export async function momentumScore(month = state.month, weights) {
  assertMonth(month);
  const effectiveWeights = resolveWeights(weights);

  const components = {
    savingsMomentum: savingsComponent(month, effectiveWeights.savingsMomentum),
    spendingDiscipline: spendingComponent(month, effectiveWeights.spendingDiscipline),
    consistency: await consistencyComponent(month, effectiveWeights.consistency),
    awareness: awarenessComponent(effectiveWeights.awareness),
  };

  const parts = Object.values(components);
  const allWeight = parts.reduce((sum, part) => sum + part.weight, 0);
  const available = parts.filter(
    (part) => part.status === MOMENTUM_STATUS.OK && typeof part.score === 'number',
  );
  const availableWeight = available.reduce((sum, part) => sum + part.weight, 0);
  const coverage = allWeight > 0 ? availableWeight / allWeight : 0;

  const publishable = availableWeight > 0 && coverage >= MIN_TOTAL_COVERAGE;
  const total = publishable
    ? round(available.reduce((sum, part) => sum + part.score * part.weight, 0) / availableWeight)
    : null;
  const status = total === null
    ? MOMENTUM_STATUS.INSUFFICIENT_DATA
    : available.length === parts.length
      ? MOMENTUM_STATUS.OK
      : MOMENTUM_STATUS.PARTIAL;

  return {
    month: { ...month },
    components,
    ...components,
    weights: effectiveWeights,
    total,
    coverage,
    status,
    basis: BASIS.RECORDED_DATA,
  };
}
