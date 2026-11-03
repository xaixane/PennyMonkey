// Achievement badges (spec §5, System B).
//
// Badges are a data table, not a branch in a function: every entry carries a stable id,
// name, description, family and a pure `check(ctx)` predicate. `evaluateBadges()` builds
// one context from the gamification stores and the read-only analytics, then unlocks every
// badge whose predicate is true. Unlocks live in the `user_achievements` store keyed by
// badge id, so re-evaluating a condition can never add a second row or move the original
// unlock timestamp.
//
// Badges whose unlock condition needs a system that does not exist yet (savings goals,
// missions, recurring-expense detection) are still defined and returned by allBadges() as
// locked, discoverable goals, with `pending` naming the system they wait on. Their check
// is a constant false predicate, never omitted and never guessed from unrelated data.
import { getAll, put } from './store.js';
import { state } from '../store.js';
import { shiftMonth } from '../utils/format.js';
import { totalXp, levelForXp, MAX_LEVEL } from './xp.js';
import { getAllStreaks } from './streaks.js';
import { savingsRate, budgetAdherence, STATUS } from './analytics.js';

export const USER_ACHIEVEMENTS_STORE = 'user_achievements';

// Mirrors xp.js's private ledger name; rows are read, never written, from here.
const XP_EVENTS_STORE = 'gamification_events';

export const BADGE_FAMILIES = Object.freeze({
  CONSISTENCY: 'consistency',
  SAVINGS: 'savings',
  SPENDING_DISCIPLINE: 'spending-discipline',
  FINANCIAL_INTELLIGENCE: 'financial-intelligence',
  MASTERY: 'mastery',
});

// Review XP is recorded as discrete ledger rows, so counting them is the review count.
// Kept as an explicit list because these are the only schedule keys that mean "a review".
const REVIEW_XP_ACTIONS = Object.freeze(['dailyReview', 'weeklyReview', 'monthlyReview']);
const MONTHLY_REVIEW_ACTION = 'monthlyReview';

const HABIT_BUILDER_REVIEWS = 7;
const IRON_DISCIPLINE_REVIEWS = 30;
const MONTHLY_REGULAR_REVIEWS = 3;

// Level thresholds from spec §7. "Financial Apprentice" has no tier of its own, so it
// sits at the first promotion beyond Money Rookie (levels 1-3).
const FINANCIAL_APPRENTICE_LEVEL = 2;
const BUDGET_STRATEGIST_LEVEL = 7;
const SAVINGS_SPECIALIST_LEVEL = 11;
const PENNYMONKEY_ELITE_LEVEL = MAX_LEVEL;

function define(definition) {
  return Object.freeze({ pending: null, explain: null, ...definition });
}

// Every badge from spec §5, in spec order. `check` receives the context built by
// buildContext() and must be pure: same context in, same boolean out.
export const BADGE_DEFINITIONS = Object.freeze([
  // Consistency
  define({
    id: 'first-entry',
    name: 'First Entry',
    description: 'Recorded your first expense.',
    family: BADGE_FAMILIES.CONSISTENCY,
    check: (ctx) => ctx.expenseCount > 0,
    explain: (ctx) => `Recorded ${ctx.expenseCount} expense${ctx.expenseCount === 1 ? '' : 's'}.`,
  }),
  define({
    id: 'habit-builder',
    name: 'Habit Builder',
    description: 'Completed seven financial reviews.',
    family: BADGE_FAMILIES.CONSISTENCY,
    check: (ctx) => ctx.reviewCount >= HABIT_BUILDER_REVIEWS,
    explain: (ctx) => `Completed ${ctx.reviewCount} financial reviews.`,
  }),
  define({
    id: 'iron-discipline',
    name: 'Iron Discipline',
    description: 'Completed thirty financial reviews.',
    family: BADGE_FAMILIES.CONSISTENCY,
    check: (ctx) => ctx.reviewCount >= IRON_DISCIPLINE_REVIEWS,
    explain: (ctx) => `Completed ${ctx.reviewCount} financial reviews.`,
  }),
  define({
    id: 'monthly-regular',
    name: 'Monthly Regular',
    description: 'Completed three monthly reviews.',
    family: BADGE_FAMILIES.CONSISTENCY,
    check: (ctx) => ctx.monthlyReviewCount >= MONTHLY_REGULAR_REVIEWS,
    explain: (ctx) => `Completed ${ctx.monthlyReviewCount} monthly reviews.`,
  }),

  // Savings
  define({
    id: 'first-reserve',
    name: 'First Reserve',
    description: 'Recorded a month where income exceeded spending.',
    family: BADGE_FAMILIES.SAVINGS,
    check: (ctx) => ctx.savingsRate !== null && ctx.savingsRate > 0,
    explain: (ctx) => `Recorded a ${Math.round(ctx.savingsRate * 100)}% savings rate this month.`,
  }),
  define({
    id: 'penny-hoarder',
    name: 'Penny Hoarder',
    description: 'Saved ₹1,000 toward a savings goal.',
    family: BADGE_FAMILIES.SAVINGS,
    check: () => false,
    pending: 'savings goals',
  }),
  define({
    id: 'money-stacker',
    name: 'Money Stacker',
    description: 'Saved ₹5,000 toward a savings goal.',
    family: BADGE_FAMILIES.SAVINGS,
    check: () => false,
    pending: 'savings goals',
  }),
  define({
    id: 'wealth-builder',
    name: 'Wealth Builder',
    description: 'Achieved a personal savings target.',
    family: BADGE_FAMILIES.SAVINGS,
    check: () => false,
    pending: 'savings goals',
  }),

  // Spending discipline
  define({
    id: 'budget-guardian',
    name: 'Budget Guardian',
    description: 'Stayed within a self-defined budget for a completed period.',
    family: BADGE_FAMILIES.SPENDING_DISCIPLINE,
    check: (ctx) => ctx.hasBudget && ctx.lastMonthOverCount === 0,
    explain: () => 'Stayed within budget in every budgeted category last month.',
  }),
  define({
    id: 'impulse-breaker',
    name: 'Impulse Breaker',
    description: 'Completed a planned-purchase challenge.',
    family: BADGE_FAMILIES.SPENDING_DISCIPLINE,
    check: () => false,
    pending: 'planned-purchase challenges',
  }),
  define({
    id: 'subscription-detective',
    name: 'Subscription Detective',
    description: 'Identified a recurring expense.',
    family: BADGE_FAMILIES.SPENDING_DISCIPLINE,
    check: () => false,
    pending: 'recurring-expense detection',
  }),
  define({
    id: 'thoughtful-spender',
    name: 'Thoughtful Spender',
    description: 'Completed a spending review.',
    family: BADGE_FAMILIES.SPENDING_DISCIPLINE,
    check: (ctx) => ctx.reviewCount > 0,
    explain: (ctx) => `Completed ${ctx.reviewCount} financial review${ctx.reviewCount === 1 ? '' : 's'}.`,
  }),

  // Financial intelligence
  define({
    id: 'first-insight',
    name: 'First Insight',
    description: 'Identified your highest spending category.',
    family: BADGE_FAMILIES.FINANCIAL_INTELLIGENCE,
    check: () => false,
    pending: 'spending insights',
  }),
  define({
    id: 'pattern-hunter',
    name: 'Pattern Hunter',
    description: 'Compared three months of recorded expenses.',
    family: BADGE_FAMILIES.FINANCIAL_INTELLIGENCE,
    check: () => false,
    pending: 'month comparison tracking',
  }),
  define({
    id: 'budget-architect',
    name: 'Budget Architect',
    description: 'Created a budget.',
    family: BADGE_FAMILIES.FINANCIAL_INTELLIGENCE,
    check: (ctx) => ctx.hasBudget,
    explain: () => 'Set a budget on at least one category.',
  }),
  define({
    id: 'strategic-planner',
    name: 'Strategic Planner',
    description: 'Created a financial mission.',
    family: BADGE_FAMILIES.FINANCIAL_INTELLIGENCE,
    check: () => false,
    pending: 'money missions (G6)',
  }),

  // Mastery
  define({
    id: 'financial-apprentice',
    name: 'Financial Apprentice',
    description: 'Reached level 2.',
    family: BADGE_FAMILIES.MASTERY,
    check: (ctx) => ctx.level >= FINANCIAL_APPRENTICE_LEVEL,
    explain: (ctx) => `Reached level ${ctx.level}.`,
  }),
  define({
    id: 'budget-strategist',
    name: 'Budget Strategist',
    description: 'Reached level 7.',
    family: BADGE_FAMILIES.MASTERY,
    check: (ctx) => ctx.level >= BUDGET_STRATEGIST_LEVEL,
    explain: (ctx) => `Reached level ${ctx.level}.`,
  }),
  define({
    id: 'savings-specialist',
    name: 'Savings Specialist',
    description: 'Reached level 11.',
    family: BADGE_FAMILIES.MASTERY,
    check: (ctx) => ctx.level >= SAVINGS_SPECIALIST_LEVEL,
    explain: (ctx) => `Reached level ${ctx.level}.`,
  }),
  define({
    id: 'penny-monkey-elite',
    name: 'PennyMonkey Elite',
    description: 'Reached the highest level.',
    family: BADGE_FAMILIES.MASTERY,
    check: (ctx) => ctx.level >= PENNYMONKEY_ELITE_LEVEL,
    explain: (ctx) => `Reached level ${ctx.level}.`,
  }),
]);

const BADGES_BY_ID = new Map(BADGE_DEFINITIONS.map((badge) => [badge.id, badge]));

function badgeById(badgeId) {
  const badge = BADGES_BY_ID.get(badgeId);
  if (!badge) throw new Error(`unknown badge: ${String(badgeId)}`);
  return badge;
}

function assertUnlockedAt(now) {
  if (typeof now !== 'number' || !Number.isFinite(now)) {
    throw new TypeError(`unlock timestamp must be a finite number, got ${String(now)}`);
  }
}

// One read-only snapshot shared by every predicate, so evaluation sees a consistent
// picture and touches each store once. Money is in paise, as stored.
async function buildContext() {
  const [xp, streaks, eventRows] = await Promise.all([
    totalXp(),
    getAllStreaks(),
    getAll(XP_EVENTS_STORE),
  ]);
  const reviewRows = eventRows.filter((row) => REVIEW_XP_ACTIONS.includes(row.action));
  const month = state.month;
  const currentBudget = budgetAdherence(month);
  const lastMonthBudget = budgetAdherence(shiftMonth(month, -1));
  const currentSavings = savingsRate(month);

  return {
    level: levelForXp(xp),
    expenseCount: state.expenses.length,
    reviewCount: reviewRows.length,
    monthlyReviewCount: reviewRows.filter((row) => row.action === MONTHLY_REVIEW_ACTION).length,
    hasBudget: currentBudget.rows.some((row) => row.budget !== null),
    lastMonthOverCount: lastMonthBudget.totals.overCount,
    savingsRate: currentSavings.status === STATUS.OK ? currentSavings.rate : null,
  };
}

// Serialize unlock writes: two callers racing on the same badge must not both read "not
// yet unlocked" and then re-timestamp the row. The queue mirrors streaks.js's per-type lock.
let unlockQueue = Promise.resolve();

function serialized(task) {
  const run = unlockQueue.then(task, task);
  unlockQueue = run.catch(() => {});
  return run;
}

/**
 * Write one `user_achievements` row for `badgeId`. Idempotent by badge id: if the row
 * already exists it is returned untouched, so the original unlock timestamp survives any
 * number of re-evaluations.
 */
export function unlockBadge(badgeId, { now = Date.now(), reason } = {}) {
  return serialized(async () => {
    const badge = badgeById(badgeId);
    assertUnlockedAt(now);
    const rows = await getAll(USER_ACHIEVEMENTS_STORE);
    const existing = rows.find((row) => row.id === badgeId);
    if (existing) return { created: false, id: existing.id, unlockedAt: existing.unlockedAt };

    const row = {
      id: badge.id,
      name: badge.name,
      family: badge.family,
      unlockedAt: now,
      reason: reason ?? badge.description,
    };
    await put(USER_ACHIEVEMENTS_STORE, row);
    return { created: true, ...row };
  });
}

/**
 * Evaluate every badge against current state and unlock the ones that pass. Returns the
 * rows newly created this call; already-unlocked badges are skipped without a write.
 */
export async function evaluateBadges({ now = Date.now() } = {}) {
  assertUnlockedAt(now);
  const [context, unlockedRows] = await Promise.all([
    buildContext(),
    getAll(USER_ACHIEVEMENTS_STORE),
  ]);
  const unlockedIds = new Set(unlockedRows.map((row) => row.id));
  const newlyUnlocked = [];

  for (const badge of BADGE_DEFINITIONS) {
    if (unlockedIds.has(badge.id) || !badge.check(context)) continue;
    const result = await unlockBadge(badge.id, {
      now,
      reason: badge.explain ? badge.explain(context) : badge.description,
    });
    if (result.created) newlyUnlocked.push(result);
  }

  return newlyUnlocked;
}

/**
 * Every badge, unlocked or not, so the UI can present locked badges as goals. Locked
 * badges carry `unlocked: false`, `unlockedAt: null` and their `pending` system (if any).
 */
export async function allBadges() {
  const rows = await getAll(USER_ACHIEVEMENTS_STORE);
  const unlockedById = new Map(rows.map((row) => [row.id, row]));
  return BADGE_DEFINITIONS.map((badge) => {
    const unlocked = unlockedById.get(badge.id);
    return {
      id: badge.id,
      name: badge.name,
      description: badge.description,
      family: badge.family,
      pending: badge.pending,
      unlocked: Boolean(unlocked),
      unlockedAt: unlocked?.unlockedAt ?? null,
      reason: unlocked?.reason ?? null,
    };
  });
}
