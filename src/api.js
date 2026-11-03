// Thin authenticated fetch wrapper for sync.js. Attaches the access token, and on a
// 401 tries exactly one refresh-and-retry before giving up (no refresh-loop risk).
import { loadSession, refreshAccessToken } from './utils/auth.js';

const API_BASE = import.meta.env.VITE_API_URL || '';

export async function apiFetch(path, options = {}) {
  const session = await loadSession();
  if (!session) throw new Error('not logged in');

  const go = (token) => fetch(`${API_BASE}${path}`, {
    ...options,
    headers: { ...options.headers, Authorization: `Bearer ${token}` },
  });

  let res = await go(session.access_token);
  if (res.status === 401) {
    const fresh = await refreshAccessToken();
    if (!fresh) throw new Error('session expired');
    res = await go(fresh);
  }
  if (!res.ok) throw new Error(`${path} failed (${res.status})`);
  return res.status === 204 ? null : res.json();
}

export const apiPost = (path, body) => apiFetch(path, {
  method: 'POST',
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify(body),
});

export const apiGet = (path) => apiFetch(path);
