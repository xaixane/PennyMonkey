// Gamification data layer: the same promise-wrapper + debounced write queue shape as
// src/db.js, over the gamification object stores in the shared `spendly` database.
//
// `gamification_events` is a reward ledger. Every store is keyed by `id`, and callers
// supply that id, so putting the same event id twice replaces one row instead of
// appending a duplicate. XP/streak/badge logic builds its idempotency on that.
import { open, GAMIFICATION_STORES } from '../db.js';
import { enqueue as enqueueSync } from '../sync.js';

const WRITE_DELAY_MS = 300;
const PUT = 'put';
const DELETE = 'delete';
const STORE_NAMES = new Set(GAMIFICATION_STORES);

let queue = [];
let timer = 0;
let flushing = null;

function assertStore(store) {
  if (!STORE_NAMES.has(store)) throw new Error(`unknown gamification store: ${store}`);
}

function assertKey(store, key) {
  if (key === undefined || key === null) throw new Error(`${store} needs a caller-supplied id`);
}

async function writeBatch(ops) {
  let db;
  try {
    db = await open();
  } catch (err) {
    ops.forEach((op) => op.reject(err));
    throw err;
  }
  const stores = [...new Set(ops.map((op) => op.store))];
  return new Promise((resolve, reject) => {
    const fail = (err) => {
      ops.forEach((op) => op.reject(err));
      reject(err);
    };
    let tx;
    try {
      tx = db.transaction(stores, 'readwrite');
      for (const op of ops) {
        const os = tx.objectStore(op.store);
        op.kind === PUT ? os.put(op.value) : os.delete(op.value);
      }
    } catch (err) {
      fail(err);
      return;
    }
    tx.oncomplete = () => { ops.forEach((op) => op.resolve()); resolve(); };
    tx.onerror = () => fail(tx.error ?? new Error('gamification write aborted'));
    tx.onabort = () => fail(tx.error ?? new Error('gamification write aborted'));
  });
}

// Write every queued op now. Reads call this first so a queued put is visible to the
// next read, and callers can await it when a write must be durable.
export async function flush() {
  if (flushing) await flushing.catch(() => {});
  if (timer) { clearTimeout(timer); timer = 0; }
  if (!queue.length) return;
  const ops = queue;
  queue = [];
  flushing = writeBatch(ops);
  try {
    await flushing;
  } finally {
    flushing = null;
  }
}

function schedule() {
  if (timer) return;
  timer = setTimeout(() => {
    timer = 0;
    flush().catch((err) => console.error('gamification persist failed', err));
  }, WRITE_DELAY_MS);
}

function enqueue(kind, store, value) {
  let resolve;
  let reject;
  const settled = new Promise((res, rej) => { resolve = res; reject = rej; });
  // Fire-and-forget callers (the db.js style) must not trip an unhandled rejection;
  // callers that await the returned promise still see the error.
  settled.catch(() => {});
  queue.push({ kind, store, value, resolve, reject });
  schedule();
  return settled;
}

export async function getAll(store) {
  assertStore(store);
  await flush();
  const db = await open();
  return new Promise((resolve, reject) => {
    const r = db.transaction(store).objectStore(store).getAll();
    r.onsuccess = () => resolve(r.result);
    r.onerror = () => reject(r.error);
  });
}

export function put(store, val) {
  assertStore(store);
  assertKey(store, val?.id);
  enqueueSync('put', store, val.id, val);
  return enqueue(PUT, store, val);
}

export function remove(store, id) {
  assertStore(store);
  assertKey(store, id);
  enqueueSync('delete', store, id, null);
  return enqueue(DELETE, store, id);
}

// Merge one record pulled from the backend into a gamification store - same
// last-write-wins overwrite-by-id as store.js's applyRemoteRecord. `payload === null`
// means it was deleted on another device. Writes locally only (bypasses the public
// put/remove above) so an incoming pull doesn't re-enqueue itself back into the outbox.
export async function applyRemoteGamificationRecord(store, id, payload) {
  if (!STORE_NAMES.has(store)) return; // backend may carry stores this build doesn't know
  if (payload === null) { assertKey(store, id); await enqueue(DELETE, store, id); }
  else { const val = { ...payload, id }; assertKey(store, val.id); await enqueue(PUT, store, val); }
}

// Empty a store. Pending writes are flushed first so they can't reappear afterwards.
export async function clear(store) {
  assertStore(store);
  await flush();
  const db = await open();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(store, 'readwrite');
    tx.objectStore(store).clear();
    const fail = () => reject(tx.error ?? new Error('gamification clear aborted'));
    tx.oncomplete = () => resolve();
    tx.onerror = fail;
    tx.onabort = fail;
  });
}

// Don't lose the pending batch when the app is backgrounded/closed.
const flushOnHide = () => { flush().catch((err) => console.error('gamification persist failed', err)); };
addEventListener('visibilitychange', () => { if (document.visibilityState === 'hidden') flushOnHide(); });
addEventListener('pagehide', flushOnHide);
