// Shared list + form component for the four diary entry types (tasks, issues, feedback, notes).
import { api } from './api.js';
import {
  el, clear, badge, button, formatDate, humanize, minutesLabel, todayIso, toast, modal, confirmDialog,
  field, showFieldErrors, clearFieldErrors, setBusy, emptyState, spinner, alertBox,
} from './ui.js';

const TASK_STATUS = ['PLANNED', 'IN_PROGRESS', 'COMPLETED', 'BLOCKED'];
const PRIORITY = ['LOW', 'MEDIUM', 'HIGH'];
const ISSUE_STATUS = ['OPEN', 'IN_PROGRESS', 'RESOLVED'];
const SEVERITY = ['LOW', 'MEDIUM', 'HIGH', 'CRITICAL'];
const CATEGORY = ['ACCESS', 'TOOLING', 'ENVIRONMENT', 'KNOWLEDGE_GAP', 'PROCESS', 'PEOPLE', 'OTHER'];
const SOURCE = ['MANAGER', 'PEER', 'MENTOR', 'SELF_REFLECTION', 'OTHER'];
const SENTIMENT = ['POSITIVE', 'NEUTRAL', 'CONSTRUCTIVE'];

const withAll = (values, label = 'All') => [{ value: '', label }, ...values.map((v) => ({ value: v, label: humanize(v) }))];
const TAGS_FIELD = { name: 'tags', label: 'Tags', type: 'tags', help: 'Comma-separated, up to 10 (e.g. setup, java)' };

export const tagSearchUrl = (tag) => `/search.html?${new URLSearchParams({ tags: tag })}`;

function tagList(tags) {
  return (tags || []).length ? el('div', {}, tags.map((t) => el('a', { class: 'tag tag-link', href: tagSearchUrl(t), title: `All entries tagged #${t}`, text: `#${t}` }))) : null;
}

export const TYPES = {
  tasks: {
    endpoint: '/api/tasks', singular: 'task', plural: 'Tasks', layout: 'table', dateField: 'taskDate',
    emptyText: 'No tasks match these filters yet.',
    fields: [
      { name: 'title', label: 'Title', required: true, max: 150 },
      { name: 'description', label: 'Description', type: 'textarea', max: 4000 },
      { name: 'taskDate', label: 'Task date', type: 'date', required: true, defaultValue: todayIso },
      { name: 'status', label: 'Status', type: 'select', options: TASK_STATUS, defaultValue: () => 'PLANNED' },
      { name: 'priority', label: 'Priority', type: 'select', options: PRIORITY, defaultValue: () => 'MEDIUM' },
      { name: 'timeSpentMinutes', label: 'Time spent (minutes)', type: 'number', min: 0, max: 1440 },
      TAGS_FIELD,
    ],
    filters: [
      { name: 'status', label: 'Status', options: withAll(TASK_STATUS) },
      { name: 'priority', label: 'Priority', options: withAll(PRIORITY) },
    ],
    columns: [
      { label: 'Date', render: (i) => formatDate(i.taskDate) },
      { label: 'Title', render: (i) => [el('div', { class: 'cell-title', text: i.title }), i.description ? el('div', { class: 'cell-sub', text: i.description }) : null, tagList(i.tags)] },
      { label: 'Status', render: (i) => badge(i.status) },
      { label: 'Priority', render: (i) => badge(i.priority) },
      { label: 'Time', render: (i) => minutesLabel(i.timeSpentMinutes) },
    ],
  },
  issues: {
    endpoint: '/api/issues', singular: 'issue', plural: 'Issues', layout: 'table', dateField: 'issueDate',
    emptyText: 'No issues match these filters. Blockers you log will show up here.',
    fields: [
      { name: 'title', label: 'Title', required: true, max: 150 },
      { name: 'description', label: 'Description', type: 'textarea', max: 4000 },
      { name: 'issueDate', label: 'Issue date', type: 'date', required: true, defaultValue: todayIso },
      { name: 'category', label: 'Category', type: 'select', options: withAll(CATEGORY, 'Choose a category…'), required: true },
      { name: 'severity', label: 'Severity', type: 'select', options: SEVERITY, defaultValue: () => 'MEDIUM' },
      { name: 'status', label: 'Status', type: 'select', options: ISSUE_STATUS, defaultValue: () => 'OPEN', createOptions: ['OPEN', 'IN_PROGRESS'] },
      { name: 'resolution', label: 'Resolution', type: 'textarea', max: 2000, help: 'Required when the status is Resolved.', editOnly: true },
      TAGS_FIELD,
    ],
    filters: [
      { name: 'status', label: 'Status', options: withAll(ISSUE_STATUS) },
      { name: 'severity', label: 'Severity', options: withAll(SEVERITY) },
      { name: 'category', label: 'Category', options: withAll(CATEGORY) },
    ],
    openFirst: true,
    columns: [
      { label: 'Date', render: (i) => formatDate(i.issueDate) },
      { label: 'Title', render: (i) => [el('div', { class: 'cell-title', text: i.title }), i.description ? el('div', { class: 'cell-sub', text: i.description }) : null, i.resolution ? el('div', { class: 'cell-sub', text: `Resolution: ${i.resolution}` }) : null, tagList(i.tags)] },
      { label: 'Category', render: (i) => humanize(i.category) },
      { label: 'Severity', render: (i) => badge(i.severity) },
      { label: 'Status', render: (i) => badge(i.status) },
    ],
  },
  feedback: {
    endpoint: '/api/feedback', singular: 'feedback note', plural: 'Feedback', layout: 'cards', dateField: 'feedbackDate',
    emptyText: 'No feedback recorded yet.',
    fields: [
      { name: 'feedbackDate', label: 'Feedback date', type: 'date', required: true, defaultValue: todayIso },
      { name: 'source', label: 'Source', type: 'select', options: withAll(SOURCE, 'Choose a source…'), required: true, recruitOnly: true },
      { name: 'givenBy', label: 'Given by', max: 100, placeholder: 'e.g. Sam (code review)', recruitOnly: true },
      { name: 'sentiment', label: 'Sentiment', type: 'select', options: SENTIMENT, defaultValue: () => 'NEUTRAL' },
      { name: 'content', label: 'Feedback', type: 'textarea', required: true, max: 4000, rows: 5 },
      TAGS_FIELD,
    ],
    filters: [
      { name: 'source', label: 'Source', options: withAll(SOURCE) },
      { name: 'sentiment', label: 'Sentiment', options: withAll(SENTIMENT) },
    ],
    card: (i) => [
      i.author.role === 'MANAGER' ? el('span', { class: 'ribbon', text: `From manager: ${i.author.fullName}` }) : null,
      el('div', { class: 'entry-meta' }, el('span', { text: formatDate(i.feedbackDate) }), badge(i.sentiment), el('span', { text: `· ${humanize(i.source)}${i.givenBy ? ` — ${i.givenBy}` : ''}` })),
      el('div', { class: 'entry-body', text: i.content }),
      tagList(i.tags),
    ],
  },
  notes: {
    endpoint: '/api/notes', singular: 'note', plural: 'Notes', layout: 'cards', dateField: 'noteDate',
    emptyText: 'No notes yet. Use notes for links, acronyms, people to meet…',
    fields: [
      { name: 'title', label: 'Title', required: true, max: 150 },
      { name: 'content', label: 'Content', type: 'textarea', required: true, max: 10000, rows: 8 },
      { name: 'noteDate', label: 'Note date', type: 'date', required: true, defaultValue: todayIso },
      { name: 'pinned', label: 'Pin this note', type: 'checkbox' },
      TAGS_FIELD,
    ],
    filters: [
      { name: 'pinned', label: 'Pinned', options: [{ value: '', label: 'All' }, { value: 'true', label: 'Pinned only' }, { value: 'false', label: 'Not pinned' }] },
    ],
    card: (i) => [
      el('div', { class: 'entry-meta' }, el('span', { text: formatDate(i.noteDate) }), i.pinned ? el('span', { class: 'badge-status', text: 'Pinned' }) : null),
      el('h3', { class: 'cell-title', text: i.title }),
      el('div', { class: 'entry-body', text: i.content }),
      tagList(i.tags),
    ],
  },
};

const COMMON_FILTERS = ['from', 'to', 'tag', 'q'];

/**
 * Renders filters, a paginated list and create/edit/delete modals for one entry type.
 * Options: user, recruitId (manager/admin views), readOnly (tasks/issues/notes for managers/admins),
 * canCreate, syncUrl (reflect filters in the query string).
 */
export function mountEntryList(container, { type, user, recruitId = null, readOnly = false, canCreate = false, syncUrl = true, initialFilters = null }) {
  const cfg = TYPES[type];
  const filterNames = [...COMMON_FILTERS, ...cfg.filters.map((f) => f.name), ...(cfg.openFirst ? ['openFirst'] : [])];
  const state = { page: 0, size: 20, filters: {} };
  if (syncUrl) {
    const params = new URLSearchParams(window.location.search);
    filterNames.forEach((n) => { if (params.get(n) !== null) state.filters[n] = params.get(n); });
    state.page = Math.max(0, Number(params.get('page') || 0));
  } else if (initialFilters) {
    filterNames.forEach((n) => { if (initialFilters[n]) state.filters[n] = initialFilters[n]; });
  }

  const listRegion = el('div', { 'aria-live': 'polite' });
  const pagerRegion = el('div');
  const createBtn = canCreate ? button(`New ${cfg.singular}`, { variant: 'primary-rounded', icon: '+', onClick: () => openForm(null) }) : null;

  const filterForm = el('form', { class: 'filter-bar', role: 'search', 'aria-label': `Filter ${cfg.plural.toLowerCase()}` },
    el('div', { class: 'row g-2' },
      el('div', { class: 'col-6 col-md-3 col-lg-2' }, field({ name: 'from', label: 'From', type: 'date', value: state.filters.from })),
      el('div', { class: 'col-6 col-md-3 col-lg-2' }, field({ name: 'to', label: 'To', type: 'date', value: state.filters.to })),
      cfg.filters.map((f) => el('div', { class: 'col-6 col-md-3 col-lg-2' }, field({ name: f.name, label: f.label, type: 'select', options: f.options, value: state.filters[f.name] }))),
      el('div', { class: 'col-6 col-md-3 col-lg-2' }, field({ name: 'tag', label: 'Tag', value: state.filters.tag, max: 30, placeholder: 'e.g. setup' })),
      el('div', { class: 'col-12 col-md-6 col-lg-3' }, field({ name: 'q', label: 'Search', type: 'search', value: state.filters.q, max: 100, placeholder: 'Search text…' })),
      cfg.openFirst ? el('div', { class: 'col-12 col-md-3 col-lg-2 d-flex align-items-end' }, field({ name: 'openFirst', label: 'Open first', type: 'checkbox', value: state.filters.openFirst !== 'false' })) : null,
      el('div', { class: 'col-12 col-lg filter-actions' },
        button('Apply filters', { type: 'submit' }),
        button('Reset', { onClick: () => { filterForm.reset(); filterForm.querySelectorAll('input:not([type=checkbox]), select').forEach((i) => { i.value = ''; }); const of = filterForm.querySelector('[name=openFirst]'); if (of) of.checked = true; applyFilters(); } }))));

  filterForm.addEventListener('submit', (e) => {
    e.preventDefault();
    applyFilters();
  });

  function applyFilters() {
    const data = new FormData(filterForm);
    state.filters = {};
    filterNames.forEach((n) => {
      if (n === 'openFirst') {
        const box = filterForm.querySelector('[name=openFirst]');
        if (box && !box.checked) state.filters.openFirst = 'false';
        return;
      }
      const v = (data.get(n) || '').toString().trim();
      if (v) state.filters[n] = v;
    });
    if (state.filters.from && state.filters.to && state.filters.from > state.filters.to) {
      clear(listRegion, alertBox('"From" must be on or before "To".'));
      return;
    }
    state.page = 0;
    load();
  }

  function syncLocation() {
    if (!syncUrl) return;
    const params = new URLSearchParams();
    Object.entries(state.filters).forEach(([k, v]) => params.set(k, v));
    if (state.page) params.set('page', state.page);
    const qs = params.toString();
    window.history.replaceState(null, '', `${window.location.pathname}${qs ? `?${qs}` : ''}${window.location.hash}`);
  }

  const canEdit = (item) => (type === 'feedback' ? item.editable : !readOnly && user.role === 'NEW_RECRUIT' && item.recruitId === user.id);

  async function load() {
    syncLocation();
    clear(listRegion, spinner());
    clear(pagerRegion);
    try {
      const page = await api(cfg.endpoint, { query: { ...state.filters, recruitId, page: state.page, size: state.size } });
      renderList(page);
    } catch (err) {
      clear(listRegion, alertBox(err.message));
    }
  }

  function renderList(page) {
    if (!page.content.length) {
      clear(listRegion, emptyState(cfg.emptyText, createBtn ? button(`New ${cfg.singular}`, { variant: 'primary-rounded', icon: '+', onClick: () => openForm(null) }) : null));
    } else if (cfg.layout === 'table') {
      clear(listRegion, el('table', { class: 'table-ds' },
        el('caption', { class: 'visually-hidden', text: cfg.plural }),
        el('thead', {}, el('tr', {}, cfg.columns.map((c) => el('th', { scope: 'col', text: c.label })), el('th', { scope: 'col' }, el('span', { class: 'visually-hidden', text: 'Actions' })))),
        el('tbody', {}, page.content.map((item) => el('tr', {},
          cfg.columns.map((c) => el('td', { 'data-label': c.label }, c.render(item))),
          el('td', {}, actions(item)))))));
    } else {
      clear(listRegion, el('div', { class: 'entry-cards' }, page.content.map((item) => el('article', { class: `entry-card${item.pinned ? ' pinned' : ''}` }, cfg.card(item), actions(item)))));
    }
    const first = page.totalElements ? page.page * page.size + 1 : 0;
    const last = Math.min(page.totalElements, (page.page + 1) * page.size);
    clear(pagerRegion, el('nav', { class: 'pagination-bar', 'aria-label': 'Pagination' },
      el('span', { text: `Showing ${first}–${last} of ${page.totalElements}` }),
      el('div', { class: 'page-actions' },
        button('Previous', { small: true, disabled: page.page === 0, onClick: () => { state.page -= 1; load(); } }),
        el('span', { class: 'align-self-center', text: `Page ${page.totalPages ? page.page + 1 : 0} of ${page.totalPages}` }),
        button('Next', { small: true, disabled: page.page + 1 >= page.totalPages, onClick: () => { state.page += 1; load(); } }))));
  }

  function actions(item) {
    if (!canEdit(item)) return null;
    const label = item.title || cfg.singular;
    return el('div', { class: 'row-actions' },
      type === 'issues' && item.status !== 'RESOLVED' ? button('Resolve', { small: true, 'aria-label': `Resolve ${label}`, onClick: () => openResolve(item) }) : null,
      type === 'notes' ? button(item.pinned ? 'Unpin' : 'Pin', { small: true, 'aria-label': `${item.pinned ? 'Unpin' : 'Pin'} ${label}`, onClick: () => togglePin(item) }) : null,
      button('Edit', { small: true, 'aria-label': `Edit ${label}`, onClick: () => openForm(item) }),
      button('Delete', { small: true, variant: 'danger', 'aria-label': `Delete ${label}`, onClick: () => remove(item) }));
  }

  function visibleFields(item) {
    return cfg.fields.filter((f) => !(f.recruitOnly && user.role !== 'NEW_RECRUIT') && !(f.editOnly && !item));
  }

  function toBody(item, overrides = {}) {
    const body = {};
    cfg.fields.forEach((f) => { body[f.name] = item[f.name]; });
    body.version = item.version;
    if (recruitId && user.role === 'MANAGER') body.recruitId = recruitId;
    return { ...body, ...overrides };
  }

  function buildForm(item) {
    const form = el('form', { novalidate: true });
    visibleFields(item).forEach((f) => {
      let value = item ? item[f.name] : (f.defaultValue ? f.defaultValue() : '');
      if (f.type === 'tags') value = (value || []).join(', ');
      const options = !item && f.createOptions ? f.createOptions : f.options;
      const node = field({ ...f, type: f.type === 'tags' ? 'text' : f.type, options, value, max: f.type === 'tags' ? 330 : f.max });
      if (f.type === 'textarea' && f.max) {
        const area = node.querySelector('textarea');
        const counter = el('span', { class: 'char-count', 'aria-hidden': 'true' });
        const update = () => { counter.textContent = `${area.value.length}/${f.max}`; };
        area.addEventListener('input', update);
        update();
        node.querySelector('label').append(counter);
      }
      form.append(node);
    });
    return form;
  }

  function readForm(form) {
    const body = {};
    visibleFields(true).forEach((f) => {
      const input = form.querySelector(`[name="${f.name}"]`);
      if (!input) return;
      if (f.type === 'checkbox') body[f.name] = input.checked;
      else if (f.type === 'number') body[f.name] = input.value === '' ? null : Number(input.value);
      else if (f.type === 'tags') body[f.name] = input.value.split(',').map((t) => t.trim()).filter(Boolean);
      else body[f.name] = input.value.trim() === '' ? null : input.value;
    });
    return body;
  }

  function validate(form, body) {
    const errors = [];
    visibleFields(true).forEach((f) => {
      if (!(f.name in body)) return;
      if (f.required && (body[f.name] === null || body[f.name] === '')) errors.push({ field: f.name, message: 'is required' });
      if (f.max && typeof body[f.name] === 'string' && body[f.name].length > f.max) errors.push({ field: f.name, message: `must be at most ${f.max} characters` });
    });
    if (type === 'issues' && body.status === 'RESOLVED' && !body.resolution) errors.push({ field: 'resolution', message: 'is required when the issue is resolved' });
    if (type === 'tasks' && body.timeSpentMinutes !== null && (body.timeSpentMinutes < 0 || body.timeSpentMinutes > 1440 || !Number.isInteger(body.timeSpentMinutes))) errors.push({ field: 'timeSpentMinutes', message: 'must be a whole number between 0 and 1440' });
    if (errors.length) {
      showFieldErrors(form, { status: 400, message: 'Please fix the highlighted fields.', fieldErrors: errors });
      return false;
    }
    return true;
  }

  function openForm(item) {
    const form = buildForm(item);
    const save = button(item ? `Save ${cfg.singular}` : `Add ${cfg.singular}`, { variant: 'primary', type: 'submit' });
    const m = modal({ title: item ? `Edit ${cfg.singular}` : `New ${cfg.singular}`, body: form, footer: [button('Cancel', { 'data-bs-dismiss': 'modal' }), save] });
    save.addEventListener('click', () => form.requestSubmit());
    form.addEventListener('submit', async (e) => {
      e.preventDefault();
      clearFieldErrors(form);
      const values = readForm(form);
      if (!validate(form, values)) return;
      const body = item ? toBody(item, values) : { ...values, ...(recruitId && user.role === 'MANAGER' ? { recruitId } : {}) };
      setBusy(save, true, 'Saving…');
      try {
        await api(item ? `${cfg.endpoint}/${item.id}` : cfg.endpoint, { method: item ? 'PUT' : 'POST', body });
        m.hide();
        toast(item ? `${humanize(cfg.singular)} updated` : `${humanize(cfg.singular)} added`);
        load();
      } catch (err) {
        showFieldErrors(form, err);
      } finally {
        setBusy(save, false);
      }
    });
    m.root.addEventListener('shown.bs.modal', () => form.querySelector('input, textarea, select')?.focus());
    m.show();
  }

  function openResolve(item) {
    const form = el('form', { novalidate: true }, field({ name: 'resolution', label: 'How was it resolved?', type: 'textarea', required: true, max: 2000, value: item.resolution }));
    const save = button('Mark resolved', { variant: 'primary', type: 'submit' });
    const m = modal({ title: `Resolve: ${item.title}`, body: form, footer: [button('Cancel', { 'data-bs-dismiss': 'modal' }), save] });
    save.addEventListener('click', () => form.requestSubmit());
    form.addEventListener('submit', async (e) => {
      e.preventDefault();
      const resolution = form.querySelector('[name=resolution]').value.trim();
      if (!resolution) {
        showFieldErrors(form, { status: 400, message: 'Please describe the resolution.', fieldErrors: [{ field: 'resolution', message: 'is required' }] });
        return;
      }
      setBusy(save, true, 'Saving…');
      try {
        await api(`${cfg.endpoint}/${item.id}`, { method: 'PUT', body: toBody(item, { status: 'RESOLVED', resolution }) });
        m.hide();
        toast('Issue resolved');
        load();
      } catch (err) {
        showFieldErrors(form, err);
      } finally {
        setBusy(save, false);
      }
    });
    m.show();
  }

  async function togglePin(item) {
    try {
      await api(`${cfg.endpoint}/${item.id}`, { method: 'PUT', body: toBody(item, { pinned: !item.pinned }) });
      load();
    } catch (err) {
      toast(err.message, 'danger');
    }
  }

  async function remove(item) {
    const ok = await confirmDialog({ title: `Delete ${cfg.singular}?`, message: `Delete "${item.title || formatDate(item[cfg.dateField])}"? This cannot be undone.` });
    if (!ok) return;
    try {
      await api(`${cfg.endpoint}/${item.id}`, { method: 'DELETE' });
      toast(`${humanize(cfg.singular)} deleted`);
      load();
    } catch (err) {
      toast(err.message, 'danger');
    }
  }

  clear(container,
    createBtn ? el('div', { class: 'd-flex justify-content-end mb-3' }, createBtn) : null,
    filterForm, listRegion, pagerRegion);
  load();
  return { openCreate: () => openForm(null), reload: load };
}
