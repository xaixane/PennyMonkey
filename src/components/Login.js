// Full-screen auth gate: blocks the app shell until the user is logged in. Not a
// BottomSheet (those are dismissible overlays over an already-usable app) - this one
// can't be dismissed, so it's its own fixed-position screen.
import { login, register } from '../utils/auth.js';
import * as haptics from '../utils/haptics.js';

export function mountLogin(onAuthenticated) {
  const el = document.createElement('div');
  el.className = 'login-screen';
  let mode = 'login'; // 'login' | 'register'

  const render = () => {
    el.innerHTML = `<form class="login-form">
      <h1>PennyMonkey</h1>
      <p class="muted">${mode === 'login' ? 'Log in to sync your data.' : 'Create an account to sync your data.'}</p>
      <input class="field" type="email" name="email" placeholder="Email" autocomplete="email" required />
      <input class="field" type="password" name="password" placeholder="Password" autocomplete="${mode === 'login' ? 'current-password' : 'new-password'}" minlength="8" required />
      <p class="login-error" hidden></p>
      <button class="btn primary" type="submit">${mode === 'login' ? 'Log in' : 'Create account'}</button>
      <button class="btn ghost" type="button" data-switch>${mode === 'login' ? 'Need an account? Register' : 'Have an account? Log in'}</button>
    </form>`;
  };
  render();

  el.addEventListener('click', (e) => {
    if (e.target.closest('[data-switch]')) {
      haptics.tap();
      mode = mode === 'login' ? 'register' : 'login';
      render();
    }
  });

  el.addEventListener('submit', async (e) => {
    e.preventDefault();
    const form = e.target;
    const email = form.email.value.trim();
    const password = form.password.value;
    const errorEl = form.querySelector('.login-error');
    const submitBtn = form.querySelector('[type=submit]');
    submitBtn.disabled = true;
    try {
      mode === 'login' ? await login(email, password) : await register(email, password);
      haptics.success();
      el.remove();
      onAuthenticated();
    } catch (err) {
      haptics.error();
      errorEl.textContent = err.message || 'Something went wrong.';
      errorEl.hidden = false;
      submitBtn.disabled = false;
    }
  });

  document.body.append(el);
  return { remove: () => el.remove() };
}
