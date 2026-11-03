// The user's display name, used in the greeting. Stored locally; no accounts involved.
const KEY = 'spendly-name-v1';

export const getName = () => { try { return localStorage.getItem(KEY) || ''; } catch (_) { return ''; } };

export function setName(name) {
  try { localStorage.setItem(KEY, name); } catch (_) { /* storage unavailable */ }
  dispatchEvent(new Event('namechange'));
}
