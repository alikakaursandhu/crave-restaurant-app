// Sign in (customers, staff, managers with 2-step code) and customer registration.
import { post } from '../api.js';
import { html, render, field, formData, showErrors, clearErrors, busy } from '../ui.js';
import { setUser, homeFor, session } from '../app.js';

const DEMO = [
  ['Customer', 'emma@crave.test', 'Customer@123'],
  ['Customer 2', 'liam@crave.test', 'Customer@123'],
  ['Service staff', 'sam@crave.test', 'Staff@123'],
  ['Kitchen', 'kai@crave.test', 'Staff@123'],
  ['Rider', 'riya@crave.test', 'Staff@123'],
  ['Manager', 'maya@crave.test', 'Manager@123'],
];

function afterLogin() {
  const next = sessionStorage.getItem('crave.after');
  sessionStorage.removeItem('crave.after');
  location.hash = next || homeFor();
}

export async function login(view) {
  const info = session.info || {};
  render(view, html`
  <div class="auth-wrap">
    <section class="card">
      <h1 class="hero-title">Welcome back</h1>
      <p class="muted">Log in to order, reserve and track.</p>
      <form id="login-form" novalidate>
        ${field('email', 'Email', { type: 'email', required: true, autocomplete: 'username' })}
        <div class="field"><label for="f-password">Password *</label>
          <div class="row" style="flex-wrap:nowrap">
            <input id="f-password" name="password" type="password" required autocomplete="current-password" aria-describedby="f-password-err">
            <button type="button" class="btn secondary small" id="toggle-pw" aria-pressed="false">Show</button>
          </div>
          <span class="error" data-for="password" id="f-password-err" role="alert"></span></div>
        <p class="error form-error" role="alert"></p>
        <button class="btn block lg" type="submit">Log in</button>
      </form>
      <p class="muted" style="margin-top:14px">New to Crave? <a href="#/register">Create an account</a> ·
        <a href="#/menu">Browse the menu</a> · <a href="#/help">Help</a></p>
    </section>
    <aside class="stack">
      <section class="card">
        <h2>Demo accounts</h2>
        <p class="muted">Sample data for the class demonstration. Tap to fill in.</p>
        <div class="demo-accounts grid">
          ${DEMO.map(([r, email, pw]) => html`<button type="button" class="btn secondary" data-email="${email}" data-pw="${pw}">
            <span><b>${r}</b><br><small>${email}</small></span></button>`)}
        </div>
        <p class="muted" style="margin-top:10px"><small>Staff PIN for clock in/out: <b>1234</b>. Test card: 4242 4242 4242 4242 (declined: 4000 0000 0000 0002).</small></p>
      </section>
      <section class="card flat">
        <h3>${info.name || 'Crave'}</h3>
        <p class="muted">${info.address || ''}<br>📞 ${info.phone || ''} · ✉️ ${info.email || ''}<br>
        Open ${String(info.openTime || '').slice(0, 5)}–${String(info.closeTime || '').slice(0, 5)} daily</p>
      </section>
    </aside>
  </div>`);

  const form = view.querySelector('#login-form');
  view.querySelector('#toggle-pw').addEventListener('click', (e) => {
    const input = form.querySelector('#f-password');
    const show = input.type === 'password';
    input.type = show ? 'text' : 'password';
    e.target.textContent = show ? 'Hide' : 'Show';
    e.target.setAttribute('aria-pressed', String(show));
  });
  view.querySelectorAll('[data-email]').forEach((b) => b.addEventListener('click', () => {
    form.email.value = b.dataset.email;
    form.password.value = b.dataset.pw;
    form.querySelector('button[type=submit]').focus();
  }));
  form.addEventListener('submit', (e) => {
    e.preventDefault();
    clearErrors(form);
    const data = formData(form);
    if (!data.email) { showErrors(form, { fields: { email: 'Email address must be entered.' }, status: 400 }); return; }
    busy(form.querySelector('button[type=submit]'), async () => {
      try {
        const res = await post('/api/auth/login', { email: data.email, password: form.password.value });
        if (res.status === 'OTP_REQUIRED') { otpStep(view, res); return; }
        await setUser(res.user);
        afterLogin();
      } catch (err) { showErrors(form, err); }
    });
  });
}

/** Manager verification step: 6-digit code, valid 3 minutes, 3 attempts. */
function otpStep(view, challenge) {
  let remaining = challenge.expiresInSeconds;
  render(view, html`
  <div class="auth-wrap"><section class="card">
    <h1>Verify it's you</h1>
    <p class="muted">${challenge.message}</p>
    ${challenge.demoCode ? html`<div class="banner info">Prototype - simulated email: your code is <b class="mono">${challenge.demoCode}</b></div>` : ''}
    <form id="otp-form" novalidate>
      <div class="field"><label for="otp">6-digit verification code</label>
        <input id="otp" name="code" class="otp-input" inputmode="numeric" autocomplete="one-time-code" maxlength="6" pattern="\\d{6}" required>
        <span class="hint" id="otp-timer" aria-live="polite"></span>
        <span class="error" data-for="code" role="alert"></span></div>
      <p class="error form-error" role="alert"></p>
      <button class="btn block lg">Verify and sign in</button>
    </form>
    <p><a href="#/login" id="otp-restart">Start over</a></p>
  </section></div>`);
  const form = view.querySelector('#otp-form');
  const timerEl = view.querySelector('#otp-timer');
  const tick = () => {
    remaining -= 1;
    timerEl.textContent = remaining > 0 ? `Code expires in ${Math.floor(remaining / 60)}:${String(remaining % 60).padStart(2, '0')}` : 'Code expired - please start over.';
    if (remaining > 0) t = setTimeout(tick, 1000);
  };
  let t = setTimeout(tick, 0);
  view.querySelector('#otp-restart').addEventListener('click', (e) => { e.preventDefault(); clearTimeout(t); login(view); });
  form.addEventListener('submit', (e) => {
    e.preventDefault();
    busy(form.querySelector('button'), async () => {
      try {
        const res = await post('/api/auth/verify-otp', { challengeId: challenge.challengeId, code: form.code.value.trim() });
        clearTimeout(t);
        await setUser(res.user, `Welcome, ${res.user.firstName}.`);
        afterLogin();
      } catch (err) {
        showErrors(form, err);
        if (/sign in again|expired/i.test(err.message)) { form.querySelector('button').disabled = true; }
      }
    });
  });
}

export async function register(view) {
  render(view, html`
  <div class="auth-wrap"><section class="card">
    <a href="#/login" class="btn ghost small" aria-label="Back to sign in">‹ Back</a>
    <h1 class="hero-title">Create account</h1>
    <form id="reg-form" novalidate>
      <div class="form-grid">
        ${field('firstName', 'First name', { required: true, autocomplete: 'given-name' })}
        ${field('lastName', 'Last name', { required: true, autocomplete: 'family-name' })}
      </div>
      ${field('email', 'Email', { type: 'email', required: true, autocomplete: 'email' })}
      ${field('phone', 'Phone number', { type: 'tel', required: true, autocomplete: 'tel', hint: '10-digit number, e.g. 250 555 0142' })}
      ${field('password', 'Password', { type: 'password', required: true, autocomplete: 'new-password', hint: 'At least 8 characters with a letter and a number.' })}
      <p id="pw-strength" class="hint" aria-live="polite"></p>
      ${field('confirmPassword', 'Confirm password', { type: 'password', required: true, autocomplete: 'new-password' })}
      <div class="field"><label class="check"><input type="checkbox" name="agreeTerms"> I agree to the Terms &amp; Privacy Policy</label>
        <span class="error" data-for="agreeTerms" role="alert"></span></div>
      <p class="error form-error" role="alert"></p>
      <button class="btn block lg">Create account</button>
    </form>
  </section>
  <aside class="card flat"><h2>Why join?</h2><ul>
    <li>Order for dine-in, pickup or delivery</li><li>Track your order live</li>
    <li>Book a table up to 30 days ahead</li><li>Reorder favourites in one tap</li></ul></aside></div>`);
  const form = view.querySelector('#reg-form');
  form.password.addEventListener('input', () => {
    const v = form.password.value;
    const ok = v.length >= 8 && /[A-Za-z]/.test(v) && /\d/.test(v);
    const strong = ok && v.length >= 10 && /[^A-Za-z0-9]/.test(v);
    view.querySelector('#pw-strength').textContent = !v ? '' : strong ? 'Strong password' : ok ? 'Good password' : 'Too weak';
  });
  form.addEventListener('submit', (e) => {
    e.preventDefault();
    clearErrors(form);
    const d = formData(form);
    d.password = form.password.value;
    d.confirmPassword = form.confirmPassword.value;
    const local = {};
    if (!d.email) local.email = 'Email address must be entered.';
    else if (!/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(d.email)) local.email = 'Please enter a valid email address.';
    if (d.password && d.confirmPassword && d.password !== d.confirmPassword) local.confirmPassword = 'Passwords do not match.';
    if (Object.keys(local).length) { showErrors(form, { fields: local, status: 400, message: Object.values(local)[0] }); return; }
    busy(form.querySelector('button.btn'), async () => {
      try {
        const res = await post('/api/auth/register', d);
        await setUser(res.user, res.message || 'Account created successfully.');
        location.hash = '#/home';
      } catch (err) { showErrors(form, err); }
    });
  });
}
