// Offline-first sync: local writes are queued into the `outbox` store (see enqueue()
// below, called from store.js and gamification/store.js) and pushed to the backend on
// an interval / reconnect; remote changes are pulled since the last cursor and merged
// into local state/db the same way importData() already merges a backup file.
import * as db from './db.js';
import { apiGet, apiPost } from './api.js';
import { loggedIn } from './utils/auth.js';
import { state, applyRemoteRecord } from './store.js';
import { applyRemoteGamificationRecord } from './gamification/store.js';

const CURSOR_ID = 'cursor';
const SYNC_INTERVAL_MS = 15000;

// Called by a write path right after it enqueues the real db.js/gamification write -
// never awaited by the caller, so a slow/offline outbox push never blocks the UI.
export function enqueue(op, store, id, payload) {
  db.put('outbox', { id: `${store}:${id}:${Date.now()}`, op, store, recordId: id, payload, updatedAt: Date.now() });
}

async function getCursor() {
  const rows = await db.getAll('syncMeta');
  return rows.find((r) => r.id === CURSOR_ID)?.value ?? 0;
}

async function setCursor(value) {
  await db.put('syncMeta', { id: CURSOR_ID, value });
}

async function pushOutbox() {
  const outboxRows = await db.getAll('outbox');
  if (!outboxRows.length) return;
  const ops = outboxRows.map((r) => ({
    op: r.op, store: r.store, id: r.recordId, payload: r.payload, updated_at: r.updatedAt,
  }));
  await apiPost('/sync/push', { ops });
  // Only clear what we actually sent - a write queued mid-push stays for the next round.
  await Promise.all(outboxRows.map((r) => db.remove('outbox', r.id)));
}

async function pullRemote() {
  const since = await getCursor();
  const { rows, cursor } = await apiGet(`/sync/pull?since=${since}`);
  for (const row of rows) {
    if (row.store === 'expenses' || row.store === 'categories') {
      applyRemoteRecord(row.store, row.id, row.payload);
    } else {
      applyRemoteGamificationRecord(row.store, row.id, row.payload);
    }
  }
  if (rows.length) await setCursor(cursor);
}

export async function syncNow() {
  if (!loggedIn() || !navigator.onLine) return;
  try {
    await pushOutbox();
    await pullRemote();
  } catch (err) {
    console.error('sync failed', err);
  }
}

let timer = 0;

export function startSync() {
  if (timer) return;
  syncNow();
  timer = setInterval(syncNow, SYNC_INTERVAL_MS);
  addEventListener('online', syncNow);
}

export function stopSync() {
  clearInterval(timer);
  timer = 0;
  removeEventListener('online', syncNow);
}
