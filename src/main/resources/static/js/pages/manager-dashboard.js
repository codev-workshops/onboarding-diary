import { api } from '../api.js';
import { initPage, pageHeader } from '../layout.js';
import { el, clear, alertBox } from '../ui.js';
import { stat, activityList, diaryLink } from '../widgets.js';

await initPage({ roles: ['MANAGER'], active: 'dashboard' });
const app = document.getElementById('app');
try {
  const d = await api('/api/dashboard');
  clear(app,
    pageHeader('Team dashboard', 'How your recruits are doing at a glance.', el('a', { class: 'btn btn-tertiary', href: '/manager/team.html', text: 'Open team view' })),
    el('div', { class: 'stat-grid' },
      stat('Recruits', d.recruitCount, { href: '/manager/team.html' }),
      stat('Open issues', d.openIssues),
      stat('High / critical issues', d.openHighOrCriticalIssues, { alert: d.openHighOrCriticalIssues > 0 }),
      stat('Tasks done this week', d.teamTasksCompletedThisWeek)),
    el('div', { class: 'row g-4' },
      el('div', { class: 'col-lg-5' }, el('section', { class: 'card-ds h-100', 'aria-labelledby': 'na-title' },
        el('h2', { id: 'na-title', text: 'Needs attention' }),
        d.needsAttention.length
          ? el('ul', { class: 'activity-list' }, d.needsAttention.map((a) => el('li', {},
            el('div', { class: 'activity-main' }, el('a', { href: `/diary.html?recruitId=${a.recruitId}`, text: a.fullName }), el('div', { class: 'cell-sub', text: a.reason })))))
          : el('p', { class: 'empty-state', text: d.recruitCount ? 'Everyone is on track.' : 'No recruits are assigned to you yet. An admin assigns recruits.' }))),
      el('div', { class: 'col-lg-7' }, el('section', { class: 'card-ds h-100', 'aria-labelledby': 'rt-title' },
        el('h2', { id: 'rt-title', text: 'Recent team activity' }),
        activityList(d.recentActivity, { showRecruit: true, linkFor: diaryLink })))));
} catch (err) {
  clear(app, alertBox(err.message));
}
