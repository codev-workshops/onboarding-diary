// Fetch wrapper: JSON in/out, CSRF header on state-changing requests, standard error mapping.
const CSRF_COOKIE = 'XSRF-TOKEN';

export class ApiError extends Error {
  constructor(status, body) {
    super((body && body.message) || `Request failed (${status})`);
    this.status = status;
    this.fieldErrors = (body && body.fieldErrors) || [];
  }
}

function readCookie(name) {
  const entry = document.cookie.split('; ').find((c) => c.startsWith(`${name}=`));
  return entry ? decodeURIComponent(entry.slice(name.length + 1)) : '';
}

async function csrfToken() {
  let token = readCookie(CSRF_COOKIE);
  if (!token) {
    await fetch('/api/auth/csrf', { credentials: 'same-origin' });
    token = readCookie(CSRF_COOKIE);
  }
  return token;
}

export function buildQuery(params) {
  const query = new URLSearchParams();
  Object.entries(params || {}).forEach(([key, value]) => {
    if (value === undefined || value === null || value === '') return;
    if (Array.isArray(value)) value.forEach((v) => query.append(key, v));
    else query.append(key, value);
  });
  const s = query.toString();
  return s ? `?${s}` : '';
}

export function redirectToLogin() {
  const next = window.location.pathname + window.location.search;
  window.location.href = `/login.html?next=${encodeURIComponent(next)}`;
}

async function parseBody(res) {
  const text = await res.text();
  if (!text) return null;
  try {
    return JSON.parse(text);
  } catch {
    return null;
  }
}

export async function api(path, { method = 'GET', body, query, redirectOn401 = true } = {}) {
  const headers = { Accept: 'application/json' };
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  if (method !== 'GET') headers['X-XSRF-TOKEN'] = await csrfToken();
  const res = await fetch(path + buildQuery(query), {
    method,
    headers,
    body: body !== undefined ? JSON.stringify(body) : undefined,
    credentials: 'same-origin',
  });
  const data = res.status === 204 ? null : await parseBody(res);
  if (res.status === 401 && redirectOn401) {
    redirectToLogin();
  }
  if (!res.ok) throw new ApiError(res.status, data);
  return data;
}

export async function download(path, query) {
  const res = await fetch(path + buildQuery(query), { credentials: 'same-origin' });
  if (!res.ok) {
    const data = await parseBody(res);
    if (res.status === 401) redirectToLogin();
    throw new ApiError(res.status, data);
  }
  const blob = await res.blob();
  const disposition = res.headers.get('Content-Disposition') || '';
  const match = /filename="?([^";]+)"?/.exec(disposition);
  const link = document.createElement('a');
  link.href = URL.createObjectURL(blob);
  link.download = match ? match[1] : 'report';
  document.body.append(link);
  link.click();
  link.remove();
  setTimeout(() => URL.revokeObjectURL(link.href), 1000);
}
