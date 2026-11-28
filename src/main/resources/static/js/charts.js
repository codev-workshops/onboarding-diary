// Dashboard analytics charts (REQUIREMENTS.md §7 E2). Chart.js is loaded as a classic script (window.Chart);
// every chart also has a data table with keyboard-reachable links, used as the fallback when Chart.js is unavailable.
import { api } from './api.js';
import { el, clear, addDays, todayIso, alertBox, spinner, minutesLabel, field } from './ui.js';

const RANGES = [
  { value: '4', label: 'Last 4 weeks' },
  { value: '8', label: 'Last 8 weeks' },
  { value: '13', label: 'Last 13 weeks' },
  { value: '26', label: 'Last 26 weeks' },
];
const MAX_DAILY_WEEKS = 13;

function token(name, fallback) {
  return getComputedStyle(document.documentElement).getPropertyValue(name).trim() || fallback;
}

function palette() {
  return [token('--color-primary', '#3457dc'), token('--color-success', '#1f8a5b'), token('--color-warning', '#b26a00'),
    token('--color-danger', '#ea4d67'), token('--color-primary-light', '#869ffd'), token('--color-text-muted', '#5d698d'),
    token('--color-danger-strong', '#b3263e'), token('--color-success-border', '#bfe3d2'), token('--color-warning-border', '#f1d3a6')];
}

export const periodQuery = (period) => ({ from: period.start, to: period.end });
export const withQuery = (path, params, hash = '') => `${path}?${new URLSearchParams(Object.entries(params).filter(([, v]) => v !== null && v !== undefined && v !== ''))}${hash}`;

/**
 * Mounts range controls and a grid of charts.
 * charts: [{ title, note, kind: 'bar'|'line'|'hbar', stacked, series: [keys] | 'timeByTag', link(period|tagPoint, seriesKey) }]
 * endpoint(): returns the analytics URL for the current selection; extraControls: nodes placed beside the range picker.
 */
export function mountAnalytics(container, { title = 'Trends', endpoint, charts, extraControls = [] }) {
  const state = { weeks: '8', granularity: 'week' };
  let instances = [];
  const grid = el('div', { class: 'row g-3', 'aria-live': 'polite' });
  const rangeField = field({ name: 'range', label: 'Period', type: 'select', options: RANGES, value: state.weeks });
  const granField = field({ name: 'granularity', label: 'Group by', type: 'select', options: [{ value: 'week', label: 'Week' }, { value: 'day', label: 'Day' }], value: state.granularity });
  const rangeSelect = rangeField.querySelector('select');
  const granSelect = granField.querySelector('select');
  const onChange = () => {
    state.weeks = rangeSelect.value;
    if (Number(state.weeks) > MAX_DAILY_WEEKS && granSelect.value === 'day') granSelect.value = 'week';
    granSelect.querySelector('option[value=day]').disabled = Number(state.weeks) > MAX_DAILY_WEEKS;
    state.granularity = granSelect.value;
    load();
  };
  rangeSelect.addEventListener('change', onChange);
  granSelect.addEventListener('change', onChange);

  clear(container, el('section', { class: 'card-ds', 'aria-labelledby': 'analytics-title' },
    el('div', { class: 'page-header mb-2' }, el('h2', { id: 'analytics-title', text: title })),
    el('div', { class: 'analytics-controls' }, extraControls, rangeField, granField),
    grid));

  async function load() {
    instances.forEach((c) => c.destroy());
    instances = [];
    clear(grid, spinner('Loading charts…'));
    const to = todayIso();
    const from = addDays(to, -(Number(state.weeks) * 7 - 1));
    try {
      const data = await api(endpoint(), { query: { from, to, granularity: state.granularity } });
      clear(grid, charts.map((c, i) => el('div', { class: 'col-12 col-xl-6' }, renderChart(c, data, `chart-${i}`))));
    } catch (err) {
      clear(grid, alertBox(err.message));
    }
  }

  function renderChart(cfg, data, id) {
    const colors = palette();
    const isTags = cfg.series === 'timeByTag';
    const labels = isTags ? data.timeByTag.map((p) => p.x) : data.periods.map((p) => p.x);
    const datasets = isTags
      ? [{ key: 'timeByTag', label: 'Hours', data: data.timeByTag.map((p) => Math.round((p.y / 60) * 10) / 10), raw: data.timeByTag.map((p) => p.y) }]
      : cfg.series.map((key) => {
        const s = data.series.find((x) => x.key === key);
        return { key, label: s.name, data: s.points.map((p) => p.y) };
      });
    const linkAt = (index, key) => {
      if (!cfg.link) return null;
      return isTags ? cfg.link(data.timeByTag[index], key) : cfg.link(data.periods[index], key);
    };
    const total = (d) => d.data.reduce((a, b) => a + b, 0);
    const empty = !labels.length || datasets.every((d) => total(d) === 0);
    const summary = empty ? 'No data for this period.' : datasets.map((d) => (isTags
      ? `${labels.length} tags, ${minutesLabel(d.raw.reduce((a, b) => a + b, 0))} in total`
      : cfg.kind === 'line' ? `${d.label}: peak ${Math.max(...d.data)}` : `${d.label}: ${total(d)} in total`)).join('; ');

    const tableId = `${id}-table`;
    const table = el('div', { class: 'chart-table', id: tableId, hidden: true },
      el('table', { class: 'table-ds' },
        el('caption', { class: 'visually-hidden', text: `${cfg.title} data` }),
        el('thead', {}, el('tr', {}, el('th', { scope: 'col', text: isTags ? 'Tag' : 'Period' }), datasets.map((d) => el('th', { scope: 'col', text: isTags ? 'Time spent' : d.label })))),
        el('tbody', {}, labels.map((label, i) => el('tr', {},
          el('th', { scope: 'row' }, linkAt(i, datasets[0].key) ? el('a', { href: linkAt(i, datasets[0].key), text: label }) : label),
          datasets.map((d) => {
            const value = isTags ? minutesLabel(d.raw[i]) : String(d.data[i]);
            const href = linkAt(i, d.key);
            return el('td', {}, href && !isTags && datasets.length > 1 ? el('a', { href, text: value }) : value);
          }))))));
    const toggle = el('button', { class: 'btn btn-tertiary btn-sm', type: 'button', 'aria-controls': tableId, 'aria-expanded': 'false', text: 'Show data table' });
    const box = el('div', { class: 'chart-box' });
    const card = el('div', { class: 'card-ds chart-card' },
      el('h3', { text: cfg.title }),
      el('p', { class: 'chart-note', text: cfg.note ? `${cfg.note} ${summary}` : summary }),
      box, toggle, table);
    toggle.addEventListener('click', () => {
      const show = table.hidden;
      table.hidden = !show;
      toggle.setAttribute('aria-expanded', String(show));
      toggle.textContent = show ? 'Hide data table' : 'Show data table';
    });

    if (empty) {
      clear(box, el('p', { class: 'empty-state', text: 'Nothing logged in this period yet.' }));
      box.classList.remove('chart-box');
      return card;
    }
    if (!window.Chart) {
      box.remove();
      table.hidden = false;
      toggle.remove();
      return card;
    }
    const canvas = el('canvas', { role: 'img', 'aria-label': `${cfg.title}. ${summary}` });
    box.append(canvas);
    const horizontal = cfg.kind === 'hbar';
    window.Chart.defaults.font.family = token('--font-family-base', 'Open Sans, system-ui, sans-serif');
    window.Chart.defaults.color = token('--color-text-muted', '#5d698d');
    const chart = new window.Chart(canvas, {
      type: cfg.kind === 'line' ? 'line' : 'bar',
      data: {
        labels,
        datasets: datasets.map((d, i) => ({
          label: d.label, data: d.data, borderColor: colors[i % colors.length], backgroundColor: colors[i % colors.length],
          borderRadius: cfg.kind === 'line' ? 0 : 4, tension: 0.25, pointRadius: 3, fill: false,
        })),
      },
      options: {
        responsive: true, maintainAspectRatio: false, indexAxis: horizontal ? 'y' : 'x',
        interaction: { mode: 'nearest', intersect: true },
        plugins: {
          legend: { display: datasets.length > 1, position: 'bottom' },
          tooltip: {
            callbacks: isTags ? { label: (ctx) => ` ${minutesLabel(datasets[0].raw[ctx.dataIndex])}` } : {},
          },
        },
        scales: {
          x: { stacked: !!cfg.stacked, beginAtZero: true, ticks: { precision: 0 }, grid: { display: horizontal } },
          y: { stacked: !!cfg.stacked, beginAtZero: true, ticks: { precision: 0 }, grid: { display: !horizontal } },
        },
        onHover: (evt, elements) => { evt.native.target.style.cursor = elements.length && cfg.link ? 'pointer' : 'default'; },
        onClick: (evt, elements) => {
          if (!elements.length) return;
          const { index, datasetIndex } = elements[0];
          const href = linkAt(index, datasets[datasetIndex].key);
          if (href) window.location.assign(href);
        },
      },
    });
    instances.push(chart);
    return card;
  }

  load();
  return { reload: load };
}
