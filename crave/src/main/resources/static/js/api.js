// Thin wrapper around fetch: JSON in/out, CSRF header, friendly errors and offline detection.

export class ApiError extends Error {
  constructor(message, status, data = {}) {
    super(message);
    this.status = status;
    this.data = data;
    this.fields = data.fields || {};
  }
}

const listeners = { offline: [], unauthorized: [] };
let offline = false;

export function on(event, fn) {
  listeners[event].push(fn);
}

function emit(event, payload) {
  listeners[event].forEach((fn) => fn(payload));
}

function cookie(name) {
  const match = document.cookie.split('; ').find((c) => c.startsWith(name + '='));
  return match ? decodeURIComponent(match.split('=')[1]) : null;
}

function setOffline(value) {
  if (offline !== value) {
    offline = value;
    emit('offline', value);
  }
}

export function isOffline() {
  return offline;
}

export async function api(path, { method = 'GET', body, raw = false, quiet401 = false } = {}) {
  const opts = { method, headers: { Accept: 'application/json' }, credentials: 'same-origin' };
  if (body !== undefined) {
    opts.headers['Content-Type'] = 'application/json';
    opts.body = JSON.stringify(body);
  }
  if (method !== 'GET') {
    const token = cookie('XSRF-TOKEN');
    if (token) opts.headers['X-XSRF-TOKEN'] = token;
  }
  let res;
  try {
    res = await fetch(path, opts);
  } catch (e) {
    setOffline(true);
    throw new ApiError('Crave is offline or unavailable. Check your connection and try again.', 0);
  }
  if (res.status >= 502 && res.status <= 504) {
    setOffline(true);
    throw new ApiError('Crave is temporarily unavailable. Please try again shortly.', res.status);
  }
  setOffline(false);
  if (!res.ok) {
    let data = {};
    try { data = await res.json(); } catch (e) { /* not JSON */ }
    if (res.status === 401 && !quiet401 && !path.startsWith('/api/auth/')) emit('unauthorized', data.message);
    throw new ApiError(data.message || 'Unable to complete your request now; please try again.', res.status, data);
  }
  if (raw) return res;
  const type = res.headers.get('content-type') || '';
  return type.includes('application/json') ? res.json() : res.text();
}

export const get = (p) => api(p);
export const post = (p, body = {}) => api(p, { method: 'POST', body });
export const put = (p, body = {}) => api(p, { method: 'PUT', body });
export const patch = (p, body = {}) => api(p, { method: 'PATCH', body });
export const del = (p) => api(p, { method: 'DELETE' });

export function uuid() {
  if (crypto.randomUUID) return crypto.randomUUID();
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (c) => {
    const r = (crypto.getRandomValues(new Uint8Array(1))[0] & 15);
    return (c === 'x' ? r : (r & 0x3) | 0x8).toString(16);
  });
}
