import { el, badge, formatDate, humanize } from './ui.js';

export function stat(label, value, { note, alert = false, href } = {}) {
  const children = [el('div', { class: 'stat-label', text: label }), el('div', { class: 'stat-value', text: value ?? '—' }), note ? el('div', { class: 'stat-note', text: note }) : null];
  return href ? el('a', { class: `stat${alert ? ' stat-alert' : ''}`, href }, children) : el('div', { class: `stat${alert ? ' stat-alert' : ''}` }, children);
}

const RECRUIT_PAGES = { TASK: '/recruit/tasks.html', ISSUE: '/recruit/issues.html', FEEDBACK: '/recruit/feedback.html', NOTE: '/recruit/notes.html' };
const DIARY_TABS = { TASK: 'tasks', ISSUE: 'issues', FEEDBACK: 'feedback', NOTE: 'notes' };

/** Recent-activity feed. `linkFor(item)` returns the URL for an item. */
export function activityList(items, { showRecruit = false, linkFor } = {}) {
  if (!items.length) return el('p', { class: 'empty-state', text: 'No activity yet.' });
  return el('ul', { class: 'activity-list' }, items.map((item) => el('li', {},
    el('span', { class: 'activity-type', text: humanize(item.type) }),
    el('div', { class: 'activity-main' },
      showRecruit ? el('div', { class: 'small-muted', text: item.recruitName }) : null,
      el('a', { href: linkFor ? linkFor(item) : '#', text: item.title }),
      ' ',
      item.badge ? item.badge.split(' · ').map((b) => [badge(b), ' ']) : null),
    el('span', { class: 'activity-date', text: formatDate(item.date) }))));
}

export const recruitLink = (item) => RECRUIT_PAGES[item.type];
export const diaryLink = (item) => `/diary.html?recruitId=${item.recruitId}#${DIARY_TABS[item.type]}`;
