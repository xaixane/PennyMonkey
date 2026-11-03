import { describe, it, expect } from 'vitest';
import {
  groupInt, compactRupees, money, moneyCompact, monthLabel, monthName, monthShort,
  dayLabel, currentMonth, shiftMonth, inMonth, esc, toMinor, relDay, atDay,
} from '../src/utils/format.js';

describe('groupInt (Indian digit grouping)', () => {
  it('leaves 3 or fewer digits alone', () => {
    expect(groupInt('5')).toBe('5');
    expect(groupInt('450')).toBe('450');
  });
  it('groups in pairs after the first three digits', () => {
    expect(groupInt('124816')).toBe('1,24,816');
    expect(groupInt('1000')).toBe('1,000');
    expect(groupInt('10000000')).toBe('1,00,00,000');
  });
});

describe('compactRupees', () => {
  it('formats thousands/lakhs/crores', () => {
    expect(compactRupees(500)).toBe('500');
    expect(compactRupees(12500)).toBe('12.5k');
    expect(compactRupees(125000)).toBe('1.25L');
    expect(compactRupees(24000000)).toBe('2.4Cr');
  });
});

describe('money (minor units -> display string)', () => {
  it('formats whole rupees without a decimal', () => {
    expect(money(45000)).toBe('₹450');
  });
  it('keeps the paise when there is a fraction', () => {
    expect(money(45050)).toBe('₹450.50');
  });
  it('prefixes a minus sign for negative amounts', () => {
    expect(money(-4500)).toBe('−₹45');
  });
  it('adds a plus sign only when asked and the amount is positive', () => {
    expect(money(4500, { sign: true })).toBe('+₹45');
    expect(money(0, { sign: true })).toBe('₹0');
  });
});

describe('moneyCompact', () => {
  it('combines the symbol with the compact form', () => {
    expect(moneyCompact(125000000)).toBe('₹12.5L');
  });
});

describe('month helpers', () => {
  it('monthLabel / monthName / monthShort', () => {
    expect(monthLabel({ y: 2026, m: 10 })).toBe('November 2026');
    expect(monthName({ m: 0 })).toBe('January');
    expect(monthShort(11)).toBe('Dec');
  });
  it('shiftMonth wraps across year boundaries both ways', () => {
    expect(shiftMonth({ y: 2026, m: 11 }, 1)).toEqual({ y: 2027, m: 0 });
    expect(shiftMonth({ y: 2026, m: 0 }, -1)).toEqual({ y: 2025, m: 11 });
    expect(shiftMonth({ y: 2026, m: 5 }, -18)).toEqual({ y: 2024, m: 11 });
  });
  it('inMonth matches year+month only', () => {
    const ts = new Date(2026, 10, 15).getTime();
    expect(inMonth(ts, { y: 2026, m: 10 })).toBe(true);
    expect(inMonth(ts, { y: 2026, m: 9 })).toBe(false);
    expect(inMonth(ts, { y: 2025, m: 10 })).toBe(false);
  });
  it('currentMonth matches the real clock', () => {
    const n = new Date();
    expect(currentMonth()).toEqual({ y: n.getFullYear(), m: n.getMonth() });
  });
});

describe('esc', () => {
  it('escapes the five HTML-sensitive characters', () => {
    expect(esc(`<a href="x">&'</a>`)).toBe('&lt;a href=&quot;x&quot;&gt;&amp;&#39;&lt;/a&gt;');
  });
  it('coerces non-strings', () => {
    expect(esc(42)).toBe('42');
  });
});

describe('toMinor', () => {
  it('parses a typed decimal into minor units', () => {
    expect(toMinor('12.5')).toBe(1250);
    expect(toMinor('100')).toBe(10000);
  });
  it('treats empty/garbage input as zero', () => {
    expect(toMinor('')).toBe(0);
    expect(toMinor('abc')).toBe(0);
  });
  it('rounds to the nearest minor unit to dodge float noise', () => {
    expect(toMinor('19.99')).toBe(1999);
  });
});

describe('relDay', () => {
  it('labels today/yesterday/tomorrow relative to now', () => {
    const now = Date.now();
    expect(relDay(now)).toBe('Today');
    expect(relDay(now - 86400000)).toBe('Yesterday');
    expect(relDay(now + 86400000)).toBe('Tomorrow');
  });
  it('falls back to a short date further out', () => {
    const ts = new Date(2026, 9, 27).getTime();
    expect(relDay(ts)).toBe(dayLabel(ts));
  });
});

describe('atDay', () => {
  it('keeps the base date but can shift by whole days', () => {
    const base = new Date(2026, 10, 15, 14, 30).getTime();
    const d = new Date(atDay(base, -1));
    expect(d.getDate()).toBe(14);
    expect(d.getMonth()).toBe(10);
  });
});
