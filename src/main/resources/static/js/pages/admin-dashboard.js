import { api } from '../api.js';
import { initPage, pageHeader } from '../layout.js';
import { el, clear, button, alertBox } from '../ui.js';
import { stat } from '../widgets.js';
import { openExportModal } from '../export.js';
import { mountAnalytics, periodQuery, withQuery } from '../charts.js';

await initPage({ roles: ['ADMIN'], active: 'dashboard' });
const app = document.getElementById('app');
const analyticsHost = el('div');

async function exportTeam(manager) {
  const page = await api('/api/admin/users', { query: { role: 'NEW_RECRUIT', size: 100 } });
  const team = page.content.filter((u) => u.manager && u.manager.id === manager.managerId).map((u) => ({ recruitId: u.id, fullName: u.fullName }));
  openExportModal({ mode: 'team', team, managerId: manager.managerId, managerName: manager.fullName });
}

try {
  const d = await api('/api/dashboard');
  clear(app,
    pageHeader('Admin dashboard', 'Users, assignments and activity across the organisation.', el('a', { class: 'btn btn-tertiary', href: '/admin/users.html', text: 'Manage users' })),
    el('div', { class: 'stat-grid' },
      stat('New recruits', d.usersByRole.NEW_RECRUIT, { href: '/admin/users.html?role=NEW_RECRUIT' }),
      stat('Managers', d.usersByRole.MANAGER, { href: '/admin/users.html?role=MANAGER' }),
      stat('Admins', d.usersByRole.ADMIN, { href: '/admin/users.html?role=ADMIN' }),
      stat('Disabled users', d.disabledUsers, { href: '/admin/users.html?enabled=false' }),
      stat('Unassigned recruits', d.unassignedRecruits, { alert: d.unassignedRecruits > 0, href: '/admin/users.html?unassigned=true' }),
      stat('Entries (last 7 days)', d.entriesLast7Days)),
    el('section', { class: 'card-ds', 'aria-labelledby': 'ml-title' },
      el('h2', { id: 'ml-title', text: 'Manager load' }),
      d.managerLoad.length ? el('table', { class: 'table-ds' },
        el('thead', {}, el('tr', {}, el('th', { scope: 'col', text: 'Manager' }), el('th', { scope: 'col', text: 'Assigned recruits' }), el('th', { scope: 'col' }, el('span', { class: 'visually-hidden', text: 'Actions' })))),
        el('tbody', {}, d.managerLoad.map((m) => el('tr', {},
          el('td', { 'data-label': 'Manager', text: m.fullName }),
          el('td', { 'data-label': 'Assigned recruits', text: String(m.recruitCount) }),
          el('td', {}, el('div', { class: 'row-actions' }, button('Export team report', { small: true, disabled: !m.recruitCount, onClick: () => exportTeam(m) }))))))) : el('p', { class: 'empty-state', text: 'No managers yet.' })),
    analyticsHost);
  const SERIES_TYPES = { tasksLogged: 'TASK', issuesOpened: 'ISSUE', feedbackLogged: 'FEEDBACK', notesLogged: 'NOTE' };
  mountAnalytics(analyticsHost, {
    title: 'Organisation trends',
    endpoint: () => '/api/analytics/team',
    charts: [
      { title: 'Entries logged per period', kind: 'bar', stacked: true, series: Object.keys(SERIES_TYPES), note: 'All recruits. Click a segment to search those entries.', link: (p, key) => withQuery('/search.html', { types: SERIES_TYPES[key], ...periodQuery(p) }) },
      { title: 'Issues opened vs resolved', kind: 'bar', series: ['issuesOpened', 'issuesResolved'], note: 'Click an "opened" bar to see those issues.', link: (p, key) => (key === 'issuesResolved' ? null : withQuery('/search.html', { types: 'ISSUE', ...periodQuery(p) })) },
    ],
  });
} catch (err) {
  clear(app, alertBox(err.message));
}
