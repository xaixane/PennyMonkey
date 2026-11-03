import { describe, it, expect, beforeEach, vi } from 'vitest';
import * as db from '../src/db.js';
import { enqueue, syncNow } from '../src/sync.js';
import { clearSession, register } from '../src/utils/auth.js';
import { state as coreState } from '../src/store.js';

// Real IndexedDB (fake-indexeddb, see test/setup.js), mocked network only - the sync
// engine's own logic (outbox drain, cursor advance, remote merge) runs for real. Goes
// through the real register() flow (not a hand-crafted IndexedDB row) so it also
// exercises - and respects - auth.js's in-memory session cache correctly.
async function setSession() {
  vi.stubGlobal('fetch', vi.fn(async () => new Response(
    JSON.stringify({ access_token: 'at', refresh_token: 'rt', token_type: 'bearer' }),
    { status: 201 },
  )));
  await register('user@example.com', 'hunter2pass');
}

beforeEach(async () => {
  await clearSession();
  for (const row of await db.getAll('outbox')) await db.remove('outbox', row.id);
  for (const row of await db.getAll('syncMeta')) await db.remove('syncMeta', row.id);
  vi.restoreAllMocks();
  vi.stubGlobal('navigator', { onLine: true });
});

describe('enqueue()', () => {
  it('writes a queued op into the outbox store', async () => {
    enqueue('put', 'expenses', 'exp-1', { amount: 100 });
    await new Promise((r) => setTimeout(r, 350)); // db.js debounces writes 300ms
    const rows = await db.getAll('outbox');
    expect(rows).toHaveLength(1);
    expect(rows[0]).toMatchObject({ op: 'put', store: 'expenses', recordId: 'exp-1', payload: { amount: 100 } });
  });
});

describe('syncNow()', () => {
  it('does nothing when not logged in', async () => {
    const fetchSpy = vi.fn();
    vi.stubGlobal('fetch', fetchSpy);
    await syncNow();
    expect(fetchSpy).not.toHaveBeenCalled();
  });

  it('does nothing when offline', async () => {
    await setSession();
    vi.stubGlobal('navigator', { onLine: false });
    const fetchSpy = vi.fn();
    vi.stubGlobal('fetch', fetchSpy);
    await syncNow();
    expect(fetchSpy).not.toHaveBeenCalled();
  });

  it('pushes queued outbox ops, then clears them', async () => {
    await setSession();
    enqueue('put', 'expenses', 'exp-1', { amount: 100 });
    await new Promise((r) => setTimeout(r, 350));

    const pushBody = vi.fn();
    vi.stubGlobal('fetch', vi.fn(async (url, opts) => {
      if (String(url).includes('/sync/push')) { pushBody(JSON.parse(opts.body)); return new Response(JSON.stringify({ applied: 1, skipped: 0 }), { status: 200 }); }
      return new Response(JSON.stringify({ rows: [], cursor: 0 }), { status: 200 });
    }));

    await syncNow();
    expect(pushBody).toHaveBeenCalledWith({ ops: [{ op: 'put', store: 'expenses', id: 'exp-1', payload: { amount: 100 }, updated_at: expect.any(Number) }] });
    await new Promise((r) => setTimeout(r, 350)); // db.js debounces the outbox-clearing writes
    expect(await db.getAll('outbox')).toHaveLength(0);
  });

  it('merges a pulled expense into local state and advances the cursor', async () => {
    await setSession();
    vi.stubGlobal('fetch', vi.fn(async (url) => {
      if (String(url).includes('/sync/push')) return new Response(JSON.stringify({ applied: 0, skipped: 0 }), { status: 200 });
      return new Response(JSON.stringify({
        rows: [{ store: 'expenses', id: 'remote-1', payload: { amount: 500, type: 'debit', categoryId: 'c1', note: 'x', date: 1000 }, updated_at: 42 }],
        cursor: 42,
      }), { status: 200 });
    }));

    await syncNow();
    expect(coreState.expenses.find((e) => e.id === 'remote-1')).toMatchObject({ amount: 500 });

    await new Promise((r) => setTimeout(r, 350)); // db.js debounces the cursor write
    const cursorRow = (await db.getAll('syncMeta')).find((r) => r.id === 'cursor');
    expect(cursorRow.value).toBe(42);
  });

  it('a null payload removes the local record (tombstone)', async () => {
    await setSession();
    coreState.expenses.push({ id: 'to-delete', amount: 1, type: 'debit', categoryId: 'c1', note: '', date: 1 });
    vi.stubGlobal('fetch', vi.fn(async (url) => {
      if (String(url).includes('/sync/push')) return new Response(JSON.stringify({ applied: 0, skipped: 0 }), { status: 200 });
      return new Response(JSON.stringify({
        rows: [{ store: 'expenses', id: 'to-delete', payload: null, updated_at: 99 }],
        cursor: 99,
      }), { status: 200 });
    }));

    await syncNow();
    expect(coreState.expenses.find((e) => e.id === 'to-delete')).toBeUndefined();
  });
});
