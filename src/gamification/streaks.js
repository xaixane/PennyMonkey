// Streak tracking for the three streak types in the gamification spec §4.
//
// Every streak row lives in the `streaks` store (see ./store.js) under a fixed id
// equal to its type, and carries { current, best, lastCreditedLocalDate, history }.
// Streak days are keyed by the user's LOCAL calendar day: a transaction at 00:15
// local time must count for that local day even when UTC is still on the day before.
//
// Crediting is explicit. Nothing in this module runs on import or on app open, so
// simply opening the app never advances a streak — callers credit a day only when
// the user records a transaction, confirms a no-spend day, or finishes a review.
import { getAll, put } from './store.js';

export const STREAK_STORE = 'streaks';

// One row per streak type; the row id is the type itself.
export const STREAK_TYPES = Object.freeze({
  TRACKING: 'tracking',
  REVIEW: 'review',
  SAVINGS_HABIT: 'savings-habit',
});

// What produced a credit, kept on each history entry so the UI can explain it.
export const CREDIT_SOURCES = Object.freeze({
  TRANSACTION: 'transaction',
  REVIEW: 'review',
  NO_SPEND: 'no-spend',
  SAVINGS_ACTION: 'savings-action',
});

const STREAK_TYPE_VALUES = Object.values(STREAK_TYPES);
const CREDIT_SOURCE_VALUES = new Set(Object.values(CREDIT_SOURCES));

const LOCAL_DATE_KEY = /^\d{4}-\d{2}-\d{2}$/;
const MS_PER_DAY = 24 * 60 * 60 * 1000;
const INITIAL_COUNT = 0;

function assertStreakType(streakType) {
  if (!STREAK_TYPE_VALUES.includes(streakType)) {
    throw new Error(`unknown streak type: ${streakType}`);
  }
}

function assertCreditSource(source) {
  if (!CREDIT_SOURCE_VALUES.has(source)) {
    throw new Error(`unknown streak credit source: ${source}`);
  }
}

// "YYYY-MM-DD" from the date's LOCAL fields (never toISOString, which is UTC).
export function localDateKey(when = Date.now()) {
  const date = when instanceof Date ? when : new Date(when);
  if (Number.isNaN(date.getTime())) throw new TypeError('invalid date for streak day');
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

// Whole days since the epoch for a local-date key. Built from UTC parts on purpose:
// the key is a civil date, so this is immune to DST shifts and timezone offsets.
function localDayNumber(dateKey) {
  if (typeof dateKey !== 'string' || !LOCAL_DATE_KEY.test(dateKey)) {
    throw new Error(`invalid local date key: ${dateKey}`);
  }
  const [year, month, day] = dateKey.split('-').map(Number);
  const utc = Date.UTC(year, month - 1, day);
  const check = new Date(utc);
  if (
    check.getUTCFullYear() !== year ||
    check.getUTCMonth() !== month - 1 ||
    check.getUTCDate() !== day
  ) {
    throw new Error(`invalid local date key: ${dateKey}`);
  }
  return Math.floor(utc / MS_PER_DAY);
}

// Accept either a "YYYY-MM-DD" local key or anything Date can parse (timestamp/Date).
function resolveLocalDateKey(when) {
  return typeof when === 'string' && LOCAL_DATE_KEY.test(when) ? when : localDateKey(when);
}

function createStreak(streakType) {
  return {
    id: streakType,
    current: INITIAL_COUNT,
    best: INITIAL_COUNT,
    lastCreditedLocalDate: null,
    history: [],
  };
}

function normalizeStreak(streakType, row) {
  if (!row) return createStreak(streakType);
  return {
    id: streakType,
    current: Number.isInteger(row.current) && row.current > 0 ? row.current : 0,
    best: Number.isInteger(row.best) && row.best > 0 ? row.best : 0,
    lastCreditedLocalDate: row.lastCreditedLocalDate ?? null,
    history: Array.isArray(row.history) ? row.history : [],
  };
}

// Serialize credits per streak type so two calls racing on the same day cannot both
// read the pre-credit row and advance `current` twice.
const creditLocks = new Map();

function withStreakLock(streakType, task) {
  const previous = creditLocks.get(streakType) ?? Promise.resolve();
  const run = previous.then(task);
  const tail = run.catch(() => {});
  creditLocks.set(streakType, tail);
  return run.finally(() => {
    if (creditLocks.get(streakType) === tail) creditLocks.delete(streakType);
  });
}

async function readStreak(streakType) {
  const rows = await getAll(STREAK_STORE);
  return normalizeStreak(streakType, rows.find((row) => row.id === streakType));
}

export function getStreak(streakType) {
  assertStreakType(streakType);
  return readStreak(streakType);
}

// All three rows as a record keyed by streak type, so callers always get every
// streak even before any of them has been credited.
export async function getAllStreaks() {
  const rows = await getAll(STREAK_STORE);
  return Object.fromEntries(
    STREAK_TYPE_VALUES.map((streakType) => [
      streakType,
      normalizeStreak(streakType, rows.find((row) => row.id === streakType)),
    ]),
  );
}

// Credit one local day to a streak. Idempotent per local day: crediting the same
// day again (duplicate transaction, edit, import, re-confirm) is a no-op, and a
// day older than the last credit is ignored rather than rewritten retroactively.
// A gap of more than one local day starts a new run; `best` and `history` are
// append-only/max-only and are never reduced.
export function creditDay(streakType, when = Date.now(), { source = CREDIT_SOURCES.TRANSACTION } = {}) {
  assertStreakType(streakType);
  assertCreditSource(source);
  const dateKey = resolveLocalDateKey(when);
  const creditedDay = localDayNumber(dateKey);

  return withStreakLock(streakType, async () => {
    const streak = await readStreak(streakType);
    const { lastCreditedLocalDate } = streak;

    if (lastCreditedLocalDate !== null) {
      const dayDelta = creditedDay - localDayNumber(lastCreditedLocalDate);
      if (dayDelta <= 0) return streak;
      streak.current = dayDelta === 1 ? streak.current + 1 : 1;
    } else {
      streak.current = 1;
    }

    streak.best = Math.max(streak.best, streak.current);
    streak.lastCreditedLocalDate = dateKey;
    streak.history = [...streak.history, { localDate: dateKey, source, creditedAt: Date.now() }];

    await put(STREAK_STORE, streak);
    return streak;
  });
}

// A day with no spending counts for the tracking streak when the user confirms it.
// The user never has to invent a transaction; the credit is explicitly marked
// `no-spend` in history so the UI can explain it.
export function confirmNoSpendDay(when = Date.now()) {
  return creditDay(STREAK_TYPES.TRACKING, when, { source: CREDIT_SOURCES.NO_SPEND });
}
