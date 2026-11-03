import { describe, it, expect, beforeEach, afterAll } from 'vitest';
import { clear } from '../src/gamification/store.js';
import {
  STREAK_TYPES,
  CREDIT_SOURCES,
  STREAK_STORE,
  localDateKey,
  getStreak,
  getAllStreaks,
  creditDay,
  confirmNoSpendDay,
} from '../src/gamification/streaks.js';

const { TRACKING, REVIEW, SAVINGS_HABIT } = STREAK_TYPES;
const ORIGINAL_TZ = process.env.TZ;

function restoreTimezone() {
  if (ORIGINAL_TZ === undefined) delete process.env.TZ;
  else process.env.TZ = ORIGINAL_TZ;
}

async function inTimezone(timezone, run) {
  process.env.TZ = timezone;
  try {
    return await run();
  } finally {
    restoreTimezone();
  }
}

beforeEach(async () => {
  await clear(STREAK_STORE);
});

afterAll(() => {
  restoreTimezone();
});

describe('[G4] consecutive days and gaps', () => {
  it('extends the current streak on consecutive local days', async () => {
    expect((await creditDay(TRACKING, '2024-03-01')).current).toBe(1);
    expect((await creditDay(TRACKING, '2024-03-02')).current).toBe(2);
    const streak = await creditDay(TRACKING, '2024-03-03');

    expect(streak.current).toBe(3);
    expect(streak.best).toBe(3);
    expect(streak.lastCreditedLocalDate).toBe('2024-03-03');
    expect(streak.history.map((entry) => entry.localDate)).toEqual([
      '2024-03-01',
      '2024-03-02',
      '2024-03-03',
    ]);
  });

  it('resets current after a gap of more than one day but keeps best and history', async () => {
    await creditDay(TRACKING, '2024-03-01');
    await creditDay(TRACKING, '2024-03-02');
    await creditDay(TRACKING, '2024-03-03');
    const afterGap = await creditDay(TRACKING, '2024-03-06');

    expect(afterGap.current).toBe(1);
    expect(afterGap.best).toBe(3);
    expect(afterGap.lastCreditedLocalDate).toBe('2024-03-06');
    expect(afterGap.history).toHaveLength(4);
    expect(afterGap.history.map((entry) => entry.localDate)).toContain('2024-03-03');
  });

  it('treats exactly one missed day as a break and a same-day repeat as a no-op', async () => {
    await creditDay(REVIEW, '2024-04-01');
    await creditDay(REVIEW, '2024-04-02');
    const repeat = await creditDay(REVIEW, '2024-04-02');
    expect(repeat.current).toBe(2);
    expect(repeat.history).toHaveLength(2);

    const afterMissedDay = await creditDay(REVIEW, '2024-04-04');
    expect(afterMissedDay.current).toBe(1);
    expect(afterMissedDay.best).toBe(2);
  });

  it('ignores a credit dated before the last credited day instead of rewriting history', async () => {
    await creditDay(SAVINGS_HABIT, '2024-05-10');
    const stale = await creditDay(SAVINGS_HABIT, '2024-05-08');

    expect(stale.current).toBe(1);
    expect(stale.lastCreditedLocalDate).toBe('2024-05-10');
    expect(stale.history).toHaveLength(1);
  });

  it('keeps the three streak types independent', async () => {
    await creditDay(TRACKING, '2024-06-01');
    await creditDay(REVIEW, '2024-06-01');
    await confirmNoSpendDay('2024-06-02');

    const all = await getAllStreaks();
    expect(all[TRACKING].current).toBe(2);
    expect(all[REVIEW].current).toBe(1);
    expect(all[SAVINGS_HABIT].current).toBe(0);
  });
});

describe('[G4] no-spend days and idempotent credit', () => {
  it('does not credit a streak just by opening or reading the app', async () => {
    const opened = await getStreak(TRACKING);
    expect(opened.current).toBe(0);
    expect(opened.lastCreditedLocalDate).toBeNull();
    expect(opened.history).toEqual([]);

    await getAllStreaks();
    expect((await getStreak(TRACKING)).current).toBe(0);
  });

  it('counts a confirmed no-spend day toward the tracking streak', async () => {
    const streak = await confirmNoSpendDay('2024-07-04');

    expect(streak.current).toBe(1);
    expect(streak.lastCreditedLocalDate).toBe('2024-07-04');
    expect(streak.history).toEqual([
      expect.objectContaining({ localDate: '2024-07-04', source: CREDIT_SOURCES.NO_SPEND }),
    ]);
  });

  it('credits the same local day only once, whatever the source', async () => {
    await creditDay(TRACKING, '2024-07-10');
    await creditDay(TRACKING, '2024-07-10'); // duplicate transaction or import edit
    await confirmNoSpendDay('2024-07-10'); // re-confirmation of the same day

    const streak = await getStreak(TRACKING);
    expect(streak.current).toBe(1);
    expect(streak.best).toBe(1);
    expect(streak.history).toHaveLength(1);
  });

  it('serializes concurrent credits for the same day', async () => {
    await Promise.all([creditDay(TRACKING, '2024-07-15'), creditDay(TRACKING, '2024-07-15')]);

    const streak = await getStreak(TRACKING);
    expect(streak.current).toBe(1);
    expect(streak.history).toHaveLength(1);
  });
});

describe('[G4] local calendar day across UTC boundaries', () => {
  it('keys a near-midnight timestamp by the local day, not the UTC day', async () => {
    await inTimezone('Asia/Kolkata', () => {
      const justAfterLocalMidnight = new Date('2024-01-14T18:30:00.000Z'); // 00:00 IST, 15 Jan

      expect(justAfterLocalMidnight.toISOString().slice(0, 10)).toBe('2024-01-14');
      expect(localDateKey(justAfterLocalMidnight)).toBe('2024-01-15');
    });
  });

  it('credits a transaction near local midnight to the correct local day', async () => {
    await inTimezone('Asia/Kolkata', async () => {
      const justBeforeLocalMidnight = new Date('2024-01-15T18:29:00.000Z'); // 23:59 IST, 15 Jan
      const justAfterLocalMidnight = new Date('2024-01-15T18:31:00.000Z'); // 00:01 IST, 16 Jan

      const first = await creditDay(TRACKING, justBeforeLocalMidnight);
      expect(first.lastCreditedLocalDate).toBe('2024-01-15');

      const second = await creditDay(TRACKING, justAfterLocalMidnight);
      expect(second.lastCreditedLocalDate).toBe('2024-01-16');
      expect(second.current).toBe(2);
    });
  });

  it('counts consecutive days correctly across a daylight-saving change', async () => {
    await inTimezone('America/New_York', async () => {
      // 2024-03-10 is the US spring-forward day: only 23 wall-clock hours long.
      await creditDay(REVIEW, '2024-03-09');
      const streak = await creditDay(REVIEW, '2024-03-10');

      expect(streak.current).toBe(2);
      expect(streak.best).toBe(2);
    });
  });
});

describe('[G4] explicit errors', () => {
  it('rejects an unknown streak type', () => {
    expect(() => creditDay('shopping', '2024-08-01')).toThrow('unknown streak type');
  });

  it('rejects an invalid local date key', () => {
    expect(() => creditDay(TRACKING, '2024-02-31')).toThrow('invalid local date key');
    expect(() => creditDay(TRACKING, 'not-a-date')).toThrow('invalid date');
  });
});
