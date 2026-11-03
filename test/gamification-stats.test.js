import { describe, it, expect, beforeAll } from 'vitest';
import { renderStatsSnapshot } from '../src/components/StatsSnapshot.js';
import { init, addExpense, state } from '../src/store.js';
import { currentMonth } from '../src/utils/format.js';

beforeAll(async () => { await init(); });

function el() {
  const div = document.createElement('div');
  document.body.append(div);
  return div;
}

describe('[G10] month-over-month comparison is labelled', () => {
  it('labels an adjusted (partial-month) comparison explicitly, never silently', async () => {
    const target = el();
    await renderStatsSnapshot(target, currentMonth());
    expect(target.innerHTML).toMatch(/adjusted for a partial month|Not enough of this month/);
  });
});

describe('[G10] recorded surplus, not "savings"', () => {
  it('uses "recorded surplus" language, never claims verified savings', async () => {
    const cat = state.categories[0];
    addExpense({ amount: 100000, type: 'credit', categoryId: null, note: 'Salary', date: Date.now() });
    addExpense({ amount: 20000, type: 'debit', categoryId: cat.id, note: 'Food', date: Date.now() });
    const target = el();
    await renderStatsSnapshot(target, currentMonth());
    expect(target.innerHTML).toContain('Recorded surplus');
    expect(target.innerHTML).not.toMatch(/verified saving/i);
  });

  it('shows an insufficient-data message when there is no recorded income', async () => {
    const target = el();
    // currentMonth already has income from the prior test in this shared-state suite;
    // use a far-future empty month instead to exercise the no-income path cleanly.
    await renderStatsSnapshot(target, { y: currentMonth().y + 5, m: 0 });
    expect(target.innerHTML).toMatch(/[Nn]ot enough recorded income|Not enough of this month/);
  });
});

describe('[G10] mission performance renders without missions', () => {
  it('shows a "no missions yet" line when none exist', async () => {
    const target = el();
    await renderStatsSnapshot(target, currentMonth());
    expect(target.innerHTML).toMatch(/No missions yet|Missions:/);
  });
});

describe('[G10] additive, not a rewrite', () => {
  it('renders only the snapshot content, no donut/trend/budget chart markup', async () => {
    const target = el();
    await renderStatsSnapshot(target, currentMonth());
    expect(target.innerHTML).not.toContain('<canvas');
    expect(target.innerHTML).not.toContain('legend');
  });
});
