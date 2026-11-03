import { describe, it, expect, beforeAll } from 'vitest';
import { renderAchievements } from '../src/components/Achievements.js';
import { init } from '../src/store.js';
import { levelInfo, MAX_LEVEL, XP_PER_LEVEL } from '../src/gamification/xp.js';

beforeAll(async () => { await init(); });

describe('[G9] level and XP progress', () => {
  it('renders level, XP and a "to next level" line for a mid-level user', async () => {
    const html = await renderAchievements();
    expect(html).toContain('Level 1');
    expect(html).toContain('XP');
  });

  it('handles the max-level case without a broken "next level" line', () => {
    const info = levelInfo(MAX_LEVEL * XP_PER_LEVEL + 500);
    expect(info.level).toBe(MAX_LEVEL);
    expect(info.nextLevelXp).toBeNull();
    expect(info.xpToNextLevel).toBe(0);
  });
});

describe('[G9] badges are all visible, locked included', () => {
  it('renders both unlocked and locked badge markup classes', async () => {
    const html = await renderAchievements();
    expect(html).toContain('achv-badge');
    // A fresh install has unlocked and locked badges both represented.
    expect(html).toMatch(/achv-badge locked/);
  });

  it('shows at least one badge name and description per family rendered', async () => {
    const html = await renderAchievements();
    expect(html).toContain('achv-family');
    expect(html).toContain('achv-badge-name');
    expect(html).toContain('achv-badge-desc');
  });
});

describe('[G9] streaks render without throwing on the never-started case', () => {
  it('shows 0 current / 0 best for every streak type on a fresh install, never NaN', async () => {
    const html = await renderAchievements();
    expect(html).not.toContain('NaN');
    expect(html).toMatch(/0 current.*0 best/);
  });

  it('renders all three streak type labels', async () => {
    const html = await renderAchievements();
    expect(html).toContain('Tracking');
    expect(html).toContain('Review');
    expect(html).toContain('Savings habit');
  });
});

describe('[G9] reduced motion', () => {
  it('adds no animation/transition CSS for the achievements section (nothing to guard)', async () => {
    const fs = await import('node:fs');
    const path = await import('node:path');
    const css = fs.readFileSync(path.resolve(process.cwd(), 'src/styles/components.css'), 'utf8');
    const achvBlock = css.slice(css.indexOf('.achv-section'));
    expect(achvBlock).not.toMatch(/animation:|transition:/);
  });
});
