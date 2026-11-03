// Stats tab: a compact recorded-data snapshot — month-over-month comparison, savings
// rate / recorded surplus, and mission performance (gamification spec §11). Appended
// to the existing budgets tile rather than a new grid cell, so the Stats layout (a
// segmented single-card view on mobile, a fixed grid on desktop) is never touched.
import { comparablePeriod, savingsRate, STATUS as ANALYTICS_STATUS } from '../gamification/analytics.js';
import { listMissions, MISSION_STATUS } from '../gamification/missions.js';
import { money, monthName } from '../utils/format.js';

function comparisonLineHTML(month) {
  const cmp = comparablePeriod(month);
  const label = cmp.status === ANALYTICS_STATUS.COMPARABLE
    ? `vs ${monthName(cmp.b.month)} (both complete)`
    : cmp.status === ANALYTICS_STATUS.ADJUSTED
      ? `vs ${monthName(cmp.b.month)} (adjusted for a partial month)`
      : 'Not enough of this month has passed yet to compare';
  if (cmp.status === ANALYTICS_STATUS.NOT_COMPARABLE) return `<p class="muted">${label}</p>`;
  const delta = cmp.status === ANALYTICS_STATUS.ADJUSTED ? cmp.adjustment.delta : cmp.delta;
  const sign = delta.expenses > 0 ? 'more' : delta.expenses < 0 ? 'less' : 'the same';
  return `<p>Spent <b>${money(Math.abs(delta.expenses))} ${sign}</b> <span class="muted">${label}</span></p>`;
}

function savingsLineHTML(month) {
  const result = savingsRate(month);
  if (result.status === ANALYTICS_STATUS.INSUFFICIENT_DATA) {
    return '<p class="muted">Not enough recorded income this month for a savings rate.</p>';
  }
  return `<p>Recorded surplus: <b>${money(result.recordedSurplus)}</b> <span class="muted">(${Math.round(result.rate * 100)}% of recorded income)</span></p>`;
}

async function missionLineHTML() {
  let missions = [];
  try { missions = await listMissions(); } catch { missions = []; }
  const active = missions.filter((m) => m.status === MISSION_STATUS.ACTIVE);
  const completed = missions.filter((m) => m.status === MISSION_STATUS.COMPLETED);
  if (!active.length && !completed.length) return '<p class="muted">No missions yet.</p>';
  const parts = [];
  if (active.length) parts.push(`${active.length} active`);
  if (completed.length) parts.push(`${completed.length} completed`);
  return `<p class="muted">Missions: ${parts.join(' · ')}</p>`;
}

// Renders into `el`. Each line degrades independently so a gamification failure never
// blocks the existing budgets tile it lives inside.
export async function renderStatsSnapshot(el, month) {
  let comparison = '';
  let savings = '';
  let missionLine = '';
  try { comparison = comparisonLineHTML(month); } catch { comparison = ''; }
  try { savings = savingsLineHTML(month); } catch { savings = ''; }
  try { missionLine = await missionLineHTML(); } catch { missionLine = ''; }
  el.innerHTML = `<p class="hint">This month, based on recorded data</p>${comparison}${savings}${missionLine}`;
}
