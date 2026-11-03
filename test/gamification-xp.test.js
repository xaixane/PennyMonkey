import { describe, it, expect, beforeEach } from 'vitest';
import * as xp from '../src/gamification/xp.js';
import { getAll, clear } from '../src/gamification/store.js';

const EVENTS_STORE = 'gamification_events';
const EXPECTED_PUBLIC_API = [
  'LEVEL_TIERS',
  'MAX_LEVEL',
  'XP_PER_LEVEL',
  'XP_SCHEDULE',
  'awardXp',
  'levelForXp',
  'levelInfo',
  'totalXp',
];

beforeEach(async () => {
  await clear(EVENTS_STORE);
});

describe('[G3] idempotent XP ledger', () => {
  it('writes exactly one gamification_events row per event id', async () => {
    await xp.awardXp('event-daily-2026-11-03', 'dailyReview');
    expect(await getAll(EVENTS_STORE)).toHaveLength(1);

    await xp.awardXp('event-daily-2026-11-03', 'dailyReview');
    const rows = await getAll(EVENTS_STORE);
    expect(rows).toHaveLength(1);
    expect(rows[0]).toEqual({ id: 'event-daily-2026-11-03', action: 'dailyReview', xp: 10 });
  });

  it('does not double the total when the same event is awarded twice', async () => {
    await xp.awardXp('event-weekly-2026-11-02', 'weeklyReview');
    const once = await xp.totalXp();
    await xp.awardXp('event-weekly-2026-11-02', 'weeklyReview');
    expect(await xp.totalXp()).toBe(once);
    expect(once).toBe(30);
  });

  it('sums distinct event rows for totalXp', async () => {
    await xp.awardXp('event-a', 'dailyReview');
    await xp.awardXp('event-b', 'weeklyReview');
    await xp.awardXp('event-c', 'createBudget');
    expect(await xp.totalXp()).toBe(10 + 30 + 25);
  });
});

describe('[G3] levels from a configurable threshold table', () => {
  it('covers the spec §7 boundaries', () => {
    expect(xp.levelForXp(0)).toBe(1);
    expect(xp.levelForXp(xp.XP_PER_LEVEL * 3 - 1)).toBe(3);
    expect(xp.levelForXp(xp.XP_PER_LEVEL * 3)).toBe(4);
    expect(xp.levelForXp(xp.XP_PER_LEVEL * 6)).toBe(7);
    expect(xp.levelForXp(xp.XP_PER_LEVEL * 10)).toBe(11);
    expect(xp.levelForXp(xp.XP_PER_LEVEL * 15)).toBe(16);
    expect(xp.levelForXp(xp.XP_PER_LEVEL * 20)).toBe(21);
    expect(xp.levelForXp(xp.XP_PER_LEVEL * 500)).toBe(21);
  });

  it('maps levels onto the identity names as a data table', () => {
    expect(xp.levelInfo(0).name).toBe('Money Rookie');
    expect(xp.levelInfo(xp.XP_PER_LEVEL * 3).name).toBe('Habit Builder');
    expect(xp.levelInfo(xp.XP_PER_LEVEL * 6).name).toBe('Budget Strategist');
    expect(xp.levelInfo(xp.XP_PER_LEVEL * 10).name).toBe('Savings Specialist');
    expect(xp.levelInfo(xp.XP_PER_LEVEL * 15).name).toBe('Financial Architect');
    expect(xp.levelInfo(xp.XP_PER_LEVEL * 20).name).toBe('PennyMonkey Elite');
    expect(Array.isArray(xp.LEVEL_TIERS)).toBe(true);
  });

  it('reports progress toward the next level', () => {
    const info = xp.levelInfo(xp.XP_PER_LEVEL * 3 + 40);
    expect(info).toMatchObject({
      xp: 340,
      level: 4,
      name: 'Habit Builder',
      nextLevelXp: 400,
      xpToNextLevel: 60,
    });
    expect(xp.levelInfo(xp.XP_PER_LEVEL * xp.MAX_LEVEL).xpToNextLevel).toBe(0);
  });

  it('derives the level from the ledger total', async () => {
    await xp.awardXp('mission-1', 'savingsMission');
    await xp.awardXp('mission-2', 'savingsMission');
    await xp.awardXp('mission-3', 'savingsMission');
    const total = await xp.totalXp();
    expect(total).toBe(300);
    expect(xp.levelInfo(total)).toMatchObject({ level: 4, name: 'Habit Builder' });
  });
});

describe('[G3] XP schedule is named constants', () => {
  it('matches the illustrative schedule in spec §7', () => {
    expect(xp.XP_SCHEDULE).toMatchObject({
      dailyReview: 10,
      weeklyReview: 30,
      createBudget: 25,
      savingsMission: 100,
      budgetAdherence: 50,
      monthlyReview: 75,
      savingsMilestone: 100,
    });
    expect(Object.isFrozen(xp.XP_SCHEDULE)).toBe(true);
  });

  it('writes the scheduled amount for each action', async () => {
    const row = await xp.awardXp('budget-1', 'createBudget');
    expect(row.xp).toBe(xp.XP_SCHEDULE.createBudget);
    expect(await xp.totalXp()).toBe(xp.XP_SCHEDULE.createBudget);
  });
});

describe('[G3] public API exposes discrete actions only', () => {
  it('exports no per-transaction or per-rupee entry point', () => {
    expect(Object.keys(xp).sort()).toEqual(EXPECTED_PUBLIC_API);
    expect(xp.awardXp).toHaveLength(2);
  });

  it('rejects arbitrary amounts, unknown actions and missing event ids', async () => {
    await expect(xp.awardXp('event-1', 25)).rejects.toThrow('unknown XP action');
    await expect(xp.awardXp('event-1', 'spendRupees')).rejects.toThrow('unknown XP action');
    await expect(xp.awardXp('', 'dailyReview')).rejects.toThrow('event id');
    await expect(xp.awardXp('  ', 'dailyReview')).rejects.toThrow('event id');
    expect(await xp.totalXp()).toBe(0);
  });

  it('rejects invalid XP totals instead of guessing a level', () => {
    expect(() => xp.levelForXp(-1)).toThrow(TypeError);
    expect(() => xp.levelForXp('100')).toThrow(TypeError);
    expect(() => xp.levelInfo(Number.NaN)).toThrow(TypeError);
  });
});
