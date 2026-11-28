import { api } from '../api.js';
import { el, field, button, setBusy, showFieldErrors, clearFieldErrors } from '../ui.js';

const submit = button('Create account', { variant: 'primary', type: 'submit' });
const form = el('form', { novalidate: true },
  field({ name: 'fullName', label: 'Full name', required: true, max: 100 }),
  field({ name: 'username', label: 'Username', required: true, max: 50, help: '3-50 characters: letters, digits, . _ -' }),
  field({ name: 'email', label: 'Email', type: 'email', required: true, max: 254 }),
  field({ name: 'password', label: 'Password', type: 'password', required: true, help: '8-72 characters with at least one letter and one digit' }),
  field({ name: 'confirmPassword', label: 'Confirm password', type: 'password', required: true }),
  field({ name: 'startDate', label: 'Start date', type: 'date' }),
  field({ name: 'jobTitle', label: 'Job title', max: 100 }),
  field({ name: 'department', label: 'Department', max: 100 }),
  submit);

form.addEventListener('submit', async (e) => {
  e.preventDefault();
  clearFieldErrors(form);
  const body = Object.fromEntries(['fullName', 'username', 'email', 'password', 'confirmPassword', 'startDate', 'jobTitle', 'department']
    .map((n) => [n, n.toLowerCase().includes('password') ? form[n].value : (form[n].value.trim() || null)]));
  const errors = [];
  ['fullName', 'username', 'email', 'password', 'confirmPassword'].forEach((n) => { if (!body[n]) errors.push({ field: n, message: 'is required' }); });
  if (body.username && !/^[a-zA-Z0-9._-]{3,50}$/.test(body.username)) errors.push({ field: 'username', message: 'must be 3-50 letters, digits, . _ or -' });
  if (body.password && (body.password.length < 8 || !/[A-Za-z]/.test(body.password) || !/\d/.test(body.password))) errors.push({ field: 'password', message: 'must be at least 8 characters with a letter and a digit' });
  if (body.password && body.confirmPassword && body.password !== body.confirmPassword) errors.push({ field: 'confirmPassword', message: 'must match the password' });
  if (errors.length) {
    showFieldErrors(form, { status: 400, message: 'Please fix the highlighted fields.', fieldErrors: errors });
    return;
  }
  setBusy(submit, true, 'Creating account…');
  try {
    await api('/api/auth/signup', { method: 'POST', body, redirectOn401: false });
    window.location.replace('/recruit/dashboard.html');
  } catch (err) {
    showFieldErrors(form, err);
    setBusy(submit, false);
  }
});

document.getElementById('app').replaceChildren(el('div', { class: 'auth-card' },
  el('div', { class: 'd-flex align-items-center gap-2 mb-3' }, el('span', { class: 'brand-mark', 'aria-hidden': 'true', text: 'OD' }), el('span', { class: 'overline', text: 'Onboarding Diary' })),
  el('h1', { text: 'Create your account' }),
  el('p', { class: 'page-subtitle mb-4', text: 'New recruits can sign up here. An admin will assign your manager.' }),
  form,
  el('p', { class: 'mt-3 mb-0 small' }, 'Already have an account? ', el('a', { href: '/login.html', text: 'Log in' }))));
form.fullName.focus();
