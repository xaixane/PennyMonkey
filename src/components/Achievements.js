// Profile tab: level/XP progress, badge collection, streaks (gamification spec §11).
// Pure render-to-HTML-string, matching Settings.js's template-literal style. No
// animation is added here, so the prefers-reduced-motion requirement is trivially met.
import { totalXp, levelInfo } from '../gamification/xp.js';
import { allBadges, BADGE_FAMILIES } from '../gamification/achievements.js';
import { getAllStreaks, STREAK_TYPES } from '../gamification/streaks.js';
import { esc } from '../utils/format.js';

const STREAK_LABELS = Object.freeze({
  [STREAK_TYPES.TRACKING]: 'Tracking',
  [STREAK_TYPES.REVIEW]: 'Review',
  [STREAK_TYPES.SAVINGS_HABIT]: 'Savings habit',
});

const FAMILY_LABELS = Object.freeze({
  [BADGE_FAMILIES.CONSISTENCY]: 'Consistency',
  [BADGE_FAMILIES.SAVINGS]: 'Savings',
  [BADGE_FAMILIES.SPENDING_DISCIPLINE]: 'Spending discipline',
  [BADGE_FAMILIES.FINANCIAL_INTELLIGENCE]: 'Financial intelligence',
  [BADGE_FAMILIES.MASTERY]: 'Mastery',
});

function levelBlockHTML(info) {
  const progress = info.nextLevelXp === null
    ? '<p class="muted">Highest level reached.</p>'
    : `<p class="muted">${info.xpToNextLevel} XP to level ${info.level + 1}</p>`;
  return `<div class="achv-level">
    <p class="hint">Level ${info.level} — ${esc(info.name)}</p>
    <p class="achv-xp">${info.xp} XP</p>
    ${progress}
  </div>`;
}

function streaksBlockHTML(streaks) {
  const rows = Object.values(STREAK_TYPES).map((type) => {
    const s = streaks[type] ?? { current: 0, best: 0 };
    return `<li class="achv-streak-row">
      <span>${esc(STREAK_LABELS[type])}</span>
      <span class="muted">${s.current} current · ${s.best} best</span>
    </li>`;
  }).join('');
  return `<div class="achv-streaks"><p class="hint">Streaks</p><ul class="achv-streak-list">${rows}</ul></div>`;
}

function badgesBlockHTML(badges) {
  const byFamily = new Map();
  for (const b of badges) {
    if (!byFamily.has(b.family)) byFamily.set(b.family, []);
    byFamily.get(b.family).push(b);
  }
  const sections = [...byFamily.entries()].map(([family, items]) => {
    const cards = items.map((b) => `
      <li class="achv-badge${b.unlocked ? ' unlocked' : ' locked'}">
        <span class="achv-badge-name">${esc(b.name)}</span>
        <span class="muted achv-badge-desc">${esc(b.description)}</span>
      </li>`).join('');
    return `<div class="achv-family">
      <p class="hint">${esc(FAMILY_LABELS[family] ?? family)}</p>
      <ul class="achv-badge-list">${cards}</ul>
    </div>`;
  }).join('');
  return `<div class="achv-badges">${sections}</div>`;
}

// Renders the full achievements section for the Profile tab. Never throws: a missing
// or malformed gamification row degrades to a safe default rather than crashing the
// Profile screen (a gamification failure must never block the rest of the app).
export async function renderAchievements() {
  let xp = 0;
  let info;
  let badges = [];
  let streaks = {};
  try { xp = await totalXp(); } catch { xp = 0; }
  try { info = levelInfo(xp); } catch { info = { level: 1, name: 'Money Rookie', xp: 0, nextLevelXp: 100, xpToNextLevel: 100 }; }
  try { badges = await allBadges(); } catch { badges = []; }
  try { streaks = await getAllStreaks(); } catch { streaks = {}; }

  return `<div class="achv-section">
    <p class="hint">Achievements</p>
    ${levelBlockHTML(info)}
    ${streaksBlockHTML(streaks)}
    ${badgesBlockHTML(badges)}
  </div>`;
}
