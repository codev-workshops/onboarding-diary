// DOM helpers. User content is always inserted with textContent / text nodes, never innerHTML.

export function el(tag, attrs = {}, ...children) {
  const node = document.createElement(tag);
  Object.entries(attrs || {}).forEach(([key, value]) => {
    if (value === undefined || value === null || value === false) return;
    if (key === 'class') node.className = value;
    else if (key === 'text') node.textContent = value;
    else if (key === 'dataset') Object.assign(node.dataset, value);
    else if (key.startsWith('on') && typeof value === 'function') node.addEventListener(key.slice(2).toLowerCase(), value);
    else if (['disabled', 'checked', 'selected', 'hidden', 'required', 'value'].includes(key)) node[key] = value;
    else node.setAttribute(key, value === true ? '' : value);
  });
  append(node, children);
  return node;
}

function append(node, children) {
  children.flat(Infinity).forEach((child) => {
    if (child === null || child === undefined || child === false) return;
    node.append(child instanceof Node ? child : document.createTextNode(String(child)));
  });
}

export function clear(node, ...children) {
  node.replaceChildren();
  append(node, children);
  return node;
}

export function humanize(value) {
  if (!value) return '';
  const s = String(value).replace(/_/g, ' ').toLowerCase();
  return s.charAt(0).toUpperCase() + s.slice(1);
}

const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];

export function formatDate(iso) {
  if (!iso) return '—';
  const [y, m, d] = iso.slice(0, 10).split('-').map(Number);
  return `${d} ${MONTHS[m - 1]} ${y}`;
}

let appTimeZone;

/** Uses the server's time zone for "today" so default dates match server-side date validation. */
export function setAppTimeZone(zone) {
  appTimeZone = zone;
}

export function todayIso() {
  try {
    const parts = Object.fromEntries(
      new Intl.DateTimeFormat('en-US', { timeZone: appTimeZone, year: 'numeric', month: '2-digit', day: '2-digit' })
        .formatToParts(new Date()).map((p) => [p.type, p.value]));
    return `${parts.year}-${parts.month}-${parts.day}`;
  } catch {
    const now = new Date();
    return new Date(now.getTime() - now.getTimezoneOffset() * 60000).toISOString().slice(0, 10);
  }
}

export function addDays(iso, days) {
  const d = new Date(`${iso}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + days);
  return d.toISOString().slice(0, 10);
}

export function badge(value, kind = '') {
  if (!value) return null;
  return el('span', { class: `badge-status ${kind} status-${String(value).toLowerCase().replace(/[^a-z0-9]+/g, '-')}`, text: humanize(value) });
}

export function minutesLabel(minutes) {
  if (minutes === null || minutes === undefined) return '—';
  const h = Math.floor(minutes / 60);
  const m = minutes % 60;
  return h ? `${h}h ${m}m` : `${m}m`;
}

export function button(label, { variant = 'tertiary', small = false, icon, type = 'button', ...attrs } = {}) {
  return el('button', { type, class: `btn btn-${variant}${small ? ' btn-sm-ds' : ''}`, ...attrs }, icon ? el('span', { 'aria-hidden': 'true', text: icon }) : null, label);
}

export function toast(message, variant = 'success') {
  let region = document.getElementById('toast-region');
  if (!region) {
    region = el('div', { id: 'toast-region', class: 'toast-region', role: 'status', 'aria-live': 'polite' });
    document.body.append(region);
  }
  const node = el('div', { class: `app-toast app-toast-${variant}` }, message);
  region.append(node);
  setTimeout(() => node.remove(), 4000);
}

export function alertBox(message, variant = 'danger') {
  return el('div', { class: `alert-ds alert-ds-${variant}`, role: 'alert' }, message);
}

export function emptyState(message, action) {
  return el('div', { class: 'empty-state' }, el('p', { text: message }), action || null);
}

export function spinner(label = 'Loading…') {
  return el('div', { class: 'loading', role: 'status' }, el('span', { class: 'spinner-border spinner-border-sm', 'aria-hidden': 'true' }), ' ', label);
}

/** Creates a Bootstrap modal; resolves nothing, caller wires buttons. Removed from the DOM when hidden. */
export function modal({ title, body, footer = [], size = '' }) {
  const titleId = `modal-title-${Math.random().toString(36).slice(2)}`;
  const root = el('div', { class: 'modal fade', tabindex: '-1', 'aria-labelledby': titleId, 'aria-modal': 'true', role: 'dialog' },
    el('div', { class: `modal-dialog modal-dialog-scrollable modal-fullscreen-sm-down ${size}` },
      el('div', { class: 'modal-content' },
        el('div', { class: 'modal-header' },
          el('h2', { class: 'modal-title', id: titleId, text: title }),
          el('button', { type: 'button', class: 'btn-close', 'data-bs-dismiss': 'modal', 'aria-label': 'Close' })),
        el('div', { class: 'modal-body' }, body),
        footer.length ? el('div', { class: 'modal-footer' }, footer) : null)));
  document.body.append(root);
  const instance = new window.bootstrap.Modal(root);
  root.addEventListener('hidden.bs.modal', () => {
    instance.dispose();
    root.remove();
  });
  return { root, show: () => instance.show(), hide: () => instance.hide() };
}

export function confirmDialog({ title = 'Are you sure?', message, confirmText = 'Delete', danger = true }) {
  return new Promise((resolve) => {
    let confirmed = false;
    const ok = button(confirmText, { variant: danger ? 'danger' : 'primary' });
    const cancel = button('Cancel', { 'data-bs-dismiss': 'modal' });
    const m = modal({ title, body: el('p', { text: message }), footer: [cancel, ok], size: 'modal-sm' });
    ok.addEventListener('click', () => {
      confirmed = true;
      m.hide();
    });
    m.root.addEventListener('hidden.bs.modal', () => resolve(confirmed));
    m.show();
  });
}

export function clearFieldErrors(form) {
  form.querySelectorAll('.is-invalid').forEach((n) => n.classList.remove('is-invalid'));
  form.querySelectorAll('.invalid-feedback.server').forEach((n) => n.remove());
  form.querySelectorAll('.form-alert').forEach((n) => n.remove());
}

/** Shows API field errors under matching inputs (by name) and the message at the top of the form. */
export function showFieldErrors(form, error) {
  clearFieldErrors(form);
  let unmatched = false;
  (error.fieldErrors || []).forEach(({ field, message }) => {
    const input = form.querySelector(`[name="${CSS.escape(field)}"]`);
    if (!input) {
      unmatched = true;
      return;
    }
    input.classList.add('is-invalid');
    const feedback = el('div', { class: 'invalid-feedback server d-block', text: `${labelFor(form, input, field)} ${message}` });
    (input.closest('.form-field') || input.parentElement).append(feedback);
  });
  if (!error.fieldErrors?.length || unmatched || error.status !== 400) {
    form.prepend(el('div', { class: 'form-alert' }, alertBox(error.message)));
  }
  const first = form.querySelector('.is-invalid');
  if (first) first.focus();
}

function labelFor(form, input, field) {
  const label = input.id ? form.querySelector(`label[for="${CSS.escape(input.id)}"]`) : null;
  return label ? label.textContent.replace(/\s*\*$/, '') : humanize(field);
}

let fieldCounter = 0;

/** Labelled form field following the input spec (visible label above the control). */
export function field({ name, label, type = 'text', value, required, max, min, options, rows, help, placeholder, readonly }) {
  const id = `f-${name}-${++fieldCounter}`;
  let control;
  if (type === 'textarea') {
    control = el('textarea', { id, name, class: 'form-control', rows: rows || 3, maxlength: max, required, placeholder, readonly });
    control.value = value ?? '';
  } else if (type === 'select') {
    control = el('select', { id, name, class: 'form-select', required },
      options.map((o) => {
        const opt = typeof o === 'string' ? { value: o, label: humanize(o) } : o;
        return el('option', { value: opt.value, selected: String(opt.value) === String(value ?? '') }, opt.label);
      }));
  } else if (type === 'checkbox') {
    control = el('input', { id, name, type: 'checkbox', class: 'form-check-input', checked: !!value });
    return el('div', { class: 'form-field form-check' }, control, el('label', { class: 'form-check-label', for: id, text: label }));
  } else {
    control = el('input', { id, name, type, class: 'form-control', maxlength: max, max: type === 'number' || type === 'date' ? max : undefined, min, required, placeholder, readonly, autocomplete: type === 'password' ? 'new-password' : undefined });
    if (type === 'number' || type === 'date') control.removeAttribute('maxlength');
    control.value = value ?? '';
  }
  return el('div', { class: 'form-field' },
    el('label', { class: 'form-label', for: id }, label, required ? el('span', { class: 'required-mark', 'aria-hidden': 'true', text: ' *' }) : null),
    control,
    help ? el('div', { class: 'form-help', text: help }) : null);
}

export function setBusy(btn, busy, busyLabel = 'Working…') {
  if (busy) {
    btn.dataset.label = btn.textContent;
    btn.disabled = true;
    clear(btn, el('span', { class: 'spinner-border spinner-border-sm', 'aria-hidden': 'true' }), ` ${busyLabel}`);
  } else {
    btn.disabled = false;
    clear(btn, btn.dataset.label || '');
  }
}

export function queryParam(name) {
  return new URLSearchParams(window.location.search).get(name);
}
