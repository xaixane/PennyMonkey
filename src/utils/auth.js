// Session storage: the JWT pair lives in IndexedDB's `auth` store (keyPath 'id'), one
// row keyed 'session' - same db.js pattern as everything else, not a separate concept.
import { getAll, put, remove } from '../db.js';

const API_BASE = import.meta.env.VITE_API_URL || '';
const SESSION_ID = 'session';

let cached; // in-memory mirror so sync reads (loggedIn(), api.js) don't need to await IndexedDB each time

export async function loadSession() {
  if (cached !== undefined) return cached;
  const rows = await getAll('auth');
  cached = rows.find((r) => r.id === SESSION_ID) ?? null;
  return cached;
}

async function saveSession(tokens) {
  cached = { id: SESSION_ID, ...tokens };
  await put('auth', cached);
}

export async function clearSession() {
  cached = null;
  await remove('auth', SESSION_ID);
}

export function loggedIn() {
  return !!cached;
}

async function request(path, body) {
  const res = await fetch(`${API_BASE}${path}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(data.detail || `${path} failed (${res.status})`);
  return data;
}

export async function register(email, password) {
  const tokens = await request('/auth/register', { email, password });
  await saveSession(tokens);
}

export async function login(email, password) {
  const tokens = await request('/auth/login', { email, password });
  await saveSession(tokens);
}

export async function logout() {
  await clearSession();
}

// Called by api.js on a 401: tries to refresh once, saves the new pair, returns the
// fresh access token - or clears the session and returns null if the refresh itself failed.
export async function refreshAccessToken() {
  const session = await loadSession();
  if (!session) return null;
  try {
    const tokens = await request('/auth/refresh', { refresh_token: session.refresh_token });
    await saveSession(tokens);
    return tokens.access_token;
  } catch (_) {
    await clearSession();
    return null;
  }
}
