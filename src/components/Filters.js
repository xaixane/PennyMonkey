import { state, subscribe, goToMonth, setFilter, filterActive } from '../store.js';
import { currentMonth, monthLabel, shiftMonth, esc } from '../utils/format.js';
import * as haptics from '../utils/haptics.js';
import { ui } from '../utils/icons.js';
import { openSheet } from './BottomSheet.js';

// The button that sits where the month switcher used to be. It lights up when a filter is narrowing the view.
export const filterBtnHTML = () =>
  `<button class="btn-filter" data-filter-open aria-label="Filter">${ui('filter', 16, { sw: 2 })}<span>Filter</span></button>`;

const same = (a, b) => a.y === b.y && a.m === b.m;
const TYPES = [['all', 'All'], ['debit', 'Spent'], ['credit', 'Received']];

// A real filter: what kind of money, which categories, and which month. All three apply to the whole dashboard.
export function openFilters() {
  const cats = [...state.categories].sort((a, b) => a.order - b.order);
  const atNow = () => same(state.month, currentMonth()); // can't step past the current month

  const c = document.createElement('div');
  c.className = 'sheet-body filter-body';
  c.innerHTML = `<h3>Filter</h3>
    <p class="hint">Type</p>
    <div class="seg filter-type">${TYPES.map(([v, label]) => `<button data-type="${v}"${state.filter.type === v ? ' class="on"' : ''}>${label}</button>`).join('')}</div>
    <p class="hint">Categories</p>
    <div class="tags filter-cats">
      <button class="tag${!state.filter.cats ? ' on' : ''}" data-cat="">All</button>
      ${cats.map((cat) => `<button class="tag${state.filter.cats && state.filter.cats.has(cat.id) ? ' on' : ''}" data-cat="${cat.id}">${esc(cat.name)}</button>`).join('')}
    </div>
    <p class="hint">Month</p>
    <div class="month-step">
      <button class="icon-btn mo-prev" data-mo="-1" aria-label="Previous month">${ui('left', 20, { sw: 2.25 })}</button>
      <span class="mo-label">${monthLabel(state.month)}</span>
      <button class="icon-btn mo-next" data-mo="1" aria-label="Next month"${atNow() ? ' disabled' : ''}>${ui('right', 20, { sw: 2.25 })}</button>
    </div>
    <div class="row-btns"><button class="btn ghost" data-reset>Reset all</button><button class="btn primary" data-done>Done</button></div>`;
  const s = openSheet(c);

  const markType = () => c.querySelectorAll('.filter-type button').forEach((b) => b.classList.toggle('on', b.dataset.type === state.filter.type));
  const markCats = () => c.querySelectorAll('.filter-cats .tag').forEach((t) => {
    const id = t.dataset.cat;
    t.classList.toggle('on', id ? !!(state.filter.cats && state.filter.cats.has(id)) : !state.filter.cats);
  });
  const markMonth = () => { c.querySelector('.mo-label').textContent = monthLabel(state.month); c.querySelector('.mo-next').disabled = atNow(); };

  c.addEventListener('click', (e) => {
    const ty = e.target.closest('.filter-type button');
    if (ty) { haptics.tap(); setFilter({ type: ty.dataset.type }); markType(); return; }

    const cat = e.target.closest('.filter-cats .tag');
    if (cat) {
      haptics.tap();
      const id = cat.dataset.cat;
      if (!id) setFilter({ cats: null }); // "All"
      else {
        const set = new Set(state.filter.cats || []);
        set.has(id) ? set.delete(id) : set.add(id);
        setFilter({ cats: set.size ? set : null });
      }
      markCats();
      return;
    }

    const mo = e.target.closest('[data-mo]');
    if (mo && !mo.disabled) { haptics.tap(); goToMonth(shiftMonth(state.month, +mo.dataset.mo)); markMonth(); return; }
    if (e.target.closest('[data-reset]')) { haptics.tap(); setFilter({ type: 'all', cats: null }); goToMonth(currentMonth()); markType(); markCats(); markMonth(); return; }
    if (e.target.closest('[data-done]')) { haptics.tap(); s.close(); }
  });
}

export function mountFilters() {
  document.addEventListener('click', (e) => {
    if (!e.target.closest('[data-filter-open]')) return;
    haptics.tap();
    openFilters();
  });
  // The button lights up when the view is filtered or showing a month other than this one.
  const sync = () => {
    const on = !same(state.month, currentMonth()) || filterActive();
    document.querySelectorAll('.btn-filter').forEach((b) => b.classList.toggle('on', on));
  };
  subscribe((k) => { if (k.has('month') || k.has('expenses')) sync(); });
  sync();
}
