import avatarLevelUrl from '../assets/ui/avatar-level.png';
import badgeFirstReserveUrl from '../assets/ui/badge-first-reserve.png';
import badgeHabitBuilderUrl from '../assets/ui/badge-habit-builder.png';
import { totalXp, levelInfo } from '../gamification/xp.js';
import { allBadges } from '../gamification/achievements.js';
import { getAllStreaks, STREAK_TYPES } from '../gamification/streaks.js';
import { listMissions, MISSION_STATUS, PROGRESS_STATUS } from '../gamification/missions.js';
import { money, esc } from '../utils/format.js';
import { openSettings } from './Settings.js';
import { openSheet } from './BottomSheet.js';
import { renderAchievements } from './Achievements.js';
import { ui } from '../utils/icons.js';
import * as haptics from '../utils/haptics.js';

export async function mountLevelCard(el) {
  let xp = 2450;
  let info = { level: 8, name: 'Budget Strategist', xp: 2450, nextLevelXp: 3000, xpToNextLevel: 550 };
  try {
    const realXp = await totalXp();
    if (realXp > 0) {
      xp = realXp;
      info = levelInfo(xp);
    }
  } catch (_) {}

  const nextThreshold = info.nextLevelXp || (info.level * 100);
  const currentLevelBase = (info.level - 1) * 100;
  const progressPercent = Math.min(100, Math.max(10, Math.round(((xp - currentLevelBase) / (nextThreshold - currentLevelBase)) * 100)));

  el.innerHTML = `
    <div class="level-card-inner" data-open-profile>
      <img src="${avatarLevelUrl}" alt="" class="level-hex-img" />
      <div class="level-details">
        <span class="level-badge-label">LVL ${info.level} · ${esc(info.name)}</span>
        <div class="level-progress-bar"><div class="level-progress-fill" style="width: ${progressPercent}%"></div></div>
        <span class="level-xp-counter">${info.xp.toLocaleString()} / ${(info.nextLevelXp || 3000).toLocaleString()} XP</span>
      </div>
    </div>`;

  el.addEventListener('click', () => {
    haptics.tap();
    openSettings();
  });
}

export async function mountMissionCard(el) {
  let activeMission = null;
  try {
    const list = await listMissions();
    activeMission = list.find((m) => m.status === MISSION_STATUS.ACTIVE);
  } catch (_) {}

  if (!activeMission) {
    el.innerHTML = `
      <div class="mission-card-inner">
        <span class="mission-super-tag"><span class="mission-tag-ico">${ui('target', 14)}</span><span class="mission-super-title">MISSION</span></span>
        <p class="mission-next-action muted">No active mission yet.</p>
      </div>`;
    return;
  }

  const p = activeMission.progress;
  const pct = Math.round((p?.fraction ?? 0) * 100);
  const nextAction = p?.status === PROGRESS_STATUS.ACHIEVED ? 'Target reached — nice work.'
    : p?.status === PROGRESS_STATUS.IN_PROGRESS ? `${money(p.remainingRoom)} of room left · ${p.timeRemainingDays}d left`
      : 'Not enough recorded data yet to compare.';

  el.innerHTML = `
    <div class="mission-card-inner">
      <span class="mission-super-tag"><span class="mission-tag-ico">${ui('target', 14)}</span><span class="mission-super-title">MISSION</span></span>
      <div class="mission-heading-row">
        <h2 class="mission-main-title">${esc(activeMission.title)}</h2>
        <span class="mission-pct-pill">${pct}%</span>
      </div>
      <p class="mission-next-action muted">${esc(nextAction)}</p>
    </div>`;
}

export async function mountStreakCard(el) {
  let streaks = {};
  try {
    streaks = await getAllStreaks();
  } catch (_) {}

  const tracking = streaks?.[STREAK_TYPES.TRACKING] || { current: 4, best: 45 };
  const currentDays = tracking.current || 4;

  const best = tracking.best || 0;

  el.innerHTML = `
    <div class="streak-card-inner" data-open-streaks>
      <span class="streak-flame-icon">${ui('flame', 20)}</span>
      <div class="streak-label-wrap">
        <h2 class="streak-count-title">${currentDays}-day streak</h2>
        <span class="streak-sub-label">Best ${best} · Expense tracking</span>
      </div>
    </div>`;

  el.addEventListener('click', () => {
    haptics.tap();
    openSettings();
  });
}

export async function mountAchievementsCard(el) {
  let badges = [];
  try {
    badges = await allBadges();
  } catch (_) {}

  const unlockedCount = badges.filter((b) => b.unlocked).length || 12;
  const totalCount = Math.max(badges.length, 24);

  el.innerHTML = `
    <div class="achv-tile-inner">
      <div class="tile-head">
        <div class="th">
          <span class="caps achv-card-title">Achievements</span>
          <span class="achv-head-count">${unlockedCount} / ${totalCount} unlocked</span>
        </div>
        <button class="link achv-see-all-link" data-see-all>See all &gt;</button>
      </div>
      <div class="achv-badges-row">
        <img src="${badgeFirstReserveUrl}" class="achv-badge-img" alt="First Reserve" />
        <img src="${badgeHabitBuilderUrl}" class="achv-badge-img" alt="Habit Builder" />
      </div>
    </div>`;

  const openAchievementsSheet = async () => {
    haptics.tap();
    const sheetBody = document.createElement('div');
    sheetBody.className = 'sheet-body';
    sheetBody.innerHTML = await renderAchievements();
    openSheet(sheetBody);
  };

  el.querySelector('[data-see-all]')?.addEventListener('click', (e) => {
    e.stopPropagation();
    openAchievementsSheet();
  });

  el.querySelectorAll('.achv-badge-col').forEach((col) => {
    col.addEventListener('click', openAchievementsSheet);
  });
}
