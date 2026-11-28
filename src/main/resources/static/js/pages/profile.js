import { api } from '../api.js';
import { initPage, pageHeader } from '../layout.js';
import { el, clear, field, button, toast, setBusy, showFieldErrors, clearFieldErrors, formatDate, humanize } from '../ui.js';

let user = await initPage({});
const app = document.getElementById('app');

const save = button('Save profile', { variant: 'primary', type: 'submit' });
const profileForm = el('form', { novalidate: true },
  field({ name: 'fullName', label: 'Full name', required: true, max: 100, value: user.fullName }),
  field({ name: 'email', label: 'Email', type: 'email', required: true, max: 254, value: user.email }),
  field({ name: 'jobTitle', label: 'Job title', max: 100, value: user.jobTitle }),
  field({ name: 'department', label: 'Department', max: 100, value: user.department }),
  save);
profileForm.addEventListener('submit', async (e) => {
  e.preventDefault();
  clearFieldErrors(profileForm);
  const body = { fullName: profileForm.fullName.value.trim(), email: profileForm.email.value.trim(), jobTitle: profileForm.jobTitle.value.trim() || null, department: profileForm.department.value.trim() || null };
  const errors = [];
  if (!body.fullName) errors.push({ field: 'fullName', message: 'is required' });
  if (!body.email) errors.push({ field: 'email', message: 'is required' });
  if (errors.length) {
    showFieldErrors(profileForm, { status: 400, message: 'Please fix the highlighted fields.', fieldErrors: errors });
    return;
  }
  setBusy(save, true, 'Saving…');
  try {
    user = await api('/api/profile', { method: 'PUT', body });
    toast('Profile saved');
  } catch (err) {
    showFieldErrors(profileForm, err);
  } finally {
    setBusy(save, false);
  }
});

const change = button('Change password', { type: 'submit' });
const passwordForm = el('form', { novalidate: true },
  field({ name: 'currentPassword', label: 'Current password', type: 'password', required: true }),
  field({ name: 'newPassword', label: 'New password', type: 'password', required: true, help: '8-72 characters with at least one letter and one digit' }),
  field({ name: 'confirmPassword', label: 'Confirm new password', type: 'password', required: true }),
  change);
passwordForm.addEventListener('submit', async (e) => {
  e.preventDefault();
  clearFieldErrors(passwordForm);
  const body = { currentPassword: passwordForm.currentPassword.value, newPassword: passwordForm.newPassword.value, confirmPassword: passwordForm.confirmPassword.value };
  const errors = Object.entries(body).filter(([, v]) => !v).map(([k]) => ({ field: k, message: 'is required' }));
  if (!errors.length && body.newPassword !== body.confirmPassword) errors.push({ field: 'confirmPassword', message: 'must match the new password' });
  if (errors.length) {
    showFieldErrors(passwordForm, { status: 400, message: 'Please fix the highlighted fields.', fieldErrors: errors });
    return;
  }
  setBusy(change, true, 'Saving…');
  try {
    await api('/api/profile/password', { method: 'PUT', body });
    passwordForm.reset();
    toast('Password changed');
  } catch (err) {
    showFieldErrors(passwordForm, err);
  } finally {
    setBusy(change, false);
  }
});

const readOnly = (label, value) => el('div', { class: 'form-field' }, el('div', { class: 'form-label', text: label }), el('div', { text: value || '—' }));
clear(app,
  pageHeader('Your profile', 'Username, role, start date and manager are managed by an admin.'),
  el('div', { class: 'row g-4' },
    el('div', { class: 'col-lg-7' },
      el('section', { class: 'card-ds' }, el('h2', { text: 'Account' }),
        el('div', { class: 'row' },
          el('div', { class: 'col-sm-6' }, readOnly('Username', user.username)),
          el('div', { class: 'col-sm-6' }, readOnly('Role', humanize(user.role))),
          el('div', { class: 'col-sm-6' }, readOnly('Start date', user.startDate ? formatDate(user.startDate) : null)),
          el('div', { class: 'col-sm-6' }, readOnly('Manager', user.role === 'NEW_RECRUIT' ? (user.manager ? user.manager.fullName : 'Not yet assigned') : 'n/a'))),
        profileForm)),
    el('div', { class: 'col-lg-5' }, el('section', { class: 'card-ds' }, el('h2', { text: 'Password' }), passwordForm))));
