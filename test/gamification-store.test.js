import { describe, it, expect, beforeAll } from 'vitest';

const DB_NAME = 'spendly';
const LEGACY_VERSION = 1;
const UPGRADED_VERSION = 3; // bumped when src/db.js added the sync-layer stores (outbox, syncMeta, auth)
const LEGACY_STORES = ['expenses', 'categories'];
const GAMIFICATION_STORES = [
  'user_goals',
  'missions',
  'achievements',
  'user_achievements',
  'gamification_events',
  'streaks',
  'gamification_settings',
];
const API = ['getAll', 'put', 'remove', 'clear'];

const LEGACY_CATEGORY = { id: 'cat-food', name: 'Food', icon: 'food', color: '#ff8a3d', budget: 500000, order: 0 };
const LEGACY_EXPENSE = {
  id: 'exp-lunch', amount: 25000, type: 'debit', categoryId: 'cat-food', note: 'Lunch',
  date: 1700000000000, createdAt: 1700000000000,
};
const EVENT = { id: 'event-lunch-1', type: 'expense_logged', xp: 10, createdAt: 1700000000000 };

let db;
let gdb;

// Seed a v1-shaped database (expenses + categories only) before anything imports db.js,
// so the v1 -> v2 upgrade is exercised the way a real existing install hits it.
function seedLegacyDatabase() {
  return new Promise((resolve, reject) => {
    const req = indexedDB.open(DB_NAME, LEGACY_VERSION);
    req.onupgradeneeded = () => {
      LEGACY_STORES.forEach((s) => req.result.createObjectStore(s, { keyPath: 'id' }));
    };
    req.onerror = () => reject(req.error);
    req.onsuccess = () => {
      const conn = req.result;
      const tx = conn.transaction(LEGACY_STORES, 'readwrite');
      tx.objectStore('expenses').put(LEGACY_EXPENSE);
      tx.objectStore('categories').put(LEGACY_CATEGORY);
      tx.oncomplete = () => { conn.close(); resolve(); };
      tx.onerror = () => reject(tx.error);
    };
  });
}

function readDatabaseInfo() {
  return new Promise((resolve, reject) => {
    // No version argument: read the current version without ever triggering an upgrade.
    const req = indexedDB.open(DB_NAME);
    req.onerror = () => reject(req.error);
    req.onsuccess = () => {
      const conn = req.result;
      const info = { version: conn.version, names: [...conn.objectStoreNames] };
      conn.close();
      resolve(info);
    };
  });
}

beforeAll(async () => {
  await seedLegacyDatabase();
  db = await import('../src/db.js');
  gdb = await import('../src/gamification/store.js');
});

describe('[G1] schema upgrade', () => {
  it('bumps the database to v2 with the seven gamification stores', async () => {
    await db.getAll('expenses'); // first read opens the database and runs the migration
    const info = await readDatabaseInfo();
    expect(info.version).toBe(UPGRADED_VERSION);
    for (const store of GAMIFICATION_STORES) expect(info.names).toContain(store);
  });

  it('keeps the v1 expenses and categories stores and their data intact', async () => {
    expect(await db.getAll('expenses')).toEqual([LEGACY_EXPENSE]);
    expect(await db.getAll('categories')).toEqual([LEGACY_CATEGORY]);
  });
});

describe('[G1] empty gamification database', () => {
  it('returns empty arrays instead of throwing when no gamification data exists', async () => {
    for (const store of GAMIFICATION_STORES) {
      await expect(gdb.getAll(store)).resolves.toEqual([]);
    }
  });
});

describe('[G1] API shape', () => {
  it('exposes the same callable shape as src/db.js', () => {
    for (const name of API) {
      expect(typeof gdb[name]).toBe('function');
      expect(typeof db[name]).toBe('function');
    }
  });

  it('refuses stores outside the gamification set', async () => {
    await expect(gdb.getAll('expenses')).rejects.toThrow(/unknown gamification store/);
    expect(() => gdb.put('nope', { id: 'x' })).toThrow(/unknown gamification store/);
  });

  it('refuses writes with no caller-supplied id', () => {
    expect(() => gdb.put('gamification_events', { type: 'expense_logged' })).toThrow(/id/);
    expect(() => gdb.remove('gamification_events', null)).toThrow(/id/);
  });
});

describe('[G1] gamification_events ledger', () => {
  it('does not duplicate a row when the same event id is written twice', async () => {
    await gdb.put('gamification_events', EVENT);
    await gdb.put('gamification_events', EVENT);
    expect(await gdb.getAll('gamification_events')).toEqual([EVENT]);
  });

  it('keeps distinct event ids as separate rows', async () => {
    await gdb.put('gamification_events', { ...EVENT, id: 'event-lunch-2', xp: 5 });
    const events = await gdb.getAll('gamification_events');
    expect(events.map((e) => e.id).sort()).toEqual(['event-lunch-1', 'event-lunch-2']);
  });
});

describe('[G1] CRUD round-trip', () => {
  for (const store of GAMIFICATION_STORES) {
    it(`${store}: put, read back, remove`, async () => {
      await gdb.clear(store);
      const record = { id: `${store}-1`, value: 1 };
      await gdb.put(store, record);
      expect(await gdb.getAll(store)).toContainEqual(record);
      await gdb.remove(store, record.id);
      expect(await gdb.getAll(store)).toEqual([]);
    });
  }
});
