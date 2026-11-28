// Shared UI helpers: safe HTML templating, formatting, toasts, modals, forms and polling.

const ESC = { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' };
export const esc = (v) => (v === null || v === undefined ? '' : String(v).replace(/[&<>"']/g, (c) => ESC[c]));

/** Tagged template that escapes every interpolated value unless it is wrapped with raw(). */
export function html(strings, ...values) {
  let out = '';
  strings.forEach((s, i) => {
    out += s;
    if (i < values.length) {
      const v = values[i];
      if (v && v.__raw) out += v.value;
      else if (Array.isArray(v)) out += v.map((x) => (x && x.__raw ? x.value : esc(x))).join('');
      else out += esc(v);
    }
  });
  return { __raw: true, value: out };
}
export const raw = (value) => ({ __raw: true, value: value ?? '' });
export function render(target, tpl) {
  const el = typeof target === 'string' ? document.querySelector(target) : target;
  el.innerHTML = tpl && tpl.__raw ? tpl.value : esc(tpl);
  return el;
}

// ---------------------------------------------------------------- formatting
const money = new Intl.NumberFormat('en-CA', { style: 'currency', currency: 'CAD' });
export const fmtMoney = (n) => (n === null || n === undefined ? '-' : money.format(Number(n)));
export const fmtTime = (iso) => (iso ? new Date(iso).toLocaleTimeString('en-CA', { hour: '2-digit', minute: '2-digit' }) : '-');
export const fmtDate = (iso) => (iso ? new Date(iso).toLocaleDateString('en-CA', { weekday: 'short', month: 'short', day: 'numeric' }) : '-');
export const fmtDateTime = (iso) => (iso ? `${fmtDate(iso)}, ${fmtTime(iso)}` : '-');
export const fmtLocalDate = (d) => {
  if (!d) return '-';
  const [y, m, day] = d.split('-').map(Number);
  return new Date(y, m - 1, day).toLocaleDateString('en-CA', { weekday: 'short', month: 'short', day: 'numeric' });
};
export const qty = (n) => (n === null || n === undefined ? '-' : Number(n).toLocaleString('en-CA', { maximumFractionDigits: 3 }));
export const hhmm = (t) => (t ? String(t).slice(0, 5) : '');
export const todayIso = (offsetDays = 0) => {
  const d = new Date();
  d.setDate(d.getDate() + offsetDays);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
};
export function minutesSince(iso) {
  return iso ? Math.max(0, Math.round((Date.now() - new Date(iso).getTime()) / 60000)) : 0;
}
export function ago(iso) {
  const m = minutesSince(iso);
  if (m < 1) return 'just now';
  if (m < 60) return `${m} min ago`;
  const h = Math.floor(m / 60);
  if (h < 24) return `${h} h ago`;
  return fmtDate(iso);
}
const LABELS = {
  PLACED: 'Placed', CONFIRMED: 'Confirmed', PREPARING: 'Preparing', READY: 'Ready', OUT_FOR_DELIVERY: 'Out for delivery',
  DELIVERED: 'Delivered', COLLECTED: 'Collected', SERVED: 'Served', CANCELLED: 'Cancelled', SEATED: 'Seated',
  COMPLETED: 'Completed', NO_SHOW: 'No-show', DINE_IN: 'Dine-in', PICKUP: 'Pickup', DELIVERY: 'Delivery',
  CARD_ONLINE: 'Card (online)', PAY_AT_RESTAURANT: 'Pay at restaurant', CASH: 'Cash', CARD_TERMINAL: 'Card terminal',
  UNPAID: 'Unpaid', PAID: 'Paid', PARTIALLY_REFUNDED: 'Part refunded', REFUNDED: 'Refunded', UNASSIGNED: 'Unassigned',
  ASSIGNED: 'Assigned', OPEN: 'Open', IN_PROGRESS: 'In progress', RESOLVED: 'Resolved', PENDING: 'Pending',
  APPROVED: 'Approved', REJECTED: 'Rejected', ACTIVE: 'Active', DISABLED: 'Disabled', ARCHIVED: 'Archived',
  AVAILABLE: 'Available', OCCUPIED: 'Occupied', SERVICE: 'Service staff', KITCHEN: 'Kitchen', RIDER: 'Rider',
  MANAGER: 'Manager', CUSTOMER: 'Customer', INDOOR: 'Indoor', OUTDOOR: 'Outdoor', WINDOW: 'Window',
  REFUND: 'Refund', STOCK_ADJUSTMENT: 'Stock adjustment',
};
export const label = (k) => LABELS[k] || (k ? String(k).replace(/_/g, ' ').toLowerCase().replace(/^./, (c) => c.toUpperCase()) : '');
export const badge = (k, text) => html`<span class="badge s-${k}">${text || label(k)}</span>`;
export const stars = (n) => raw(`<span class="star-static" aria-label="${n} out of 5 stars">${'★'.repeat(n)}${'☆'.repeat(5 - n)}</span>`);

// ---------------------------------------------------------------- toasts
export function toast(message, kind = '') {
  const zone = document.getElementById('toasts');
  const el = document.createElement('div');
  el.className = `toast ${kind}`;
  el.textContent = message;
  zone.appendChild(el);
  setTimeout(() => el.remove(), kind === 'error' ? 6000 : 3500);
}
export const toastError = (e) => toast(e && e.message ? e.message : 'Something went wrong. Please try again.', 'error');

// ---------------------------------------------------------------- modal
let modalClose = null;
export function modal({ title, body, foot = '', wide = false, onMount }) {
  const dlg = document.getElementById('modal');
  dlg.className = `modal${wide ? ' wide' : ''}`;
  render(dlg, html`
    <div class="modal-head"><h2 id="modal-title">${title}</h2>
      <button class="icon-btn" data-close aria-label="Close dialog">✕</button></div>
    <div class="modal-body">${body}</div>
    ${foot ? html`<div class="modal-foot">${foot}</div>` : ''}`);
  dlg.querySelectorAll('[data-close]').forEach((b) => b.addEventListener('click', () => closeModal()));
  if (!dlg.open) dlg.showModal();
  modalClose = null;
  if (onMount) onMount(dlg);
  const first = dlg.querySelector('input, select, textarea, button:not([data-close])');
  if (first) first.focus();
  return dlg;
}
export function closeModal() {
  const dlg = document.getElementById('modal');
  if (dlg.open) dlg.close();
  if (modalClose) modalClose();
}
export function confirmDialog(title, message, okText = 'Confirm', danger = false) {
  return new Promise((resolve) => {
    const dlg = modal({
      title,
      body: html`<p>${message}</p>`,
      foot: html`<button class="btn secondary" data-close>Back</button>
                 <button class="btn ${danger ? 'danger' : ''}" data-ok>${okText}</button>`,
    });
    let done = false;
    dlg.querySelector('[data-ok]').addEventListener('click', () => { done = true; closeModal(); resolve(true); });
    dlg.addEventListener('close', () => { if (!done) resolve(false); }, { once: true });
  });
}
export function promptDialog(title, fieldLabel, { okText = 'Save', required = true, textarea = false, value = '', type = 'text', hint = '' } = {}) {
  return new Promise((resolve) => {
    const dlg = modal({
      title,
      body: html`<form id="prompt-form" novalidate><div class="field">
          <label for="prompt-input">${fieldLabel}</label>
          ${textarea ? html`<textarea id="prompt-input" maxlength="500">${value}</textarea>`
            : html`<input id="prompt-input" type="${type}" value="${value}" step="any">`}
          ${hint ? html`<span class="hint">${hint}</span>` : ''}
          <span class="error" id="prompt-error" role="alert"></span></div></form>`,
      foot: html`<button class="btn secondary" data-close>Cancel</button><button class="btn" form="prompt-form">${okText}</button>`,
    });
    let done = false;
    dlg.querySelector('#prompt-form').addEventListener('submit', (e) => {
      e.preventDefault();
      const v = dlg.querySelector('#prompt-input').value.trim();
      if (required && !v) { dlg.querySelector('#prompt-error').textContent = 'This field is required.'; return; }
      done = true;
      closeModal();
      resolve(v);
    });
    dlg.addEventListener('close', () => { if (!done) resolve(null); }, { once: true });
  });
}

// ---------------------------------------------------------------- forms
export function formData(form) {
  const data = {};
  new FormData(form).forEach((v, k) => { data[k] = typeof v === 'string' ? v.trim() : v; });
  form.querySelectorAll('input[type=checkbox][name]').forEach((cb) => { data[cb.name] = cb.checked; });
  return data;
}
export function clearErrors(form) {
  form.querySelectorAll('.error[data-for]').forEach((e) => { e.textContent = ''; });
  form.querySelectorAll('.invalid').forEach((e) => e.classList.remove('invalid'));
  form.querySelectorAll('[aria-invalid]').forEach((e) => e.removeAttribute('aria-invalid'));
  const general = form.querySelector('.form-error');
  if (general) general.textContent = '';
}
/** Shows server field errors beside the matching inputs; falls back to a general message. */
export function showErrors(form, err) {
  clearErrors(form);
  let shown = false;
  Object.entries(err.fields || {}).forEach(([name, msg]) => {
    const slot = form.querySelector(`.error[data-for="${name}"]`);
    const input = form.querySelector(`[name="${name}"]`);
    if (slot) { slot.textContent = msg; shown = true; }
    if (input) { input.closest('.field')?.classList.add('invalid'); input.setAttribute('aria-invalid', 'true'); }
  });
  const general = form.querySelector('.form-error');
  if (general && (!shown || err.status !== 400)) general.textContent = err.message;
  else if (!shown) toastError(err);
  const firstBad = form.querySelector('[aria-invalid="true"]');
  if (firstBad) firstBad.focus();
}
export function field(name, labelText, { type = 'text', value = '', required = false, hint = '', attrs = '', autocomplete = '' } = {}) {
  const id = `f-${name}`;
  return html`<div class="field"><label for="${id}">${labelText}${required ? ' *' : ''}</label>
    <input id="${id}" name="${name}" type="${type}" value="${value ?? ''}" ${required ? raw('required') : ''}
      ${autocomplete ? raw(`autocomplete="${autocomplete}"`) : ''} ${raw(attrs)} aria-describedby="${id}-err">
    ${hint ? html`<span class="hint">${hint}</span>` : ''}
    <span class="error" data-for="${name}" id="${id}-err" role="alert"></span></div>`;
}
/** Disables a button while an async action runs (prevents double submissions). */
export async function busy(button, fn) {
  if (!button) return fn();
  if (button.disabled) return undefined;
  const text = button.innerHTML;
  button.disabled = true;
  button.setAttribute('aria-busy', 'true');
  try {
    return await fn();
  } finally {
    button.disabled = false;
    button.removeAttribute('aria-busy');
    button.innerHTML = text;
  }
}

// ---------------------------------------------------------------- polling
/**
 * Runs fn now and every `ms` milliseconds while the current view is active (NFR 2: updates at least every 5 s).
 * If a refresh fails the last good data stays on screen with a "stale data / retry" notice.
 */
export function poll(fn, ms = 5000, staleSlot = null) {
  let timer = null;
  let stopped = false;
  let lastOk = null;
  const run = async () => {
    if (stopped) return;
    try {
      await fn();
      lastOk = new Date();
      if (staleSlot) staleSlot.innerHTML = '';
    } catch (e) {
      if (staleSlot && lastOk) {
        render(staleSlot, html`<div class="banner warn">Showing data from ${lastOk.toLocaleTimeString('en-CA', { hour: '2-digit', minute: '2-digit', second: '2-digit' })} (stale). ${e.message}
          <button class="btn small secondary" data-retry>Retry</button></div>`);
        staleSlot.querySelector('[data-retry]').addEventListener('click', run);
      } else if (staleSlot) {
        render(staleSlot, html`<div class="banner offline">${e.message} <button class="btn small secondary" data-retry>Retry</button></div>`);
        staleSlot.querySelector('[data-retry]').addEventListener('click', run);
      }
    }
    if (!stopped && !document.hidden) timer = setTimeout(run, ms);
    else if (!stopped) timer = setTimeout(run, ms * 3);
  };
  run();
  return () => { stopped = true; clearTimeout(timer); };
}

export function empty(icon, text, action = '') {
  return html`<div class="empty"><div class="big" aria-hidden="true">${icon}</div><p>${text}</p>${action}</div>`;
}

export function on(root, selector, event, handler) {
  root.addEventListener(event, (e) => {
    const target = e.target.closest(selector);
    if (target && root.contains(target)) handler(e, target);
  });
}
