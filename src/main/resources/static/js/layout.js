import { api } from './api.js';
import { el, clear, setAppTimeZone } from './ui.js';

const NAV = {
  NEW_RECRUIT: [
    ['dashboard', '/recruit/dashboard.html', 'Dashboard'],
    ['tasks', '/recruit/tasks.html', 'Tasks'],
    ['issues', '/recruit/issues.html', 'Issues'],
    ['feedback', '/recruit/feedback.html', 'Feedback'],
    ['notes', '/recruit/notes.html', 'Notes'],
  ],
  MANAGER: [
    ['dashboard', '/manager/dashboard.html', 'Dashboard'],
    ['team', '/manager/team.html', 'Team'],
  ],
  ADMIN: [
    ['dashboard', '/admin/dashboard.html', 'Dashboard'],
    ['users', '/admin/users.html', 'Users'],
    ['recruits', '/admin/recruits.html', 'Recruits'],
  ],
};

export const HOME = {
  NEW_RECRUIT: '/recruit/dashboard.html',
  MANAGER: '/manager/dashboard.html',
  ADMIN: '/admin/dashboard.html',
};

/** Loads the current user, enforces allowed roles and renders the navbar. */
export async function initPage({ roles, active } = {}) {
  const [user, config] = await Promise.all([
    api('/api/auth/me'),
    api('/api/auth/config', { redirectOn401: false }).catch(() => ({})),
  ]);
  setAppTimeZone(config.timezone);
  if (roles && !roles.includes(user.role)) {
    window.location.replace(HOME[user.role]);
    return new Promise(() => {});
  }
  renderNav(user, active);
  return user;
}

async function logout() {
  try {
    await api('/api/auth/logout', { method: 'POST', redirectOn401: false });
  } finally {
    window.location.replace('/login.html');
  }
}

function renderNav(user, active) {
  const header = document.getElementById('app-nav');
  const links = NAV[user.role].map(([key, href, label]) => el('li', { class: 'nav-item' },
    el('a', { class: `nav-link${key === active ? ' active' : ''}`, href, 'aria-current': key === active ? 'page' : null, text: label })));
  const menuId = 'user-menu';
  clear(header, el('nav', { class: 'navbar navbar-expand-lg app-navbar', 'aria-label': 'Main navigation' },
    el('div', { class: 'container' },
      el('a', { class: 'navbar-brand', href: '/' }, el('span', { class: 'brand-mark', 'aria-hidden': 'true', text: 'OD' }), 'Onboarding Diary'),
      el('button', { class: 'navbar-toggler', type: 'button', 'data-bs-toggle': 'collapse', 'data-bs-target': '#main-nav', 'aria-controls': 'main-nav', 'aria-expanded': 'false', 'aria-label': 'Toggle navigation' },
        el('span', { class: 'navbar-toggler-icon' })),
      el('div', { class: 'collapse navbar-collapse', id: 'main-nav' },
        el('ul', { class: 'navbar-nav me-auto' }, links),
        el('form', { class: 'nav-search', role: 'search', action: '/search.html', method: 'get' },
          el('label', { class: 'visually-hidden', for: 'nav-search-q', text: 'Search the diary' }),
          el('input', { class: 'form-control form-control-sm', type: 'search', id: 'nav-search-q', name: 'q', maxlength: '100', placeholder: 'Search entries…' })),
        el('div', { class: 'dropdown' },
          el('button', { class: 'btn btn-tertiary dropdown-toggle', type: 'button', id: menuId, 'data-bs-toggle': 'dropdown', 'aria-expanded': 'false' }, user.fullName),
          el('ul', { class: 'dropdown-menu dropdown-menu-end', 'aria-labelledby': menuId },
            el('li', {}, el('span', { class: 'dropdown-item-text small-muted', text: user.role.replace('_', ' ') })),
            el('li', {}, el('a', { class: 'dropdown-item', href: '/profile.html', text: 'Profile' })),
            el('li', {}, el('button', { class: 'dropdown-item', type: 'button', onClick: logout, text: 'Log out' }))))))));
}

export function pageHeader(title, subtitle, ...actions) {
  return el('div', { class: 'page-header' },
    el('div', {}, el('h1', { text: title }), subtitle ? el('p', { class: 'page-subtitle' }, subtitle) : null),
    el('div', { class: 'page-actions' }, actions));
}
