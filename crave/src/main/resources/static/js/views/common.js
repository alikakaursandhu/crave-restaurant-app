// Screens shared by every role: help/FAQ, notification centre and profile.
import { api, post, put } from '../api.js';
import { html, render, field, formData, showErrors, busy, toast, on, empty, ago, label } from '../ui.js';
import { session, setUser } from '../app.js';

export async function help(view) {
  const info = session.info || {};
  render(view, html`<div class="page-head"><div><h1>Help</h1><p>Search common questions or get in touch.</p></div>
      ${session.user && session.user.role === 'CUSTOMER' ? html`<a class="btn" href="#/support">Contact support</a>` : ''}</div>
    <form role="search" class="field" id="faq-search"><label for="faq-q">Search help articles</label>
      <input id="faq-q" type="search" placeholder="e.g. refund, delivery, reservation"></form>
    <div id="faq-list" class="stack"></div>
    <section class="card section"><h2>Contact ${info.name || 'Crave'}</h2>
      <p>${info.address || ''}<br>📞 <a href="tel:${info.phone || ''}">${info.phone || ''}</a> · ✉️ <a href="mailto:${info.email || ''}">${info.email || ''}</a><br>
      Open daily ${String(info.openTime || '').slice(0, 5)}–${String(info.closeTime || '').slice(0, 5)}</p>
      ${session.user ? '' : html`<p class="muted">Sign in to send a support request and track it with a reference number.</p>`}</section>`);
  const list = view.querySelector('#faq-list');
  const load = async (q = '') => {
    const items = await api('/api/public/faq' + (q ? `?q=${encodeURIComponent(q)}` : ''));
    render(list, items.length ? html`${items.map((f) => html`<details class="card flat"><summary><b>${f.question}</b> <span class="tag">${f.category}</span></summary>
        <p style="margin-top:10px">${f.answer}</p></details>`)}` : empty('🔎', 'No help articles match your search.'));
  };
  let t;
  view.querySelector('#faq-q').addEventListener('input', (e) => { clearTimeout(t); t = setTimeout(() => load(e.target.value.trim()), 250); });
  view.querySelector('#faq-search').addEventListener('submit', (e) => e.preventDefault());
  await load();
}

export async function notifications(view) {
  const draw = async () => {
    const data = await api('/api/notifications');
    render(view, html`<div class="page-head"><div><h1>Notifications</h1><p>${data.unread} unread</p></div>
        ${data.unread ? html`<button class="btn secondary" id="read-all">Mark all as read</button>` : ''}</div>
      <section class="card">${data.items.length ? html`<ul class="list">${data.items.map((n) => html`
        <li><a class="notif ${n.read ? '' : 'unread'}" href="${n.link || '#/notifications'}" data-id="${n.id}" style="text-decoration:none;color:inherit">
          <div style="flex:1"><b>${n.title}</b>${n.read ? '' : html` <span class="sr-only">(unread)</span>`}<br><span>${n.message}</span></div>
          <span class="when">${ago(n.createdAt)}</span></a></li>`)}</ul>` : empty('🔔', 'No notifications yet.')}</section>`);
    const all = view.querySelector('#read-all');
    if (all) all.addEventListener('click', async () => { await post('/api/notifications/read-all'); session.unread = 0; draw(); });
  };
  on(view, '[data-id]', 'click', (e, a) => { post(`/api/notifications/${a.dataset.id}/read`).catch(() => {}); });
  await draw();
  const timer = setInterval(() => draw().catch(() => {}), 10000);
  return () => clearInterval(timer);
}

export async function profile(view) {
  const me = await api('/api/profile');
  const isCustomer = me.role === 'CUSTOMER';
  render(view, html`<div class="page-head"><div><h1>Profile</h1><p>${me.email} · ${label(me.role)}</p></div></div>
    <div class="grid cols-2" style="align-items:start">
      <section class="card"><h2>Your details</h2>
        <form id="pf" novalidate>
          ${field('fullName', 'Full name', { value: me.fullName, required: true, autocomplete: 'name' })}
          <div class="field"><label for="pf-email">Email</label><input id="pf-email" value="${me.email}" disabled aria-describedby="pf-email-hint">
            <span class="hint" id="pf-email-hint">Email is your sign-in and can't be changed here.</span></div>
          ${field('phone', 'Phone number', { type: 'tel', value: me.phone || '', autocomplete: 'tel' })}
          ${isCustomer ? field('defaultAddress', 'Default delivery address', { value: me.defaultAddress || '', autocomplete: 'street-address' }) : ''}
          <p class="error form-error" role="alert"></p>
          <button class="btn">Save changes</button></form></section>
      <section class="card"><h2>Change password</h2>
        <p class="muted">For your security, other devices signed in to this account will be signed out.</p>
        <form id="pw" novalidate>
          ${field('currentPassword', 'Current password', { type: 'password', required: true, autocomplete: 'current-password' })}
          ${field('newPassword', 'New password', { type: 'password', required: true, autocomplete: 'new-password', hint: 'At least 8 characters with a letter and a number.' })}
          ${field('confirmPassword', 'Confirm new password', { type: 'password', required: true, autocomplete: 'new-password' })}
          <p class="error form-error" role="alert"></p>
          <button class="btn dark">Update password</button></form></section></div>`);
  const pf = view.querySelector('#pf');
  pf.addEventListener('submit', (e) => {
    e.preventDefault();
    busy(pf.querySelector('button'), async () => {
      try {
        const updated = await put('/api/profile', formData(pf));
        await setUser(updated);
        toast('Profile saved.', 'ok');
      } catch (err) { showErrors(pf, err); }
    });
  });
  const pw = view.querySelector('#pw');
  pw.addEventListener('submit', (e) => {
    e.preventDefault();
    const d = { currentPassword: pw.currentPassword.value, newPassword: pw.newPassword.value, confirmPassword: pw.confirmPassword.value };
    if (d.newPassword !== d.confirmPassword) { showErrors(pw, { fields: { confirmPassword: 'Passwords do not match.' }, status: 400 }); return; }
    busy(pw.querySelector('button'), async () => {
      try {
        const res = await post('/api/profile/password', d);
        pw.reset();
        toast(res.message, 'ok');
      } catch (err) { showErrors(pw, err); }
    });
  });
}
