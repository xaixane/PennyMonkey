import { describe, it, expect, beforeAll, beforeEach } from 'vitest';
import { state, init, addExpense } from '../src/store.js';
import { currentMonth, shiftMonth } from '../src/utils/format.js';
import { clear, getAll } from '../src/gamification/store.js';
import { comparablePeriod, STATUS as ANALYTICS_STATUS } from '../src/gamification/analytics.js';
import { XP_SCHEDULE, totalXp } from '../src/gamification/xp.js';
import {
  MISSION_STORE,
  MISSION_STATUS,
  MISSION_CATEGORY,
  PROGRESS_STATUS,
  COMPLETION_XP_ACTION,
  RECORDED_EXPENSES_LABEL,
  createDiscretionaryReductionMission,
  progressFor,
  getMission,
  listMissions,
  startMission,
  completeMission,
  pauseMission,
  resumeMission,
  expireMission,
  abandonMission,
  completionEventId,
} from '../src/gamification/missions.js';

const DAY_MS = 24 * 60 * 60 * 1000;
const NOW = Date.now();
const BASELINE_MONTH = shiftMonth(currentMonth(), -1);
const MISSION_ID = 'mission:conscious-spender:test';
const REDUCTION_PCT = 15;

let food;
let shopping;

const at = (month, day) => new Date(month.y, month.m, day, 12).getTime();
const debit = (amount, categoryId, month, day = 5) => addExpense({
  amount, type: 'debit', categoryId, note: 'test', date: at(month, day),
});
const essentials = () => new Set([food.id]);

async function makeMission(overrides = {}) {
  return createDiscretionaryReductionMission({
    id: MISSION_ID,
    title: 'The Conscious Spender',
    reductionPct: REDUCTION_PCT,
    baselineMonth: BASELINE_MONTH,
    essentialCategoryIds: essentials(),
    startDate: NOW - DAY_MS,
    endDate: NOW + 7 * DAY_MS,
    ...overrides,
  });
}

const eventsFor = async (id) => (await getAll('gamification_events'))
  .filter((row) => row.id === completionEventId(id));

beforeAll(async () => {
  await init();
  food = state.categories.find((c) => c.name === 'Food');
  shopping = state.categories.find((c) => c.name === 'Shopping');
});

beforeEach(async () => {
  await clear(MISSION_STORE);
  await clear('gamification_events');
  state.expenses = [];
  state.filter.type = 'all';
  state.filter.cats = null;
});

// [G6] 1 — mission shape and the explicit status transitions.
describe('mission lifecycle is explicit, never a raw status write', () => {
  it('creates a mission with title, category, target, dates, baseline and progress', async () => {
    debit(100000, food.id, BASELINE_MONTH);
    debit(50000, shopping.id, BASELINE_MONTH);

    const mission = await makeMission();

    expect(mission.id).toBe(MISSION_ID);
    expect(mission.title).toBe('The Conscious Spender');
    expect(mission.category).toBe(MISSION_CATEGORY.SPENDING);
    expect(mission.target).toEqual({ reductionPct: REDUCTION_PCT });
    expect(mission.startDate).toBe(NOW - DAY_MS);
    expect(mission.endDate).toBe(NOW + 7 * DAY_MS);
    expect(mission.baseline.discretionarySpent).toBe(50000);
    expect(mission.baseline.source).toBe('recorded-expenses');
    expect(mission.status).toBe(MISSION_STATUS.AVAILABLE);
    expect(mission.progress.status).toBeDefined();
  });

  it('walks start -> pause -> resume -> expire through functions and records history', async () => {
    debit(50000, shopping.id, BASELINE_MONTH);
    await makeMission();

    const started = await startMission(MISSION_ID);
    expect(started.status).toBe(MISSION_STATUS.ACTIVE);

    const paused = await pauseMission(MISSION_ID);
    expect(paused.status).toBe(MISSION_STATUS.PAUSED);

    const resumed = await resumeMission(MISSION_ID);
    expect(resumed.status).toBe(MISSION_STATUS.ACTIVE);

    const expired = await expireMission(MISSION_ID, { reason: 'window closed' });
    expect(expired.status).toBe(MISSION_STATUS.EXPIRED);
    expect(expired.history.map((entry) => entry.status)).toEqual([
      MISSION_STATUS.AVAILABLE,
      MISSION_STATUS.ACTIVE,
      MISSION_STATUS.PAUSED,
      MISSION_STATUS.ACTIVE,
      MISSION_STATUS.EXPIRED,
    ]);
    expect(expired.history.at(-1).reason).toBe('window closed');

    await expect(completeMission(MISSION_ID)).rejects.toThrow(/status is expired/);
  });

  it('rejects a transition the current status does not allow', async () => {
    debit(50000, shopping.id, BASELINE_MONTH);
    await makeMission();

    await expect(pauseMission(MISSION_ID)).rejects.toThrow(/cannot pause/);
    await expect(resumeMission(MISSION_ID)).rejects.toThrow(/cannot resume/);
  });

  it('validates targets, dates and completed baselines before writing', async () => {
    const base = {
      id: MISSION_ID,
      title: 'The Conscious Spender',
      reductionPct: REDUCTION_PCT,
      baselineMonth: BASELINE_MONTH,
      essentialCategoryIds: essentials(),
      startDate: NOW,
      endDate: NOW + DAY_MS,
    };
    await expect(createDiscretionaryReductionMission({ ...base, reductionPct: 0 })).rejects.toThrow(/between/);
    await expect(createDiscretionaryReductionMission({ ...base, endDate: NOW })).rejects.toThrow(/after startDate/);
    await expect(createDiscretionaryReductionMission({
      ...base, baselineMonth: currentMonth(),
    })).rejects.toThrow(/already finished/);
  });
});

// [G6] 2 — progress comes from comparablePeriod, not a raw current-minus-baseline diff.
describe('spending progress uses comparablePeriod for partial months', () => {
  it('rescales both sides to the comparable elapsed fraction', async () => {
    debit(10000, food.id, BASELINE_MONTH);
    debit(100000, shopping.id, BASELINE_MONTH);
    debit(40000, shopping.id, currentMonth(), 1);

    const mission = await makeMission();
    const comparison = comparablePeriod(currentMonth(), BASELINE_MONTH);
    const progress = progressFor(mission);

    const currentScale = comparison.status === ANALYTICS_STATUS.ADJUSTED
      ? comparison.adjustment.commonFraction / comparison.a.fraction
      : 1;
    const baselineScale = comparison.status === ANALYTICS_STATUS.ADJUSTED
      ? comparison.adjustment.commonFraction / comparison.b.fraction
      : 1;

    expect(progress.comparability).toBe(comparison.status);
    expect(progress.currentSpend).toBeCloseTo(40000 * currentScale);
    expect(progress.baselineSpend).toBeCloseTo(100000 * baselineScale);
    expect(progress.targetSpend).toBeCloseTo(progress.baselineSpend * (1 - REDUCTION_PCT / 100));
    expect(progress.achievedSpend).toBeCloseTo(progress.baselineSpend - progress.currentSpend);
    expect(progress.recordedExpensesOnly).toBe(true);
    expect(progress.label).toBe(RECORDED_EXPENSES_LABEL);

    if (comparison.status === ANALYTICS_STATUS.ADJUSTED) {
      expect(progress.adjusted).toBe(true);
      expect(progress.baselineSpend).not.toBe(100000);
      expect(progress.adjustment.basis).toBe(comparison.adjustment.basis);
    }
  });

  it('reports not-comparable instead of inventing a target for a future month', async () => {
    debit(50000, shopping.id, BASELINE_MONTH);
    const mission = await makeMission();
    const future = shiftMonth(currentMonth(), 1);

    const progress = progressFor(mission, { month: future });

    expect(progress.comparability).toBe(ANALYTICS_STATUS.NOT_COMPARABLE);
    expect(progress.status).toBe(PROGRESS_STATUS.NOT_COMPARABLE);
    expect(progress.targetSpend).toBeNull();
    expect(progress.fraction).toBe(0);
  });

  it('excludes essential categories from the discretionary baseline', async () => {
    debit(100000, food.id, BASELINE_MONTH);
    debit(60000, shopping.id, BASELINE_MONTH);

    const mission = await makeMission();

    expect(mission.baseline.discretionarySpent).toBe(60000);
    expect(mission.baseline.essentialCategoryIds).toEqual([food.id]);
  });
});

// [G6] 3 — completion is idempotent and pays one stable XP event.
describe('completeMission awards the completion event exactly once', () => {
  it('survives a double completion (re-render, race)', async () => {
    debit(50000, shopping.id, BASELINE_MONTH);
    await makeMission();
    await startMission(MISSION_ID);

    await Promise.all([completeMission(MISSION_ID), completeMission(MISSION_ID)]);
    const afterRace = await getMission(MISSION_ID);

    expect(afterRace.status).toBe(MISSION_STATUS.COMPLETED);
    expect(afterRace.history.filter((entry) => entry.status === MISSION_STATUS.COMPLETED)).toHaveLength(1);
    expect(await eventsFor(MISSION_ID)).toHaveLength(1);
    expect((await eventsFor(MISSION_ID))[0].action).toBe(COMPLETION_XP_ACTION);
    expect((await eventsFor(MISSION_ID))[0].xp).toBe(XP_SCHEDULE[COMPLETION_XP_ACTION]);
    expect(await totalXp()).toBe(XP_SCHEDULE[COMPLETION_XP_ACTION]);

    const repeated = await completeMission(MISSION_ID);
    expect(repeated.status).toBe(MISSION_STATUS.COMPLETED);
    expect(await eventsFor(MISSION_ID)).toHaveLength(1);
    expect(await totalXp()).toBe(XP_SCHEDULE[COMPLETION_XP_ACTION]);
  });

  it('derives the same event id from the mission id every time', () => {
    expect(completionEventId(MISSION_ID)).toBe(`mission:${MISSION_ID}:complete`);
    expect(completionEventId(MISSION_ID)).toBe(completionEventId(MISSION_ID));
  });
});

// [G6] 4 — pausing or abandoning keeps the row, baseline and history.
describe('pause and abandon never delete a mission', () => {
  it('keeps the mission row, baseline and progress after pause and abandon', async () => {
    debit(50000, shopping.id, BASELINE_MONTH);
    const created = await makeMission();
    await startMission(MISSION_ID);
    const paused = await pauseMission(MISSION_ID);

    expect(paused.status).toBe(MISSION_STATUS.PAUSED);
    expect(paused.history).toHaveLength(3);
    expect(paused.baseline).toEqual(created.baseline);
    expect(paused.progress).toEqual(created.progress);

    const abandoned = await abandonMission(MISSION_ID, { reason: 'changed my mind' });
    expect(abandoned.status).toBe(MISSION_STATUS.ABANDONED);
    expect(abandoned.history).toHaveLength(4);
    expect(abandoned.history.at(-1).reason).toBe('changed my mind');
    expect(abandoned.title).toBe(created.title);
    expect(abandoned.baseline).toEqual(created.baseline);

    const stored = await getMission(MISSION_ID);
    expect(stored).not.toBeNull();
    expect(stored.status).toBe(MISSION_STATUS.ABANDONED);
    expect((await listMissions()).map((mission) => mission.id)).toContain(MISSION_ID);
  });
});
