// Crave single-page app: session, role-based navigation, routing and global status.
import { api, on as onApi, post } from './api.js';
import { html, render, toast, closeModal, modal, esc } from './ui.js';
import * as auth from './views/auth.js';
import * as customer from './views/customer.js';
import * as common from './views/common.js';
import * as staff from './views/staff.js';
import * as manager from './views/manager.js';

export const session = { user: null, info: null, cartCount: 0, unread: 0 };

const NAV = {
  GUEST: [
    { href: '#/menu', label: 'Menu', ico: '🍽️' },
    { href: '#/book', label: 'Reserve', ico: '📅' },
    { href: '#/help', label: 'Help', ico: '❓' },
    { href: '#/login', label: 'Sign in', ico: '👤' },
  ],
  CUSTOMER: [
    { href: '#/home', label: 'Home', ico: '🏠' },
    { href: '#/menu', label: 'Menu', ico: '🍽️' },
    { href: '#/cart', label: 'Cart', ico: '🛒', count: () => session.cartCount },
    { href: '#/orders', label: 'Orders', ico: '🧾' },
    { href: '#/reservations', label: 'Reserve', ico: '📅' },
    { href: '#/support', label: 'Help', ico: '💬' },
    { href: '#/profile', label: 'Profile', ico: '👤' },
  ],
  SERVICE: [
    { href: '#/staff', label: 'Dashboard', ico: '🏠' },
    { href: '#/staff/orders', label: 'Orders', ico: '🧾' },
    { href: '#/staff/new-order', label: 'New order', ico: '➕' },
    { href: '#/staff/tables', label: 'Tables', ico: '🪑' },
    { href: '#/staff/reservations', label: 'Bookings', ico: '📅' },
    { href: '#/staff/delivery', label: 'Delivery', ico: '🛵' },
    { href: '#/profile', label: 'Profile', ico: '👤' },
  ],
  KITCHEN: [
    { href: '#/kitchen', label: 'Tickets', ico: '👩‍🍳' },
    { href: '#/staff', label: 'My shift', ico: '⏱️' },
    { href: '#/staff/stock', label: 'Stock', ico: '📦' },
    { href: '#/profile', label: 'Profile', ico: '👤' },
  ],
  RIDER: [
    { href: '#/rider', label: 'Deliveries', ico: '🛵' },
    { href: '#/staff', label: 'My shift', ico: '⏱️' },
    { href: '#/profile', label: 'Profile', ico: '👤' },
  ],
  MANAGER: [
    { href: '#/manager', label: 'Dashboard', ico: '📊' },
    { href: '#/manager/reports', label: 'Sales reports', ico: '💵' },
    { href: '#/manager/analytics', label: 'Analytics', ico: '📈' },
    { href: '#/manager/approvals', label: 'Approvals', ico: '✅' },
    { section: 'Manage' },
    { href: '#/manager/menu', label: 'Menu', ico: '🍔' },
    { href: '#/manager/inventory', label: 'Inventory', ico: '📦' },
    { href: '#/manager/employees', label: 'Employees', ico: '👥' },
    { href: '#/manager/shifts', label: 'Schedules', ico: '🗓️' },
    { href: '#/manager/reviews', label: 'Reviews', ico: '⭐' },
    { href: '#/manager/support', label: 'Support queue', ico: '💬' },
    { href: '#/manager/promotions', label: 'Promotions', ico: '🏷️' },
    { href: '#/manager/settings', label: 'Settings', ico: '⚙️' },
    { href: '#/manager/audit', label: 'Audit log', ico: '📜' },
    { section: 'Floor' },
    { href: '#/staff/orders', label: 'Orders', ico: '🧾' },
    { href: '#/kitchen', label: 'Kitchen', ico: '👩‍🍳' },
    { href: '#/staff/tables', label: 'Tables', ico: '🪑' },
    { href: '#/staff/reservations', label: 'Bookings', ico: '📅' },
    { href: '#/staff/delivery', label: 'Delivery', ico: '🛵' },
    { href: '#/staff', label: 'My shift', ico: '⏱️' },
    { href: '#/profile', label: 'Profile', ico: '👤' },
  ],
};

const HOME = { GUEST: '#/login', CUSTOMER: '#/home', SERVICE: '#/staff', KITCHEN: '#/kitchen', RIDER: '#/rider', MANAGER: '#/manager' };
const ALL = ['CUSTOMER', 'SERVICE', 'KITCHEN', 'RIDER', 'MANAGER'];
const STAFF = ['SERVICE', 'KITCHEN', 'RIDER', 'MANAGER'];

// [pattern, allowed roles ('GUEST' = signed-out only, null = everyone), view]
const ROUTES = [
  [/^\/login$/, ['GUEST'], auth.login],
  [/^\/register$/, ['GUEST'], auth.register],
  [/^\/menu$/, null, customer.menu],
  [/^\/help$/, null, common.help],
  [/^\/book$/, ['GUEST'], (v) => { location.hash = '#/login'; toast('Please sign in to reserve a table.'); }],
  [/^\/home$/, ['CUSTOMER'], customer.home],
  [/^\/cart$/, ['CUSTOMER'], customer.cart],
  [/^\/orders$/, ['CUSTOMER'], customer.orders],
  [/^\/orders\/(\d+)$/, ['CUSTOMER'], customer.orderDetail],
  [/^\/reservations$/, ['CUSTOMER'], customer.reservations],
  [/^\/support$/, ['CUSTOMER'], customer.support],
  [/^\/notifications$/, ALL, common.notifications],
  [/^\/profile$/, ALL, common.profile],
  [/^\/staff$/, STAFF, staff.dashboard],
  [/^\/staff\/orders$/, ['SERVICE', 'MANAGER'], staff.orders],
  [/^\/staff\/new-order$/, ['SERVICE', 'MANAGER'], staff.newOrder],
  [/^\/staff\/tables$/, ['SERVICE', 'MANAGER'], staff.tables],
  [/^\/staff\/reservations$/, ['SERVICE', 'MANAGER'], staff.reservations],
  [/^\/staff\/delivery$/, ['SERVICE', 'MANAGER'], staff.delivery],
  [/^\/staff\/stock$/, ['KITCHEN', 'SERVICE', 'MANAGER'], staff.stock],
  [/^\/kitchen$/, ['KITCHEN', 'MANAGER'], staff.kitchen],
  [/^\/rider$/, ['RIDER'], staff.rider],
  [/^\/manager$/, ['MANAGER'], manager.dashboard],
  [/^\/manager\/reports$/, ['MANAGER'], manager.reports],
  [/^\/manager\/analytics$/, ['MANAGER'], manager.analytics],
  [/^\/manager\/menu$/, ['MANAGER'], manager.menu],
  [/^\/manager\/inventory$/, ['MANAGER'], manager.inventory],
  [/^\/manager\/employees$/, ['MANAGER'], manager.employees],
  [/^\/manager\/shifts$/, ['MANAGER'], manager.shifts],
  [/^\/manager\/approvals$/, ['MANAGER'], manager.approvals],
  [/^\/manager\/reviews$/, ['MANAGER'], manager.reviews],
  [/^\/manager\/support$/, ['MANAGER'], manager.support],
  [/^\/manager\/promotions$/, ['MANAGER'], manager.promotions],
  [/^\/manager\/settings$/, ['MANAGER'], manager.settings],
  [/^\/manager\/audit$/, ['MANAGER'], manager.audit],
];

const role = () => (session.user ? session.user.role : 'GUEST');
let cleanup = null;
let badgeTimer = null;

export function homeFor(r = role()) {
  return HOME[r] || '#/login';
}

export async function setUser(user, message) {
  session.user = user;
  if (message) toast(message, 'ok');
  drawChrome();
  startBadges();
  if (user && user.role === 'CUSTOMER') await refreshCart();
}

export async function refreshCart() {
  if (role() !== 'CUSTOMER') return;
  try {
    const cart = await api('/api/cart');
    session.cartCount = cart.itemCount;
    drawNav();
  } catch (e) { /* ignore - shown elsewhere */ }
}

export async function signOut() {
  try { await post('/api/auth/logout'); } catch (e) { /* session may already be gone */ }
  session.user = null;
  session.cartCount = 0;
  session.unread = 0;
  drawChrome();
  location.hash = '#/login';
  toast('You have been signed out.');
}

function drawNav() {
  const items = NAV[role()] || NAV.GUEST;
  const current = '#' + (location.hash.slice(1) || '/');
  const isCurrent = (href) => current === href || (href !== '#/staff' && href !== '#/manager' && current.startsWith(href + '/'));
  const link = (i) => html`<a href="${i.href}" ${isCurrent(i.href) ? html`aria-current="page"` : ''}>
      <span class="ico" aria-hidden="true">${i.ico}</span><span>${i.label}${i.count && i.count() ? html` (${i.count()})` : ''}</span></a>`;
  render('#sidenav', html`${items.map((i) => (i.section ? html`<div class="nav-section">${i.section}</div>` : link(i)))}`);
  const flat = items.filter((i) => !i.section);
  const bottom = flat.length > 5 ? flat.slice(0, 4) : flat;
  render('#bottomnav', html`${bottom.map(link)}
    ${flat.length > 5 ? html`<a href="#" data-more><span class="ico" aria-hidden="true">☰</span><span>More</span></a>` : ''}`);
  const more = document.querySelector('#bottomnav [data-more]');
  if (more) {
    more.addEventListener('click', (e) => {
      e.preventDefault();
      modal({
        title: 'Menu',
        body: html`<nav class="stack" aria-label="All sections">${flat.map((i) => html`
          <a class="btn secondary block" href="${i.href}" data-close-nav>${i.ico} ${i.label}</a>`)}</nav>`,
        onMount: (dlg) => dlg.querySelectorAll('[data-close-nav]').forEach((a) => a.addEventListener('click', () => closeModal())),
      });
    });
  }
}

function drawChrome() {
  const chip = document.getElementById('role-chip');
  chip.hidden = !session.user || session.user.role === 'CUSTOMER';
  chip.textContent = session.user ? { SERVICE: 'Service', KITCHEN: 'Kitchen', RIDER: 'Rider', MANAGER: 'Manager' }[session.user.role] || '' : '';
  const actions = document.getElementById('topbar-actions');
  if (session.user) {
    render(actions, html`
      <a class="icon-btn" href="#/notifications" aria-label="Notifications${session.unread ? `, ${session.unread} unread` : ''}">🔔
        ${session.unread ? html`<span class="badge-dot" aria-hidden="true">${session.unread > 99 ? '99+' : session.unread}</span>` : ''}</a>
      <button class="btn small secondary" id="signout">Sign out</button>`);
    document.getElementById('signout').addEventListener('click', signOut);
  } else {
    render(actions, html`<a class="btn small secondary" href="#/login">Sign in</a>`);
  }
  drawNav();
}

function startBadges() {
  clearTimeout(badgeTimer);
  const tick = async () => {
    if (!session.user) return;
    try {
      const { unread } = await api('/api/notifications/unread-count');
      if (unread !== session.unread) {
        session.unread = unread;
        drawChrome();
      }
    } catch (e) { /* offline banner handles it */ }
    badgeTimer = setTimeout(tick, 5000);
  };
  tick();
}

async function route() {
  if (cleanup) { try { cleanup(); } catch (e) { /* ignore */ } cleanup = null; }
  closeModal();
  const path = location.hash.slice(1) || '/';
  if (path === '/' || path === '') { location.replace(homeFor()); return; }
  const match = ROUTES.map(([re, roles, view]) => ({ m: path.match(re), roles, view })).find((r) => r.m);
  // A fresh container per page drops every event listener the previous page attached.
  const old = document.getElementById('view');
  const view = old.cloneNode(false);
  old.replaceWith(view);
  if (!match) {
    render(view, html`<div class="card empty"><div class="big">🧭</div><h2>Page not found</h2><a class="btn" href="${homeFor()}">Go home</a></div>`);
    return;
  }
  if (match.roles) {
    const r = role();
    if (match.roles.includes('GUEST') && r !== 'GUEST') { location.replace(homeFor()); return; }
    if (!match.roles.includes('GUEST') && !match.roles.includes(r)) {
      if (r === 'GUEST') {
        sessionStorage.setItem('crave.after', location.hash);
        location.replace('#/login');
        return;
      }
      render(view, html`<div class="card empty"><div class="big">🔒</div><h2>Not available for your role</h2>
        <p>You do not have permission to open this page.</p><a class="btn" href="${homeFor()}">Back to my dashboard</a></div>`);
      return;
    }
  }
  drawNav();
  render(view, html`<div class="skeleton" aria-hidden="true"></div>`);
  try {
    const result = await match.view(view, match.m.slice(1));
    if (typeof result === 'function') cleanup = result;
  } catch (e) {
    render(view, html`<div class="card"><div class="banner offline">${e.message || 'Unable to load this page.'}</div>
      <button class="btn secondary" id="retry-route">Retry</button></div>`);
    document.getElementById('retry-route').addEventListener('click', route);
  }
  document.getElementById('main').focus({ preventScroll: true });
  window.scrollTo(0, 0);
}

onApi('offline', (isOff) => {
  const slot = document.getElementById('global-banner');
  render(slot, isOff ? html`<div class="banner offline">⚠️ Crave is offline or unavailable. Information on screen may be out of date - it will refresh automatically when the connection returns.</div>` : '');
});
onApi('unauthorized', (message) => {
  if (!session.user) return;
  session.user = null;
  drawChrome();
  toast(message || 'Your session has expired. Please sign in again.', 'error');
  location.hash = '#/login';
});

async function boot() {
  try {
    const [me, info] = await Promise.all([api('/api/auth/me'), api('/api/public/info')]);
    session.info = info;
    if (me.authenticated) await setUser(me.user);
  } catch (e) {
    render('#view', html`<div class="card"><div class="banner offline">${e.message}</div></div>`);
  }
  drawChrome();
  window.addEventListener('hashchange', route);
  route();
}

export { esc };
boot();
