import { api } from '../api.js';
import { el, field, button, setBusy, showFieldErrors, clearFieldErrors, queryParam } from '../ui.js';
import { HOME } from '../layout.js';

function safeNext() {
  const next = queryParam('next');
  if (!next) return null;
  let url;
  try {
    url = new URL(next, window.location.origin);
  } catch {
    return null;
  }
  if (url.origin !== window.location.origin || url.pathname.startsWith('/login')) return null;
  return url.pathname + url.search + url.hash;
}

async function init() {
  try {
    const me = await api('/api/auth/me', { redirectOn401: false });
    window.location.replace(safeNext() || HOME[me.role]);
    return;
  } catch {
    // not logged in
  }
  let config = { signupEnabled: true, demoAccounts: [] };
  try {
    config = await api('/api/auth/config', { redirectOn401: false });
  } catch {
    // keep defaults
  }
  const submit = button('Log in', { variant: 'primary', type: 'submit' });
  const form = el('form', { novalidate: true },
    field({ name: 'username', label: 'Username or email', required: true, max: 254 }),
    field({ name: 'password', label: 'Password', type: 'password', required: true }),
    submit);
  form.querySelector('[name=username]').setAttribute('autocomplete', 'username');
  form.querySelector('[name=password]').setAttribute('autocomplete', 'current-password');
  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    clearFieldErrors(form);
    const username = form.username.value.trim();
    const password = form.password.value;
    const missing = [];
    if (!username) missing.push({ field: 'username', message: 'is required' });
    if (!password) missing.push({ field: 'password', message: 'is required' });
    if (missing.length) {
      showFieldErrors(form, { status: 400, message: 'Please enter your username and password.', fieldErrors: missing });
      return;
    }
    setBusy(submit, true, 'Logging in…');
    try {
      const user = await api('/api/auth/login', { method: 'POST', body: { username, password }, redirectOn401: false });
      window.location.replace(safeNext() || HOME[user.role]);
    } catch (err) {
      showFieldErrors(form, { status: err.status, message: err.message, fieldErrors: err.status === 400 ? err.fieldErrors : [] });
      setBusy(submit, false);
    }
  });
  const card = el('div', { class: 'auth-card' },
    el('div', { class: 'd-flex align-items-center gap-2 mb-3' }, el('span', { class: 'brand-mark', 'aria-hidden': 'true', text: 'OD' }), el('span', { class: 'overline', text: 'Onboarding Diary' })),
    el('h1', { text: 'Log in' }),
    el('p', { class: 'page-subtitle mb-4', text: 'Record and follow your onboarding journey.' }),
    form,
    config.signupEnabled ? el('p', { class: 'mt-3 mb-0 small' }, 'New recruit? ', el('a', { href: '/signup.html', text: 'Create an account' })) : null,
    config.demoAccounts.length ? el('div', { class: 'demo-accounts' },
      el('span', { class: 'overline', text: 'Demo accounts (password: Password123)' }),
      el('ul', {}, config.demoAccounts.map((a) => el('li', {}, el('button', {
        type: 'button', class: 'btn-link-ds', text: `${a.username}`, title: a.role,
        onClick: () => { form.username.value = a.username; form.password.value = 'Password123'; form.password.focus(); },
      }), el('span', { class: 'small-muted', text: ` ${a.role.replace('_', ' ').toLowerCase()}` }))))) : null);
  document.getElementById('app').replaceChildren(card);
  form.username.focus();
}

init();
