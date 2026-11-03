import { describe, it, expect, beforeAll } from 'vitest';
import * as db from '../src/db.js';
import {
  state, init, addExpense, deleteExpense, addCategory, setBudget, catById,
  monthExpenses, monthSummary, setFilter, filterActive, importData, goToMonth, moveMonth,
} from '../src/store.js';

// store.js keeps one module-level `state` singleton (by design — the whole app reads it live),
// so these tests share state and run in a meaningful order rather than resetting between each.
beforeAll(async () => {
  await init();
});

describe('init()', () => {
  it('seeds the seven default categories on an empty database', () => {
    expect(state.categories).toHaveLength(7);
    expect(state.categories.map((c) => c.name)).toEqual(
      expect.arrayContaining(['Food', 'Transport', 'Shopping', 'Bills', 'Health', 'Entertainment', 'Other']),
    );
  });
  it('gives every default category a real icon key, not legacy emoji', () => {
    for (const c of state.categories) expect(c.icon).toMatch(/^[a-z]+$/);
  });
});

describe('addExpense', () => {
  it('pushes the expense, newest first, and keeps the amount/type/note as given', () => {
    const before = state.expenses.length;
    const cat = state.categories[0];
    const e = addExpense({ amount: 5000, type: 'debit', categoryId: cat.id, note: ' Lunch ', date: Date.now() });
    expect(state.expenses).toHaveLength(before + 1);
    expect(state.expenses[0]).toBe(e); // newest-first
    expect(e.note).toBe('Lunch'); // trimmed
    expect(e.id).toBeTruthy();
  });

  it('allows a null categoryId (credit transactions have no category)', () => {
    const e = addExpense({ amount: 90000, type: 'credit', categoryId: null, note: 'Salary', date: Date.now() });
    expect(e.categoryId).toBeNull();
    expect(catById(e.categoryId)).toBeUndefined(); // callers fall back to a placeholder, not store's job
  });

  it('clears a narrowing filter when the new expense would otherwise be hidden by it', () => {
    // Regression test: a filter left on made a just-added expense vanish from every list,
    // which looked exactly like the data never saved.
    setFilter({ type: 'credit' });
    expect(filterActive()).toBe(true);
    const cat = state.categories[0];
    addExpense({ amount: 1000, type: 'debit', categoryId: cat.id, note: 'Coffee', date: Date.now() });
    expect(state.filter.type).toBe('all');
    expect(state.filter.cats).toBeNull();
    expect(filterActive()).toBe(false);
  });

  it('leaves a filter alone when the new expense already matches it', () => {
    setFilter({ type: 'debit' });
    const cat = state.categories[0];
    addExpense({ amount: 1000, type: 'debit', categoryId: cat.id, note: 'Snack', date: Date.now() });
    expect(state.filter.type).toBe('debit'); // untouched — it already passed
    setFilter({ type: 'all', cats: null }); // reset for later tests
  });
});

describe('deleteExpense', () => {
  it('removes the expense from state', () => {
    const cat = state.categories[0];
    const e = addExpense({ amount: 1, type: 'debit', categoryId: cat.id, note: 'temp', date: Date.now() });
    const before = state.expenses.length;
    deleteExpense(e.id);
    expect(state.expenses).toHaveLength(before - 1);
    expect(state.expenses.find((x) => x.id === e.id)).toBeUndefined();
  });
  it('is a no-op for an id that does not exist', () => {
    const before = state.expenses.length;
    deleteExpense('not-a-real-id');
    expect(state.expenses).toHaveLength(before);
  });
});

describe('addCategory', () => {
  it('creates a category with a non-grey colour and null budget', () => {
    const c = addCategory({ name: 'Pets', icon: 'home', color: '#888' }); // '#888' is a legacy grey, should be replaced
    expect(c.name).toBe('Pets');
    expect(c.color).not.toBe('#888');
    expect(c.budget).toBeNull();
    expect(state.categories).toContainEqual(c);
  });
});

describe('setBudget', () => {
  it('sets and clears a category budget', () => {
    const cat = state.categories.find((c) => c.name === 'Pets');
    setBudget(cat.id, 500000);
    expect(catById(cat.id).budget).toBe(500000);
    setBudget(cat.id, null);
    expect(catById(cat.id).budget).toBeNull();
  });
  it('is a no-op for an unknown category id', () => {
    expect(() => setBudget('nope', 100)).not.toThrow();
  });
});

describe('filtering', () => {
  it('monthExpenses honours an active type filter', () => {
    setFilter({ type: 'debit' });
    const all = monthExpenses();
    expect(all.every((e) => e.type === 'debit')).toBe(true);
    setFilter({ type: 'all' });
  });
  it('monthExpenses honours an active category filter', () => {
    const cat = state.categories[0];
    setFilter({ cats: new Set([cat.id]) });
    const all = monthExpenses();
    expect(all.every((e) => e.categoryId === cat.id)).toBe(true);
    setFilter({ cats: null });
  });
  it('monthSummary respects the same filter and month scoping as monthExpenses', () => {
    setFilter({ type: 'credit' });
    const s = monthSummary();
    expect(s.debit).toBe(0); // nothing is debit once filtered to credit-only
    setFilter({ type: 'all' });
  });
});

describe('goToMonth / moveMonth', () => {
  it('goToMonth is a no-op for the same month', () => {
    const start = state.month;
    const dirBefore = state.dir;
    goToMonth(start);
    expect(state.month).toEqual(start);
    expect(state.dir).toBe(dirBefore); // unchanged — nothing happened
  });
  it('goToMonth to a different month sets dir to the right direction', () => {
    const start = state.month;
    goToMonth({ y: start.y, m: start.m === 0 ? 1 : start.m - 1 });
    expect(state.dir).toBe(start.m === 0 ? 1 : -1);
    goToMonth(start); // restore
  });
  it('moveMonth shifts relative to the current month and records direction', () => {
    const start = state.month;
    moveMonth(1);
    expect(state.dir).toBe(1);
    moveMonth(-1);
    expect(state.dir).toBe(-1);
    expect(state.month).toEqual(start);
  });
});

describe('importData', () => {
  it('adds only expenses not already present (by id), dedup-safe for re-imports', () => {
    const cat = state.categories[0];
    const freshExpense = { id: 'import-test-1', amount: 1234, type: 'debit', categoryId: cat.id, note: 'Imported', date: Date.now(), createdAt: Date.now() };
    const added1 = importData({ categories: [], expenses: [freshExpense] });
    expect(added1).toBe(1);
    expect(state.expenses.some((e) => e.id === 'import-test-1')).toBe(true);

    const added2 = importData({ categories: [], expenses: [freshExpense] }); // re-import the same file
    expect(added2).toBe(0); // nothing new — no duplicate created
  });
  it('adds categories not already present, by id', () => {
    const newCat = { id: 'import-cat-1', name: 'Imported Cat', icon: 'gift', color: '#123456', budget: null, order: 99 };
    importData({ categories: [newCat], expenses: [] });
    expect(state.categories.some((c) => c.id === 'import-cat-1')).toBe(true);
  });
  it('tolerates a malformed/empty payload', () => {
    expect(() => importData({})).not.toThrow();
    expect(() => importData(undefined)).not.toThrow();
  });
});

// Integration: the debounced IndexedDB writer actually persists what the store mutates.
describe('persistence (store -> db.js -> IndexedDB)', () => {
  it('an added expense is readable back from IndexedDB after the write debounce flushes', async () => {
    const cat = state.categories[0];
    const e = addExpense({ amount: 7777, type: 'debit', categoryId: cat.id, note: 'Persisted', date: Date.now() });
    await new Promise((r) => setTimeout(r, 400)); // db.js debounces writes by 300ms
    const all = await db.getAll('expenses');
    expect(all.some((x) => x.id === e.id && x.note === 'Persisted')).toBe(true);
  });
});
