// Report export modal (individual recruit or team), downloading CSV/PDF from the server.
import { download } from './api.js';
import { el, button, modal, field, todayIso, addDays, setBusy, alertBox, clear } from './ui.js';

const SECTIONS = [['tasks', 'Tasks'], ['issues', 'Issues'], ['feedback', 'Feedback'], ['notes', 'Notes']];
const MAX_DAYS = 366;

function daysBetween(from, to) {
  return Math.round((new Date(`${to}T00:00:00Z`) - new Date(`${from}T00:00:00Z`)) / 86400000) + 1;
}

/**
 * options: { mode: 'recruit' | 'team', recruitId, recruitName, startDate, team: [{recruitId, fullName}], managerId, managerName }
 */
export function openExportModal(options) {
  const { mode } = options;
  const today = todayIso();
  const errorRegion = el('div', { 'aria-live': 'assertive' });
  const fromField = field({ name: 'from', label: 'From', type: 'date', required: true, value: addDays(today, -29) });
  const toField = field({ name: 'to', label: 'To', type: 'date', required: true, value: today });
  const fromInput = fromField.querySelector('input');
  const toInput = toField.querySelector('input');

  const setRange = (from, to) => { fromInput.value = from; toInput.value = to; };
  const quick = [
    ['Last 7 days', () => setRange(addDays(today, -6), today)],
    ['Last 30 days', () => setRange(addDays(today, -29), today)],
    ['This month', () => setRange(`${today.slice(0, 8)}01`, today)],
  ];
  if (mode === 'recruit' && options.startDate) quick.push(['Since start date', () => setRange(options.startDate, today)]);

  let recruitPicker = null;
  if (mode === 'team') {
    const team = options.team || [];
    const checks = team.map((r) => {
      const id = `exp-r-${r.recruitId}`;
      return el('div', { class: 'form-check' },
        el('input', { class: 'form-check-input', type: 'checkbox', id, value: r.recruitId, checked: true, name: 'recruitIds' }),
        el('label', { class: 'form-check-label', for: id, text: r.fullName }));
    });
    const list = el('div', { class: 'ms-4 mt-2', hidden: true }, checks);
    const whole = el('input', { class: 'form-check-input', type: 'radio', name: 'scope', id: 'exp-whole', value: 'whole', checked: true });
    const some = el('input', { class: 'form-check-input', type: 'radio', name: 'scope', id: 'exp-some', value: 'some' });
    whole.addEventListener('change', () => { list.hidden = true; });
    some.addEventListener('change', () => { list.hidden = false; });
    recruitPicker = el('fieldset', { class: 'form-field' },
      el('legend', { class: 'form-label', text: 'Recruits' }),
      el('div', { class: 'radio-group' },
        el('div', { class: 'form-check' }, whole, el('label', { class: 'form-check-label', for: 'exp-whole', text: `Whole team (${team.length})` })),
        el('div', { class: 'form-check' }, some, el('label', { class: 'form-check-label', for: 'exp-some', text: 'Select recruits…' }))),
      list);
  }

  const sectionBoxes = SECTIONS.map(([value, label]) => {
    const id = `exp-s-${value}`;
    return el('div', { class: 'form-check' },
      el('input', { class: 'form-check-input', type: 'checkbox', id, value, checked: true, name: 'sections' }),
      el('label', { class: 'form-check-label', for: id, text: label }));
  });
  const formatRadios = [['pdf', 'PDF'], ['csv', 'CSV']].map(([value, label], idx) => {
    const id = `exp-f-${value}`;
    return el('div', { class: 'form-check' },
      el('input', { class: 'form-check-input', type: 'radio', name: 'format', id, value, checked: idx === 0 }),
      el('label', { class: 'form-check-label', for: id, text: label }));
  });

  const form = el('form', { novalidate: true },
    el('p', { class: 'page-subtitle mb-3', text: mode === 'team' ? `Team of ${options.managerName || 'manager'}` : `Recruit: ${options.recruitName}` }),
    recruitPicker,
    el('div', { class: 'form-field' }, el('span', { class: 'form-label d-block', text: 'Quick ranges' }),
      el('div', { class: 'quick-add' }, quick.map(([label, fn]) => button(label, { small: true, onClick: fn })))),
    el('div', { class: 'row g-2' }, el('div', { class: 'col-6' }, fromField), el('div', { class: 'col-6' }, toField)),
    el('fieldset', { class: 'form-field' }, el('legend', { class: 'form-label', text: 'Sections' }), el('div', { class: 'radio-group' }, sectionBoxes)),
    el('fieldset', { class: 'form-field' }, el('legend', { class: 'form-label', text: 'Format' }), el('div', { class: 'radio-group' }, formatRadios)),
    errorRegion);

  const downloadBtn = button('Download', { variant: 'primary', type: 'submit' });
  const m = modal({ title: mode === 'team' ? 'Export team report' : 'Export report', body: form, footer: [button('Cancel', { 'data-bs-dismiss': 'modal' }), downloadBtn] });
  downloadBtn.addEventListener('click', () => form.requestSubmit());

  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    clear(errorRegion);
    const from = fromInput.value;
    const to = toInput.value;
    const sections = [...form.querySelectorAll('[name=sections]:checked')].map((i) => i.value);
    const format = form.querySelector('[name=format]:checked').value;
    let error = null;
    if (!from || !to) error = 'Please choose both a "From" and a "To" date.';
    else if (from > to) error = '"From" must be on or before "To".';
    else if (daysBetween(from, to) > MAX_DAYS) error = `The date range must not exceed ${MAX_DAYS} days.`;
    else if (!sections.length) error = 'Select at least one section.';
    let recruitIds;
    if (!error && mode === 'team' && form.querySelector('#exp-some').checked) {
      recruitIds = [...form.querySelectorAll('[name=recruitIds]:checked')].map((i) => i.value);
      if (!recruitIds.length) error = 'Select at least one recruit.';
    }
    if (error) {
      errorRegion.append(alertBox(error));
      return;
    }
    setBusy(downloadBtn, true, 'Generating…');
    try {
      const query = { from, to, format, sections: sections.join(',') };
      if (mode === 'team') {
        await download('/api/reports/team', { ...query, managerId: options.managerId, recruitIds });
      } else {
        await download(`/api/reports/recruits/${options.recruitId}`, query);
      }
      m.hide();
    } catch (err) {
      errorRegion.append(alertBox(err.fieldErrors?.length ? err.fieldErrors.map((f) => `${f.field} ${f.message}`).join('; ') : err.message));
    } finally {
      setBusy(downloadBtn, false);
    }
  });
  m.show();
}
