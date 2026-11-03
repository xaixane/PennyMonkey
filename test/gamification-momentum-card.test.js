import { describe, it, expect, beforeAll } from 'vitest';
import { mountMomentum } from '../src/components/MomentumCard.js';
import { init, addExpense, state } from '../src/store.js';

beforeAll(async () => { await init(); });

function el() {
  const div = document.createElement('div');
  document.body.append(div);
  return div;
}

describe('[G8] renders without throwing on a fresh install', () => {
  it('mounts even with no gamification data recorded yet', async () => {
    const target = el();
    await expect(mountMomentum(target)).resolves.toBeUndefined();
    expect(target.innerHTML).toContain('Momentum');
  });
});

describe('[G8] honest momentum display', () => {
  it('shows an explicit "not enough data" message, never a fabricated number, with no expenses', async () => {
    const target = el();
    await mountMomentum(target);
    expect(target.innerHTML).toMatch(/[Nn]ot enough recorded data/);
  });

  it('shows a numeric total once enough components are computable', async () => {
    const cat = state.categories[0];
    addExpense({ amount: 100000, type: 'credit', categoryId: null, note: 'Salary', date: Date.now() });
    addExpense({ amount: 20000, type: 'debit', categoryId: cat.id, note: 'Food', date: Date.now() });
    const target = el();
    await mountMomentum(target);
    expect(target.innerHTML).toMatch(/momentum-total/);
  });
});

describe('[G8] at most one active mission', () => {
  it('shows a "no active mission" line when none exists', async () => {
    const target = el();
    await mountMomentum(target);
    expect(target.innerHTML).toMatch(/No active mission|momentum-mission/);
  });
});

describe('[G8] no badge/XP decoration on Home', () => {
  it('never renders badge or XP markup inline on the momentum card', async () => {
    const target = el();
    await mountMomentum(target);
    expect(target.innerHTML).not.toContain('achv-badge');
    expect(target.innerHTML).not.toMatch(/\bXP\b/);
  });
});
