import { api } from '../api.js';
import { initPage, pageHeader } from '../layout.js';
import { el, clear, alertBox, field } from '../ui.js';
import { stat, activityList, diaryLink } from '../widgets.js';
import { mountAnalytics, periodQuery, withQuery } from '../charts.js';

await initPage({ roles: ['MANAGER'], active: 'dashboard' });
const app = document.getElementById('app');
const analyticsHost = el('div');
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
        activityList(d.recentActivity, { showRecruit: true, linkFor: diaryLink })))),
    analyticsHost);
  if (d.recruitCount) mountTeamAnalytics();
} catch (err) {
  analyticsHost.remove();
  clear(app, alertBox(err.message));
}

async function mountTeamAnalytics() {
  const team = await api('/api/manager/recruits').catch(() => []);
  const picker = field({ name: 'analyticsRecruit', label: 'Show', type: 'select', options: [{ value: '', label: 'Whole team' }, ...team.map((r) => ({ value: String(r.recruitId), label: r.fullName }))] });
  const select = picker.querySelector('select');
  const selected = () => select.value;
  const entries = (type, tab, extra = {}) => (p) => (selected()
    ? withQuery('/diary.html', { recruitId: selected(), ...periodQuery(p), ...extra }, `#${tab}`)
    : withQuery('/search.html', { types: type, ...periodQuery(p) }));
  const charts = mountAnalytics(analyticsHost, {
    title: 'Team trends',
    endpoint: () => (selected() ? `/api/analytics/recruits/${selected()}` : '/api/analytics/team'),
    extraControls: [picker],
    charts: [
      { title: 'Tasks completed', kind: 'bar', series: ['tasksCompleted'], note: 'Click a bar to open those entries.', link: (p) => entries('TASK', 'tasks', { status: 'COMPLETED' })(p) },
      { title: 'Issues opened vs resolved', kind: 'bar', series: ['issuesOpened', 'issuesResolved'], link: (p, key) => (key === 'issuesResolved' && selected() ? withQuery('/diary.html', { recruitId: selected(), status: 'RESOLVED' }, '#issues') : entries('ISSUE', 'issues')(p)) },
      { title: 'Average days to resolve issues', kind: 'line', series: ['avgDaysToResolve'], note: 'By the week issues were resolved.' },
      { title: 'Time spent per tag', kind: 'hbar', series: 'timeByTag', link: (t) => (t.x.startsWith('(') ? null : withQuery('/search.html', { types: 'TASK', tags: t.x, recruitId: selected() })) },
    ],
  });
  select.addEventListener('change', () => charts.reload());
}
