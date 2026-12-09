/**
 * js/pages/register.js
 * ---------------------------------------------------------------------------
 * Public account creation form. The server remains responsible for password
 * hashing, duplicate-name checks, rate limiting and account security.
 */
import { register } from '../api.js';
import {
  el,
  showError,
  showMessage,
  setBusy,
  setTitle,
} from '../dom.js';
import { initLayout } from '../layout.js';

await initLayout({ requireAuth: false });
setTitle('Create account');

const main = document.getElementById('main');
const messageArea = el('div', { 'aria-live': 'polite' });

const email = el('input', {
  id: 'email',
  name: 'email',
  type: 'email',
  autocomplete: 'email',
  required: true,
  maxlength: '254',
  autocapitalize: 'none',
  spellcheck: 'false',
});

const password = el('input', {
  id: 'password',
  name: 'password',
  type: 'password',
  autocomplete: 'new-password',
  minlength: '8',
  maxlength: '72',
  required: true,
});

const confirmPassword = el('input', {
  id: 'confirm-password',
  name: 'confirmPassword',
  type: 'password',
  autocomplete: 'new-password',
  minlength: '8',
  maxlength: '72',
  required: true,
});

const submit = el('button', { type: 'submit', class: 'btn' }, 'Create account');

const form = el(
  'form',
  { class: 'form' },
  makeField(
    'Email address',
    email,
    'Use an email address you can access.'
  ),
  makeField('Password', password, 'Use at least 8 characters.'),
  makeField('Confirm password', confirmPassword),
  el('div', { class: 'form-actions' }, submit)
);

form.addEventListener('submit', handleSubmit);

const panel = el(
  'section',
  { class: 'auth-panel', 'aria-labelledby': 'page-title' },
  el('h1', { id: 'page-title' }, 'Create an account'),
  el('p', { class: 'subtitle' }, 'Create an account to keep your datasets private.'),
  messageArea,
  form,
  el(
    'p',
    { class: 'form-note' },
    'Already registered? ',
    el('a', { href: 'login.html' }, 'Log in')
  )
);

main.replaceChildren(panel);

const query = new URLSearchParams(location.search);
const registrationError = query.get('error');
const registrationMessages = {
  'invalid-email': 'Please enter a valid email address.',
  'weak-password': 'Password must be at least 8 characters long.',
};
if (query.get('registration-requested') === '1') {
  showMessage(messageArea, 'Registration request processed. You can now try logging in.', 'info');
} else if (registrationMessages[registrationError]) {
  showError(messageArea, registrationMessages[registrationError]);
}

async function handleSubmit(event) {
  event.preventDefault();
  messageArea.replaceChildren();

  if (!form.reportValidity()) return;

  if (password.value !== confirmPassword.value) {
    showError(messageArea, 'The passwords do not match. Enter the same password in both fields.');
    confirmPassword.focus();
    return;
  }

  setBusy(submit, true, 'Creating account…');

  try {
    const result = await register(email.value.trim(), password.value);

    if (result && result.redirectUrl) {
      location.assign(result.redirectUrl);
      return;
    }

    // Mock mode confirms account creation without starting a real session.
    const success = el(
      'div',
      { class: 'alert alert-success', role: 'status' },
      el('p', {}, 'Your account has been created.'),
      el('a', { href: 'login.html?registered=1' }, 'Continue to log in')
    );

    form.replaceChildren(success);
  } catch (error) {
    setBusy(submit, false);
    password.value = '';
    confirmPassword.value = '';
    showError(messageArea, error);
    email.focus();
  }
}

function makeField(labelText, control, hintText = '') {
  const children = [el('label', { for: control.id }, labelText)];

  if (hintText) {
    children.push(el('span', { class: 'hint', id: `${control.id}-hint` }, hintText));
    control.setAttribute('aria-describedby', `${control.id}-hint`);
  }

  children.push(control);
  return el('div', { class: 'field' }, children);
}
