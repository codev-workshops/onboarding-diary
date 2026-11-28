import { api } from '../api.js';
import { initPage, pageHeader } from '../layout.js';
import { el, clear, button, alertBox, formatDate, emptyState, spinner } from '../ui.js';
import { openExportModal } from '../export.js';

const user = await initPage({ roles: ['MANAGER'], active: 'team' });
const app = document.getElementById('app');
const tableHost = el('div', { 'aria-live': 'polite' });
let team = [];
let sort = { key: null, dir: 'desc' };

const COLUMNS = [
  { key: 'fullName', label: 'Recruit', render: (r) => [el('div', { class: 'cell-title', text: r.fullName }), r.enabled ? null : el('span', { class: 'badge-status', text: 'Disabled' })] },
  { key: null, label: 'Title', render: (r) => r.jobTitle || '—' },
  { key: 'onboardingDay', label: 'Day', render: (r) => (r.onboardingDay ? `Day ${r.onboardingDay}` : '—') },
  { key: 'tasksCompletedLast7Days', label: 'Done (7d)', render: (r) => String(r.tasksCompletedLast7Days) },
  { key: 'openIssues', label: 'Open issues', render: (r) => String(r.openIssues) },
  { key: 'openHighOrCriticalIssues', label: 'High+ issues', render: (r) => (r.openHighOrCriticalIssues ? el('span', { class: 'badge-status status-critical', text: `${r.openHighOrCriticalIssues} open` }) : '0') },
  { key: 'lastActivityDate', label: 'Last activity', render: (r) => formatDate(r.lastActivityDate) },
];

async function load() {
  clear(tableHost, spinner());
  try {
    team = await api('/api/manager/recruits', { query: { sort: sort.key ? `${sort.key},${sort.dir}` : null } });
    render();
  } catch (err) {
    clear(tableHost, alertBox(err.message));
  }
}

function header(col) {
  if (!col.key) return el('th', { scope: 'col', text: col.label });
  const active = sort.key === col.key;
  return el('th', { scope: 'col', 'aria-sort': active ? (sort.dir === 'asc' ? 'ascending' : 'descending') : 'none' },
    el('button', { type: 'button', class: 'th-sort', onClick: () => { sort = { key: col.key, dir: active && sort.dir === 'desc' ? 'asc' : 'desc' }; load(); } },
      col.label, active ? (sort.dir === 'asc' ? ' ▲' : ' ▼') : ''));
}

function render() {
  if (!team.length) {
    clear(tableHost, emptyState('No recruits are assigned to you yet. An admin assigns recruits to managers.'));
    return;
  }
  clear(tableHost, el('table', { class: 'table-ds' },
    el('caption', { class: 'visually-hidden', text: 'My team' }),
    el('thead', {}, el('tr', {}, COLUMNS.map(header), el('th', { scope: 'col' }, el('span', { class: 'visually-hidden', text: 'Actions' })))),
    el('tbody', {}, team.map((r) => el('tr', {},
      COLUMNS.map((c) => el('td', { 'data-label': c.label }, c.render(r))),
      el('td', {}, el('div', { class: 'row-actions' },
        el('a', { class: 'btn btn-tertiary btn-sm-ds', href: `/diary.html?recruitId=${r.recruitId}`, 'aria-label': `View diary of ${r.fullName}`, text: 'View diary' }),
        button('Export', { small: true, 'aria-label': `Export report for ${r.fullName}`, onClick: () => openExportModal({ mode: 'recruit', recruitId: r.recruitId, recruitName: r.fullName, startDate: r.startDate }) }))))))));
}

clear(app,
  pageHeader('My team', 'Recruits assigned to you. Click a column to sort.',
    button('Export team report', { onClick: () => openExportModal({ mode: 'team', team, managerId: user.id, managerName: user.fullName }) })),
  tableHost);
load();
