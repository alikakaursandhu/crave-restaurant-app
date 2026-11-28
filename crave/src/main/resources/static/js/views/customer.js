// Customer screens: dashboard, menu, cart & checkout, order tracking/history, reservations, support.
import { api, post, patch, del, put, uuid } from '../api.js';
import {
  html, raw, render, esc, fmtMoney, fmtDateTime, fmtTime, fmtLocalDate, hhmm, todayIso, badge, label, toast, toastError,
  modal, closeModal, confirmDialog, promptDialog, busy, poll, empty, on, field, formData, showErrors, clearErrors, stars, ago,
} from '../ui.js';
import { session, refreshCart } from '../app.js';

const isCustomer = () => session.user && session.user.role === 'CUSTOMER';

// ======================================================================= progress helpers
const STEPS = {
  DELIVERY: ['PLACED', 'CONFIRMED', 'PREPARING', 'READY', 'OUT_FOR_DELIVERY', 'DELIVERED'],
  PICKUP: ['PLACED', 'CONFIRMED', 'PREPARING', 'READY', 'COLLECTED'],
  DINE_IN: ['PLACED', 'CONFIRMED', 'PREPARING', 'READY', 'SERVED'],
};
export function progressPct(o) {
  if (o.status === 'CANCELLED') return 100;
  const steps = STEPS[o.fulfilment];
  return Math.round(((steps.indexOf(o.status) + 1) / steps.length) * 100);
}
function etaText(o) {
  if (!o.eta) return '';
  const mins = Math.round((new Date(o.eta) - Date.now()) / 60000);
  return mins > 0 ? `${o.etaLabel} in ~${mins} min (${fmtTime(o.eta)})` : `${o.etaLabel} any moment now`;
}

// ======================================================================= home / dashboard
export async function home(view) {
  const [active, cart, popular, reservations, recent, notes] = await Promise.all([
    api('/api/orders/active'), api('/api/cart'), api('/api/public/popular?limit=6'),
    api('/api/reservations'), api('/api/orders?size=3'), api('/api/notifications'),
  ]);
  const upcoming = reservations.filter((r) => r.status === 'CONFIRMED' && r.canCancel);
  const hour = new Date().getHours();
  const greet = hour < 11 ? 'Good morning' : hour < 17 ? 'Hi' : 'Good evening';
  render(view, html`
    <div class="page-head"><div><p>${session.info ? session.info.name : 'Crave'}${session.info && !session.info.openNow ? ' · Currently closed' : ''}</p>
      <h1>${greet} ${session.user.firstName}, hungry?</h1></div></div>
    <form id="home-search" role="search" class="field"><label class="sr-only" for="hs">Search dishes</label>
      <input id="hs" type="search" placeholder="Search dishes, drinks…"></form>
    ${active.length ? active.map((o) => html`
      <a class="card dark" href="#/orders/${o.id}" style="display:block;text-decoration:none;margin-bottom:12px">
        <div class="row between"><span class="muted">Active order ${o.orderNumber}</span><b style="color:var(--mustard)">${o.statusLabel}</b></div>
        <h2 style="margin:8px 0">${o.eta ? etaText(o) : label(o.fulfilment) + ' · ' + o.statusLabel}</h2>
        <div class="progress" aria-hidden="true"><span style="width:${progressPct(o)}%"></span></div>
        <p style="margin:10px 0 0;font-weight:700">Track order →</p></a>`)
      : html`<div class="card flat"><p class="muted" style="margin:0">No active orders.</p></div>`}
    <div class="quick section" role="list">
      <a href="#/menu" class="primary" role="listitem"><span class="tile">🍽️</span>Order now</a>
      <a href="#/reservations" role="listitem"><span class="tile">📅</span>Reserve</a>
      <a href="#/orders" role="listitem"><span class="tile">📍</span>Track</a>
      <a href="#/cart" role="listitem"><span class="tile">🛒</span>Cart (${cart.itemCount})</a>
    </div>
    <div class="grid cols-2 section">
      <section class="card"><h2>Upcoming reservation</h2>
        ${upcoming.length ? html`<p><b>${fmtLocalDate(upcoming[upcoming.length - 1].date)} at ${hhmm(upcoming[upcoming.length - 1].time)}</b><br>
          Party of ${upcoming[upcoming.length - 1].partySize} · ${upcoming[upcoming.length - 1].reference}</p><a href="#/reservations">Manage booking</a>`
          : html`<p class="muted">No upcoming reservations.</p><a href="#/reservations">Book a table</a>`}</section>
      <section class="card"><h2>Notifications</h2>
        ${notes.items.length ? html`<ul class="list">${notes.items.slice(0, 3).map((n) => html`<li><b>${n.title}</b><br><small>${n.message}</small></li>`)}</ul>
          <a href="#/notifications">See all</a>` : html`<p class="muted">You're all caught up.</p>`}</section>
    </div>
    <section class="section"><div class="row between"><h2>Popular right now</h2><a href="#/menu">See all</a></div>
      <div class="grid items" id="popular">${popular.map(menuCard)}</div></section>
    <section class="section card"><h2>Recent orders</h2>
      ${recent.content.length ? html`<ul class="list">${recent.content.map((o) => html`<li class="row between">
          <span><b>${o.orderNumber}</b> · ${fmtDateTime(o.placedAt)}<br><small>${o.items.map((i) => `${i.quantity}× ${i.name}`).join(', ')}</small></span>
          <span class="row">${badge(o.status)} <a href="#/orders/${o.id}">View</a></span></li>`)}</ul>`
        : html`<p class="muted">No orders yet - your first one is a tap away.</p>`}</section>`);
  view.querySelector('#home-search').addEventListener('submit', (e) => {
    e.preventDefault();
    sessionStorage.setItem('crave.q', view.querySelector('#hs').value);
    location.hash = '#/menu';
  });
  on(view.querySelector('#popular'), '[data-item]', 'click', (e, t) => openItem(Number(t.dataset.item)));
}

// ======================================================================= menu
function menuCard(m) {
  return html`<button class="card menu-card ${m.available ? '' : 'unavailable'}" data-item="${m.id}"
      aria-label="${m.name}, ${fmtMoney(m.price)}${m.available ? '' : ', ' + m.unavailableReason}">
    <div class="thumb" aria-hidden="true">${m.emoji}</div>
    <div class="body"><div class="row between"><b>${m.name}</b>${m.available ? '' : html`<span class="badge s-CANCELLED">${m.unavailableReason}</span>`}</div>
      <span class="desc">${m.description}</span>
      <div class="row between" style="margin-top:auto"><span class="price">${fmtMoney(m.price)}</span>
        <span>${(m.tags || '').split(',').filter(Boolean).map((t) => html`<span class="tag">${t}</span> `)}</span></div></div></button>`;
}

export async function menu(view) {
  const categories = await api('/api/public/categories');
  const state = { q: sessionStorage.getItem('crave.q') || '', categoryId: null, page: 0 };
  sessionStorage.removeItem('crave.q');
  render(view, html`
    <div class="page-head"><div><h1>Menu</h1><p>Fresh, made to order. ${isCustomer() ? '' : 'Sign in to order.'}</p></div>
      ${isCustomer() ? html`<a class="btn secondary" href="#/cart">🛒 View cart</a>` : html`<a class="btn" href="#/login">Sign in to order</a>`}</div>
    <form role="search" id="menu-search" class="field"><label for="menu-q">Search the menu</label>
      <input id="menu-q" type="search" placeholder="Search by name or description" value="${state.q}"></form>
    <div class="chips" role="group" aria-label="Filter by category">
      <button class="chip" data-cat="" aria-pressed="true">All</button>
      ${categories.map((c) => html`<button class="chip" data-cat="${c.id}" aria-pressed="false">${c.name}</button>`)}
    </div>
    <div id="menu-status" aria-live="polite" class="sr-only"></div>
    <div id="menu-grid" class="grid items"></div>
    <div id="menu-pager" class="row" style="justify-content:center;margin-top:18px"></div>`);
  const grid = view.querySelector('#menu-grid');
  const load = async () => {
    const params = new URLSearchParams({ page: state.page, size: 12 });
    if (state.q) params.set('q', state.q);
    if (state.categoryId) params.set('categoryId', state.categoryId);
    try {
      const res = await api('/api/public/menu?' + params);
      render(grid, res.content.length ? html`${res.content.map(menuCard)}` : empty('🔍', 'No menu items were found. Try a different search or category.'));
      view.querySelector('#menu-status').textContent = `${res.totalElements} item(s) found`;
      render(view.querySelector('#menu-pager'), res.totalPages > 1 ? html`
        <button class="btn secondary small" data-page="${res.page - 1}" ${res.page === 0 ? raw('disabled') : ''}>‹ Previous</button>
        <span>Page ${res.page + 1} of ${res.totalPages}</span>
        <button class="btn secondary small" data-page="${res.page + 1}" ${res.page + 1 >= res.totalPages ? raw('disabled') : ''}>Next ›</button>` : '');
    } catch (e) {
      render(grid, html`<div class="banner offline">Could not load menu. ${e.message} <button class="btn small secondary" id="menu-retry">Retry</button></div>`);
      view.querySelector('#menu-retry').addEventListener('click', load);
    }
  };
  let debounce;
  view.querySelector('#menu-q').addEventListener('input', (e) => {
    clearTimeout(debounce);
    debounce = setTimeout(() => { state.q = e.target.value.trim(); state.page = 0; load(); }, 300);
  });
  view.querySelector('#menu-search').addEventListener('submit', (e) => e.preventDefault());
  on(view, '[data-cat]', 'click', (e, b) => {
    view.querySelectorAll('[data-cat]').forEach((c) => c.setAttribute('aria-pressed', String(c === b)));
    state.categoryId = b.dataset.cat || null;
    state.page = 0;
    load();
  });
  on(view, '[data-page]', 'click', (e, b) => { state.page = Number(b.dataset.page); load(); window.scrollTo(0, 0); });
  on(grid, '[data-item]', 'click', (e, t) => openItem(Number(t.dataset.item)));
  await load();
}

/** Product details & customisation (Customer FR 4): required options, quantity 1-20, notes up to 200 chars. */
export async function openItem(id) {
  let m;
  try { m = await api(`/api/public/menu/${id}`); } catch (e) { toastError(e); return; }
  let qty = 1;
  const dlg = modal({
    title: m.name,
    body: html`
      <div class="thumb" style="height:110px;display:grid;place-items:center;font-size:3.5rem;border-radius:16px;background:repeating-linear-gradient(135deg,#efe5d6 0 14px,#e9dcc8 14px 28px)" aria-hidden="true">${m.emoji}</div>
      <p style="margin-top:12px">${m.description}</p>
      <p class="row"><b>${fmtMoney(m.price)}</b> ${m.allergens ? html`<span class="tag warn">Allergens: ${m.allergens}</span>` : ''}
        ${m.available ? '' : html`<span class="badge s-CANCELLED">${m.unavailableReason}</span>`}</p>
      <form id="item-form" novalidate>
        ${m.modifierGroups.map((g) => html`<fieldset data-group="${g.id}" data-required="${g.required}" data-max="${g.maxSelect}">
          <legend>${g.name} ${g.required ? html`<span class="tag">Required</span>` : html`<span class="tag">Optional${g.maxSelect > 1 ? ` · up to ${g.maxSelect}` : ''}</span>`}</legend>
          ${g.options.map((o) => html`<label class="option"><span class="row"><input type="${g.maxSelect === 1 ? 'radio' : 'checkbox'}" name="g${g.id}" value="${o.id}" data-delta="${o.priceDelta}"> ${o.name}</span>
            <span class="muted">${Number(o.priceDelta) ? (Number(o.priceDelta) > 0 ? '+' : '') + fmtMoney(o.priceDelta) : ''}</span></label>`)}
          <span class="error" data-group-error="${g.id}" role="alert"></span></fieldset>`)}
        <div class="field"><label for="item-notes">Preparation notes (optional)</label>
          <textarea id="item-notes" name="notes" maxlength="200" placeholder="e.g. no onions, sauce on the side"></textarea>
          <span class="hint" id="notes-count">0 / 200</span><span class="error" data-for="notes" role="alert"></span></div>
        <div class="row between"><span class="label" id="qty-label">Quantity</span>
          <div class="qty" role="group" aria-labelledby="qty-label">
            <button type="button" data-q="-1" aria-label="Decrease quantity">−</button><output id="qty" aria-live="polite">1</output>
            <button type="button" class="dark" data-q="1" aria-label="Increase quantity">+</button></div></div>
        <span class="error" data-for="quantity" role="alert"></span>
        <p class="error form-error" role="alert"></p>
      </form>`,
    foot: isCustomer()
      ? html`<button class="btn block lg" id="add-btn" ${m.available ? '' : raw('disabled')}>${m.available ? 'Add to cart' : 'Unavailable'} · <span id="item-total">${fmtMoney(m.price)}</span></button>`
      : html`<a class="btn block lg" href="#/login">Sign in to order</a>`,
  });
  const form = dlg.querySelector('#item-form');
  const update = () => {
    let unit = Number(m.price);
    form.querySelectorAll('input:checked').forEach((i) => { unit += Number(i.dataset.delta); });
    dlg.querySelector('#qty').textContent = qty;
    const t = dlg.querySelector('#item-total');
    if (t) t.textContent = fmtMoney(unit * qty);
  };
  form.addEventListener('change', (e) => {
    const fs = e.target.closest('fieldset');
    if (fs && e.target.type === 'checkbox') {
      const max = Number(fs.dataset.max);
      const checked = fs.querySelectorAll('input:checked');
      if (checked.length > max) { e.target.checked = false; fs.querySelector('.error').textContent = `Choose up to ${max}.`; }
    }
    update();
  });
  form.notes.addEventListener('input', () => { dlg.querySelector('#notes-count').textContent = `${form.notes.value.length} / 200`; });
  on(form, '[data-q]', 'click', (e, b) => {
    const next = qty + Number(b.dataset.q);
    if (next < 1 || next > 20) { form.querySelector('[data-for=quantity]').textContent = 'Quantity must be between 1 and 20.'; return; }
    form.querySelector('[data-for=quantity]').textContent = '';
    qty = next;
    update();
  });
  const add = dlg.querySelector('#add-btn');
  if (add) add.addEventListener('click', () => {
    clearErrors(form);
    form.querySelectorAll('[data-group-error]').forEach((x) => { x.textContent = ''; });
    let ok = true;
    form.querySelectorAll('fieldset[data-required="true"]').forEach((fs) => {
      if (!fs.querySelector('input:checked')) { fs.querySelector('.error').textContent = `Please choose ${fs.querySelector('legend').firstChild.textContent.trim().toLowerCase()}.`; ok = false; }
    });
    if (!ok) return;
    const optionIds = [...form.querySelectorAll('input:checked')].map((i) => Number(i.value));
    busy(add, async () => {
      try {
        const cart = await post('/api/cart/items', { menuItemId: m.id, quantity: qty, notes: form.notes.value.trim() || null, optionIds });
        session.cartCount = cart.itemCount;
        closeModal();
        await refreshCart();
        toast(`Added ${qty} × ${m.name} to your cart.`, 'ok');
      } catch (err) { showErrors(form, err); }
    });
  });
}

// ======================================================================= cart & checkout
export async function cart(view) {
  const draw = (c) => {
    session.cartCount = c.itemCount;
    render(view, html`<div id="cart-root">
      <div class="page-head"><div><h1>Your cart</h1><p>${c.itemCount} item(s)</p></div>
        ${c.items.length ? html`<button class="btn danger small" id="clear-cart">Empty cart</button>` : ''}</div>
      ${c.items.length === 0 ? html`<div class="card">${empty('🛒', 'Your shopping cart is empty.', html`<a class="btn" href="#/menu">Browse the menu</a>`)}</div>` : html`
      <div class="grid cols-2" style="align-items:start">
        <section class="card"><h2>Items</h2><ul class="list" id="lines">
          ${c.items.map((l) => html`<li data-line="${l.id}">
            <div class="row between" style="align-items:flex-start;flex-wrap:nowrap">
              <span style="font-size:1.8rem" aria-hidden="true">${l.emoji}</span>
              <div style="flex:1"><b>${l.name}</b>${l.optionsText ? html`<br><small>${l.optionsText}</small>` : ''}
                ${l.notes ? html`<br><small>📝 ${l.notes}</small>` : ''}
                ${l.available ? '' : html`<br><span class="badge s-CANCELLED">${l.issue}</span>`}</div>
              <b>${fmtMoney(l.lineTotal)}</b></div>
            <div class="row between" style="margin-top:8px">
              <div class="qty" role="group" aria-label="Quantity for ${l.name}">
                <button type="button" data-dq="-1" aria-label="Decrease">−</button><output>${l.quantity}</output>
                <button type="button" data-dq="1" class="dark" aria-label="Increase">+</button></div>
              <span class="row"><button class="link-btn" data-note>Edit note</button><button class="link-btn" data-remove>Remove</button></span>
            </div></li>`)}</ul></section>
        <section class="card stack">
          <h2>How would you like it?</h2>
          <div class="segmented" role="group" aria-label="Fulfilment">
            ${['PICKUP', 'DINE_IN', 'DELIVERY'].map((f) => html`<button type="button" data-ful="${f}" aria-pressed="${c.fulfilment === f}">${label(f)}</button>`)}</div>
          ${c.fulfilment === 'DELIVERY' ? html`<form id="addr-form" class="field"><label for="addr">Delivery address *</label>
            <input id="addr" value="${c.deliveryAddress || ''}" placeholder="Street, city" maxlength="250">
            <button class="btn small secondary" style="margin-top:6px">Save address</button></form>` : ''}
          ${c.fulfilment === 'DINE_IN' ? html`<form id="table-form" class="field"><label for="tbl">Table number *</label>
            <input id="tbl" value="${c.tableLabel || ''}" placeholder="e.g. T4" maxlength="10">
            <span class="error" id="tbl-err" role="alert"></span>
            <button class="btn small secondary" style="margin-top:6px">Save table</button></form>` : ''}
          <form id="promo-form" class="field"><label for="promo">Promo code</label>
            <div class="row" style="flex-wrap:nowrap"><input id="promo" value="${c.promoCode || ''}" placeholder="e.g. WELCOME10" maxlength="30">
              ${c.promoCode ? html`<button type="button" class="btn secondary small" id="promo-remove">Remove</button>` : html`<button class="btn secondary small">Apply</button>`}</div>
            ${c.promoMessage ? html`<span class="${c.promoApplied ? 'hint' : 'error'}">${c.promoApplied ? '✓ ' : ''}${c.promoMessage}</span>` : ''}
            <span class="error" id="promo-err" role="alert"></span></form>
          <hr>
          <div class="kv">
            <span>Subtotal</span><span>${fmtMoney(c.subtotal)}</span>
            ${Number(c.discount) ? html`<span>Discount</span><span>−${fmtMoney(c.discount)}</span>` : ''}
            ${c.fulfilment === 'DELIVERY' ? html`<span>Delivery fee</span><span>${fmtMoney(c.deliveryFee)}</span>` : ''}
            <span>Tax (${c.taxRatePercent}% GST)</span><span>${fmtMoney(c.tax)}</span>
            <span class="total">Total</span><span class="total">${fmtMoney(c.total)}</span></div>
          ${c.issues.length ? html`<div class="banner warn" role="alert"><ul style="margin:0;padding-left:18px">${c.issues.map((i) => html`<li>${i}</li>`)}</ul></div>` : ''}
          <button class="btn block lg" id="checkout" ${c.canCheckout ? '' : raw('aria-disabled="true"')}>Proceed to checkout</button>
        </section></div>`}</div>`);
    wire(c);
  };
  const act = async (fn) => {
    try { draw(await fn()); refreshCart(); } catch (e) { toastError(e); }
  };
  const wire = (c) => {
    const root = view.querySelector('#cart-root');
    const lines = root.querySelector('#lines');
    if (lines) {
      on(lines, '[data-dq]', 'click', (e, b) => {
        const li = b.closest('[data-line]');
        const line = c.items.find((l) => l.id === Number(li.dataset.line));
        const q = line.quantity + Number(b.dataset.dq);
        if (q < 1) { act(() => del(`/api/cart/items/${line.id}`)); return; }
        act(() => patch(`/api/cart/items/${line.id}`, { quantity: q }));
      });
      on(lines, '[data-remove]', 'click', (e, b) => act(() => del(`/api/cart/items/${b.closest('[data-line]').dataset.line}`)));
      on(lines, '[data-note]', 'click', async (e, b) => {
        const line = c.items.find((l) => l.id === Number(b.closest('[data-line]').dataset.line));
        const v = await promptDialog('Preparation note', 'Note for the kitchen (max 200 characters)', { textarea: true, required: false, value: line.notes || '' });
        if (v !== null) act(() => patch(`/api/cart/items/${line.id}`, { notes: v }));
      });
    }
    on(root, '[data-ful]', 'click', (e, b) => act(() => put('/api/cart/fulfilment', { fulfilment: b.dataset.ful })));
    const addr = view.querySelector('#addr-form');
    if (addr) addr.addEventListener('submit', (e) => { e.preventDefault(); act(() => put('/api/cart/fulfilment', { fulfilment: 'DELIVERY', deliveryAddress: view.querySelector('#addr').value })); });
    const tbl = view.querySelector('#table-form');
    if (tbl) tbl.addEventListener('submit', async (e) => {
      e.preventDefault();
      try { draw(await put('/api/cart/fulfilment', { fulfilment: 'DINE_IN', tableLabel: view.querySelector('#tbl').value })); }
      catch (err) { view.querySelector('#tbl-err').textContent = err.message; }
    });
    const promo = view.querySelector('#promo-form');
    if (promo) promo.addEventListener('submit', async (e) => {
      e.preventDefault();
      try { draw(await post('/api/cart/promo', { code: view.querySelector('#promo').value })); }
      catch (err) { view.querySelector('#promo-err').textContent = err.message; }
    });
    const rm = view.querySelector('#promo-remove');
    if (rm) rm.addEventListener('click', () => act(() => del('/api/cart/promo')));
    const clear = view.querySelector('#clear-cart');
    if (clear) clear.addEventListener('click', async () => {
      if (await confirmDialog('Empty cart?', 'Remove every item from your cart?', 'Empty cart', true)) act(() => del('/api/cart'));
    });
    const co = view.querySelector('#checkout');
    if (co) co.addEventListener('click', () => {
      if (!c.canCheckout) { toast(c.issues[0] || 'Please fix the highlighted issues first.', 'error'); return; }
      checkout(c);
    });
  };
  draw(await api('/api/cart'));
}

/** Customer FR 6: one idempotency key per checkout attempt - double clicks can only ever create one order. */
function checkout(c) {
  const key = uuid();
  const delivery = c.fulfilment === 'DELIVERY';
  const dlg = modal({
    title: 'Checkout',
    body: html`<form id="pay-form" novalidate>
      <p class="muted">${label(c.fulfilment)}${delivery ? ' to ' + c.deliveryAddress : c.fulfilment === 'DINE_IN' ? ' at table ' + c.tableLabel : ''} · ${c.itemCount} item(s)</p>
      <fieldset><legend>Payment</legend>
        <label class="option"><span class="row"><input type="radio" name="paymentMethod" value="CARD_ONLINE" checked> Pay now by card</span><span>💳</span></label>
        <label class="option" ${delivery ? raw('aria-disabled="true"') : ''}><span class="row"><input type="radio" name="paymentMethod" value="PAY_AT_RESTAURANT" ${delivery ? raw('disabled') : ''}> Pay at the restaurant</span>
          <small>${delivery ? 'Not available for delivery' : 'Cash or card at pickup / table'}</small></label>
      </fieldset>
      <div id="card-fields">
        ${field('nameOnCard', 'Name on card', { required: true, autocomplete: 'cc-name', value: session.user.fullName })}
        ${field('cardNumber', 'Card number', { required: true, autocomplete: 'cc-number', attrs: 'inputmode="numeric" maxlength="23" placeholder="4242 4242 4242 4242"', hint: 'Simulated payment. Use 4242 4242 4242 4242; 4000 0000 0000 0002 is declined.' })}
        <div class="form-grid">
          ${field('expiry', 'Expiry (MM/YY)', { required: true, autocomplete: 'cc-exp', attrs: 'placeholder="12/28" maxlength="5"' })}
          ${field('cvc', 'Security code', { required: true, autocomplete: 'cc-csc', attrs: 'inputmode="numeric" maxlength="4" placeholder="123"' })}
        </div></div>
      <div class="field"><label for="co-note">Note for the restaurant (optional)</label>
        <textarea id="co-note" name="customerNote" maxlength="300" placeholder="e.g. buzzer 204"></textarea></div>
      <div class="kv"><span class="total">Total to pay</span><span class="total">${fmtMoney(c.total)}</span></div>
      <p class="error form-error" role="alert" style="margin-top:10px"></p>
    </form>`,
    foot: html`<button class="btn secondary" data-close>Back to cart</button><button class="btn lg" id="place">Place order · ${fmtMoney(c.total)}</button>`,
  });
  const form = dlg.querySelector('#pay-form');
  const toggle = () => { dlg.querySelector('#card-fields').hidden = form.paymentMethod.value !== 'CARD_ONLINE'; };
  form.addEventListener('change', toggle);
  const place = dlg.querySelector('#place');
  place.addEventListener('click', () => busy(place, async () => {
    clearErrors(form);
    const d = formData(form);
    const body = { idempotencyKey: key, paymentMethod: d.paymentMethod, customerNote: d.customerNote || null };
    if (d.paymentMethod === 'CARD_ONLINE') body.card = { number: d.cardNumber, expiry: d.expiry, cvc: d.cvc, nameOnCard: d.nameOnCard };
    try {
      const order = await post('/api/orders/checkout', body);
      closeModal();
      await refreshCart();
      toast(`Order ${order.orderNumber} placed!`, 'ok');
      location.hash = `#/orders/${order.id}`;
    } catch (err) {
      if (err.status === 402) { showErrors(form, err); form.querySelector('.form-error').textContent = err.message; return; }
      showErrors(form, err);
    }
  }));
}

// ======================================================================= orders
export async function orders(view) {
  let page = 0;
  const load = async () => {
    const res = await api(`/api/orders?page=${page}&size=8`);
    render(view, html`<div class="page-head"><div><h1>Your orders</h1><p>Track, review and reorder.</p></div></div>
      ${res.content.length ? html`<div class="stack">${res.content.map((o) => html`<article class="card">
        <div class="row between"><div><b>${o.orderNumber}</b> · ${label(o.fulfilment)}<br><small>${fmtDateTime(o.placedAt)}</small></div>${badge(o.status)}</div>
        <p style="margin:10px 0">${o.items.map((i) => `${i.quantity}× ${i.name}`).join(', ')}</p>
        <div class="row between"><b>${fmtMoney(o.total)}</b>
          <span class="row"><a class="btn small secondary" href="#/orders/${o.id}">${o.finalStatus ? 'Receipt' : 'Track'}</a>
          ${o.finalStatus ? html`<button class="btn small" data-reorder="${o.id}">Reorder</button>` : ''}
          ${o.canReview ? html`<button class="btn small dark" data-review="${o.id}" data-number="${o.orderNumber}">Review</button>` : ''}</span></div></article>`)}</div>
        <div class="row" style="justify-content:center;margin-top:16px">
          <button class="btn secondary small" data-p="-1" ${page === 0 ? raw('disabled') : ''}>‹ Newer</button>
          <span>Page ${res.page + 1} of ${Math.max(1, res.totalPages)}</span>
          <button class="btn secondary small" data-p="1" ${page + 1 >= res.totalPages ? raw('disabled') : ''}>Older ›</button></div>`
        : html`<div class="card">${empty('🧾', 'No orders yet.', html`<a class="btn" href="#/menu">Order now</a>`)}</div>`}`);
  };
  on(view, '[data-p]', 'click', (e, b) => { page += Number(b.dataset.p); load(); });
  on(view, '[data-reorder]', 'click', (e, b) => reorder(Number(b.dataset.reorder), b));
  on(view, '[data-review]', 'click', (e, b) => reviewDialog(Number(b.dataset.review), b.dataset.number, load));
  await load();
}

async function reorder(id, button) {
  await busy(button, async () => {
    try {
      const r = await post(`/api/orders/${id}/reorder`);
      await refreshCart();
      modal({
        title: 'Reorder',
        body: html`${r.added.length ? html`<p>✅ Added to cart at today's prices:</p><ul>${r.added.map((a) => html`<li>${a}</li>`)}</ul>` : ''}
          ${r.priceChanged.length ? html`<div class="banner info">Prices have changed since you last ordered:<ul>${r.priceChanged.map((a) => html`<li>${a}</li>`)}</ul></div>` : ''}
          ${r.unavailable.length ? html`<div class="banner warn">These items are not available right now:<ul>${r.unavailable.map((a) => html`<li>${a}</li>`)}</ul></div>` : ''}`,
        foot: html`<button class="btn secondary" data-close>Keep browsing</button><a class="btn" href="#/cart">Check cart</a>`,
      });
    } catch (e) { toastError(e); }
  });
}

function reviewDialog(orderId, number, after) {
  let rating = 0;
  const dlg = modal({
    title: `Review ${number}`,
    body: html`<form id="rv-form" novalidate><p class="label" id="rv-label">Your rating *</p>
      <div class="stars" role="group" aria-labelledby="rv-label">${[1, 2, 3, 4, 5].map((n) => html`<button type="button" data-star="${n}" aria-pressed="false" aria-label="${n} star${n > 1 ? 's' : ''}">★</button>`)}</div>
      <span class="error" data-for="rating" role="alert"></span>
      <div class="field" style="margin-top:12px"><label for="rv-comment">Comment (optional)</label><textarea id="rv-comment" name="comment" maxlength="500"></textarea>
      <span class="error" data-for="comment" role="alert"></span></div><p class="error form-error" role="alert"></p></form>`,
    foot: html`<button class="btn secondary" data-close>Cancel</button><button class="btn" id="rv-send">Submit review</button>`,
  });
  const form = dlg.querySelector('#rv-form');
  on(form, '[data-star]', 'click', (e, b) => {
    rating = Number(b.dataset.star);
    form.querySelectorAll('[data-star]').forEach((s) => s.setAttribute('aria-pressed', String(Number(s.dataset.star) <= rating)));
  });
  const send = dlg.querySelector('#rv-send');
  send.addEventListener('click', () => busy(send, async () => {
    try {
      await post(`/api/orders/${orderId}/review`, { rating: rating || null, comment: form.comment.value });
      closeModal();
      toast('Thanks for your review!', 'ok');
      if (after) after();
    } catch (err) { showErrors(form, err); }
  }));
}

/** Customer FR 7: live tracking. Refreshes every 5 s until the order reaches a final status. */
export async function orderDetail(view, [id]) {
  render(view, html`<div id="stale"></div><div id="od"><div class="skeleton"></div></div>`);
  const slot = view.querySelector('#od');
  let order = null;
  let stop = null;
  const draw = (o) => {
    const steps = STEPS[o.fulfilment];
    const idx = steps.indexOf(o.status);
    const reached = new Map(o.events.map((e) => [e.status, e.at]));
    render(slot, html`
      <div class="page-head"><div><a href="#/orders" class="btn ghost small">‹ All orders</a><h1>Order ${o.orderNumber}</h1>
        <p>${label(o.fulfilment)} · placed ${fmtDateTime(o.placedAt)} · last update ${fmtTime(o.updatedAt)}</p></div>${badge(o.status)}</div>
      <div class="grid cols-2" style="align-items:start">
        <section class="card">
          ${o.status === 'CANCELLED' ? html`<div class="banner offline">This order was cancelled${o.cancelReason ? ': ' + o.cancelReason : ''}.</div>` : html`
            <h2>${o.statusLabel}</h2>${o.eta ? html`<p class="muted">${etaText(o)}</p>` : ''}
            <div class="progress" style="margin:10px 0 18px" role="progressbar" aria-valuenow="${progressPct(o)}" aria-valuemin="0" aria-valuemax="100" aria-label="Order progress"><span style="width:${progressPct(o)}%"></span></div>
            <ol class="timeline">${steps.map((s, i) => html`<li class="${i < idx ? 'done' : i === idx ? (o.finalStatus ? 'done' : 'current') : 'todo'}">
              <span class="dot" aria-hidden="true"></span><b>${label(s)}</b>${reached.has(s) ? html` <small>· ${fmtTime(reached.get(s))}</small>` : ''}
              ${i === idx && !o.finalStatus ? html` <span class="sr-only">(current step)</span>` : ''}</li>`)}</ol>`}
          ${o.riderName ? html`<p>🛵 Your rider: <b>${o.riderName}</b></p>` : ''}
          ${o.tableLabel ? html`<p>🪑 Table <b>${o.tableLabel}</b></p>` : ''}
          ${o.deliveryAddress ? html`<p>📍 ${o.deliveryAddress}</p>` : ''}
          <div class="row">
            ${o.canCancel ? html`<button class="btn danger" id="od-cancel">Cancel order</button>` : ''}
            ${o.canReview ? html`<button class="btn dark" id="od-review">Leave a review</button>` : ''}
            ${o.finalStatus ? html`<button class="btn secondary" id="od-reorder">Reorder</button>` : ''}
            <button class="btn ghost no-print" id="od-print">Print receipt</button>
          </div>
        </section>
        <section class="card"><h2>Receipt</h2>
          <ul class="list">${o.items.map((i) => html`<li class="row between" style="flex-wrap:nowrap;align-items:flex-start">
            <span>${i.quantity}× <b>${i.name}</b>${i.modifiersText ? html`<br><small>${i.modifiersText}</small>` : ''}${i.notes ? html`<br><small>📝 ${i.notes}</small>` : ''}</span>
            <span>${fmtMoney(i.lineTotal)}</span></li>`)}</ul><hr>
          <div class="kv"><span>Subtotal</span><span>${fmtMoney(o.subtotal)}</span>
            ${Number(o.discount) ? html`<span>Discount ${o.promoCode ? '(' + o.promoCode + ')' : ''}</span><span>−${fmtMoney(o.discount)}</span>` : ''}
            ${Number(o.deliveryFee) ? html`<span>Delivery fee</span><span>${fmtMoney(o.deliveryFee)}</span>` : ''}
            <span>Tax</span><span>${fmtMoney(o.tax)}</span>
            <span class="total">Total</span><span class="total">${fmtMoney(o.total)}</span>
            ${Number(o.refundedAmount) ? html`<span>Refunded</span><span>−${fmtMoney(o.refundedAmount)}</span>` : ''}</div>
          <p class="muted" style="margin-top:10px">${label(o.paymentMethod)} · ${badge(o.paymentStatus)}</p>
          <h3 style="margin-top:14px">History</h3>
          <ul class="list">${o.events.map((e) => html`<li><b>${e.label}</b> · ${fmtDateTime(e.at)} <small>by ${e.by}</small>${e.note ? html`<br><small>${e.note}</small>` : ''}</li>`)}</ul>
        </section></div>`);
    const c = slot.querySelector('#od-cancel');
    if (c) c.addEventListener('click', async () => {
      if (!(await confirmDialog('Cancel order?', `Cancel ${o.orderNumber}? Any payment will be refunded.`, 'Cancel order', true))) return;
      try { order = await post(`/api/orders/${o.id}/cancel`); draw(order); toast('Order cancelled.'); } catch (e) { toastError(e); refresh(); }
    });
    const r = slot.querySelector('#od-review');
    if (r) r.addEventListener('click', () => reviewDialog(o.id, o.orderNumber, refresh));
    const ro = slot.querySelector('#od-reorder');
    if (ro) ro.addEventListener('click', () => reorder(o.id, ro));
    slot.querySelector('#od-print').addEventListener('click', () => window.print());
  };
  const refresh = async () => {
    const o = await api(`/api/orders/${id}`);
    const changed = !order || order.version !== o.version || order.status !== o.status;
    order = o;
    if (changed) draw(o);
    if (o.finalStatus && stop) { stop(); stop = null; }
  };
  try { await refresh(); } catch (e) {
    render(slot, html`<div class="card">${empty('🔒', e.status === 404 ? 'Order information is unavailable.' : e.message, html`<a class="btn" href="#/orders">Back to orders</a>`)}</div>`);
    return undefined;
  }
  if (!order.finalStatus) stop = poll(refresh, 5000, view.querySelector('#stale'));
  return () => stop && stop();
}

// ======================================================================= reservations
export async function reservations(view) {
  const state = { date: todayIso(), party: 2, time: null, pref: null, key: uuid() };
  const mine = async () => {
    const list = await api('/api/reservations');
    const upcoming = list.filter((r) => r.canCancel);
    const past = list.filter((r) => !r.canCancel);
    render(view.querySelector('#my-res'), html`<h2>My reservations</h2>
      ${upcoming.length ? html`<ul class="list">${upcoming.map((r) => html`<li class="row between">
        <span><b>${fmtLocalDate(r.date)} · ${hhmm(r.time)}</b> · party of ${r.partySize}<br><small class="mono">${r.reference}</small>
          ${r.seatingPreference ? html` <small>· prefers ${label(r.seatingPreference).toLowerCase()} (not guaranteed)</small>` : ''}</span>
        <span class="row">${badge(r.status)}<button class="btn small danger" data-cancel-res="${r.id}">Cancel</button></span></li>`)}</ul>`
        : html`<p class="muted">No upcoming reservations.</p>`}
      ${past.length ? html`<details><summary>Past & cancelled (${past.length})</summary><ul class="list">${past.map((r) => html`<li class="row between">
        <span>${fmtLocalDate(r.date)} · ${hhmm(r.time)} · ${r.partySize} guests <small class="mono">${r.reference}</small></span>${badge(r.status)}</li>`)}</ul></details>` : ''}`);
  };
  const days = Array.from({ length: 31 }, (_, i) => todayIso(i));
  render(view, html`<div class="page-head"><div><h1>Book a table</h1><p>1–12 guests, up to 30 days ahead. Each booking is 90 minutes.</p></div></div>
    <div class="grid cols-2" style="align-items:start">
      <section class="card stack" id="book">
        <div><p class="label" id="date-label">Date</p>
          <div class="day-strip" role="group" aria-labelledby="date-label">${days.map((d) => {
            const dt = new Date(d + 'T12:00');
            return html`<button type="button" class="day" data-day="${d}" aria-pressed="${d === state.date}" aria-label="${dt.toDateString()}">
              <small>${dt.toLocaleDateString('en-CA', { weekday: 'short' })}</small><b>${dt.getDate()}</b><small>${dt.toLocaleDateString('en-CA', { month: 'short' })}</small></button>`;
          })}</div></div>
        <div class="card flat row between"><span class="label" id="guests-label">Guests</span>
          <div class="qty" role="group" aria-labelledby="guests-label"><button type="button" data-party="-1" aria-label="Fewer guests">−</button>
            <output id="party" aria-live="polite">${state.party}</output><button type="button" class="dark" data-party="1" aria-label="More guests">+</button></div></div>
        <div><p class="label" id="time-label">Available times</p><div class="slots" id="slots" role="group" aria-labelledby="time-label"></div></div>
        <div><p class="label" id="pref-label">Seating preference (not guaranteed)</p>
          <div class="chips" role="group" aria-labelledby="pref-label">${[null, 'INDOOR', 'OUTDOOR', 'WINDOW'].map((p) => html`
            <button type="button" class="chip" data-pref="${p || ''}" aria-pressed="${p === null}">${p ? label(p) : 'No preference'}</button>`)}</div></div>
        <div class="field"><label for="res-notes">Notes (optional)</label><textarea id="res-notes" maxlength="200" placeholder="e.g. Birthday - quiet corner please"></textarea></div>
        <div id="res-error" role="alert"></div>
        <button class="btn block lg" id="reserve" disabled>Choose a time</button>
      </section>
      <section class="card" id="my-res"><div class="skeleton"></div></section></div>`);
  const slotsEl = view.querySelector('#slots');
  const btn = view.querySelector('#reserve');
  const updateButton = () => {
    btn.disabled = !state.time;
    btn.textContent = state.time ? `Reserve · ${fmtLocalDate(state.date)}, ${state.time} · ${state.party} guest${state.party > 1 ? 's' : ''}` : 'Choose a time';
  };
  const loadSlots = async () => {
    state.time = null;
    updateButton();
    render(slotsEl, html`<div class="skeleton" style="height:44px;grid-column:1/-1"></div>`);
    try {
      const a = await api(`/api/public/availability?date=${state.date}&partySize=${state.party}`);
      const any = a.slots.some((s) => s.available);
      render(slotsEl, any ? html`${a.slots.map((s) => html`<button type="button" class="slot" data-time="${hhmm(s.time)}" aria-pressed="false"
          ${s.available ? '' : raw('disabled aria-label="' + hhmm(s.time) + ' unavailable"')}>${hhmm(s.time)}</button>`)}`
        : html`<p class="muted" style="grid-column:1/-1">No tables available on this day for ${state.party} guests. Try another date.</p>`);
    } catch (e) { render(slotsEl, html`<p class="error" style="grid-column:1/-1">${e.message}</p>`); }
  };
  on(view, '[data-day]', 'click', (e, b) => {
    state.date = b.dataset.day;
    view.querySelectorAll('[data-day]').forEach((d) => d.setAttribute('aria-pressed', String(d === b)));
    loadSlots();
  });
  on(view, '[data-party]', 'click', (e, b) => {
    const p = state.party + Number(b.dataset.party);
    if (p < 1 || p > 12) { toast('Parties of 1–12 guests can book online. For larger groups, contact support.', 'error'); return; }
    state.party = p;
    view.querySelector('#party').textContent = p;
    loadSlots();
  });
  on(slotsEl, '[data-time]', 'click', (e, b) => {
    state.time = b.dataset.time;
    slotsEl.querySelectorAll('[data-time]').forEach((s) => s.setAttribute('aria-pressed', String(s === b)));
    updateButton();
  });
  on(view, '[data-pref]', 'click', (e, b) => {
    state.pref = b.dataset.pref || null;
    view.querySelectorAll('[data-pref]').forEach((c) => c.setAttribute('aria-pressed', String(c === b)));
  });
  btn.addEventListener('click', () => busy(btn, async () => {
    const errSlot = view.querySelector('#res-error');
    errSlot.innerHTML = '';
    try {
      const r = await post('/api/reservations', { date: state.date, time: state.time, partySize: state.party,
        seatingPreference: state.pref, notes: view.querySelector('#res-notes').value, idempotencyKey: state.key });
      state.key = uuid();
      modal({ title: 'Table booked 🎉', body: html`<p>Your booking reference is <b class="mono">${r.reference}</b>.</p>
        <div class="kv"><span>Date</span><b>${fmtLocalDate(r.date)}</b><span>Time</span><b>${hhmm(r.time)}–${hhmm(r.endTime)}</b>
        <span>Guests</span><b>${r.partySize}</b><span>Status</span><span>${badge(r.status)}</span>
        ${r.seatingPreference ? html`<span>Seating preference</span><b>${label(r.seatingPreference)} (not guaranteed)</b>` : ''}</div>`,
        foot: html`<button class="btn" data-close>Done</button>` });
      view.querySelector('#res-notes').value = '';
      await Promise.all([mine(), loadSlots()]);
    } catch (err) {
      const alts = (err.data && err.data.alternatives) || [];
      render(errSlot, html`<div class="banner warn">${err.message}
        ${alts.length ? html`<div class="row" style="margin-top:6px">${alts.map((t) => html`<button type="button" class="btn small secondary" data-alt="${t}">${t}</button>`)}</div>` : ''}</div>`);
      on(errSlot, '[data-alt]', 'click', (e2, a) => {
        const s = slotsEl.querySelector(`[data-time="${a.dataset.alt}"]`);
        if (s) s.click();
        errSlot.innerHTML = '';
      });
      loadSlots();
    }
  }));
  on(view, '[data-cancel-res]', 'click', async (e, b) => {
    if (!(await confirmDialog('Cancel reservation?', 'Your table will be released.', 'Cancel booking', true))) return;
    try { await post(`/api/reservations/${b.dataset.cancelRes}/cancel`); toast('Reservation cancelled.'); mine(); loadSlots(); } catch (err) { toastError(err); }
  });
  await Promise.all([loadSlots(), mine()]);
}

// ======================================================================= support
export async function support(view) {
  const draw = async () => {
    const tickets = await api('/api/support/tickets');
    render(view, html`<div class="page-head"><div><h1>Help & support</h1><p>Search answers or contact us.</p></div>
        <a class="btn secondary" href="#/help">Browse FAQ</a></div>
      <div class="grid cols-2" style="align-items:start">
      <section class="card"><h2>New support request</h2>
        <form id="tk-form" novalidate>
          <div class="field"><label for="tk-cat">Topic *</label><select id="tk-cat" name="category">
            ${['Order issue', 'Payment', 'Reservation', 'Account', 'Feedback', 'Other'].map((c) => html`<option>${c}</option>`)}</select>
            <span class="error" data-for="category" role="alert"></span></div>
          ${field('subject', 'Subject', { required: true, attrs: 'maxlength="120"' })}
          ${field('orderNumber', 'Order number (optional)', { attrs: 'placeholder="CRV-1234" maxlength="20"' })}
          <div class="field"><label for="tk-msg">Message *</label><textarea id="tk-msg" name="message" maxlength="1000"></textarea>
            <span class="error" data-for="message" role="alert"></span></div>
          <p class="error form-error" role="alert"></p>
          <button class="btn">Send request</button></form></section>
      <section class="card"><h2>My requests</h2>
        ${tickets.length ? html`<ul class="list">${tickets.map((t) => html`<li>
          <div class="row between"><span><b class="mono">${t.trackingNumber}</b> · ${t.subject}</span>${badge(t.status)}</div>
          <small>${t.category}${t.orderNumber ? ' · ' + t.orderNumber : ''} · updated ${ago(t.updatedAt)}</small>
          <details><summary>Conversation (${t.messages.length})</summary>
            ${t.messages.map((m) => html`<div class="notif ${m.fromStaff ? 'unread' : ''}"><div><b>${m.authorName}</b> <small>${fmtDateTime(m.createdAt)}</small><br>${m.body}</div></div>`)}
            <form class="row" data-reply="${t.id}" style="margin-top:8px;flex-wrap:nowrap"><label class="sr-only" for="r${t.id}">Reply</label>
              <input id="r${t.id}" placeholder="Write a reply" maxlength="1000"><button class="btn small">Send</button></form></details></li>`)}</ul>`
          : html`<p class="muted">You have no support requests.</p>`}</section></div>`);
    const form = view.querySelector('#tk-form');
    form.addEventListener('submit', (e) => {
      e.preventDefault();
      busy(form.querySelector('button.btn'), async () => {
        try {
          const t = await post('/api/support/tickets', formData(form));
          toast(`Request sent. Tracking number ${t.trackingNumber}.`, 'ok');
          draw();
        } catch (err) { showErrors(form, err); }
      });
    });
    view.querySelectorAll('[data-reply]').forEach((f) => f.addEventListener('submit', async (e) => {
      e.preventDefault();
      try { await post(`/api/support/tickets/${f.dataset.reply}/messages`, { message: f.querySelector('input').value }); toast('Reply sent.', 'ok'); draw(); }
      catch (err) { toastError(err); }
    }));
  };
  await draw();
}

export { esc };
