import { api } from '../api.js';
import { initPage, pageHeader } from '../layout.js';
import { el, clear, badge, button, field, formatDate, humanize, alertBox, spinner, emptyState } from '../ui.js';

const TYPES = [['TASK', 'Tasks'], ['ISSUE', 'Issues'], ['FEEDBACK', 'Feedback'], ['NOTE', 'Notes']];
const RECRUIT_PAGES = { TASK: '/recruit/tasks.html', ISSUE: '/recruit/issues.html', FEEDBACK: '/recruit/feedback.html', NOTE: '/recruit/notes.html' };
const DIARY_TABS = { TASK: 'tasks', ISSUE: 'issues', FEEDBACK: 'feedback', NOTE: 'notes' };
const LIST_KEYS = ['types', 'tags'];

const user = await initPage({ active: 'search' });
const app = document.getElementById('app');
const isRecruit = user.role === 'NEW_RECRUIT';

const params = new URLSearchParams(window.location.search);
const splitList = (v) => (v || '').split(',').map((s) => s.trim()).filter(Boolean);
const state = {
  q: params.get('q') || '',
  types: splitList(params.get('types')).map((t) => t.toUpperCase()),
  tags: splitList(params.get('tags')).map((t) => t.toLowerCase()),
  match: params.get('match') === 'any' ? 'any' : 'all',
  recruitId: params.get('recruitId') || '',
  from: params.get('from') || '',
  to: params.get('to') || '',
  status: (params.get('status') || '').toUpperCase(),
  page: Math.max(0, Number(params.get('page') || 0)),
};

/** Splits text into plain text and <mark> nodes for each case-insensitive occurrence of q. */
function highlight(text, q) {
  if (!text) return [];
  if (!q) return [text];
  const lower = text.toLowerCase();
  const needle = q.toLowerCase();
  const out = [];
  let from = 0;
  let at = lower.indexOf(needle);
  while (at !== -1 && needle) {
    if (at > from) out.push(text.slice(from, at));
    out.push(el('mark', { text: text.slice(at, at + needle.length) }));
    from = at + needle.length;
    at = lower.indexOf(needle, from);
  }
  if (from < text.length) out.push(text.slice(from));
  return out;
}

function entryLink(r) {
  const q = r.type === 'FEEDBACK' ? null : r.title.slice(0, 100);
  const query = new URLSearchParams({ from: r.date, to: r.date, ...(q ? { q } : {}) });
  if (r.type === 'ISSUE') query.set('openFirst', 'false');
  if (isRecruit) return `${RECRUIT_PAGES[r.type]}?${query}`;
  query.set('recruitId', r.recruitId);
  query.delete('openFirst');
  return `/diary.html?${query}#${DIARY_TABS[r.type]}`;
}

const qField = field({ name: 'q', label: 'Search text', type: 'search', value: state.q, max: 100, placeholder: 'e.g. kubernetes, payments, mentor…' });
const typeBoxes = TYPES.map(([value, label]) => el('div', { class: 'form-check' },
  el('input', { class: 'form-check-input', type: 'checkbox', id: `type-${value}`, name: 'types', value, checked: state.types.includes(value) }),
  el('label', { class: 'form-check-label', for: `type-${value}`, text: label })));
const tagsField = field({ name: 'tags', label: 'Tags', value: state.tags.join(', '), max: 330, placeholder: 'e.g. access, k8s', help: 'Comma-separated; click a tag below to add or remove it.' });
const matchField = field({ name: 'match', label: 'Tag match', type: 'select', value: state.match, options: [{ value: 'all', label: 'All tags (AND)' }, { value: 'any', label: 'Any tag (OR)' }] });
const recruitField = isRecruit ? null : field({ name: 'recruitId', label: 'Recruit', type: 'select', value: state.recruitId, options: [{ value: '', label: user.role === 'MANAGER' ? 'All my recruits' : 'All recruits' }] });
const fromField = field({ name: 'from', label: 'From', type: 'date', value: state.from });
const toField = field({ name: 'to', label: 'To', type: 'date', value: state.to });

const form = el('form', { class: 'filter-bar', role: 'search', 'aria-label': 'Search diary entries', novalidate: true },
  el('div', { class: 'row g-2' },
    el('div', { class: 'col-12 col-lg-6' }, qField),
    el('div', { class: 'col-12 col-lg-6' }, el('fieldset', { class: 'type-filter' }, el('legend', { text: 'Entry types' }), typeBoxes)),
    el('div', { class: 'col-12 col-md-6 col-lg-4' }, tagsField),
    el('div', { class: 'col-6 col-md-3 col-lg-2' }, matchField),
    recruitField ? el('div', { class: 'col-6 col-md-3 col-lg-2' }, recruitField) : null,
    el('div', { class: 'col-6 col-md-3 col-lg-2' }, fromField),
    el('div', { class: 'col-6 col-md-3 col-lg-2' }, toField),
    el('div', { class: 'col-12 filter-actions' },
      button('Search', { type: 'submit', variant: 'primary-rounded' }),
      button('Clear', { onClick: () => { Object.assign(state, { q: '', types: [], tags: [], match: 'all', recruitId: '', from: '', to: '', status: '', page: 0 }); syncForm(); run(); } }))));

const results = el('div', { 'aria-live': 'polite' });
const cloud = el('div');

function readForm() {
  const data = new FormData(form);
  state.q = (data.get('q') || '').toString().trim();
  state.types = data.getAll('types').map(String);
  state.tags = splitList((data.get('tags') || '').toString()).map((t) => t.toLowerCase());
  state.match = (data.get('match') || 'all').toString();
  state.recruitId = (data.get('recruitId') || '').toString();
  state.from = (data.get('from') || '').toString();
  state.to = (data.get('to') || '').toString();
}

function syncForm() {
  form.querySelector('[name=q]').value = state.q;
  form.querySelectorAll('[name=types]').forEach((b) => { b.checked = state.types.includes(b.value); });
  form.querySelector('[name=tags]').value = state.tags.join(', ');
  form.querySelector('[name=match]').value = state.match;
  if (recruitField) form.querySelector('[name=recruitId]').value = state.recruitId;
  form.querySelector('[name=from]').value = state.from;
  form.querySelector('[name=to]').value = state.to;
}

function toggleTag(tag) {
  readForm();
  state.tags = state.tags.includes(tag) ? state.tags.filter((t) => t !== tag) : [...state.tags, tag];
  state.page = 0;
  syncForm();
  run();
}

function queryParams() {
  const out = {};
  Object.entries(state).forEach(([k, v]) => {
    if (LIST_KEYS.includes(k)) { if (v.length) out[k] = v.join(','); } else if (k === 'page') { if (v) out.page = v; } else if (k === 'match') { if (v === 'any') out.match = v; } else if (v) out[k] = v;
  });
  return out;
}

async function run() {
  const query = queryParams();
  const qs = new URLSearchParams(query).toString();
  window.history.replaceState(null, '', `${window.location.pathname}${qs ? `?${qs}` : ''}`);
  if (state.from && state.to && state.from > state.to) {
    clear(results, alertBox('"From" must be on or before "To".'));
    return;
  }
  clear(results, spinner('Searching…'));
  try {
    const res = await api('/api/search', { query: { ...query, page: state.page, size: 20 } });
    renderResults(res);
  } catch (err) {
    clear(results, alertBox(err.message));
  }
  loadCloud();
}

function statusChip() {
  return state.status ? button(`Status: ${humanize(state.status)} ×`, { small: true, 'aria-label': `Remove status filter ${humanize(state.status)}`, onClick: () => { readForm(); state.status = ''; state.page = 0; run(); } }) : null;
}

function renderResults(res) {
  if (!res.total) {
    clear(results, state.status ? el('div', { class: 'search-summary' }, statusChip()) : null,
      emptyState('No entries match. Try fewer words, another tag, or a wider date range.'));
    return;
  }
  const groups = TYPES.map(([type, label]) => [type, label, res.results.filter((r) => r.type === type)]).filter(([, , items]) => items.length);
  const first = res.page * res.size + 1;
  const last = Math.min(res.total, (res.page + 1) * res.size);
  clear(results,
    el('div', { class: 'search-summary' },
      el('strong', { text: `${res.total} result${res.total === 1 ? '' : 's'}` }),
      statusChip(),
      TYPES.filter(([t]) => res.countsByType[t]).map(([t, label]) => el('span', { class: 'badge-status', text: `${label}: ${res.countsByType[t]}` }))),
    groups.map(([type, label, items]) => el('section', { class: 'search-group', 'aria-label': label },
      el('h2', { text: label }),
      el('ul', { class: 'search-results' }, items.map((r) => el('li', { class: 'search-result' },
        el('div', { class: 'result-meta' },
          el('span', { class: 'activity-type', text: humanize(r.type) }),
          isRecruit ? null : el('span', { text: r.recruitName }),
          el('span', { text: formatDate(r.date) }),
          badge(r.status)),
        el('a', { class: 'result-title', href: entryLink(r) }, highlight(r.title, state.q)),
        r.snippet ? el('p', { class: 'result-snippet' }, highlight(r.snippet, state.q)) : null,
        r.tags.length ? el('div', { class: 'mt-1' }, r.tags.map((t) => el('button', {
          class: 'tag-toggle', type: 'button', 'aria-pressed': String(state.tags.includes(t)), text: `#${t}`, onClick: () => toggleTag(t),
        }))) : null))))),
    el('nav', { class: 'pagination-bar', 'aria-label': 'Search results pages' },
      el('span', { text: `Showing ${first}–${last} of ${res.total}` }),
      el('div', { class: 'page-actions' },
        button('Previous', { small: true, disabled: res.page === 0, onClick: () => { state.page -= 1; run(); } }),
        el('span', { class: 'align-self-center', text: `Page ${res.page + 1} of ${res.totalPages}` }),
        button('Next', { small: true, disabled: res.page + 1 >= res.totalPages, onClick: () => { state.page += 1; run(); } }))));
}

async function loadCloud() {
  try {
    const tags = await api('/api/tags', { query: { recruitId: state.recruitId || undefined } });
    clear(cloud, tags.length ? el('div', {}, tags.map((t) => el('button', {
      class: 'tag-toggle', type: 'button', 'aria-pressed': String(state.tags.includes(t.tag)), onClick: () => toggleTag(t.tag),
    }, `#${t.tag}`, el('span', { class: 'tag-count', text: String(t.count) })))) : el('p', { class: 'small-muted', text: 'No tags yet.' }));
  } catch (err) {
    clear(cloud, alertBox(err.message));
  }
}

form.addEventListener('submit', (e) => {
  e.preventDefault();
  readForm();
  state.page = 0;
  run();
});

clear(app,
  pageHeader('Search', isRecruit ? 'Find anything in your diary: tasks, issues, feedback and notes.' : 'Search the diaries you can see, across every entry type.'),
  form,
  el('div', { class: 'row g-4' },
    el('div', { class: 'col-lg-9 order-2 order-lg-1' }, results),
    el('div', { class: 'col-lg-3 order-1 order-lg-2' }, el('aside', { class: 'card-ds', 'aria-labelledby': 'cloud-title' },
      el('h2', { id: 'cloud-title', class: 'h6', text: 'Popular tags' }), cloud))));

if (recruitField) {
  const select = form.querySelector('[name=recruitId]');
  const recruits = user.role === 'MANAGER'
    ? (await api('/api/manager/recruits').catch(() => [])).map((r) => ({ id: r.recruitId, name: r.fullName }))
    : ((await api('/api/admin/users', { query: { role: 'NEW_RECRUIT', size: 100 } }).catch(() => ({ content: [] }))).content).map((u) => ({ id: u.id, name: u.fullName }));
  recruits.forEach((r) => select.append(el('option', { value: String(r.id), text: r.name })));
  select.value = state.recruitId;
}
run();
