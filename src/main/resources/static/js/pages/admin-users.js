import { api } from '../api.js';
import { initPage, pageHeader } from '../layout.js';
import {
  el, clear, button, field, modal, toast, confirmDialog, setBusy, showFieldErrors, clearFieldErrors,
  alertBox, spinner, emptyState, formatDate, humanize,
} from '../ui.js';

const me = await initPage({ roles: ['ADMIN'], active: 'users' });
const app = document.getElementById('app');
const ROLES = ['NEW_RECRUIT', 'MANAGER', 'ADMIN'];
const params = new URLSearchParams(window.location.search);
const state = { page: 0, size: 20, filters: { role: params.get('role') || '', enabled: params.get('enabled') || '', unassigned: params.get('unassigned') === 'true', q: params.get('q') || '' } };
const listHost = el('div', { 'aria-live': 'polite' });
const pagerHost = el('div');

async function managerOptions() {
  const managers = await api('/api/admin/managers');
  return [{ value: '', label: 'Unassigned' }, ...managers.map((m) => ({ value: m.id, label: `${m.fullName} (${m.recruitCount} recruit${m.recruitCount === 1 ? '' : 's'})` }))];
}

const filterForm = el('form', { class: 'filter-bar', role: 'search', 'aria-label': 'Filter users' },
  el('div', { class: 'row g-2 align-items-end' },
    el('div', { class: 'col-6 col-md-3' }, field({ name: 'role', label: 'Role', type: 'select', options: [{ value: '', label: 'All' }, ...ROLES.map((r) => ({ value: r, label: humanize(r) }))], value: state.filters.role })),
    el('div', { class: 'col-6 col-md-2' }, field({ name: 'enabled', label: 'Status', type: 'select', options: [{ value: '', label: 'All' }, { value: 'true', label: 'Enabled' }, { value: 'false', label: 'Disabled' }], value: state.filters.enabled })),
    el('div', { class: 'col-12 col-md-4' }, field({ name: 'q', label: 'Search', type: 'search', max: 100, value: state.filters.q, placeholder: 'Name, username or email' })),
    el('div', { class: 'col-12 col-md-3' }, field({ name: 'unassigned', label: 'Unassigned recruits only', type: 'checkbox', value: state.filters.unassigned })),
    el('div', { class: 'col-12 filter-actions' }, button('Apply filters', { type: 'submit' }), button('Reset', { onClick: () => { filterForm.reset(); filterForm.role.value = ''; filterForm.enabled.value = ''; filterForm.q.value = ''; filterForm.unassigned.checked = false; apply(); } }))));
filterForm.addEventListener('submit', (e) => { e.preventDefault(); apply(); });

function apply() {
  state.filters = { role: filterForm.role.value, enabled: filterForm.enabled.value, q: filterForm.q.value.trim(), unassigned: filterForm.unassigned.checked };
  state.page = 0;
  load();
}

async function load() {
  const qs = new URLSearchParams();
  Object.entries(state.filters).forEach(([k, v]) => { if (v) qs.set(k, v); });
  window.history.replaceState(null, '', `${window.location.pathname}${qs.toString() ? `?${qs}` : ''}`);
  clear(listHost, spinner());
  clear(pagerHost);
  try {
    const page = await api('/api/admin/users', { query: { ...state.filters, unassigned: state.filters.unassigned || null, page: state.page, size: state.size } });
    render(page);
  } catch (err) {
    clear(listHost, alertBox(err.message));
  }
}

function render(page) {
  if (!page.content.length) {
    clear(listHost, emptyState('No users match these filters.'));
    return;
  }
  clear(listHost, el('table', { class: 'table-ds' },
    el('caption', { class: 'visually-hidden', text: 'Users' }),
    el('thead', {}, el('tr', {}, ['Name', 'Username', 'Email', 'Role', 'Manager', 'Status', 'Created'].map((h) => el('th', { scope: 'col', text: h })), el('th', { scope: 'col' }, el('span', { class: 'visually-hidden', text: 'Actions' })))),
    el('tbody', {}, page.content.map((u) => el('tr', {},
      el('td', { 'data-label': 'Name' }, el('span', { class: 'cell-title', text: u.fullName }), u.id === me.id ? el('span', { class: 'small-muted', text: ' (you)' }) : null),
      el('td', { 'data-label': 'Username', text: u.username }),
      el('td', { 'data-label': 'Email', text: u.email }),
      el('td', { 'data-label': 'Role', text: humanize(u.role) }),
      el('td', { 'data-label': 'Manager', text: u.role === 'NEW_RECRUIT' ? (u.manager ? u.manager.fullName : 'Unassigned') : '—' }),
      el('td', { 'data-label': 'Status' }, el('span', { class: `badge-status ${u.enabled ? 'status-completed' : 'status-blocked'}`, text: u.enabled ? 'Enabled' : 'Disabled' })),
      el('td', { 'data-label': 'Created', text: formatDate(u.createdAt) }),
      el('td', {}, rowMenu(u)))))));
  const first = page.page * page.size + 1;
  const last = Math.min(page.totalElements, (page.page + 1) * page.size);
  clear(pagerHost, el('nav', { class: 'pagination-bar', 'aria-label': 'Pagination' },
    el('span', { text: `Showing ${first}–${last} of ${page.totalElements}` }),
    el('div', { class: 'page-actions' },
      button('Previous', { small: true, disabled: page.page === 0, onClick: () => { state.page -= 1; load(); } }),
      button('Next', { small: true, disabled: page.page + 1 >= page.totalPages, onClick: () => { state.page += 1; load(); } }))));
}

function rowMenu(u) {
  const id = `menu-${u.id}`;
  const item = (label, onClick, danger = false) => el('li', {}, el('button', { type: 'button', class: `dropdown-item${danger ? ' text-danger' : ''}`, text: label, onClick }));
  return el('div', { class: 'dropdown text-end' },
    el('button', { class: 'btn btn-tertiary btn-sm-ds dropdown-toggle', type: 'button', id, 'data-bs-toggle': 'dropdown', 'data-bs-popper-config': '{"strategy":"fixed"}', 'aria-expanded': 'false', 'aria-label': `Actions for ${u.fullName}`, text: 'Actions' }),
    el('ul', { class: 'dropdown-menu dropdown-menu-end', 'aria-labelledby': id },
      item('Edit', () => openUserForm(u)),
      u.role === 'NEW_RECRUIT' ? item('Assign manager', () => openAssign(u)) : null,
      item('Reset password', () => openReset(u)),
      u.id !== me.id ? item(u.enabled ? 'Disable' : 'Enable', () => toggleStatus(u)) : null,
      u.id !== me.id ? item('Delete', () => removeUser(u), true) : null));
}

async function openUserForm(u) {
  const editing = !!u;
  const managers = await managerOptions();
  const form = el('form', { novalidate: true },
    el('div', { class: 'row g-2' },
      el('div', { class: 'col-sm-6' }, field({ name: 'fullName', label: 'Full name', required: true, max: 100, value: u?.fullName })),
      el('div', { class: 'col-sm-6' }, field({ name: 'username', label: 'Username', required: true, max: 50, value: u?.username })),
      el('div', { class: 'col-sm-6' }, field({ name: 'email', label: 'Email', type: 'email', required: true, max: 254, value: u?.email })),
      el('div', { class: 'col-sm-6' }, field({ name: 'role', label: 'Role', type: 'select', required: true, options: ROLES, value: u?.role || 'NEW_RECRUIT' })),
      editing ? null : el('div', { class: 'col-sm-6' }, field({ name: 'password', label: 'Initial password', type: 'password', required: true, help: '8-72 characters with a letter and a digit' })),
      el('div', { class: 'col-sm-6 manager-field' }, field({ name: 'managerId', label: 'Manager', type: 'select', options: managers, value: u?.manager?.id ?? '' })),
      el('div', { class: 'col-sm-6' }, field({ name: 'startDate', label: 'Start date', type: 'date', value: u?.startDate })),
      el('div', { class: 'col-sm-6' }, field({ name: 'jobTitle', label: 'Job title', max: 100, value: u?.jobTitle })),
      el('div', { class: 'col-sm-6' }, field({ name: 'department', label: 'Department', max: 100, value: u?.department }))),
    el('div', { class: 'role-warning' }));
  const managerField = form.querySelector('.manager-field');
  const warning = form.querySelector('.role-warning');
  const syncRole = () => {
    managerField.hidden = form.role.value !== 'NEW_RECRUIT';
    clear(warning);
    if (editing && u.role === 'MANAGER' && form.role.value !== 'MANAGER') {
      warning.append(alertBox('A manager who still has assigned recruits cannot change role. Reassign their recruits first.', 'info'));
    }
    if (editing && u.id === me.id && form.role.value !== u.role) {
      warning.append(alertBox('You cannot change your own role.', 'info'));
    }
  };
  form.role.addEventListener('change', syncRole);
  syncRole();
  const save = button(editing ? 'Save user' : 'Create user', { variant: 'primary', type: 'submit' });
  const m = modal({ title: editing ? `Edit ${u.fullName}` : 'New user', body: form, footer: [button('Cancel', { 'data-bs-dismiss': 'modal' }), save], size: 'modal-lg' });
  save.addEventListener('click', () => form.requestSubmit());
  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    clearFieldErrors(form);
    const val = (n) => (form[n] && form[n].value.trim()) || null;
    const body = {
      fullName: val('fullName'), username: val('username'), email: val('email'), role: form.role.value,
      managerId: form.role.value === 'NEW_RECRUIT' && form.managerId.value ? Number(form.managerId.value) : null,
      startDate: val('startDate'), jobTitle: val('jobTitle'), department: val('department'),
    };
    if (editing) body.version = u.version;
    else body.password = form.password.value;
    const errors = ['fullName', 'username', 'email'].filter((n) => !body[n]).map((n) => ({ field: n, message: 'is required' }));
    if (!editing && !body.password) errors.push({ field: 'password', message: 'is required' });
    if (errors.length) {
      showFieldErrors(form, { status: 400, message: 'Please fix the highlighted fields.', fieldErrors: errors });
      return;
    }
    setBusy(save, true, 'Saving…');
    try {
      await api(editing ? `/api/admin/users/${u.id}` : '/api/admin/users', { method: editing ? 'PUT' : 'POST', body });
      m.hide();
      toast(editing ? 'User updated' : 'User created');
      load();
    } catch (err) {
      showFieldErrors(form, err);
    } finally {
      setBusy(save, false);
    }
  });
  m.show();
}

async function openAssign(u) {
  const form = el('form', { novalidate: true }, field({ name: 'managerId', label: 'Manager', type: 'select', options: await managerOptions(), value: u.manager?.id ?? '' }));
  const save = button('Save assignment', { variant: 'primary', type: 'submit' });
  const m = modal({ title: `Assign manager: ${u.fullName}`, body: form, footer: [button('Cancel', { 'data-bs-dismiss': 'modal' }), save] });
  save.addEventListener('click', () => form.requestSubmit());
  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    setBusy(save, true, 'Saving…');
    try {
      await api(`/api/admin/users/${u.id}/manager`, { method: 'PUT', body: { managerId: form.managerId.value ? Number(form.managerId.value) : null } });
      m.hide();
      toast('Assignment saved');
      load();
    } catch (err) {
      showFieldErrors(form, err);
    } finally {
      setBusy(save, false);
    }
  });
  m.show();
}

function openReset(u) {
  const form = el('form', { novalidate: true }, field({ name: 'newPassword', label: 'New password', type: 'password', required: true, help: '8-72 characters with a letter and a digit' }));
  const save = button('Reset password', { variant: 'primary', type: 'submit' });
  const m = modal({ title: `Reset password: ${u.fullName}`, body: form, footer: [button('Cancel', { 'data-bs-dismiss': 'modal' }), save] });
  save.addEventListener('click', () => form.requestSubmit());
  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    if (!form.newPassword.value) {
      showFieldErrors(form, { status: 400, message: 'Please enter a new password.', fieldErrors: [{ field: 'newPassword', message: 'is required' }] });
      return;
    }
    setBusy(save, true, 'Saving…');
    try {
      await api(`/api/admin/users/${u.id}/password`, { method: 'PUT', body: { newPassword: form.newPassword.value } });
      m.hide();
      toast('Password reset');
    } catch (err) {
      showFieldErrors(form, err);
    } finally {
      setBusy(save, false);
    }
  });
  m.show();
}

async function toggleStatus(u) {
  if (u.enabled && !(await confirmDialog({ title: 'Disable user?', message: `${u.fullName} will be signed out and unable to log in. Their data is kept.`, confirmText: 'Disable' }))) return;
  try {
    await api(`/api/admin/users/${u.id}/status`, { method: 'PUT', body: { enabled: !u.enabled } });
    toast(u.enabled ? 'User disabled' : 'User enabled');
    load();
  } catch (err) {
    toast(err.message, 'danger');
  }
}

async function removeUser(u) {
  if (!(await confirmDialog({ title: 'Delete user?', message: `Delete ${u.fullName}? Only users without diary entries, feedback or recruits can be deleted.` }))) return;
  try {
    await api(`/api/admin/users/${u.id}`, { method: 'DELETE' });
    toast('User deleted');
    load();
  } catch (err) {
    toast(err.message, 'danger');
  }
}

clear(app, pageHeader('User management', 'Create accounts, change roles and assign recruits to managers.', button('New user', { variant: 'primary-rounded', icon: '+', onClick: () => openUserForm(null) })), filterForm, listHost, pagerHost);
load();
