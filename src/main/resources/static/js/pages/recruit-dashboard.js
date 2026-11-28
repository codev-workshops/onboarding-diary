import { api } from '../api.js';
import { initPage, pageHeader } from '../layout.js';
import { el, clear, button, alertBox } from '../ui.js';
import { stat, activityList, recruitLink } from '../widgets.js';
import { openExportModal } from '../export.js';
import { mountAnalytics, periodQuery, withQuery } from '../charts.js';

const user = await initPage({ roles: ['NEW_RECRUIT'], active: 'dashboard' });
const app = document.getElementById('app');
const analyticsHost = el('div');
try {
  const d = await api('/api/dashboard');
  const subtitle = [d.onboardingDay ? `Day ${d.onboardingDay} of onboarding` : null, `Manager: ${d.manager ? d.manager.fullName : 'Not yet assigned'}`].filter(Boolean).join(' · ');
  const quickLink = (label, href) => el('a', { class: 'btn btn-primary-rounded', href }, el('span', { 'aria-hidden': 'true', text: '+' }), label);
  clear(app,
    pageHeader(`Welcome back, ${user.fullName.split(' ')[0]}`, subtitle,
      button('Export report', { onClick: () => openExportModal({ mode: 'recruit', recruitId: user.id, recruitName: user.fullName, startDate: user.startDate }) })),
    el('div', { class: 'stat-grid' },
      stat('Tasks done this week', d.tasksCompletedThisWeek, { href: '/recruit/tasks.html?status=COMPLETED' }),
      stat('Tasks in progress', d.tasksInProgress, { href: '/recruit/tasks.html?status=IN_PROGRESS' }),
      stat('Open issues', d.openIssues, { note: `${d.openHighOrCriticalIssues} high or critical`, alert: d.openHighOrCriticalIssues > 0, href: '/recruit/issues.html' }),
      stat('Feedback (30 days)', d.feedbackLast30Days, { href: '/recruit/feedback.html' })),
    el('section', { class: 'card-ds', 'aria-labelledby': 'qa-title' },
      el('h2', { id: 'qa-title', text: 'Quick add' }),
      el('div', { class: 'quick-add' },
        quickLink('Task', '/recruit/tasks.html?new=1'),
        quickLink('Issue', '/recruit/issues.html?new=1'),
        quickLink('Feedback', '/recruit/feedback.html?new=1'),
        quickLink('Note', '/recruit/notes.html?new=1'))),
    el('section', { class: 'card-ds', 'aria-labelledby': 'ra-title' },
      el('h2', { id: 'ra-title', text: 'Recent activity' }),
      activityList(d.recentActivity, { linkFor: recruitLink })),
    analyticsHost);
  mountAnalytics(analyticsHost, {
    title: 'My progress',
    endpoint: () => `/api/analytics/recruits/${user.id}`,
    charts: [
      { title: 'Tasks completed', kind: 'bar', series: ['tasksCompleted'], note: 'Click a bar to see those tasks.', link: (p) => withQuery('/recruit/tasks.html', { status: 'COMPLETED', ...periodQuery(p) }) },
      { title: 'Issues opened vs resolved', kind: 'bar', series: ['issuesOpened', 'issuesResolved'], note: 'Click an "opened" bar to see those issues.', link: (p, key) => (key === 'issuesResolved' ? null : withQuery('/recruit/issues.html', { ...periodQuery(p), openFirst: 'false' })) },
      { title: 'Time spent per tag', kind: 'hbar', series: 'timeByTag', note: 'Based on logged task time.', link: (t) => (t.x.startsWith('(') ? null : withQuery('/recruit/tasks.html', { tag: t.x })) },
    ],
  });
} catch (err) {
  clear(app, alertBox(err.message));
}
