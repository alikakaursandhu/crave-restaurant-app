// Manager screens: dashboard, sales reports, analytics and all administration areas.
import { api, post, put, del } from '../api.js';
import {
  html, raw, render, qty, fmtMoney, fmtTime, fmtDateTime, fmtLocalDate, hhmm, todayIso, badge, label, toast, toastError,
  modal, closeModal, confirmDialog, promptDialog, busy, empty, on, field, formData, showErrors, stars, ago,
} from '../ui.js';

// ------------------------------------------------------------------ small chart helpers (pure CSS)
function bars(items, valueKey, fmt = (v) => v) {
  const max = Math.max(1, ...items.map((i) => Number(i[valueKey]) || 0));
  return html`<div class="bars" role="img" aria-label="${items.map((i) => `${i.name}: ${fmt(i[valueKey])}`).join(', ')}">
    ${items.map((i) => html`<div class="bar" title="${i.name}: ${fmt(i[valueKey])}"><span class="fill" style="height:${Math.round((Number(i[valueKey]) / max) * 100)}%"></span><small>${i.name}</small></div>`)}</div>`;
}
function hbars(items, valueKey, fmt = (v) => v) {
  const max = Math.max(1, ...items.map((i) => Number(i[valueKey]) || 0));
  return html`${items.map((i) => html`<div class="hbar"><span>${i.name}</span><span class="track"><span style="width:${Math.round((Number(i[valueKey]) / max) * 100)}%"></span></span><b>${fmt(i[valueKey])}</b></div>`)}`;
}
function delta(pct) {
  if (pct === null || pct === undefined) return html`<small class="muted">no prior data</small>`;
  return html`<span class="delta ${pct >= 0 ? 'up' : 'down'}">${pct >= 0 ? '▲' : '▼'} ${Math.abs(pct)}% <span class="sr-only">vs previous period</span></span>`;
}
function rangePicker(id, from, to) {
  return html`<form class="row no-print" id="${id}" aria-label="Reporting period">
    <div class="segmented" role="group" aria-label="Quick ranges">
      <button type="button" data-range="0">Today</button><button type="button" data-range="6">7 days</button><button type="button" data-range="29">30 days</button></div>
    <label class="sr-only" for="${id}-from">From</label><input id="${id}-from" name="from" type="date" value="${from}" style="width:auto">
    <span aria-hidden="true">–</span><label class="sr-only" for="${id}-to">To</label><input id="${id}-to" name="to" type="date" value="${to}" style="width:auto">
    <button class="btn small dark">Apply</button></form>`;
}
function wireRange(view, id, apply) {
  const form = view.querySelector('#' + id);
  form.addEventListener('submit', (e) => { e.preventDefault(); apply(form.from.value, form.to.value); });
  on(form, '[data-range]', 'click', (e, b) => {
    form.from.value = todayIso(-Number(b.dataset.range));
    form.to.value = todayIso();
    apply(form.from.value, form.to.value);
  });
}

// ================================================================== dashboard (Manager FR 2)
export async function dashboard(view) {
  let from = todayIso();
  let to = todayIso();
  let last = null;
  render(view, html`<div class="page-head"><div><p>${new Date().toLocaleDateString('en-CA', { weekday: 'long', month: 'long', day: 'numeric' })}</p><h1>Manager dashboard</h1></div>
      ${rangePicker('dash-range', from, to)}</div><div id="dash-stale"></div><div id="dash"><div class="skeleton"></div></div>`);
  const box = view.querySelector('#dash');
  const load = async () => {
    try {
      const d = await api(`/api/manager/dashboard?from=${from}&to=${to}`);
      last = d;
      view.querySelector('#dash-stale').innerHTML = '';
      render(box, html`
        <p class="muted">Reporting period: <b>${fmtLocalDate(d.from)}${d.from !== d.to ? ' – ' + fmtLocalDate(d.to) : ''}</b> · Last refresh ${fmtTime(d.lastRefresh)}</p>
        <div class="grid cols-4">
          <div class="card stat"><span class="label">Net sales</span><span class="value">${fmtMoney(d.netSales)}</span>${delta(d.netSalesChangePct)}</div>
          <div class="card stat"><span class="label">Completed orders</span><span class="value">${d.completedOrders}</span>${delta(d.ordersChangePct)}</div>
          <div class="card stat"><span class="label">Average order</span><span class="value">${fmtMoney(d.averageOrderValue)}</span><small class="muted">net per order</small></div>
          <a class="card stat" href="#/staff/orders"><span class="label">Active orders now</span><span class="value">${d.activeOrders}</span><small class="muted">open board →</small></a>
          <a class="card stat" href="#/staff/reservations"><span class="label">Upcoming reservations</span><span class="value">${d.upcomingReservations}</span><small class="muted">${d.upcomingGuests} guests · next 7 days</small></a>
          <a class="card stat" href="#/manager/inventory"><span class="label">Low-stock items</span><span class="value">${d.lowStockCount}</span></a>
          <div class="card stat"><span class="label">Unresolved alerts</span><span class="value">${d.unresolvedAlerts}</span></div>
        </div>
        <div class="grid cols-2 section" style="align-items:start">
          <section class="card"><div class="row between"><h2>Sales by hour</h2><small class="muted">net, ${d.from === d.to ? 'this day' : 'whole period'}</small></div>
            ${d.salesByHour.some((h) => Number(h.amount) > 0) ? bars(d.salesByHour, 'amount', fmtMoney) : html`<p class="muted">0 - no sales in this period yet.</p>`}</section>
          <section class="card"><h2>Alerts</h2>${d.alerts.length ? html`<ul class="list">${d.alerts.map((a) => html`<li class="row between" style="flex-wrap:nowrap">
              <span><span class="badge ${a.level === 'warning' ? 's-PENDING' : a.level === 'action' ? 's-READY' : 's-CONFIRMED'}">${a.level === 'warning' ? 'Stock' : a.level === 'action' ? 'Action' : 'Info'}</span>
              <b> ${a.title}</b><br><small>${a.detail}</small></span><a href="${a.link}">Review</a></li>`)}</ul>` : html`<p class="muted">No unresolved alerts. 🎉</p>`}</section>
        </div>
        <section class="card section"><h2>Top items</h2>${d.topItems.length ? hbars(d.topItems, 'count') : html`<p class="muted">No sales in this period.</p>`}</section>`);
    } catch (e) {
      render(view.querySelector('#dash-stale'), html`<div class="banner ${last ? 'warn' : 'offline'}">${last ? 'Stale data - showing the last successful refresh. ' : ''}${e.status === 400 ? e.message : 'Dashboard information is unavailable. ' + e.message}
        <button class="btn small secondary" id="dash-retry">Retry</button></div>`);
      view.querySelector('#dash-retry').addEventListener('click', load);
      if (!last) box.innerHTML = '';
    }
  };
  wireRange(view, 'dash-range', (f, t) => { from = f; to = t; load(); });
  await load();
  const timer = setInterval(load, 30000);
  return () => clearInterval(timer);
}

// ================================================================== sales reports (Manager FR 3)
export async function reports(view) {
  let from = todayIso(-6);
  let to = todayIso();
  render(view, html`<div class="page-head"><div><h1>Sales report</h1><p>Sales, discounts, refunds, taxes and delivery fees.</p></div>
      ${rangePicker('rep-range', from, to)}</div><div id="rep"><div class="skeleton"></div></div>`);
  const box = view.querySelector('#rep');
  const row = (label2, t, cls = '') => html`<tr class="${cls}"><td>${label2}</td><td class="num">${t.orders}</td><td class="num">${fmtMoney(t.grossSales)}</td>
    <td class="num">${fmtMoney(t.discounts)}</td><td class="num">${fmtMoney(t.refunds)}</td><td class="num">${fmtMoney(t.netSales)}</td>
    <td class="num">${fmtMoney(t.tax)}</td><td class="num">${fmtMoney(t.deliveryFees)}</td><td class="num">${fmtMoney(t.totalCollected)}</td></tr>`;
  const load = async () => {
    try {
      const r = await api(`/api/manager/reports/sales?from=${from}&to=${to}`);
      render(box, html`
        <div class="row between no-print" style="margin-bottom:12px"><p class="muted" style="margin:0">${fmtLocalDate(r.from)} – ${fmtLocalDate(r.to)} · generated ${fmtDateTime(r.generatedAt)}</p>
          <div class="row"><a class="btn secondary" href="/api/manager/reports/sales.csv?from=${from}&to=${to}" download>⬇ Export CSV</a>
          <button class="btn secondary" id="rep-print">🖨 Print</button></div></div>
        <h2 class="sr-only">Summary</h2>
        <div class="grid cols-4">
          <div class="card stat"><span class="label">Gross sales</span><span class="value">${fmtMoney(r.totals.grossSales)}</span></div>
          <div class="card stat"><span class="label">Discounts</span><span class="value">${fmtMoney(r.totals.discounts)}</span></div>
          <div class="card stat"><span class="label">Refunds</span><span class="value">${fmtMoney(r.totals.refunds)}</span></div>
          <div class="card stat"><span class="label">Net sales</span><span class="value">${fmtMoney(r.totals.netSales)}</span></div>
          <div class="card stat"><span class="label">Taxes collected</span><span class="value">${fmtMoney(r.totals.tax)}</span></div>
          <div class="card stat"><span class="label">Delivery fees</span><span class="value">${fmtMoney(r.totals.deliveryFees)}</span></div>
          <div class="card stat"><span class="label">Orders</span><span class="value">${r.totals.orders}</span><small class="muted">${r.cancelledOrders} cancelled (excluded)</small></div>
          <div class="card stat"><span class="label">Total collected</span><span class="value">${fmtMoney(r.totals.totalCollected)}</span></div></div>
        <section class="section"><h2>By day</h2><div class="table-wrap"><table><caption class="sr-only">Daily sales</caption><thead><tr><th>Date</th><th class="num">Orders</th><th class="num">Gross</th>
          <th class="num">Discounts</th><th class="num">Refunds</th><th class="num">Net</th><th class="num">Tax</th><th class="num">Delivery fees</th><th class="num">Collected</th></tr></thead>
          <tbody>${r.days.map((d) => row(fmtLocalDate(d.date), d.totals))}${row('Total', r.totals, 'total')}</tbody></table></div></section>
        <div class="grid cols-3 section">
          <section class="card"><h2>By order type</h2>${hbars(r.byFulfilment.map((x) => ({ ...x, name: label(x.name) })), 'amount', fmtMoney)}</section>
          <section class="card"><h2>By payment</h2>${hbars(r.byPayment.map((x) => ({ ...x, name: label(x.name) })), 'amount', fmtMoney)}</section>
          <section class="card"><h2>Top items</h2>${hbars(r.topItems, 'count')}</section></div>`);
      view.querySelector('#rep-print').addEventListener('click', () => window.print());
    } catch (e) { render(box, html`<div class="banner offline">${e.message}</div>`); }
  };
  wireRange(view, 'rep-range', (f, t) => { from = f; to = t; load(); });
  await load();
}

// ================================================================== analytics (Manager FR 6)
export async function analytics(view) {
  let from = todayIso(-29);
  let to = todayIso();
  render(view, html`<div class="page-head"><div><h1>Operational analytics</h1><p>Preparation time, table turnover, repeat customers, ratings and demand.</p></div>
      ${rangePicker('an-range', from, to)}</div><div id="an"><div class="skeleton"></div></div>`);
  const box = view.querySelector('#an');
  const n = (v, unit = '') => (v === null || v === undefined ? 'Unavailable' : `${v}${unit}`);
  const load = async () => {
    try {
      const a = await api(`/api/manager/analytics?from=${from}&to=${to}`);
      render(box, html`<div class="grid cols-4">
          <div class="card stat"><span class="label">Avg preparation time</span><span class="value">${n(a.avgPrepMinutes, ' min')}</span><small class="muted">start → ready</small></div>
          <div class="card stat"><span class="label">Avg time to confirm</span><span class="value">${n(a.avgConfirmMinutes, ' min')}</span></div>
          <div class="card stat"><span class="label">Avg order completion</span><span class="value">${n(a.avgCompletionMinutes, ' min')}</span><small class="muted">placed → done</small></div>
          <div class="card stat"><span class="label">Table turnover</span><span class="value">${n(a.turnsPerTablePerDay, '×')}</span><small class="muted">per table per day · ${a.tableSeatings} seatings · avg ${n(a.avgSeatedMinutes, ' min')}</small></div>
          <div class="card stat"><span class="label">Repeat-customer rate</span><span class="value">${n(a.repeatCustomerRate, '%')}</span><small class="muted">${a.repeatCustomers} of ${a.customers} customers ordered 2+ times</small></div>
          <div class="card stat"><span class="label">Customer rating</span><span class="value">${a.averageRating ?? 'Unavailable'}${a.averageRating ? ' ★' : ''}</span><small class="muted">${a.ratingCount} reviews</small></div></div>
        <div class="grid cols-2 section">
          <section class="card"><h2>Demand by hour</h2>${bars(a.demandByHour.map((x) => ({ ...x, name: x.name.slice(0, 2) })), 'count', (v) => `${v} orders`)}</section>
          <section class="card"><h2>Demand by weekday</h2>${bars(a.demandByWeekday, 'count', (v) => `${v} orders`)}</section>
          <section class="card"><h2>Ratings</h2>${hbars(a.ratingDistribution, 'count')}</section>
          <section class="card"><h2>Order types</h2>${hbars(a.fulfilmentMix.map((x) => ({ ...x, name: label(x.name) })), 'count')}</section></div>
        <section class="card section"><h2>Best sellers</h2><div class="table-wrap"><table><thead><tr><th>Item</th><th class="num">Sold</th><th class="num">Revenue</th></tr></thead>
          <tbody>${a.topItems.map((t) => html`<tr><td>${t.name}</td><td class="num">${t.count}</td><td class="num">${fmtMoney(t.amount)}</td></tr>`)}</tbody></table></div></section>`);
    } catch (e) { render(box, html`<div class="banner offline">${e.message}</div>`); }
  };
  wireRange(view, 'an-range', (f, t) => { from = f; to = t; load(); });
  await load();
}

// ================================================================== menu management (Manager FR 5)
export async function menu(view) {
  const state = { q: '', archived: false, page: 0 };
  let categories = await api('/api/public/categories');
  const ingredients = await api('/api/manager/inventory');
  render(view, html`<div class="page-head"><div><h1>Menu management</h1><p>Edits never change completed orders - they keep the prices they were sold at.</p></div>
      <div class="row"><button class="btn secondary" id="cat-new">+ Category</button><button class="btn" id="item-new">+ Menu item</button></div></div>
    <div class="row" style="margin-bottom:12px"><label class="sr-only" for="mm-q">Search</label><input id="mm-q" type="search" placeholder="Search items" style="max-width:320px">
      <label class="check"><input type="checkbox" id="mm-arch"> Show archived</label></div>
    <div id="mm-list"></div>`);
  const list = view.querySelector('#mm-list');
  const load = async () => {
    const p = new URLSearchParams({ page: state.page, size: 20, includeArchived: state.archived });
    if (state.q) p.set('q', state.q);
    const res = await api('/api/manager/menu?' + p);
    render(list, html`<div class="table-wrap"><table><thead><tr><th>Item</th><th>Category</th><th class="num">Price</th><th>Options</th><th>Status</th><th>Actions</th></tr></thead>
      <tbody>${res.content.map((m) => html`<tr data-id="${m.id}"><td><span aria-hidden="true">${m.emoji}</span> <b>${m.name}</b>
          ${m.available ? '' : html`<br><small class="error">${m.unavailableReason}</small>`}</td><td>${m.categoryName}</td><td class="num">${fmtMoney(m.price)}</td>
        <td><small>${m.modifierGroups.map((g) => g.name).join(', ') || '-'}<br>${m.recipe.length} recipe ingredient(s)</small></td><td>${badge(m.status)}</td>
        <td><div class="row"><button class="btn small secondary" data-edit>Edit</button>
          ${m.status !== 'ACTIVE' ? html`<button class="btn small" data-status="ACTIVE">Enable</button>` : html`<button class="btn small secondary" data-status="DISABLED">Disable</button>`}
          ${m.status !== 'ARCHIVED' ? html`<button class="btn small danger" data-status="ARCHIVED">Archive</button>` : ''}</div></td></tr>`)}</tbody></table></div>
      ${res.totalPages > 1 ? html`<div class="row" style="justify-content:center;margin-top:12px"><button class="btn small secondary" data-pg="-1" ${state.page === 0 ? raw('disabled') : ''}>‹</button>
        <span>Page ${res.page + 1}/${res.totalPages}</span><button class="btn small secondary" data-pg="1" ${state.page + 1 >= res.totalPages ? raw('disabled') : ''}>›</button></div>` : ''}`);
  };
  let t;
  view.querySelector('#mm-q').addEventListener('input', (e) => { clearTimeout(t); t = setTimeout(() => { state.q = e.target.value.trim(); state.page = 0; load(); }, 300); });
  view.querySelector('#mm-arch').addEventListener('change', (e) => { state.archived = e.target.checked; load(); });
  on(list, '[data-pg]', 'click', (e, b) => { state.page += Number(b.dataset.pg); load(); });
  on(list, '[data-status]', 'click', async (e, b) => {
    const id = b.closest('[data-id]').dataset.id;
    if (b.dataset.status === 'ARCHIVED' && !(await confirmDialog('Archive item?', 'It will disappear from the menu but stay in order history.', 'Archive', true))) return;
    try { await post(`/api/manager/menu/${id}/status`, { status: b.dataset.status }); toast('Menu updated.', 'ok'); load(); } catch (err) { toastError(err); }
  });
  on(list, '[data-edit]', 'click', async (e, b) => {
    const item = await api(`/api/manager/menu/${b.closest('[data-id]').dataset.id}`);
    editor(item);
  });
  view.querySelector('#item-new').addEventListener('click', () => editor(null));
  view.querySelector('#cat-new').addEventListener('click', async () => {
    const name = await promptDialog('New category', 'Category name', { okText: 'Create' });
    if (!name) return;
    try { await post('/api/manager/categories', { name, sortOrder: categories.length + 1 }); categories = await api('/api/public/categories'); toast('Category created.', 'ok'); }
    catch (err) { toastError(err); }
  });

  function editor(item) {
    const s = item ? JSON.parse(JSON.stringify(item)) : { name: '', description: '', price: '', emoji: '🍽️', allergens: '', tags: '', sortOrder: 0,
      categoryId: categories[0] && categories[0].id, modifierGroups: [], recipe: [] };
    const ingOptions = (sel) => html`<option value="">- none -</option>${ingredients.map((i) => html`<option value="${i.id}" ${Number(sel) === i.id ? raw('selected') : ''}>${i.name} (${i.unit})</option>`)}`;
    const dlg = modal({ title: item ? `Edit ${item.name}` : 'New menu item', wide: true, body: html`<form id="ed" novalidate></form>`,
      foot: html`<button class="btn secondary" data-close>Cancel</button><button class="btn" id="ed-save">Save item</button>` });
    const form = dlg.querySelector('#ed');
    const sync = () => {
      // read current DOM values back into the state before re-rendering
      if (!form.name) return;
      Object.assign(s, { categoryId: Number(form.categoryId.value), name: form.name.value, description: form.description.value, price: form.price.value,
        emoji: form.emoji.value, allergens: form.allergens.value, tags: form.tags.value, sortOrder: Number(form.sortOrder.value) || 0 });
      form.querySelectorAll('[data-g]').forEach((gEl) => {
        const g = s.modifierGroups[Number(gEl.dataset.g)];
        g.name = gEl.querySelector('[data-gname]').value; g.required = gEl.querySelector('[data-greq]').checked; g.maxSelect = Number(gEl.querySelector('[data-gmax]').value) || 1;
        gEl.querySelectorAll('[data-o]').forEach((oEl) => {
          const o = g.options[Number(oEl.dataset.o)];
          o.name = oEl.querySelector('[data-oname]').value; o.priceDelta = oEl.querySelector('[data-oprice]').value;
          o.ingredientId = oEl.querySelector('[data-oing]').value || null; o.ingredientQuantity = oEl.querySelector('[data-oqty]').value || null;
        });
      });
      form.querySelectorAll('[data-r]').forEach((rEl) => {
        const r = s.recipe[Number(rEl.dataset.r)];
        r.ingredientId = rEl.querySelector('[data-ring]').value; r.quantity = rEl.querySelector('[data-rqty]').value;
      });
    };
    const draw = () => {
      render(form, html`<div class="form-grid">
          <div class="field"><label for="ed-cat">Category *</label><select id="ed-cat" name="categoryId">${categories.map((c) => html`<option value="${c.id}" ${c.id === s.categoryId ? raw('selected') : ''}>${c.name}</option>`)}</select>
            <span class="error" data-for="categoryId"></span></div>
          ${field('name', 'Name', { value: s.name, required: true })}${field('price', 'Price ($)', { type: 'number', value: s.price, required: true, attrs: 'step="0.01" min="0.5"' })}
          ${field('emoji', 'Emoji icon', { value: s.emoji })}${field('allergens', 'Allergens', { value: s.allergens || '', hint: 'e.g. Gluten, Dairy' })}
          ${field('tags', 'Tags', { value: s.tags || '', hint: 'e.g. Vegetarian,Spicy' })}${field('sortOrder', 'Sort order', { type: 'number', value: s.sortOrder })}</div>
        <div class="field"><label for="ed-desc">Description *</label><textarea id="ed-desc" name="description" maxlength="300">${s.description}</textarea><span class="error" data-for="description"></span></div>
        <h3>Option groups</h3>
        ${s.modifierGroups.map((g, gi) => html`<fieldset data-g="${gi}"><legend>Group ${gi + 1}</legend>
          <div class="row"><label class="sr-only" for="gn${gi}">Group name</label><input id="gn${gi}" data-gname value="${g.name}" placeholder="e.g. Size" style="max-width:220px">
            <label class="check"><input type="checkbox" data-greq ${g.required ? raw('checked') : ''}> Required</label>
            <label>Max choices <input type="number" data-gmax value="${g.maxSelect}" min="1" max="10" style="width:80px"></label>
            <button type="button" class="btn small danger" data-rmg="${gi}">Remove group</button></div>
          ${g.options.map((o, oi) => html`<div class="row" data-o="${oi}" style="margin-top:8px">
            <input data-oname value="${o.name}" placeholder="Option name" aria-label="Option name" style="max-width:180px">
            <input data-oprice type="number" step="0.01" value="${o.priceDelta}" aria-label="Price change" style="width:100px">
            <select data-oing aria-label="Uses ingredient" style="max-width:200px">${ingOptions(o.ingredientId)}</select>
            <input data-oqty type="number" step="0.001" value="${o.ingredientQuantity || ''}" placeholder="qty" aria-label="Ingredient quantity" style="width:90px">
            <button type="button" class="btn small ghost" data-rmo="${gi}:${oi}" aria-label="Remove option">✕</button></div>`)}
          <button type="button" class="btn small secondary" data-addo="${gi}" style="margin-top:8px">+ Option</button></fieldset>`)}
        <button type="button" class="btn small secondary" id="add-g">+ Option group</button>
        <h3 style="margin-top:16px">Recipe (stock used per item)</h3>
        ${s.recipe.map((r, ri) => html`<div class="row" data-r="${ri}" style="margin-bottom:8px">
          <select data-ring aria-label="Ingredient" style="max-width:260px">${ingOptions(r.ingredientId)}</select>
          <input data-rqty type="number" step="0.001" value="${r.quantity}" aria-label="Quantity" style="width:110px">
          <button type="button" class="btn small ghost" data-rmr="${ri}" aria-label="Remove ingredient">✕</button></div>`)}
        <button type="button" class="btn small secondary" id="add-r">+ Ingredient</button>
        <p class="error form-error" role="alert" style="margin-top:10px"></p>`);
    };
    draw();
    form.addEventListener('click', (e) => {
      const t2 = e.target;
      if (!(t2 instanceof HTMLButtonElement) || t2.type !== 'button') return;
      sync();
      if (t2.id === 'add-g') s.modifierGroups.push({ name: '', required: false, maxSelect: 1, options: [{ name: '', priceDelta: '0.00' }] });
      else if (t2.id === 'add-r') s.recipe.push({ ingredientId: '', quantity: '' });
      else if (t2.dataset.rmg) s.modifierGroups.splice(Number(t2.dataset.rmg), 1);
      else if (t2.dataset.addo) s.modifierGroups[Number(t2.dataset.addo)].options.push({ name: '', priceDelta: '0.00' });
      else if (t2.dataset.rmo) { const [g, o] = t2.dataset.rmo.split(':').map(Number); s.modifierGroups[g].options.splice(o, 1); }
      else if (t2.dataset.rmr) s.recipe.splice(Number(t2.dataset.rmr), 1);
      else return;
      draw();
    });
    const save = dlg.querySelector('#ed-save');
    save.addEventListener('click', () => busy(save, async () => {
      sync();
      const body = { categoryId: s.categoryId, name: s.name, description: s.description, price: s.price, emoji: s.emoji, allergens: s.allergens,
        tags: s.tags, sortOrder: s.sortOrder,
        modifierGroups: s.modifierGroups.map((g) => ({ id: g.id || null, name: g.name, required: g.required, maxSelect: g.maxSelect,
          options: g.options.map((o) => ({ id: o.id || null, name: o.name, priceDelta: o.priceDelta || 0, ingredientId: o.ingredientId ? Number(o.ingredientId) : null, ingredientQuantity: o.ingredientQuantity || null })) })),
        recipe: s.recipe.filter((r) => r.ingredientId).map((r) => ({ ingredientId: Number(r.ingredientId), quantity: r.quantity })) };
      try {
        if (item) await put(`/api/manager/menu/${item.id}`, body); else await post('/api/manager/menu', body);
        closeModal(); toast('Menu item saved.', 'ok'); load();
      } catch (err) { showErrors(form, err); }
    }));
  }
  await load();
}

// ================================================================== inventory (Manager FR 4)
export async function inventory(view) {
  render(view, html`<div class="page-head"><div><h1>Inventory</h1><p>Stock on hand, held for open orders, and the full movement ledger.</p></div>
      <div class="row"><button class="btn secondary" id="ledger">View ledger</button><button class="btn" id="ing-new">+ Ingredient</button></div></div><div id="inv"></div>`);
  const box = view.querySelector('#inv');
  let items = [];
  const load = async () => {
    items = await api('/api/manager/inventory');
    render(box, html`<div class="table-wrap"><table><thead><tr><th>Ingredient</th><th class="num">On hand</th><th class="num">Held</th><th class="num">Available</th>
      <th class="num">Reorder at</th><th>Status</th><th>Actions</th></tr></thead><tbody>${items.map((i) => html`<tr data-id="${i.id}">
      <td><b>${i.name}</b>${i.active ? '' : html` <span class="badge s-DISABLED">Inactive</span>`}</td><td class="num">${qty(i.onHand)} ${i.unit}</td>
      <td class="num">${qty(i.reserved)} ${i.unit}</td><td class="num"><b>${qty(i.available)}</b> ${i.unit}</td><td class="num">${qty(i.lowStockThreshold)} ${i.unit}</td>
      <td>${i.low ? html`<span class="badge s-PENDING">Low - reorder ${qty(i.reorderQuantity)} ${i.unit}</span>` : html`<span class="badge s-AVAILABLE">OK</span>`}</td>
      <td><div class="row"><button class="btn small" data-act="receive">Receive</button><button class="btn small secondary" data-act="adjust">Adjust</button>
        <button class="btn small ghost" data-act="edit">Edit</button></div></td></tr>`)}</tbody></table></div>`);
  };
  on(box, '[data-act]', 'click', async (e, b) => {
    const i = items.find((x) => x.id === Number(b.closest('[data-id]').dataset.id));
    if (b.dataset.act === 'edit') { ingredientForm(i); return; }
    const receive = b.dataset.act === 'receive';
    const dlg = modal({ title: `${receive ? 'Receive stock' : 'Adjust stock'}: ${i.name}`, body: html`<form id="mv" novalidate>
      ${field('quantity', receive ? `Quantity received (${i.unit})` : `Change (${i.unit}, negative to remove)`, { type: 'number', required: true, attrs: 'step="any"' })}
      ${field('note', receive ? 'Note (supplier, invoice #)' : 'Reason *', { required: !receive })}<p class="error form-error" role="alert"></p></form>`,
      foot: html`<button class="btn secondary" data-close>Cancel</button><button class="btn" id="mv-go">Save</button>` });
    const go = dlg.querySelector('#mv-go');
    go.addEventListener('click', () => busy(go, async () => {
      const f = dlg.querySelector('#mv');
      try {
        await post(`/api/manager/inventory/${i.id}/${b.dataset.act}`, { quantity: f.quantity.value, note: f.note.value });
        closeModal(); toast('Stock updated.', 'ok'); load();
      } catch (err) { showErrors(f, err); }
    }));
  });
  function ingredientForm(i) {
    const dlg = modal({ title: i ? `Edit ${i.name}` : 'New ingredient', body: html`<form id="ig" novalidate><div class="form-grid">
        ${field('name', 'Name', { value: i ? i.name : '', required: true })}${field('unit', 'Unit', { value: i ? i.unit : 'kg', required: true, hint: 'kg, L, pcs…' })}
        ${field('lowStockThreshold', 'Low-stock level', { type: 'number', value: i ? i.lowStockThreshold : 1, attrs: 'step="any" min="0"', required: true })}
        ${field('reorderQuantity', 'Reorder quantity', { type: 'number', value: i ? i.reorderQuantity : 5, attrs: 'step="any" min="0"' })}
        ${i ? '' : field('openingStock', 'Opening stock', { type: 'number', value: 0, attrs: 'step="any" min="0"' })}</div>
        ${i ? html`<label class="check"><input type="checkbox" name="active" ${i.active ? raw('checked') : ''}> Active</label>` : ''}
        <p class="error form-error" role="alert"></p></form>`,
      foot: html`<button class="btn secondary" data-close>Cancel</button><button class="btn" id="ig-go">Save</button>` });
    const go = dlg.querySelector('#ig-go');
    go.addEventListener('click', () => busy(go, async () => {
      const f = dlg.querySelector('#ig');
      const d = formData(f);
      try {
        if (i) await put(`/api/manager/inventory/${i.id}`, d); else await post('/api/manager/inventory', { ...d, active: true });
        closeModal(); toast('Ingredient saved.', 'ok'); load();
      } catch (err) { showErrors(f, err); }
    }));
  }
  view.querySelector('#ing-new').addEventListener('click', () => ingredientForm(null));
  view.querySelector('#ledger').addEventListener('click', async () => {
    const rows = await api('/api/manager/inventory/ledger');
    modal({ title: 'Stock ledger (latest 100)', wide: true, body: html`<div class="table-wrap"><table><thead><tr><th>When</th><th>Ingredient</th><th>Type</th>
      <th class="num">Qty</th><th>Order</th><th>Reason</th><th>By</th></tr></thead><tbody>${rows.map((r) => html`<tr><td>${fmtDateTime(r.createdAt)}</td><td>${r.ingredient}</td>
      <td>${label(r.type)}</td><td class="num">${qty(r.quantity)} ${r.unit}</td><td>${r.orderId ? 'CRV-' + (1000 + r.orderId) : ''}</td><td><small>${r.reason || ''}</small></td><td><small>${r.actorName}</small></td></tr>`)}</tbody></table></div>` });
  });
  await load();
}

// ================================================================== employees
export async function employees(view) {
  render(view, html`<div class="page-head"><div><h1>Employees</h1><p>Staff accounts, roles and PINs. The final active manager can't be deactivated.</p></div>
    <button class="btn" id="emp-new">+ Employee</button></div><div id="emp"></div>`);
  const box = view.querySelector('#emp');
  let list = [];
  const load = async () => {
    list = await api('/api/manager/employees');
    render(box, html`<div class="table-wrap"><table><thead><tr><th>Name</th><th>Email</th><th>Role</th><th>Status</th><th>On shift</th><th>Actions</th></tr></thead>
      <tbody>${list.map((u) => html`<tr data-id="${u.id}"><td><b>${u.fullName}</b><br><small>${u.phone || ''}</small></td><td>${u.email}</td><td>${label(u.role)}</td>
      <td>${u.active ? badge('ACTIVE') : badge('DISABLED', 'Inactive')}</td><td>${u.clockedIn ? '✅' : '-'}</td>
      <td><div class="row"><button class="btn small secondary" data-edit>Edit</button>
        <button class="btn small ${u.active ? 'danger' : ''}" data-active="${!u.active}">${u.active ? 'Deactivate' : 'Activate'}</button></div></td></tr>`)}</tbody></table></div>`);
  };
  const form = (u) => {
    const dlg = modal({ title: u ? `Edit ${u.fullName}` : 'New employee', body: html`<form id="em" novalidate><div class="form-grid">
        ${field('fullName', 'Full name', { value: u ? u.fullName : '', required: true })}
        ${u ? '' : field('email', 'Email', { type: 'email', required: true })}
        ${field('phone', 'Phone', { type: 'tel', value: u ? u.phone || '' : '' })}
        <div class="field"><label for="em-role">Role *</label><select id="em-role" name="role">${['SERVICE', 'KITCHEN', 'RIDER', 'MANAGER'].map((r) => html`<option value="${r}" ${u && u.role === r ? raw('selected') : ''}>${label(r)}</option>`)}</select>
          <span class="error" data-for="role"></span></div>
        ${field('password', u ? 'Reset password (optional)' : 'Temporary password', { type: 'password', required: !u, autocomplete: 'new-password' })}
        ${field('pin', u ? 'Reset PIN (optional)' : 'Staff PIN (4-6 digits)', { type: 'password', required: !u, attrs: 'inputmode="numeric" maxlength="6"' })}</div>
        <p class="error form-error" role="alert"></p></form>`,
      foot: html`<button class="btn secondary" data-close>Cancel</button><button class="btn" id="em-go">Save</button>` });
    const go = dlg.querySelector('#em-go');
    go.addEventListener('click', () => busy(go, async () => {
      const f = dlg.querySelector('#em');
      const d = formData(f);
      try {
        if (u) await put(`/api/manager/employees/${u.id}`, d); else await post('/api/manager/employees', d);
        closeModal(); toast('Employee saved.', 'ok'); load();
      } catch (err) { showErrors(f, err); }
    }));
  };
  on(box, '[data-edit]', 'click', (e, b) => form(list.find((u) => u.id === Number(b.closest('[data-id]').dataset.id))));
  on(box, '[data-active]', 'click', async (e, b) => {
    const id = b.closest('[data-id]').dataset.id;
    const active = b.dataset.active === 'true';
    if (!active && !(await confirmDialog('Deactivate account?', 'They will be signed out immediately and cannot sign in.', 'Deactivate', true))) return;
    try { await post(`/api/manager/employees/${id}/active`, { active }); toast('Employee updated.', 'ok'); load(); } catch (err) { toastError(err); }
  });
  view.querySelector('#emp-new').addEventListener('click', () => form(null));
  await load();
}

// ================================================================== schedules & timesheet
export async function shifts(view) {
  const staff = (await api('/api/manager/employees')).filter((u) => u.active);
  render(view, html`<div class="page-head"><div><h1>Schedules</h1><p>Next 14 days. Overlapping shifts for the same person are rejected.</p></div>
    <button class="btn" id="sh-new">+ Shift</button></div><div id="sh"></div>
    <section class="section"><h2>Timesheet - last 7 days</h2><div id="ts"></div></section>`);
  const load = async () => {
    const [list, ts] = await Promise.all([api('/api/manager/shifts'), api('/api/manager/timesheet')]);
    const byDate = {};
    list.forEach((s) => { (byDate[s.date] = byDate[s.date] || []).push(s); });
    render(view.querySelector('#sh'), Object.keys(byDate).length ? html`<div class="grid cols-3">${Object.entries(byDate).map(([d, ss]) => html`<section class="card">
      <h3>${fmtLocalDate(d)}</h3><ul class="list">${ss.map((s) => html`<li class="row between"><span><b>${s.employeeName}</b> <small>${label(s.role)}</small><br>${hhmm(s.startTime)}–${hhmm(s.endTime)}${s.note ? html` · <small>${s.note}</small>` : ''}</span>
        <button class="btn small ghost" data-del="${s.id}" aria-label="Delete shift">✕</button></li>`)}</ul></section>`)}</div>` : empty('🗓️', 'No shifts scheduled.'));
    render(view.querySelector('#ts'), html`<div class="table-wrap"><table><thead><tr><th>Employee</th><th>Role</th><th>Clock in</th><th>Clock out</th><th class="num">Hours</th></tr></thead>
      <tbody>${ts.map((r) => html`<tr><td>${r.employeeName}</td><td>${label(r.role)}</td><td>${fmtDateTime(r.clockIn)}</td><td>${r.clockOut ? fmtDateTime(r.clockOut) : html`<span class="badge s-ACTIVE">On shift</span>`}</td>
      <td class="num">${r.hours ?? '-'}</td></tr>`)}</tbody></table></div>`);
  };
  on(view, '[data-del]', 'click', async (e, b) => {
    if (!(await confirmDialog('Delete shift?', 'The employee will be notified.', 'Delete', true))) return;
    try { await del(`/api/manager/shifts/${b.dataset.del}`); toast('Shift removed.'); load(); } catch (err) { toastError(err); }
  });
  view.querySelector('#sh-new').addEventListener('click', () => {
    const dlg = modal({ title: 'New shift', body: html`<form id="sf" novalidate>
      <div class="field"><label for="sf-emp">Employee *</label><select id="sf-emp" name="employeeId">${staff.map((u) => html`<option value="${u.id}">${u.fullName} (${label(u.role)})</option>`)}</select>
        <span class="error" data-for="employeeId"></span></div>
      <div class="form-grid">${field('date', 'Date', { type: 'date', value: todayIso(1), required: true })}
        ${field('startTime', 'Start', { type: 'time', value: '11:00', required: true })}${field('endTime', 'End', { type: 'time', value: '19:00', required: true })}</div>
      ${field('note', 'Note')}<p class="error form-error" role="alert"></p></form>`,
      foot: html`<button class="btn secondary" data-close>Cancel</button><button class="btn" id="sf-go">Add shift</button>` });
    const go = dlg.querySelector('#sf-go');
    go.addEventListener('click', () => busy(go, async () => {
      const f = dlg.querySelector('#sf');
      const d = formData(f);
      try { await post('/api/manager/shifts', { ...d, employeeId: Number(d.employeeId) }); closeModal(); toast('Shift added.', 'ok'); load(); }
      catch (err) { showErrors(f, err); }
    }));
  });
  await load();
}

// ================================================================== approvals
export async function approvals(view) {
  const load = async () => {
    const { pending, decided } = await api('/api/manager/approvals');
    render(view, html`<div class="page-head"><div><h1>Approvals</h1><p>Refunds and stock adjustments requested by staff.</p></div></div>
      <section class="card"><h2>Pending (${pending.length})</h2>${pending.length ? html`<ul class="list">${pending.map((a) => html`<li data-id="${a.id}">
        <div class="row between"><span>${badge('PENDING', label(a.type))} <b>${a.summary}</b></span><small>${ago(a.createdAt)}</small></div>
        <p style="margin:6px 0">“${a.reason}” - requested by <b>${a.requestedBy}</b></p>
        <div class="row"><button class="btn small green" data-approve="true">Approve</button><button class="btn small danger" data-approve="false">Reject</button></div></li>`)}</ul>`
        : html`<p class="muted">Nothing waiting for approval.</p>`}</section>
      <section class="card"><h2>Recently decided</h2>${decided.length ? html`<ul class="list">${decided.map((a) => html`<li class="row between">
        <span>${badge(a.status)} ${a.summary}<br><small>${a.requestedBy} → ${a.decidedBy}${a.decisionNote ? ': ' + a.decisionNote : ''}</small></span><small>${fmtDateTime(a.decidedAt)}</small></li>`)}</ul>`
        : html`<p class="muted">No decisions yet.</p>`}</section>`);
  };
  on(view, '[data-approve]', 'click', async (e, b) => {
    const approve = b.dataset.approve === 'true';
    const note = approve ? '' : await promptDialog('Reject request', 'Reason for rejecting', { okText: 'Reject' });
    if (!approve && !note) return;
    try { await post(`/api/manager/approvals/${b.closest('[data-id]').dataset.id}/decide`, { approve, note }); toast(approve ? 'Approved and applied.' : 'Rejected.', 'ok'); load(); }
    catch (err) { toastError(err); load(); }
  });
  await load();
}

// ================================================================== reviews
export async function reviews(view) {
  let page = 0;
  const load = async () => {
    const res = await api(`/api/manager/reviews?page=${page}`);
    render(view, html`<div class="page-head"><div><h1>Customer reviews</h1><p>You can reply; customers' ratings and words can't be edited.</p></div></div>
      ${res.content.length ? html`<div class="stack">${res.content.map((r) => html`<article class="card" data-id="${r.id}">
        <div class="row between"><span>${stars(r.rating)} <b>${r.customerName}</b> · <span class="mono">${r.orderNumber}</span></span><small>${fmtDateTime(r.createdAt)}</small></div>
        <p style="margin:8px 0">${r.comment || html`<i class="muted">No comment</i>`}</p>
        ${r.managerReply ? html`<div class="banner info">↩ ${r.managerReply} <small>- ${r.repliedBy}, ${fmtDateTime(r.repliedAt)}</small></div>` : ''}
        <button class="btn small secondary" data-reply>${r.managerReply ? 'Edit reply' : 'Reply'}</button></article>`)}</div>
        <div class="row" style="justify-content:center;margin-top:12px"><button class="btn small secondary" data-pg="-1" ${page === 0 ? raw('disabled') : ''}>‹ Newer</button>
          <span>Page ${res.page + 1}/${res.totalPages}</span><button class="btn small secondary" data-pg="1" ${page + 1 >= res.totalPages ? raw('disabled') : ''}>Older ›</button></div>`
        : html`<div class="card">${empty('⭐', 'No reviews yet.')}</div>`}`);
  };
  on(view, '[data-pg]', 'click', (e, b) => { page += Number(b.dataset.pg); load(); });
  on(view, '[data-reply]', 'click', async (e, b) => {
    const reply = await promptDialog('Reply to review', 'Your reply (shown to the customer)', { textarea: true, okText: 'Send reply' });
    if (!reply) return;
    try { await post(`/api/manager/reviews/${b.closest('[data-id]').dataset.id}/reply`, { reply }); toast('Reply sent.', 'ok'); load(); } catch (err) { toastError(err); }
  });
  await load();
}

// ================================================================== support queue
export async function support(view) {
  let filter = 'open';
  const load = async () => {
    const list = await api(`/api/manager/support?filter=${filter}`);
    render(view, html`<div class="page-head"><div><h1>Support queue</h1><p>Each request has its own tracking number.</p></div>
      <div class="segmented" role="group" aria-label="Filter">${['open', 'resolved', 'all'].map((f) => html`<button data-filter="${f}" aria-pressed="${filter === f}">${label(f)}</button>`)}</div></div>
      ${list.length ? html`<div class="stack">${list.map((t) => html`<article class="card" data-id="${t.id}">
        <div class="row between"><span><b class="mono">${t.trackingNumber}</b> · <b>${t.subject}</b></span>${badge(t.status)}</div>
        <small>${t.customerName} (${t.customerEmail}) · ${t.category}${t.orderNumber ? ' · ' + t.orderNumber : ''} · updated ${ago(t.updatedAt)}</small>
        <div style="margin-top:8px">${t.messages.map((m) => html`<div class="notif ${m.fromStaff ? 'unread' : ''}"><div><b>${m.authorName}</b> <small>${fmtDateTime(m.createdAt)}</small><br>${m.body}</div></div>`)}</div>
        <form class="stack" data-reply style="margin-top:8px"><label class="sr-only" for="rp${t.id}">Reply</label><textarea id="rp${t.id}" maxlength="1000" placeholder="Write a reply to the customer"></textarea>
          <div class="row"><button class="btn small" data-status="IN_PROGRESS">Reply</button><button class="btn small green" data-status="RESOLVED">Reply & resolve</button>
          ${t.status !== 'RESOLVED' ? html`<button type="button" class="btn small secondary" data-resolve>Mark resolved</button>` : ''}</div></form></article>`)}</div>`
        : html`<div class="card">${empty('💬', 'No support requests here.')}</div>`}`);
  };
  on(view, '[data-filter]', 'click', (e, b) => { filter = b.dataset.filter; load(); });
  on(view, '[data-reply] [data-status]', 'click', async (e, b) => {
    e.preventDefault();
    const card = b.closest('[data-id]');
    const message = card.querySelector('textarea').value.trim();
    if (!message) { toast('Write a reply first.', 'error'); return; }
    try { await post(`/api/manager/support/${card.dataset.id}/reply`, { message, status: b.dataset.status }); toast('Reply sent.', 'ok'); load(); } catch (err) { toastError(err); }
  });
  on(view, '[data-resolve]', 'click', async (e, b) => {
    try { await post(`/api/manager/support/${b.closest('[data-id]').dataset.id}/status`, { status: 'RESOLVED' }); toast('Resolved.', 'ok'); load(); } catch (err) { toastError(err); }
  });
  await load();
}

// ================================================================== promotions
export async function promotions(view) {
  const load = async () => {
    const list = await api('/api/manager/promotions');
    render(view, html`<div class="page-head"><div><h1>Promotions</h1><p>Codes customers can apply in the cart.</p></div><button class="btn" id="pr-new">+ Promotion</button></div>
      <div class="table-wrap"><table><thead><tr><th>Code</th><th>Description</th><th>Discount</th><th class="num">Min. subtotal</th><th>Valid</th><th>Status</th><th></th></tr></thead>
      <tbody>${list.map((p) => html`<tr data-id="${p.id}"><td class="mono"><b>${p.code}</b></td><td>${p.description}</td>
        <td>${p.type === 'PERCENT' ? Number(p.discountValue) + '%' : fmtMoney(p.discountValue)}</td><td class="num">${fmtMoney(p.minSubtotal)}</td>
        <td>${fmtLocalDate(p.validFrom)} – ${fmtLocalDate(p.validTo)}</td><td>${p.active ? (p.validTo < todayIso() ? badge('ARCHIVED', 'Expired') : badge('ACTIVE')) : badge('DISABLED')}</td>
        <td><button class="btn small secondary" data-toggle="${!p.active}">${p.active ? 'Disable' : 'Enable'}</button></td></tr>`)}</tbody></table></div>`);
    view.querySelector('#pr-new').addEventListener('click', () => {
      const dlg = modal({ title: 'New promotion', body: html`<form id="pf" novalidate><div class="form-grid">
        ${field('code', 'Code', { required: true, attrs: 'maxlength="30" style="text-transform:uppercase"' })}${field('description', 'Description', { required: true })}
        <div class="field"><label for="pf-type">Type</label><select id="pf-type" name="type"><option value="PERCENT">Percent off</option><option value="FIXED">Dollar amount off</option></select></div>
        ${field('discountValue', 'Value', { type: 'number', required: true, attrs: 'step="0.01" min="0.01"' })}${field('minSubtotal', 'Minimum subtotal', { type: 'number', value: 0, attrs: 'step="0.01" min="0"' })}
        ${field('validFrom', 'Valid from', { type: 'date', value: todayIso(), required: true })}${field('validTo', 'Valid to', { type: 'date', value: todayIso(30), required: true })}</div>
        <p class="error form-error" role="alert"></p></form>`,
        foot: html`<button class="btn secondary" data-close>Cancel</button><button class="btn" id="pf-go">Create</button>` });
      const go = dlg.querySelector('#pf-go');
      go.addEventListener('click', () => busy(go, async () => {
        const f = dlg.querySelector('#pf');
        try { await post('/api/manager/promotions', formData(f)); closeModal(); toast('Promotion created.', 'ok'); load(); } catch (err) { showErrors(f, err); }
      }));
    });
  };
  on(view, '[data-toggle]', 'click', async (e, b) => {
    try { await post(`/api/manager/promotions/${b.closest('[data-id]').dataset.id}/active`, { active: b.dataset.toggle === 'true' }); load(); } catch (err) { toastError(err); }
  });
  await load();
}

// ================================================================== settings (Manager FR 7)
export async function settings(view) {
  const [s, history] = await Promise.all([api('/api/manager/settings'), api('/api/manager/settings/history')]);
  render(view, html`<div class="page-head"><div><h1>Restaurant settings</h1><p>Last changed by ${s.updatedBy || '-'} ${s.updatedAt ? 'on ' + fmtDateTime(s.updatedAt) : ''}.
      Changes never alter confirmed orders or conflict with existing reservations.</p></div></div>
    <div class="grid cols-2" style="align-items:start">
    <section class="card"><form id="st" novalidate>
      <fieldset><legend>Restaurant</legend>${field('restaurantName', 'Name', { value: s.restaurantName, required: true })}${field('address', 'Address', { value: s.address, required: true })}
        <div class="form-grid">${field('phone', 'Phone', { value: s.phone, required: true })}${field('email', 'Email', { type: 'email', value: s.email, required: true })}</div></fieldset>
      <fieldset><legend>Hours</legend><div class="form-grid">${field('openTime', 'Opens', { type: 'time', value: hhmm(s.openTime), required: true })}
        ${field('closeTime', 'Closes', { type: 'time', value: hhmm(s.closeTime), required: true })}</div></fieldset>
      <fieldset><legend>Pricing</legend><div class="form-grid">${field('taxRatePercent', 'Tax rate (%)', { type: 'number', value: s.taxRatePercent, attrs: 'step="0.01" min="0" max="25"' })}
        ${field('deliveryFee', 'Delivery fee ($)', { type: 'number', value: s.deliveryFee, attrs: 'step="0.01" min="0"' })}
        ${field('minDeliverySubtotal', 'Delivery minimum ($)', { type: 'number', value: s.minDeliverySubtotal, attrs: 'step="0.01" min="0"' })}</div></fieldset>
      <fieldset><legend>Operations</legend>
        <label class="check"><input type="checkbox" name="acceptingOnlineOrders" ${s.acceptingOnlineOrders ? raw('checked') : ''}> Accept online orders</label>
        <label class="check" style="margin-top:8px"><input type="checkbox" name="autoConfirmOrders" ${s.autoConfirmOrders ? raw('checked') : ''}> Auto-confirm online orders (skip service confirmation)</label>
        <div class="form-grid" style="margin-top:12px">${field('maxActiveDeliveriesPerRider', 'Max deliveries per rider', { type: 'number', value: s.maxActiveDeliveriesPerRider, attrs: 'min="1" max="5"' })}
          ${field('estimatedPrepMinutes', 'Est. prep minutes', { type: 'number', value: s.estimatedPrepMinutes, attrs: 'min="5" max="120"' })}
          ${field('estimatedDeliveryMinutes', 'Est. delivery minutes', { type: 'number', value: s.estimatedDeliveryMinutes, attrs: 'min="5" max="120"' })}</div></fieldset>
      <p class="error form-error" role="alert"></p><button class="btn">Save settings</button></form></section>
    <section class="card"><h2>Change history</h2>${history.length ? html`<div class="table-wrap"><table><thead><tr><th>When</th><th>Setting</th><th>From</th><th>To</th><th>By</th></tr></thead>
      <tbody>${history.map((h) => html`<tr><td><small>${fmtDateTime(h.changedAt)}</small></td><td>${h.field}</td><td><small>${h.oldValue}</small></td><td><small>${h.newValue}</small></td><td><small>${h.changedBy}</small></td></tr>`)}</tbody></table></div>`
      : html`<p class="muted">No changes recorded yet.</p>`}</section></div>`);
  const form = view.querySelector('#st');
  form.addEventListener('submit', (e) => {
    e.preventDefault();
    busy(form.querySelector('button.btn'), async () => {
      const d = formData(form);
      ['maxActiveDeliveriesPerRider', 'estimatedPrepMinutes', 'estimatedDeliveryMinutes'].forEach((k) => { d[k] = Number(d[k]); });
      try { await put('/api/manager/settings', d); toast('Settings saved.', 'ok'); settings(view); } catch (err) { showErrors(form, err); }
    });
  });
}

// ================================================================== audit log
export async function audit(view) {
  let page = 0;
  const load = async () => {
    const res = await api(`/api/manager/audit?page=${page}`);
    render(view, html`<div class="page-head"><div><h1>Audit log</h1><p>Append-only record of sensitive actions. Entries cannot be edited or deleted.</p></div></div>
      <div class="table-wrap"><table><thead><tr><th>When</th><th>Who</th><th>Action</th><th>Details</th></tr></thead>
      <tbody>${res.content.map((a) => html`<tr><td><small>${fmtDateTime(a.createdAt)}</small></td><td>${a.actorName} <small>${label(a.actorRole)}</small></td>
        <td class="mono"><small>${a.action}</small></td><td><small>${a.details || ''}</small></td></tr>`)}</tbody></table></div>
      <div class="row" style="justify-content:center;margin-top:12px"><button class="btn small secondary" data-pg="-1" ${page === 0 ? raw('disabled') : ''}>‹ Newer</button>
        <span>Page ${res.page + 1}/${Math.max(1, res.totalPages)}</span><button class="btn small secondary" data-pg="1" ${page + 1 >= res.totalPages ? raw('disabled') : ''}>Older ›</button></div>`);
  };
  on(view, '[data-pg]', 'click', (e, b) => { page += Number(b.dataset.pg); load(); });
  await load();
}
