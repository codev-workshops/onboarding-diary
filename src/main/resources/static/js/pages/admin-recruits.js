import { api } from '../api.js';
import { initPage, pageHeader } from '../layout.js';
import { el, clear, button, alertBox, formatDate, spinner, emptyState } from '../ui.js';
import { openExportModal } from '../export.js';

await initPage({ roles: ['ADMIN'], active: 'recruits' });
const app = document.getElementById('app');
const host = el('div', { 'aria-live': 'polite' }, spinner());
clear(app, pageHeader('Recruits', 'Open any recruit\'s diary (read-only) or export a report.'), host);

try {
  const page = await api('/api/admin/users', { query: { role: 'NEW_RECRUIT', size: 100 } });
  if (!page.content.length) {
    clear(host, emptyState('No recruits yet.'));
  } else {
    clear(host, el('table', { class: 'table-ds' },
      el('thead', {}, el('tr', {}, ['Recruit', 'Job title', 'Start date', 'Manager', 'Status'].map((h) => el('th', { scope: 'col', text: h })), el('th', { scope: 'col' }, el('span', { class: 'visually-hidden', text: 'Actions' })))),
      el('tbody', {}, page.content.map((u) => el('tr', {},
        el('td', { 'data-label': 'Recruit' }, el('div', { class: 'cell-title', text: u.fullName }), el('div', { class: 'cell-sub', text: u.username })),
        el('td', { 'data-label': 'Job title', text: u.jobTitle || '—' }),
        el('td', { 'data-label': 'Start date', text: formatDate(u.startDate) }),
        el('td', { 'data-label': 'Manager', text: u.manager ? u.manager.fullName : 'Unassigned' }),
        el('td', { 'data-label': 'Status', text: u.enabled ? 'Enabled' : 'Disabled' }),
        el('td', {}, el('div', { class: 'row-actions' },
          el('a', { class: 'btn btn-tertiary btn-sm-ds', href: `/diary.html?recruitId=${u.id}&from=recruits`, 'aria-label': `View diary of ${u.fullName}`, text: 'View diary' }),
          button('Export', { small: true, 'aria-label': `Export report for ${u.fullName}`, onClick: () => openExportModal({ mode: 'recruit', recruitId: u.id, recruitName: u.fullName, startDate: u.startDate }) }))))))));
  }
} catch (err) {
  clear(host, alertBox(err.message));
}
