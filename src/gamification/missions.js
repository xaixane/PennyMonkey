// Money Missions: short, measurable challenges from spec §6.
//
// A mission row lives in the `missions` store and its status changes ONLY through the
// exported transition functions. Completed rewards go through G3's XP ledger with an
// event id derived from the mission id, so replaying a completion (re-render, race)
// replaces one ledger row instead of paying twice.
//
// The spending-reduction progress calculation is built on G2's `comparablePeriod`, so
// a month that is still in progress is rescaled against the baseline instead of being
// compared raw against a finished month. Every spend figure is labelled as recorded
// expenses: a reduction is not automatically money saved.
import { getAll, put } from './store.js';
import { comparablePeriod, recordedSurplus, STATUS as ANALYTICS_STATUS } from './analytics.js';
import { awardXp } from './xp.js';
import { currentMonth } from '../utils/format.js';

export const MISSION_STORE = 'missions';

export const MISSION_STATUS = Object.freeze({
  AVAILABLE: 'available',
  ACTIVE: 'active',
  COMPLETED: 'completed',
  PAUSED: 'paused',
  EXPIRED: 'expired',
  ABANDONED: 'abandoned',
});

export const MISSION_CATEGORY = Object.freeze({
  SPENDING: 'spending',
  SAVINGS: 'savings',
  INTELLIGENCE: 'intelligence',
});

export const MISSION_KIND = Object.freeze({
  DISCRETIONARY_REDUCTION: 'discretionary-reduction',
});

export const PROGRESS_STATUS = Object.freeze({
  IN_PROGRESS: 'in-progress',
  ACHIEVED: 'achieved',
  NOT_COMPARABLE: 'not-comparable',
  UNAVAILABLE: 'unavailable',
});

// The reward action comes from G3's schedule; only the event id is ours to decide.
export const COMPLETION_XP_ACTION = 'savingsMission';
const XP_EVENT_PREFIX = 'mission:';
const XP_EVENT_SUFFIX = ':complete';

// Money is stored in minor units; a percentage target is a fraction of 100.
const PERCENT = 100;
const MIN_REDUCTION_PCT = 1;
const MAX_REDUCTION_PCT = 90;
const MS_PER_DAY = 24 * 60 * 60 * 1000;
const MONTHS_PER_YEAR = 12;

export const RECORDED_EXPENSES_LABEL = 'Based on recorded expenses, not verified savings';

const TRANSITIONS = Object.freeze({
  start: { from: [MISSION_STATUS.AVAILABLE], to: MISSION_STATUS.ACTIVE },
  pause: { from: [MISSION_STATUS.ACTIVE], to: MISSION_STATUS.PAUSED },
  resume: { from: [MISSION_STATUS.PAUSED], to: MISSION_STATUS.ACTIVE },
  expire: {
    from: [MISSION_STATUS.AVAILABLE, MISSION_STATUS.ACTIVE, MISSION_STATUS.PAUSED],
    to: MISSION_STATUS.EXPIRED,
  },
  abandon: {
    from: [MISSION_STATUS.AVAILABLE, MISSION_STATUS.ACTIVE, MISSION_STATUS.PAUSED],
    to: MISSION_STATUS.ABANDONED,
  },
});

// Per-mission promise chain: two concurrent transitions for one mission run in order,
// so a double-tap cannot write two completion history entries.
const locks = new Map();

function withLock(missionId, work) {
  const previous = locks.get(missionId) ?? Promise.resolve();
  const current = previous.catch(() => {}).then(work);
  locks.set(missionId, current);
  return current.finally(() => {
    if (locks.get(missionId) === current) locks.delete(missionId);
  });
}

function assertMissionId(missionId) {
  if (typeof missionId !== 'string' || missionId.trim() === '') {
    throw new TypeError('mission id must be a non-empty string');
  }
}

function assertTitle(title) {
  if (typeof title !== 'string' || title.trim() === '') {
    throw new TypeError('mission title must be a non-empty string');
  }
}

function assertTimestamp(name, value) {
  if (typeof value !== 'number' || !Number.isFinite(value)) {
    throw new TypeError(`${name} must be a finite timestamp, got ${String(value)}`);
  }
}

function assertDateRange(startDate, endDate) {
  assertTimestamp('startDate', startDate);
  assertTimestamp('endDate', endDate);
  if (endDate <= startDate) throw new RangeError('endDate must be after startDate');
}

function assertReductionPct(reductionPct) {
  if (typeof reductionPct !== 'number' || !Number.isFinite(reductionPct)) {
    throw new TypeError('reductionPct must be a finite number');
  }
  if (reductionPct < MIN_REDUCTION_PCT || reductionPct > MAX_REDUCTION_PCT) {
    throw new RangeError(
      `reductionPct must be between ${MIN_REDUCTION_PCT} and ${MAX_REDUCTION_PCT}, got ${reductionPct}`,
    );
  }
}

function monthIndex({ y, m }) {
  return y * MONTHS_PER_YEAR + m;
}

// Accept any iterable of category ids; reject one that is missing or empty so a mission
// can never silently treat essential spending as discretionary.
function normaliseEssentialIds(ids) {
  if (ids == null || typeof ids[Symbol.iterator] !== 'function') {
    throw new TypeError('essentialCategoryIds must be an iterable of category ids');
  }
  const list = [...ids];
  if (!list.length) throw new Error('essentialCategoryIds must name at least one essential category');
  for (const id of list) {
    if (typeof id !== 'string' || id.trim() === '') {
      throw new TypeError(`essential category id must be a non-empty string, got ${String(id)}`);
    }
  }
  return [...new Set(list)];
}

function assertBaselineMonth(baselineMonth) {
  const valid = baselineMonth
    && Number.isInteger(baselineMonth.y)
    && Number.isInteger(baselineMonth.m)
    && baselineMonth.m >= 0
    && baselineMonth.m < MONTHS_PER_YEAR;
  if (!valid) {
    throw new TypeError('baselineMonth must be { y, m } with 0 <= m < 12');
  }
  if (monthIndex(baselineMonth) >= monthIndex(currentMonth())) {
    throw new RangeError('baselineMonth must be a month that has already finished');
  }
}

function discretionarySpending(month, essentialIds) {
  const result = recordedSurplus(month, new Set(essentialIds));
  if (result.splitStatus !== ANALYTICS_STATUS.AVAILABLE || !result.split) {
    throw new Error(`discretionary split is unavailable for ${JSON.stringify(month)}`);
  }
  return result.split.discretionary.spent;
}

function clampFraction(value) {
  if (!Number.isFinite(value)) return 0;
  return Math.min(1, Math.max(0, value));
}

function timeRemaining(endDate, now) {
  const remainingMs = Math.max(0, endDate - now);
  return { timeRemainingMs: remainingMs, timeRemainingDays: Math.ceil(remainingMs / MS_PER_DAY) };
}

/**
 * Derive a discretionary-reduction mission's progress from recorded expenses.
 *
 * A month in progress is rescaled by `comparablePeriod`'s common elapsed fraction, so
 * this is not `baselineSpending - spendingSoFar`: comparing a part-month to a finished
 * baseline would overstate progress. The baseline itself is the snapshot taken when the
 * mission was created; only its period length is adjusted here.
 */
export function progressFor(mission, { month = currentMonth(), now = Date.now() } = {}) {
  if (!mission || mission.kind !== MISSION_KIND.DISCRETIONARY_REDUCTION) {
    throw new Error(`unsupported mission kind: ${String(mission?.kind)}`);
  }
  const comparison = comparablePeriod(month, mission.baseline.month);
  const reductionPct = mission.target.reductionPct;
  const currentRecorded = discretionarySpending(month, mission.baseline.essentialCategoryIds);
  const base = {
    comparability: comparison.status,
    month: { ...month },
    reductionPct,
    recordedExpensesOnly: true,
    label: RECORDED_EXPENSES_LABEL,
    ...timeRemaining(mission.endDate, now),
  };

  if (comparison.status === ANALYTICS_STATUS.NOT_COMPARABLE) {
    return {
      ...base,
      status: PROGRESS_STATUS.NOT_COMPARABLE,
      baselineSpend: mission.baseline.discretionarySpent,
      currentSpend: currentRecorded,
      targetSpend: null,
      reductionNeeded: null,
      achievedSpend: null,
      remainingRoom: null,
      overTargetBy: null,
      fraction: 0,
      adjusted: false,
      adjustment: null,
    };
  }

  // Scale both sides to the same elapsed fraction of their month.
  const scale = { current: 1, baseline: 1 };
  if (comparison.status === ANALYTICS_STATUS.ADJUSTED && comparison.adjustment) {
    const { commonFraction } = comparison.adjustment;
    scale.current = commonFraction / comparison.a.fraction;
    scale.baseline = commonFraction / comparison.b.fraction;
  }
  const baselineSpend = mission.baseline.discretionarySpent * scale.baseline;
  const currentSpend = currentRecorded * scale.current;

  if (baselineSpend <= 0) {
    return {
      ...base,
      status: PROGRESS_STATUS.UNAVAILABLE,
      baselineSpend,
      currentSpend,
      targetSpend: 0,
      reductionNeeded: 0,
      achievedSpend: 0,
      remainingRoom: 0,
      overTargetBy: currentSpend,
      fraction: 0,
      adjusted: comparison.status === ANALYTICS_STATUS.ADJUSTED,
      adjustment: comparison.adjustment
        ? { basis: comparison.adjustment.basis, commonFraction: comparison.adjustment.commonFraction }
        : null,
    };
  }

  const targetSpend = baselineSpend * (1 - reductionPct / PERCENT);
  const reductionNeeded = baselineSpend - targetSpend;
  const achievedSpend = baselineSpend - currentSpend;
  const achieved = currentSpend <= targetSpend;
  return {
    ...base,
    status: achieved ? PROGRESS_STATUS.ACHIEVED : PROGRESS_STATUS.IN_PROGRESS,
    baselineSpend,
    currentSpend,
    targetSpend,
    reductionNeeded,
    achievedSpend,
    remainingRoom: Math.max(0, targetSpend - currentSpend),
    overTargetBy: Math.max(0, currentSpend - targetSpend),
    fraction: clampFraction(achievedSpend / reductionNeeded),
    adjusted: comparison.status === ANALYTICS_STATUS.ADJUSTED,
    adjustment: comparison.adjustment
      ? { basis: comparison.adjustment.basis, commonFraction: comparison.adjustment.commonFraction }
      : null,
  };
}

/**
 * Create a "reduce discretionary spending vs a comparable baseline" mission.
 *
 * The baseline snapshot is the discretionary spend already recorded for a finished
 * month, with the caller's essential categories excluded. Its value never changes, so
 * editing an old transaction cannot move the goalposts of a running mission.
 */
export async function createDiscretionaryReductionMission({
  id,
  title,
  reductionPct,
  baselineMonth,
  essentialCategoryIds,
  startDate,
  endDate,
  now = Date.now(),
}) {
  assertMissionId(id);
  assertTitle(title);
  assertReductionPct(reductionPct);
  assertBaselineMonth(baselineMonth);
  assertDateRange(startDate, endDate);
  const essentialIds = normaliseEssentialIds(essentialCategoryIds);

  const mission = {
    id,
    kind: MISSION_KIND.DISCRETIONARY_REDUCTION,
    title: title.trim(),
    category: MISSION_CATEGORY.SPENDING,
    target: { reductionPct },
    startDate,
    endDate,
    baseline: {
      month: { ...baselineMonth },
      discretionarySpent: discretionarySpending(baselineMonth, essentialIds),
      essentialCategoryIds: essentialIds,
      source: 'recorded-expenses',
    },
    status: MISSION_STATUS.AVAILABLE,
    progress: null,
    history: [{ status: MISSION_STATUS.AVAILABLE, at: now }],
    createdAt: now,
    updatedAt: now,
  };
  mission.progress = progressFor(mission, { now });
  await put(MISSION_STORE, mission);
  return mission;
}

export async function listMissions() {
  return getAll(MISSION_STORE);
}

export async function getMission(missionId) {
  assertMissionId(missionId);
  const rows = await getAll(MISSION_STORE);
  return rows.find((mission) => mission.id === missionId) ?? null;
}

async function loadMission(missionId) {
  const mission = await getMission(missionId);
  if (!mission) throw new Error(`unknown mission: ${missionId}`);
  return mission;
}

// Append a status entry and persist. History is append-only: a pause, abandon or
// expire never removes the row, its baseline or its past entries.
async function applyStatus(mission, status, { now = Date.now(), reason } = {}) {
  const entry = { status, at: now };
  if (reason) entry.reason = reason;
  const next = {
    ...mission,
    status,
    history: [...mission.history, entry],
    updatedAt: now,
  };
  await put(MISSION_STORE, next);
  return next;
}

async function transition(missionId, name, options) {
  assertMissionId(missionId);
  const rule = TRANSITIONS[name];
  return withLock(missionId, async () => {
    const mission = await loadMission(missionId);
    if (!rule.from.includes(mission.status)) {
      throw new Error(
        `cannot ${name} mission ${missionId}: status is ${mission.status}, expected ${rule.from.join('|')}`,
      );
    }
    return applyStatus(mission, rule.to, options);
  });
}

export function startMission(missionId, options) {
  return transition(missionId, 'start', options);
}

export function pauseMission(missionId, options) {
  return transition(missionId, 'pause', options);
}

export function resumeMission(missionId, options) {
  return transition(missionId, 'resume', options);
}

export function expireMission(missionId, options) {
  return transition(missionId, 'expire', options);
}

export function abandonMission(missionId, options) {
  return transition(missionId, 'abandon', options);
}

export function completionEventId(missionId) {
  assertMissionId(missionId);
  return `${XP_EVENT_PREFIX}${missionId}${XP_EVENT_SUFFIX}`;
}

/**
 * Complete an active mission and award its reward exactly once.
 *
 * `awardXp` is keyed by a stable event id derived from the mission id, so even if two
 * processes race past the status check the ledger still holds a single completion row.
 * Calling completeMission on a completed mission is a no-op that neither writes history
 * nor touches the ledger again.
 */
export async function completeMission(missionId, { now = Date.now(), reason } = {}) {
  assertMissionId(missionId);
  return withLock(missionId, async () => {
    const mission = await loadMission(missionId);
    if (mission.status === MISSION_STATUS.COMPLETED) return mission;
    if (mission.status !== MISSION_STATUS.ACTIVE) {
      throw new Error(
        `cannot complete mission ${missionId}: status is ${mission.status}, expected ${MISSION_STATUS.ACTIVE}`,
      );
    }
    // Award first: if the status write then fails, a retry overwrites the same ledger
    // row. The reverse order could mark a mission complete without ever paying it.
    await awardXp(completionEventId(missionId), COMPLETION_XP_ACTION);
    const progressed = { ...mission, progress: progressFor(mission, { now }) };
    return applyStatus(progressed, MISSION_STATUS.COMPLETED, { now, reason });
  });
}

// Recompute and store a mission's progress snapshot (for a re-render); pure calculation
// stays in progressFor so callers can preview without writing.
export async function refreshMissionProgress(missionId, context = {}) {
  assertMissionId(missionId);
  return withLock(missionId, async () => {
    const mission = await loadMission(missionId);
    const next = {
      ...mission,
      progress: progressFor(mission, context),
      updatedAt: context.now ?? Date.now(),
    };
    await put(MISSION_STORE, next);
    return next;
  });
}
