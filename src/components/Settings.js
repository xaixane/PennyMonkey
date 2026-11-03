import { openSheet, confirmSheet } from './BottomSheet.js';
import * as haptics from '../utils/haptics.js';
import { ui } from '../utils/icons.js';
import { THEMES, currentTheme, applyTheme } from '../utils/theme.js';
import { loadDemo, deleteAll, seedConsistentYear } from '../demo.js';
import { getName, setName } from '../utils/profile.js';
import { esc } from '../utils/format.js';
import { state, importData } from '../store.js';
import { renderAchievements } from './Achievements.js';

// A JSON backup of everything on this device. Re-importing it (even the same file twice) is safe:
// importData only adds rows that aren't already here.
function exportData() {
  const payload = JSON.stringify({ categories: state.categories, expenses: state.expenses, exportedAt: Date.now() }, null, 2);
  const a = document.createElement('a');
  a.href = URL.createObjectURL(new Blob([payload], { type: 'application/json' }));
  a.download = `pennymonkey-backup-${new Date().toISOString().slice(0, 10)}.json`;
  a.click();
  URL.revokeObjectURL(a.href);
}

// The body is shared by the Settings sheet (phones/desktop) and the Profile tab tile.
function fillSettings(c, close) {
  const cur = currentTheme();
  c.innerHTML = `<h3>Settings</h3>
    <p class="hint">Theme</p>
    <div class="theme-list">${THEMES.map((t) => `
      <button class="theme-opt${t.id === cur ? ' sel' : ''}" data-theme-id="${t.id}">
        <span class="swatch" style="background:${t.swatch[0]}"><i style="background:${t.swatch[1]}"></i><i style="background:${t.swatch[2]}"></i></span>
        <span class="t-name">${t.name}<small>${t.note}</small></span>
        ${ui('check', 20, { sw: 2.5, cls: 'tick' })}
      </button>`).join('')}</div>
    <p class="hint">Data</p>
    <div class="data-actions">
      <button class="btn ghost" data-export>Export backup (.json)</button>
      <button class="btn ghost" data-import>Import backup</button>
      <input class="import-file" type="file" accept="application/json" hidden />
      <p class="hint import-status" hidden></p>
      <button class="btn ghost" data-demo>Replace with 7 months of test data</button>
      <button class="btn ghost" data-demo-year>Replace with a consistent year (Jan–now)</button>
      <button class="btn ghost" data-clear>Delete all expenses</button>
    </div>
    <div class="achv-mount"></div>
    <p class="hint">About</p>
    <div class="about-block">
      <p class="muted">PennyMonkey v${__APP_VERSION__}</p>
      <p class="muted">Your data stays on this device — nothing is sent to a server.</p>
    </div>`;

  // Desktop never shows the #t-profile tile (phone-only), so this is the only place a
  // desktop user ever sees achievements — rendered async, on its own, so a gamification
  // failure never blocks the theme/data controls above, which are already on screen.
  renderAchievements()
    .then((html) => { c.querySelector('.achv-mount').innerHTML = html; })
    .catch((err) => console.error('achievements render failed', err));

  const status = c.querySelector('.import-status');
  const say = (text) => { status.textContent = text; status.hidden = false; setTimeout(() => { status.hidden = true; }, 4000); };

  c.addEventListener('click', async (e) => {
    const t = e.target.closest('[data-theme-id]');
    if (t) {
      haptics.tap();
      c.querySelectorAll('.theme-opt').forEach((o) => o.classList.toggle('sel', o === t));
      applyTheme(t.dataset.themeId);
      return;
    }
    if (e.target.closest('[data-export]')) { haptics.tap(); exportData(); return; }
    if (e.target.closest('[data-import]')) { haptics.tap(); c.querySelector('.import-file').click(); return; }
    if (e.target.closest('[data-demo]')) {
      if (await confirmSheet({ title: 'Replace all expenses?', text: 'Everything you have added is removed and replaced with seven months of random test data.', confirmLabel: 'Replace' })) {
        haptics.success(); await loadDemo(); close?.();
      }
    } else if (e.target.closest('[data-demo-year]')) {
      const btn = e.target.closest('[data-demo-year]');
      if (btn.disabled) return; // guard against a double-click starting a second, racing run
      if (await confirmSheet({ title: 'Replace all expenses?', text: 'Everything you have added is removed and replaced with a full year of consistent activity (January 1 of this year through today), with streaks, XP, and badges earned to match. This takes about two minutes — stay on this tab until it finishes.', confirmLabel: 'Replace' })) {
        btn.disabled = true;
        const originalLabel = btn.textContent;
        btn.textContent = 'Seeding… this takes about 2 minutes';
        try {
          const result = await seedConsistentYear();
          haptics.success();
          say(`Done: ${result.expenseCount} expenses, ${result.unlockedBadges.length} badges newly unlocked.`);
        } catch (err) {
          console.error('seedConsistentYear failed', err);
          haptics.error();
          say(`Seeding failed: ${err.message || err}. Open the browser console (F12) for the full error.`);
        } finally {
          btn.disabled = false;
          btn.textContent = originalLabel;
        }
      }
    } else if (e.target.closest('[data-clear]')) {
      if (await confirmSheet({ title: 'Delete all expenses?', text: 'This removes every expense and can’t be undone.', confirmLabel: 'Delete all' })) {
        haptics.del(); await deleteAll(); close?.();
      }
    }
  });

  c.querySelector('.import-file').addEventListener('change', async (e) => {
    const file = e.target.files[0];
    e.target.value = '';
    if (!file) return;
    try {
      const data = JSON.parse(await file.text());
      const added = importData(data);
      haptics.success();
      say(`Imported ${added} expense${added === 1 ? '' : 's'}.`);
    } catch (_) {
      haptics.error();
      say('That file isn’t a PennyMonkey backup.');
    }
  });
}

// The Profile tab: who you are, plus a way into Settings (theme + data).
export function mountProfile(root) {
  root.classList.add('settings-tile');
  const c = document.createElement('div');
  c.className = 'sheet-body profile-body';
  c.innerHTML = `<h3>Profile</h3>
    <div class="profile-id">
      <span class="avatar big">${ui('user', 26)}</span>
      <input class="field profile-name" placeholder="Your name" maxlength="24" value="${esc(getName())}" />
    </div>
    <button class="btn ghost" data-open-settings>${ui('settings', 16)}<span>Settings</span></button>
    <div class="achv-mount"></div>`;
  root.innerHTML = '';
  root.append(c);

  // Rendered async and appended on its own: a gamification failure here must never
  // block the profile name/settings above, which are already on screen.
  renderAchievements()
    .then((html) => { c.querySelector('.achv-mount').innerHTML = html; })
    .catch((err) => console.error('achievements render failed', err));

  const nameInput = c.querySelector('.profile-name');
  nameInput.addEventListener('blur', () => setName(nameInput.value.trim()));
  nameInput.addEventListener('keydown', (e) => { if (e.key === 'Enter') nameInput.blur(); });
  c.querySelector('[data-open-settings]').addEventListener('click', () => { haptics.tap(); openSettings(); });
}

// Theme, plus tools for the test data.
export function openSettings() {
  const c = document.createElement('div');
  c.className = 'sheet-body';
  const s = openSheet(c);
  fillSettings(c, () => s.close());
}
