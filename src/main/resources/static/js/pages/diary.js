import { api } from '../api.js';
import { initPage, pageHeader } from '../layout.js';
import { el, clear, button, alertBox, queryParam, formatDate, humanize, spinner } from '../ui.js';
import { mountEntryList } from '../entries.js';
import { stat, activityList, diaryLink } from '../widgets.js';
import { openExportModal } from '../export.js';

const activeNav = queryParam('from') === 'recruits' ? 'recruits' : 'team';
const user = await initPage({ roles: ['MANAGER', 'ADMIN'], active: activeNav });

const app = document.getElementById('app');
const recruitId = Number(queryParam('recruitId'));
const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;
const urlFilters = Object.fromEntries(['from', 'to', 'q', 'tag', 'status'].map((n) => [n, queryParam(n)])
  .filter(([n, v]) => v && (!['from', 'to'].includes(n) || ISO_DATE.test(v))));
let pendingFilters = Object.keys(urlFilters).length ? urlFilters : null;
const TABS = [['overview', 'Overview'], ['tasks', 'Tasks'], ['issues', 'Issues'], ['feedback', 'Feedback'], ['notes', 'Notes']];

async function init() {
  if (!recruitId) {
    clear(app, alertBox('No recruit selected.'));
    return;
  }
  let overview;
  try {
    overview = await api(`/api/recruits/${recruitId}/overview`);
  } catch (err) {
    clear(app, alertBox(err.status === 403 ? 'You do not have access to this recruit\'s diary.' : err.message));
    return;
  }
  const p = overview.profile;
  const subtitle = [p.jobTitle, p.department, p.startDate ? `Started ${formatDate(p.startDate)}` : null, overview.onboardingDay ? `Day ${overview.onboardingDay}` : null, `Manager: ${p.manager ? p.manager.fullName : 'Unassigned'}`].filter(Boolean).join(' · ');
  const back = user.role === 'MANAGER' ? el('a', { class: 'btn btn-tertiary', href: '/manager/team.html', text: 'Back to team' }) : el('a', { class: 'btn btn-tertiary', href: '/admin/recruits.html', text: 'Back to recruits' });
  const tabList = el('ul', { class: 'nav nav-tabs mb-3', role: 'tablist' });
  const panel = el('div', { role: 'tabpanel' });
  const tabButtons = {};
  TABS.forEach(([key, label]) => {
    const btn = el('button', { class: 'nav-link', type: 'button', role: 'tab', id: `tab-${key}`, 'aria-selected': 'false', text: label, onClick: () => show(key) });
    tabButtons[key] = btn;
    tabList.append(el('li', { class: 'nav-item', role: 'presentation' }, btn));
  });

  function show(key) {
    Object.entries(tabButtons).forEach(([k, b]) => {
      b.classList.toggle('active', k === key);
      b.setAttribute('aria-selected', String(k === key));
    });
    panel.setAttribute('aria-labelledby', `tab-${key}`);
    window.history.replaceState(null, '', `${window.location.pathname}${window.location.search}#${key}`);
    if (key === 'overview') {
      renderOverview();
      return;
    }
    clear(panel, spinner());
    const initialFilters = pendingFilters;
    pendingFilters = null;
    mountEntryList(panel, {
      type: key, user, recruitId, syncUrl: false, initialFilters,
      readOnly: key !== 'feedback',
      canCreate: key === 'feedback' && user.role === 'MANAGER',
    });
  }

  function renderOverview() {
    const o = overview;
    clear(panel,
      el('div', { class: 'stat-grid' },
        Object.entries(o.tasksByStatus).map(([s, n]) => stat(`Tasks ${humanize(s).toLowerCase()}`, n)),
        stat('Open issues', o.openIssues, { note: `${o.openHighOrCriticalIssues} high or critical`, alert: o.openHighOrCriticalIssues > 0 }),
        stat('Feedback notes', o.feedbackCount),
        stat('Notes', o.notesCount),
        stat('Last activity', formatDate(o.lastActivityDate))),
      el('section', { class: 'card-ds' }, el('h2', { text: 'Recent activity' }), activityList(o.recentActivity, { linkFor: diaryLink })));
    panel.querySelectorAll('.activity-list a').forEach((a) => a.addEventListener('click', (e) => {
      e.preventDefault();
      show(a.getAttribute('href').split('#')[1]);
    }));
  }

  clear(app,
    pageHeader(p.fullName, subtitle, back,
      button('Export report', { onClick: () => openExportModal({ mode: 'recruit', recruitId, recruitName: p.fullName, startDate: p.startDate }) })),
    el('p', { class: 'small-muted', text: user.role === 'MANAGER' ? 'Tasks, issues and notes are read-only. You can add feedback on the Feedback tab.' : 'Read-only view.' }),
    tabList, panel);
  const initial = window.location.hash.slice(1);
  show(TABS.some(([k]) => k === initial) ? initial : 'overview');
}

init();
