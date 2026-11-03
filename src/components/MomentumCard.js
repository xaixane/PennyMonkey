// Home tab: momentum total, a compact streak glance, and at most one active mission
// (gamification spec §11). No badges or XP here — that stays on Profile/G9. A
// gamification failure here must never block the rest of the Home screen.
import { momentumScore, MOMENTUM_STATUS } from '../gamification/momentum.js';
import { getAllStreaks, STREAK_TYPES } from '../gamification/streaks.js';
import { listMissions, MISSION_STATUS } from '../gamification/missions.js';
import { state } from '../store.js';

function momentumLineHTML(result) {
  if (!result || result.status === MOMENTUM_STATUS.INSUFFICIENT_DATA) {
    return '<p class="muted">Not enough recorded data yet to score momentum.</p>';
  }
  return `<p class="momentum-total">${result.total}<span class="muted">/100</span></p>`;
}

function streakGlanceHTML(streaks) {
  const tracking = streaks?.[STREAK_TYPES.TRACKING] ?? { current: 0 };
  const review = streaks?.[STREAK_TYPES.REVIEW] ?? { current: 0 };
  return `<p class="momentum-streaks muted">${tracking.current}-day tracking · ${review.current}-day review</p>`;
}

function missionLineHTML(missions) {
  const active = (missions ?? []).find((m) => m.status === MISSION_STATUS.ACTIVE);
  if (!active) return '<p class="muted">No active mission.</p>';
  return `<p class="momentum-mission"><b>${active.title}</b></p>`;
}

// Renders into `el`. Each data source is fetched independently and defaults safely,
// so one failing piece (e.g. no gamification data yet on a fresh install) never
// blocks the others or throws out to the caller.
export async function mountMomentum(el) {
  el.innerHTML = `
    <div class="tile-head"><div class="th"><span class="caps">Momentum</span></div></div>
    <div class="momentum-body">
      <div class="momentum-score"></div>
      <div class="momentum-glance"></div>
      <div class="momentum-active"></div>
    </div>`;

  let momentum = null;
  let streaks = {};
  let missions = [];
  try { momentum = await momentumScore(state.month); } catch { momentum = null; }
  try { streaks = await getAllStreaks(); } catch { streaks = {}; }
  try { missions = await listMissions(); } catch { missions = []; }

  el.querySelector('.momentum-score').innerHTML = momentumLineHTML(momentum);
  el.querySelector('.momentum-glance').innerHTML = streakGlanceHTML(streaks);
  el.querySelector('.momentum-active').innerHTML = missionLineHTML(missions);
}
