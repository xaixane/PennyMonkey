import { describe, it, expect } from 'vitest';
import { icon, ui, hasIcon, PICKABLE } from '../src/utils/icons.js';

describe('icons', () => {
  it('hasIcon recognises every category icon key', () => {
    for (const k of ['food', 'transport', 'shopping', 'bills', 'health', 'entertainment', 'other', ...PICKABLE]) {
      expect(hasIcon(k)).toBe(true);
    }
  });
  it('icon() renders a real <svg>, never a text fallback', () => {
    expect(icon('food')).toMatch(/^<svg/);
  });
  it('icon() falls back to the Ellipsis svg for unknown/legacy keys, never raw text', () => {
    // Regression test: this used to render `<span class="ic-fallback">` by slicing the raw key,
    // which breaks on emoji (surrogate pairs) and shows garbled tofu glyphs instead of an icon.
    const unknown = icon('🍔');
    const other = icon('other');
    expect(unknown).toBe(other);
    expect(unknown).not.toContain('ic-fallback');
    expect(unknown).toMatch(/^<svg/);
  });
  it('icon() handles a missing/undefined key the same way', () => {
    expect(icon(undefined)).toBe(icon('other'));
  });
  it('ui() renders interface icons used across the app', () => {
    for (const name of ['plus', 'home', 'chart', 'wallet', 'user', 'left', 'check', 'settings', 'filter']) {
      expect(ui(name)).toMatch(/^<svg/);
    }
  });
});
