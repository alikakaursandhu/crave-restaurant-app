// Staff screens: shift dashboard, service order board, POS, tables, bookings, delivery, kitchen, rider, stock.
import { api, post, uuid } from '../api.js';
import {
  html, raw, render, qty, fmtMoney, fmtTime, fmtDateTime, fmtLocalDate, hhmm, todayIso, badge, label, toast, toastError,
  modal, closeModal, confirmDialog, promptDialog, busy, poll, empty, on, field, formData, showErrors, minutesSince,
} from '../ui.js';
import { session } from '../app.js';

const role = () => session.user.role;
const itemsText = (o) => o.items.map((i) => `${i.quantity}× ${i.name}`).join(', ');

async function changeStatus(o, status, extra = {}) {
  return post(`/api/staff/orders/${o.id}/status`, { status, expectedStatus: o.status, ...extra });
}

function orderModal(o) {
  modal({
    title: `Order ${o.orderNumber}`,
    wide: true,
    body: html`<div class="row" style="margin-bottom:10px">${badge(o.status)} ${o.paymentStatus ? badge(o.paymentStatus) : ''}
        ${o.deliveryState ? badge(o.deliveryState) : ''} ${o.urgent ? html`<span class="badge s-CANCELLED">Urgent</span>` : ''}</div>
      <p><b>${o.customerName}</b>${o.customerPhone ? ' · ' + o.customerPhone : ''} · ${label(o.fulfilment)}
        ${o.tableLabel ? ' · Table ' + o.tableLabel : ''}${o.deliveryAddress ? html`<br>📍 ${o.deliveryAddress}` : ''}
        ${o.riderName ? html`<br>🛵 ${o.riderName}` : ''}</p>
      ${o.customerNote ? html`<div class="banner warn">📝 ${o.customerNote}</div>` : ''}
      <ul class="list">${o.items.map((i) => html`<li class="row between" style="flex-wrap:nowrap;align-items:flex-start">
        <span>${i.quantity}× <b>${i.name}</b>${i.modifiersText ? html`<br><small>${i.modifiersText}</small>` : ''}
        ${i.notes ? html`<br><small>📝 ${i.notes}</small>` : ''}${i.allergens ? html`<br><small>⚠️ ${i.allergens}</small>` : ''}</span>
        ${i.lineTotal != null ? html`<span>${fmtMoney(i.lineTotal)}</span>` : ''}</li>`)}</ul>
      ${o.total != null ? html`<div class="kv"><span>Total</span><b>${fmtMoney(o.total)}</b>
        ${Number(o.refundedAmount) ? html`<span>Refunded</span><span>−${fmtMoney(o.refundedAmount)}</span>` : ''}
        ${o.paymentMethod ? html`<span>Payment</span><span>${label(o.paymentMethod)}</span>` : ''}</div>` : ''}
      <h3 style="margin-top:14px">Status history</h3>
      <ul class="list">${o.events.map((e) => html`<li>${badge(e.status)} ${fmtDateTime(e.at)} · <b>${e.by}</b>${e.note ? html`<br><small>${e.note}</small>` : ''}</li>`)}</ul>`,
  });
}

// =========================================================================== dashboard
export async function dashboard(view) {
  const me = await api('/api/staff/me');
  const r = role();
  let summary = '';
  try {
    if (r === 'SERVICE' || r === 'MANAGER') {
      const [orders, tables, res] = await Promise.all([api('/api/staff/orders'), api('/api/staff/tables'), api('/api/staff/reservations')]);
      summary = html`<div class="grid cols-4">
        <a class="card stat" href="#/staff/orders"><span class="label">To confirm</span><span class="value">${orders.filter((o) => o.status === 'PLACED').length}</span></a>
        <a class="card stat" href="#/staff/orders"><span class="label">Ready</span><span class="value">${orders.filter((o) => o.status === 'READY').length}</span></a>
        <a class="card stat" href="#/staff/tables"><span class="label">Tables occupied</span><span class="value">${tables.filter((t) => t.status === 'OCCUPIED').length}/${tables.length}</span></a>
        <a class="card stat" href="#/staff/reservations"><span class="label">Bookings today</span><span class="value">${res.filter((x) => x.status === 'CONFIRMED').length}</span></a></div>`;
    } else if (r === 'KITCHEN') {
      const t = await api('/api/kitchen/tickets');
      summary = html`<div class="grid cols-3">
        <a class="card stat" href="#/kitchen"><span class="label">New tickets</span><span class="value">${t.filter((o) => o.status === 'CONFIRMED').length}</span></a>
        <a class="card stat" href="#/kitchen"><span class="label">Preparing</span><span class="value">${t.filter((o) => o.status === 'PREPARING').length}</span></a>
        <a class="card stat" href="#/kitchen"><span class="label">Ready</span><span class="value">${t.filter((o) => o.status === 'READY').length}</span></a></div>`;
    } else if (r === 'RIDER') {
      const d = await api('/api/rider/deliveries');
      summary = html`<div class="grid cols-2"><a class="card stat" href="#/rider"><span class="label">Assigned to me</span>
        <span class="value">${d.filter((o) => !o.finalStatus).length}</span></a></div>`;
    }
  } catch (e) { summary = html`<div class="banner offline">${e.message}</div>`; }

  const a = me.attendance;
  render(view, html`<div class="page-head"><div><p>${new Date().toLocaleDateString('en-CA', { weekday: 'long', month: 'long', day: 'numeric' })}</p>
      <h1>Hi ${session.user.firstName}</h1></div></div>
    <section class="card ${a.clockedIn ? '' : 'dark'}">
      <div class="row between"><div><h2>${a.clockedIn ? 'On shift' : 'Not clocked in'}</h2>
        <p class="muted" style="margin:0">${a.clockedIn ? `Clocked in at ${fmtTime(a.clockInAt)} (${Math.floor(minutesSince(a.clockInAt) / 60)} h ${minutesSince(a.clockInAt) % 60} min)` : r === 'RIDER' ? 'Clock in to receive deliveries.' : 'Clock in to start your shift.'}</p></div>
        <button class="btn ${a.clockedIn ? 'secondary' : ''}" id="clock">${a.clockedIn ? 'Clock out' : 'Clock in'}</button></div></section>
    <div class="section">${summary}</div>
    <div class="grid cols-2 section">
      <section class="card"><h2>My upcoming shifts</h2>${me.shifts.length ? html`<ul class="list">${me.shifts.map((s) => html`<li class="row between">
        <span><b>${fmtLocalDate(s.date)}</b>${s.note ? html`<br><small>${s.note}</small>` : ''}</span><span>${hhmm(s.startTime)}–${hhmm(s.endTime)}</span></li>`)}</ul>` : html`<p class="muted">No shifts scheduled.</p>`}</section>
      <section class="card"><h2>Recent attendance</h2>${a.recent.length ? html`<ul class="list">${a.recent.map(([i, o]) => html`<li class="row between">
        <span>${fmtDateTime(i)}</span><span>${o ? 'out ' + fmtTime(o) : html`<span class="badge s-ACTIVE">On shift</span>`}</span></li>`)}</ul>` : html`<p class="muted">No pending work history yet.</p>`}</section></div>`);
  const btn = view.querySelector('#clock');
  btn.addEventListener('click', async () => {
    const pin = await promptDialog(a.clockedIn ? 'Clock out' : 'Clock in', 'Staff PIN', { type: 'password', okText: a.clockedIn ? 'Clock out' : 'Clock in', hint: 'Demo PIN: 1234' });
    if (!pin) return;
    try {
      await post(a.clockedIn ? '/api/staff/clock-out' : '/api/staff/clock-in', { pin });
      toast(a.clockedIn ? 'Clocked out. See you next time!' : 'Clocked in. Have a great shift!', 'ok');
      dashboard(view);
    } catch (e) { toastError(e); }
  });
}

// =========================================================================== service order board
export async function orders(view) {
  let scope = 'active';
  render(view, html`<div class="page-head"><div><h1>Orders</h1><p>Updates every 5 seconds.</p></div>
      <div class="row"><div class="segmented" role="group" aria-label="Show">
        <button data-scope="active" aria-pressed="true">Active</button><button data-scope="recent" aria-pressed="false">Completed (12 h)</button></div>
        <a class="btn" href="#/staff/new-order">➕ New order</a></div></div>
    <div id="stale"></div><div id="board" class="grid cols-2"><div class="skeleton"></div></div>`);
  const board = view.querySelector('#board');
  let data = [];
  const actions = (o) => {
    const b = [];
    if (o.status === 'PLACED') b.push(html`<button class="btn small" data-act="confirm">Confirm</button>`);
    if (o.status === 'READY' && o.fulfilment !== 'DELIVERY') {
      if (o.paymentStatus === 'UNPAID') b.push(html`<button class="btn small dark" data-act="pay">Collect payment</button>`);
      else b.push(html`<button class="btn small green" data-act="complete">${o.fulfilment === 'PICKUP' ? 'Mark collected' : 'Mark served'}</button>`);
    }
    if (o.status === 'READY' && o.fulfilment === 'DELIVERY') b.push(html`<a class="btn small dark" href="#/staff/delivery">${o.riderName ? 'Rider: ' + o.riderName : 'Assign rider'}</a>`);
    if (!o.finalStatus && o.paymentStatus === 'UNPAID' && o.status !== 'READY') b.push(html`<button class="btn small secondary" data-act="pay">Take payment</button>`);
    if (!o.finalStatus) b.push(html`<button class="btn small secondary" data-act="urgent">${o.urgent ? 'Unmark urgent' : 'Mark urgent'}</button>`);
    if (['PLACED', 'CONFIRMED'].includes(o.status) || (role() === 'MANAGER' && !o.finalStatus)) b.push(html`<button class="btn small danger" data-act="cancel">Cancel</button>`);
    if (['PAID', 'PARTIALLY_REFUNDED'].includes(o.paymentStatus)) b.push(html`<button class="btn small ghost" data-act="refund">Refund…</button>`);
    b.push(html`<button class="btn small ghost" data-act="view">Details</button>`);
    return b;
  };
  const draw = () => {
    render(board, data.length ? html`${data.map((o) => html`<article class="card ${o.urgent ? 'ticket urgent' : ''}" data-order="${o.id}">
      <div class="row between"><b class="mono">${o.orderNumber}</b><span class="row">${o.urgent ? html`<span class="badge s-CANCELLED">Urgent</span>` : ''}${badge(o.status)}</span></div>
      <p style="margin:6px 0"><b>${o.customerName}</b> · ${label(o.fulfilment)}${o.tableLabel ? ' · ' + o.tableLabel : ''} · <small>${fmtTime(o.placedAt)} (${minutesSince(o.placedAt)} min)</small></p>
      <p style="margin:0 0 6px"><small>${itemsText(o)}</small></p>
      ${o.customerNote ? html`<p class="tag warn">📝 ${o.customerNote}</p>` : ''}
      <div class="row between"><span><b>${fmtMoney(o.total)}</b> ${badge(o.paymentStatus)}</span></div>
      <div class="row" style="margin-top:10px">${actions(o)}</div></article>`)}`
      : html`<div class="card" style="grid-column:1/-1">${empty('✅', scope === 'active' ? 'No pending work. New orders appear here automatically.' : 'No completed orders in the last 12 hours.')}</div>`);
  };
  const refresh = async () => {
    const next = await api(`/api/staff/orders?scope=${scope}`);
    const sig = JSON.stringify(next.map((o) => [o.id, o.version, o.status]));
    if (sig !== JSON.stringify(data.map((o) => [o.id, o.version, o.status]))) { data = next; draw(); }
  };
  const act = async (o, kind, btn) => {
    try {
      if (kind === 'view') { orderModal(o); return; }
      if (kind === 'confirm') await busy(btn, () => changeStatus(o, 'CONFIRMED'));
      if (kind === 'complete') await busy(btn, () => changeStatus(o, o.fulfilment === 'PICKUP' ? 'COLLECTED' : 'SERVED'));
      if (kind === 'urgent') await post(`/api/staff/orders/${o.id}/urgent`, { urgent: !o.urgent });
      if (kind === 'cancel') {
        const reason = await promptDialog(`Cancel ${o.orderNumber}`, 'Reason for cancelling', { okText: 'Cancel order', hint: 'Any payment is refunded automatically and stock is released.' });
        if (!reason) return;
        await changeStatus(o, 'CANCELLED', { note: reason });
      }
      if (kind === 'pay') {
        const method = await new Promise((resolve) => {
          const dlg = modal({ title: `Collect ${fmtMoney(o.total)}`, body: html`<p>Order ${o.orderNumber} · ${o.customerName}</p>`,
            foot: html`<button class="btn secondary" data-m="CASH">💵 Cash</button><button class="btn" data-m="CARD_TERMINAL">💳 Card terminal</button>` });
          let picked = null;
          dlg.querySelectorAll('[data-m]').forEach((b) => b.addEventListener('click', () => { picked = b.dataset.m; closeModal(); }));
          dlg.addEventListener('close', () => resolve(picked), { once: true });
        });
        if (!method) return;
        await post(`/api/staff/orders/${o.id}/payment`, { method });
        toast('Payment recorded.', 'ok');
      }
      if (kind === 'refund') { await refundRequest(o); return; }
      await refresh();
    } catch (e) { toastError(e); refresh().catch(() => {}); }
  };
  on(board, '[data-act]', 'click', (e, b) => {
    const o = data.find((x) => x.id === Number(b.closest('[data-order]').dataset.order));
    act(o, b.dataset.act, b);
  });
  on(view, '[data-scope]', 'click', (e, b) => {
    scope = b.dataset.scope;
    view.querySelectorAll('[data-scope]').forEach((x) => x.setAttribute('aria-pressed', String(x === b)));
    data = [];
    refresh();
  });
  return poll(refresh, 5000, view.querySelector('#stale'));
}

async function refundRequest(o) {
  const max = (Number(o.total) - Number(o.refundedAmount || 0)).toFixed(2);
  const dlg = modal({
    title: `Refund on ${o.orderNumber}`,
    body: html`<form id="rf" novalidate><p class="muted">${role() === 'MANAGER' ? 'Managers can refund directly.' : 'Refunds need manager approval. The manager is notified straight away.'}</p>
      ${field('amount', `Amount (max ${fmtMoney(max)})`, { type: 'number', required: true, attrs: `min="0.01" max="${max}" step="0.01"`, value: max })}
      <div class="field"><label for="rf-reason">Reason *</label><textarea id="rf-reason" name="reason" maxlength="200"></textarea>
        <span class="error" data-for="reason" role="alert"></span></div><p class="error form-error" role="alert"></p></form>`,
    foot: html`<button class="btn secondary" data-close>Cancel</button><button class="btn" id="rf-go">${role() === 'MANAGER' ? 'Issue refund' : 'Request approval'}</button>`,
  });
  const form = dlg.querySelector('#rf');
  const go = dlg.querySelector('#rf-go');
  go.addEventListener('click', () => busy(go, async () => {
    const d = formData(form);
    try {
      if (role() === 'MANAGER') await post('/api/manager/refunds', { orderId: o.id, amount: d.amount, reason: d.reason });
      else await post('/api/staff/refund-requests', { orderId: o.id, amount: d.amount, reason: d.reason });
      closeModal();
      toast(role() === 'MANAGER' ? 'Refund issued.' : 'Refund request sent to a manager.', 'ok');
    } catch (err) { showErrors(form, err); }
  }));
}

// =========================================================================== POS (staff-entered order)
export async function newOrder(view) {
  const [menu, tables] = await Promise.all([api('/api/public/menu?size=50'), api('/api/staff/tables')]);
  const ticket = [];
  let key = uuid();
  render(view, html`<div class="page-head"><div><h1>New order</h1><p>For walk-in or phone customers.</p></div></div>
    <div class="grid cols-2" style="align-items:start">
      <section class="card"><div class="field"><label for="pos-q">Find an item</label><input id="pos-q" type="search" placeholder="Type to filter"></div>
        <ul class="list" id="pos-menu">${menu.content.map((m) => html`<li class="row between" data-name="${m.name.toLowerCase()}">
          <span><span aria-hidden="true">${m.emoji}</span> <b>${m.name}</b> · ${fmtMoney(m.price)}${m.available ? '' : html` <span class="badge s-CANCELLED">${m.unavailableReason}</span>`}</span>
          <button class="btn small" data-add="${m.id}" ${m.available ? '' : raw('disabled')} aria-label="Add ${m.name}">Add</button></li>`)}</ul></section>
      <section class="card"><h2>Ticket</h2><div id="pos-ticket"></div>
        <form id="pos-form" novalidate>
          <div class="segmented" role="group" aria-label="Order type" style="margin:10px 0">
            <button type="button" data-type="DINE_IN" aria-pressed="true">Dine-in</button><button type="button" data-type="PICKUP" aria-pressed="false">Pickup</button></div>
          <input type="hidden" name="fulfilment" value="DINE_IN">
          <div class="field" id="pos-table"><label for="pos-tbl">Table</label><select id="pos-tbl" name="tableLabel">
            ${tables.map((t) => html`<option value="${t.label}">${t.label} (${t.capacity} seats${t.status === 'OCCUPIED' ? ', occupied' : ''})</option>`)}</select>
            <span class="error" data-for="tableLabel" role="alert"></span></div>
          <div class="form-grid">${field('customerName', 'Customer name')}${field('customerPhone', 'Phone (optional)', { type: 'tel' })}</div>
          <div class="field"><label for="pos-pay">Payment</label><select id="pos-pay" name="paymentMethod">
            <option value="PAY_AT_RESTAURANT">Pay later</option><option value="CASH">Cash now</option><option value="CARD_TERMINAL">Card terminal now</option></select></div>
          <div class="field"><label for="pos-note">Order note</label><textarea id="pos-note" name="customerNote" maxlength="300"></textarea></div>
          <p class="error form-error" role="alert"></p>
          <button class="btn block lg" id="pos-submit">Send to kitchen</button></form></section></div>`);
  const drawTicket = () => {
    const total = ticket.reduce((s, l) => s + l.unit * l.quantity, 0);
    render(view.querySelector('#pos-ticket'), ticket.length ? html`<ul class="list">${ticket.map((l, i) => html`<li class="row between">
        <span>${l.quantity}× <b>${l.name}</b>${l.optionsText ? html`<br><small>${l.optionsText}</small>` : ''}${l.notes ? html`<br><small>📝 ${l.notes}</small>` : ''}</span>
        <span class="row">${fmtMoney(l.unit * l.quantity)}<button class="btn small ghost" data-rm="${i}" aria-label="Remove ${l.name}">✕</button></span></li>`)}</ul>
        <p class="row between"><span>Subtotal (before tax)</span><b>${fmtMoney(total)}</b></p>` : html`<p class="muted">No items yet.</p>`);
  };
  drawTicket();
  view.querySelector('#pos-q').addEventListener('input', (e) => {
    const q = e.target.value.toLowerCase();
    view.querySelectorAll('#pos-menu [data-name]').forEach((li) => { li.hidden = !li.dataset.name.includes(q); });
  });
  on(view, '[data-rm]', 'click', (e, b) => { ticket.splice(Number(b.dataset.rm), 1); drawTicket(); });
  on(view, '[data-add]', 'click', async (e, b) => {
    const m = await api(`/api/public/menu/${b.dataset.add}`);
    const dlg = modal({
      title: `Add ${m.name}`,
      body: html`<form id="pos-item" novalidate>${m.modifierGroups.map((g) => html`<fieldset data-req="${g.required}" data-max="${g.maxSelect}"><legend>${g.name}${g.required ? ' *' : ''}</legend>
        ${g.options.map((o, idx) => html`<label class="option"><span class="row"><input type="${g.maxSelect === 1 ? 'radio' : 'checkbox'}" name="g${g.id}" value="${o.id}"
          data-name="${o.name}" data-delta="${o.priceDelta}" ${g.required && idx === 0 ? raw('checked') : ''}> ${o.name}</span><small>${Number(o.priceDelta) ? fmtMoney(o.priceDelta) : ''}</small></label>`)}</fieldset>`)}
        <div class="form-grid">${field('quantity', 'Quantity', { type: 'number', value: 1, attrs: 'min="1" max="20"' })}${field('notes', 'Notes', { attrs: 'maxlength="200"' })}</div>
        <p class="error form-error" role="alert"></p></form>`,
      foot: html`<button class="btn secondary" data-close>Cancel</button><button class="btn" id="pos-add">Add to ticket</button>`,
    });
    dlg.querySelector('#pos-add').addEventListener('click', () => {
      const f = dlg.querySelector('#pos-item');
      const qty = Number(f.quantity.value);
      if (!(qty >= 1 && qty <= 20)) { f.querySelector('.form-error').textContent = 'Invalid quantity - choose between 1 and 20.'; return; }
      const checked = [...f.querySelectorAll('input:checked')];
      ticket.push({ menuItemId: m.id, name: m.name, quantity: qty, notes: f.notes.value.trim() || null,
        optionIds: checked.map((c) => Number(c.value)), optionsText: checked.map((c) => c.dataset.name).join(', '),
        unit: Number(m.price) + checked.reduce((s, c) => s + Number(c.dataset.delta), 0) });
      closeModal();
      drawTicket();
    });
  });
  const form = view.querySelector('#pos-form');
  on(form, '[data-type]', 'click', (e, b) => {
    form.fulfilment.value = b.dataset.type;
    form.querySelectorAll('[data-type]').forEach((x) => x.setAttribute('aria-pressed', String(x === b)));
    view.querySelector('#pos-table').hidden = b.dataset.type !== 'DINE_IN';
  });
  form.addEventListener('submit', (e) => {
    e.preventDefault();
    if (!ticket.length) { toast('Add at least one item.', 'error'); return; }
    busy(view.querySelector('#pos-submit'), async () => {
      const d = formData(form);
      try {
        const o = await post('/api/staff/orders', { ...d, idempotencyKey: key,
          tableLabel: d.fulfilment === 'DINE_IN' ? d.tableLabel : null,
          items: ticket.map(({ menuItemId, quantity, notes, optionIds }) => ({ menuItemId, quantity, notes, optionIds })) });
        key = uuid();
        toast(`Order ${o.orderNumber} sent to the kitchen (${fmtMoney(o.total)}).`, 'ok');
        location.hash = '#/staff/orders';
      } catch (err) { showErrors(form, err); }
    });
  });
}

// =========================================================================== tables
export async function tables(view) {
  render(view, html`<div class="page-head"><div><h1>Tables</h1><p>Seat walk-ins, check availability and clear tables.</p></div></div>
    <div id="stale"></div><div class="floor" id="floor"></div>`);
  const floor = view.querySelector('#floor');
  let data = [];
  const refresh = async () => {
    data = await api('/api/staff/tables');
    render(floor, html`${data.map((t) => html`<div class="table-tile ${t.status}" data-table="${t.id}">
      <div class="row between"><span class="label">${t.label}</span>${badge(t.status)}</div>
      <small>${t.capacity} seats · ${label(t.zone)}</small>
      ${t.status === 'OCCUPIED' ? html`<p style="margin:0"><b>${t.guestName || 'Guests'}</b> · ${t.partySize}<br><small>seated ${minutesSince(t.seatedAt)} min</small></p>
        <button class="btn small secondary" data-clear>Clear table</button>`
        : html`<button class="btn small" data-seat>Seat walk-in</button>`}
      ${t.nextReservation ? html`<small>📅 ${hhmm(t.nextReservation.time)} · ${t.nextReservation.guestName} (${t.nextReservation.partySize})</small>` : ''}
    </div>`)}`);
  };
  on(floor, '[data-seat]', 'click', async (e, b) => {
    const t = data.find((x) => x.id === Number(b.closest('[data-table]').dataset.table));
    const dlg = modal({ title: `Seat at ${t.label}`, body: html`<form id="seat" novalidate>
        ${field('partySize', `Party size (max ${t.capacity})`, { type: 'number', value: Math.min(2, t.capacity), attrs: `min="1" max="${t.capacity}"`, required: true })}
        ${field('guestName', 'Guest name (optional)')}<p class="error form-error" role="alert"></p></form>`,
      foot: html`<button class="btn secondary" data-close>Cancel</button><button class="btn" id="seat-go">Seat guests</button>` });
    const go = dlg.querySelector('#seat-go');
    go.addEventListener('click', () => busy(go, async () => {
      const f = dlg.querySelector('#seat');
      try {
        await post(`/api/staff/tables/${t.id}/seat`, { partySize: Number(f.partySize.value), guestName: f.guestName.value, expectedVersion: t.version });
        closeModal(); toast(`${t.label} seated.`, 'ok'); refresh();
      } catch (err) { showErrors(f, err); refresh(); }
    }));
  });
  on(floor, '[data-clear]', 'click', async (e, b) => {
    const t = data.find((x) => x.id === Number(b.closest('[data-table]').dataset.table));
    try { await post(`/api/staff/tables/${t.id}/clear`, { expectedVersion: t.version }); toast(`${t.label} is available.`, 'ok'); refresh(); }
    catch (err) { toastError(err); refresh(); }
  });
  return poll(refresh, 5000, view.querySelector('#stale'));
}

// =========================================================================== reservations (staff)
export async function reservations(view) {
  let date = todayIso();
  render(view, html`<div class="page-head"><div><h1>Reservations</h1><p>Check in guests and manage bookings.</p></div>
      <div class="row"><label class="sr-only" for="rs-date">Date</label><input id="rs-date" type="date" value="${date}" style="width:auto">
      <button class="btn" id="rs-new">➕ Phone booking</button></div></div>
    <div id="stale"></div><section class="card" id="rs-list"></section>`);
  const list = view.querySelector('#rs-list');
  let data = [];
  const refresh = async () => {
    data = await api(`/api/staff/reservations?date=${date}`);
    render(list, data.length ? html`<div class="table-wrap"><table><thead><tr><th>Time</th><th>Guest</th><th class="num">Party</th><th>Table</th><th>Notes</th><th>Status</th><th>Actions</th></tr></thead>
      <tbody>${data.map((r) => html`<tr data-res="${r.id}"><td><b>${hhmm(r.time)}</b>–${hhmm(r.endTime)}</td>
        <td>${r.guestName}<br><small class="mono">${r.reference}</small>${r.phone ? html`<br><small>${r.phone}</small>` : ''}</td>
        <td class="num">${r.partySize}</td><td>${r.tableLabel} <small>${label(r.tableZone)}</small>${r.seatingPreference ? html`<br><small>prefers ${label(r.seatingPreference)}</small>` : ''}</td>
        <td><small>${r.notes || ''}</small></td><td>${badge(r.status)}</td>
        <td>${r.status === 'CONFIRMED' ? html`<div class="row"><button class="btn small" data-rs="seat">Seat</button>
          <button class="btn small secondary" data-rs="NO_SHOW">No-show</button><button class="btn small danger" data-rs="CANCELLED">Cancel</button></div>` : ''}</td></tr>`)}</tbody></table></div>`
      : empty('📅', 'No reservations for this date.'));
  };
  view.querySelector('#rs-date').addEventListener('change', (e) => { date = e.target.value; refresh(); });
  on(list, '[data-rs]', 'click', async (e, b) => {
    const id = b.closest('[data-res]').dataset.res;
    const action = b.dataset.rs;
    try {
      if (action === 'seat') await post(`/api/staff/reservations/${id}/seat`);
      else {
        if (!(await confirmDialog(action === 'CANCELLED' ? 'Cancel booking?' : 'Mark as no-show?', 'The guest will be notified if they booked online.', 'Yes', true))) return;
        await post(`/api/staff/reservations/${id}/status`, { status: action });
      }
      toast('Reservation updated.', 'ok');
      refresh();
    } catch (err) { toastError(err); refresh(); }
  });
  view.querySelector('#rs-new').addEventListener('click', () => {
    const key = uuid();
    const dlg = modal({ title: 'Phone booking', body: html`<form id="pb" novalidate><div class="form-grid">
        ${field('guestName', 'Guest name', { required: true })}${field('phone', 'Phone', { type: 'tel' })}
        ${field('date', 'Date', { type: 'date', value: date, required: true })}${field('time', 'Time (half-hour)', { type: 'time', value: '19:00', required: true, attrs: 'step="1800"' })}
        ${field('partySize', 'Guests (1-12)', { type: 'number', value: 2, attrs: 'min="1" max="12"', required: true })}</div>
        <div class="field"><label for="pb-notes">Notes</label><textarea id="pb-notes" name="notes" maxlength="200"></textarea></div>
        <p class="error form-error" role="alert"></p></form>`,
      foot: html`<button class="btn secondary" data-close>Cancel</button><button class="btn" id="pb-go">Book table</button>` });
    const go = dlg.querySelector('#pb-go');
    go.addEventListener('click', () => busy(go, async () => {
      const f = dlg.querySelector('#pb');
      const d = formData(f);
      try {
        const r = await post('/api/staff/reservations', { ...d, partySize: Number(d.partySize), idempotencyKey: key });
        closeModal(); toast(`Booked ${r.reference} at ${r.tableLabel}.`, 'ok'); refresh();
      } catch (err) {
        showErrors(f, err);
        if (err.data && err.data.alternatives && err.data.alternatives.length) f.querySelector('.form-error').textContent = `${err.message} Available: ${err.data.alternatives.join(', ')}`;
      }
    }));
  });
  return poll(refresh, 5000, view.querySelector('#stale'));
}

// =========================================================================== delivery management
export async function delivery(view) {
  render(view, html`<div class="page-head"><div><h1>Delivery</h1><p>Assign ready orders to available riders.</p></div></div>
    <div id="stale"></div><div class="grid cols-2" style="align-items:start"><div id="dl-orders" class="stack"></div><section class="card" id="dl-riders"></section></div>`);
  let orders = [];
  let riders = [];
  const refresh = async () => {
    const [all, r] = await Promise.all([api('/api/staff/orders'), api('/api/staff/riders')]);
    orders = all.filter((o) => o.fulfilment === 'DELIVERY');
    riders = r;
    const group = (title, list, assign) => html`<section class="card"><h2>${title} (${list.length})</h2>${list.length ? html`<ul class="list">${list.map((o) => html`<li data-order="${o.id}">
      <div class="row between"><b class="mono">${o.orderNumber}</b>${badge(o.deliveryState)}</div>
      <p style="margin:4px 0">${o.customerName} · 📍 ${o.deliveryAddress}<br><small>${itemsText(o)}</small></p>
      ${o.riderName ? html`<p style="margin:0">🛵 ${o.riderName}</p>` : ''}
      ${assign ? html`<form class="row" data-assign style="margin-top:6px;flex-wrap:nowrap"><label class="sr-only" for="rider-${o.id}">Rider</label>
        <select id="rider-${o.id}">${riders.map((rd) => html`<option value="${rd.id}" ${rd.available ? '' : raw('disabled')}>${rd.name} ${rd.clockedIn ? `(${rd.activeDeliveries}/${rd.maxDeliveries})` : '(off shift)'}</option>`)}</select>
        <button class="btn small">${o.riderName ? 'Reassign' : 'Assign'}</button></form>` : ''}</li>`)}</ul>` : html`<p class="muted">None.</p>`}</section>`;
    render(view.querySelector('#dl-orders'), html`
      ${group('Ready - needs a rider', orders.filter((o) => o.status === 'READY' && !o.riderName), true)}
      ${group('Assigned - waiting for pickup', orders.filter((o) => o.status === 'READY' && o.riderName), true)}
      ${group('Out for delivery', orders.filter((o) => o.status === 'OUT_FOR_DELIVERY'), false)}
      ${group('In the kitchen', orders.filter((o) => ['PLACED', 'CONFIRMED', 'PREPARING'].includes(o.status)), false)}`);
    render(view.querySelector('#dl-riders'), html`<h2>Riders</h2><ul class="list">${riders.map((rd) => html`<li class="row between">
      <span><b>${rd.name}</b><br><small>${rd.clockedIn ? 'On shift' : 'Not clocked in'}</small></span>
      <span>${rd.activeDeliveries}/${rd.maxDeliveries} ${rd.available ? html`<span class="badge s-AVAILABLE">Available</span>` : html`<span class="badge s-OCCUPIED">${rd.clockedIn ? 'Busy' : 'Off shift'}</span>`}</span></li>`)}</ul>`);
  };
  on(view, '[data-assign]', 'submit', async (e, f) => {
    e.preventDefault();
    const id = f.closest('[data-order]').dataset.order;
    try {
      await post(`/api/staff/orders/${id}/assign-rider`, { riderId: Number(f.querySelector('select').value) });
      toast('Rider assigned.', 'ok');
      refresh();
    } catch (err) { toastError(err); refresh(); }
  });
  return poll(refresh, 5000, view.querySelector('#stale'));
}

// =========================================================================== kitchen
export async function kitchen(view) {
  let tab = 'CONFIRMED';
  const ticked = new Set(JSON.parse(sessionStorage.getItem('crave.ticked') || '[]'));
  render(view, html`<div class="page-head"><div><h1>Kitchen</h1><p id="k-sub">Oldest first; urgent tickets on top.</p></div>
      <div class="segmented" role="group" aria-label="Ticket stage" id="k-tabs"></div></div>
    <div id="stale"></div><div class="grid cols-3" id="tickets"></div>`);
  const grid = view.querySelector('#tickets');
  let data = [];
  const draw = () => {
    const counts = (s) => data.filter((o) => o.status === s).length;
    render(view.querySelector('#k-tabs'), html`${[['CONFIRMED', 'New'], ['PREPARING', 'Preparing'], ['READY', 'Ready']].map(([s, l]) => html`
      <button data-tab="${s}" aria-pressed="${tab === s}">${l} · ${counts(s)}</button>`)}`);
    const list = data.filter((o) => o.status === tab);
    render(grid, list.length ? html`${list.map((o) => {
      const since = minutesSince(o.prepStartedAt || o.confirmedAt || o.placedAt);
      return html`<article class="ticket ${o.urgent ? 'urgent' : ''}" data-order="${o.id}">
        <div class="head"><span>${o.orderNumber} · ${o.fulfilment === 'DINE_IN' ? 'Table ' + o.tableLabel : label(o.fulfilment)}</span>
          <span class="timer ${since > 20 ? 'late' : ''}">${since} min</span></div>
        ${o.urgent ? html`<span class="badge s-CANCELLED">Urgent</span>` : ''}
        <div>${o.items.map((i, idx) => {
          const k = `${o.id}-${idx}`;
          return html`<label class="line"><input type="checkbox" data-tick="${k}" ${ticked.has(k) ? raw('checked') : ''}><span><b>${i.quantity}×</b> ${i.name}
            ${i.modifiersText ? html`<br><small>${i.modifiersText}</small>` : ''}</span></label>
            ${i.notes ? html`<div class="note">📝 ${i.notes}</div>` : ''}${i.allergens ? html`<div class="note allergy">⚠️ Allergens: ${i.allergens}</div>` : ''}`;
        })}</div>
        ${o.customerNote ? html`<div class="note">${o.customerNote}</div>` : ''}
        <small>For ${o.customerName} · confirmed ${fmtTime(o.confirmedAt)}</small>
        <div class="row">
          ${o.status === 'CONFIRMED' ? html`<button class="btn dark block" data-k="PREPARING">Start preparing</button>` : ''}
          ${o.status === 'PREPARING' ? html`<button class="btn dark block" data-k="READY">Mark ready</button>` : ''}
          ${o.status === 'READY' ? html`<p class="muted" style="margin:0">Ready ${fmtTime(o.readyAt)} - waiting for ${o.fulfilment === 'DELIVERY' ? 'rider' : 'service'}</p>` : ''}
          ${o.status !== 'READY' ? html`<button class="btn small secondary" data-urgent>${o.urgent ? 'Not urgent' : 'Flag urgent'}</button>` : ''}</div></article>`;
    })}` : html`<div class="card" style="grid-column:1/-1">${empty('👩‍🍳', 'No pending work in this stage.')}</div>`);
  };
  const refresh = async () => {
    const next = await api('/api/kitchen/tickets');
    if (JSON.stringify(next.map((o) => [o.id, o.version])) !== JSON.stringify(data.map((o) => [o.id, o.version]))) { data = next; draw(); }
  };
  on(view, '[data-tab]', 'click', (e, b) => { tab = b.dataset.tab; draw(); });
  on(grid, '[data-tick]', 'change', (e, cb) => {
    if (cb.checked) ticked.add(cb.dataset.tick); else ticked.delete(cb.dataset.tick);
    sessionStorage.setItem('crave.ticked', JSON.stringify([...ticked]));
  });
  on(grid, '[data-k]', 'click', (e, b) => {
    const o = data.find((x) => x.id === Number(b.closest('[data-order]').dataset.order));
    busy(b, async () => {
      try { await changeStatus(o, b.dataset.k); toast(`${o.orderNumber}: ${label(b.dataset.k)}`, 'ok'); await refresh(); }
      catch (err) { toastError(err); await refresh(); }
    });
  });
  on(grid, '[data-urgent]', 'click', async (e, b) => {
    const o = data.find((x) => x.id === Number(b.closest('[data-order]').dataset.order));
    try { await post(`/api/staff/orders/${o.id}/urgent`, { urgent: !o.urgent }); refresh(); } catch (err) { toastError(err); }
  });
  return poll(refresh, 5000, view.querySelector('#stale'));
}

// =========================================================================== rider
export async function rider(view) {
  const me = await api('/api/staff/me');
  render(view, html`<div class="page-head"><div><h1>My deliveries</h1><p>Only orders assigned to you are shown.</p></div></div>
    ${me.attendance.clockedIn ? '' : html`<div class="banner warn">You're not clocked in, so you can't be assigned new deliveries. <a href="#/staff">Clock in</a></div>`}
    <div id="stale"></div><div id="rd" class="stack"></div>`);
  const box = view.querySelector('#rd');
  let data = [];
  const refresh = async () => {
    data = await api('/api/rider/deliveries');
    const active = data.filter((o) => !o.finalStatus);
    const done = data.filter((o) => o.finalStatus);
    render(box, html`${active.length ? active.map((o) => html`<article class="card" data-order="${o.id}">
        <div class="row between"><b class="mono">${o.orderNumber}</b>${badge(o.status)}</div>
        <h2 style="margin:8px 0">📍 ${o.deliveryAddress}</h2>
        <p>${o.customerName}${o.customerPhone ? html` · <a href="tel:${o.customerPhone}">${o.customerPhone}</a>` : ''}<br><small>${itemsText(o)}</small></p>
        ${o.customerNote ? html`<div class="banner warn">📝 ${o.customerNote}</div>` : ''}
        <p class="muted">Order total ${fmtMoney(o.total)} · already paid online</p>
        <div class="row">${o.status === 'READY' ? html`<button class="btn" data-r="OUT_FOR_DELIVERY">Picked up - start delivery</button>` : ''}
          ${o.status === 'OUT_FOR_DELIVERY' ? html`<button class="btn green" data-r="DELIVERED">Mark delivered</button>` : ''}
          <button class="btn danger small" data-r="FAILED">Can't deliver</button></div></article>`)
      : html`<div class="card">${empty('🛵', 'No deliveries assigned right now.')}</div>`}
      ${done.length ? html`<section class="card"><h2>Completed today</h2><ul class="list">${done.map((o) => html`<li class="row between">
        <span><b class="mono">${o.orderNumber}</b> · ${o.deliveryAddress}</span><span>${badge(o.status)} ${fmtTime(o.completedAt)}</span></li>`)}</ul></section>` : ''}`);
  };
  on(box, '[data-r]', 'click', async (e, b) => {
    const o = data.find((x) => x.id === Number(b.closest('[data-order]').dataset.order));
    try {
      if (b.dataset.r === 'FAILED') {
        const reason = await promptDialog('Delivery problem', 'What happened?', { okText: 'Report', hint: 'The order goes back to the restaurant and service staff are alerted.' });
        if (!reason) return;
        await post(`/api/rider/deliveries/${o.id}/failed`, { reason });
        toast('Reported. Service staff have been alerted.');
      } else {
        await busy(b, () => changeStatus(o, b.dataset.r));
        toast(b.dataset.r === 'DELIVERED' ? 'Delivered - nice work!' : 'On the way!', 'ok');
      }
      refresh();
    } catch (err) { toastError(err); refresh(); }
  });
  return poll(refresh, 5000, view.querySelector('#stale'));
}

// =========================================================================== stock (staff request adjustments)
export async function stock(view) {
  const items = await api('/api/staff/ingredients');
  render(view, html`<div class="page-head"><div><h1>Stock levels</h1><p>Report waste or count differences - a manager approves each adjustment.</p></div></div>
    <div class="table-wrap"><table><thead><tr><th>Ingredient</th><th class="num">Available</th><th class="num">Held for orders</th><th>Status</th><th></th></tr></thead>
    <tbody>${items.map((i) => html`<tr><td>${i.name}</td><td class="num">${qty(i.available)} ${i.unit}</td><td class="num">${qty(i.reserved)} ${i.unit}</td>
      <td>${i.low ? html`<span class="badge s-PENDING">Low</span>` : html`<span class="badge s-AVAILABLE">OK</span>`}</td>
      <td><button class="btn small secondary" data-adj="${i.id}" data-name="${i.name}" data-unit="${i.unit}">Report adjustment</button></td></tr>`)}</tbody></table></div>`);
  on(view, '[data-adj]', 'click', (e, b) => {
    const dlg = modal({ title: `Adjust ${b.dataset.name}`, body: html`<form id="adj" novalidate>
        ${field('quantity', `Change in ${b.dataset.unit} (negative for waste)`, { type: 'number', value: '-1', attrs: 'step="any"', required: true })}
        <div class="field"><label for="adj-r">Reason *</label><textarea id="adj-r" name="reason" maxlength="200" placeholder="e.g. Dropped tray, spoiled"></textarea>
        <span class="error" data-for="reason" role="alert"></span></div><p class="error form-error" role="alert"></p></form>`,
      foot: html`<button class="btn secondary" data-close>Cancel</button><button class="btn" id="adj-go">Send for approval</button>` });
    const go = dlg.querySelector('#adj-go');
    go.addEventListener('click', () => busy(go, async () => {
      const f = dlg.querySelector('#adj');
      try {
        await post('/api/staff/stock-adjustments', { ingredientId: Number(b.dataset.adj), quantity: f.quantity.value, reason: f.reason.value });
        closeModal(); toast('Sent to a manager for approval.', 'ok');
      } catch (err) { showErrors(f, err); }
    }));
  });
}
